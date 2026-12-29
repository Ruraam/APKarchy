#define _GNU_SOURCE
#include <errno.h>
#include <fcntl.h>
#include <poll.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/un.h>
#include <time.h>
#include <unistd.h>

#define RX_MAX 4096u
#define MAX_DIMENSION 16384u
#define MAX_FRAME_BYTES (64u * 1024u * 1024u)

static void put32(uint8_t *p, uint32_t v) { memcpy(p, &v, sizeof(v)); }
static uint32_t get32(const uint8_t *p) { uint32_t v; memcpy(&v, p, sizeof(v)); return v; }
static size_t padded(size_t n) { return (n + 3u) & ~3u; }

static int send_request(int fd, uint32_t object, uint16_t opcode,
                        const uint8_t *payload, size_t payload_len, int pass_fd) {
    uint8_t data[256];
    if (payload_len + 8u > sizeof(data) || (payload_len & 3u)) return -1;
    put32(data, object);
    put32(data + 4, ((uint32_t)(payload_len + 8u) << 16) | opcode);
    if (payload_len) memcpy(data + 8, payload, payload_len);
    struct iovec iov = {.iov_base = data, .iov_len = payload_len + 8u};
    struct msghdr msg = {0};
    msg.msg_iov = &iov;
    msg.msg_iovlen = 1;
    char control[CMSG_SPACE(sizeof(int))];
    if (pass_fd >= 0) {
        memset(control, 0, sizeof(control));
        msg.msg_control = control;
        msg.msg_controllen = sizeof(control);
        struct cmsghdr *cm = CMSG_FIRSTHDR(&msg);
        cm->cmsg_level = SOL_SOCKET;
        cm->cmsg_type = SCM_RIGHTS;
        cm->cmsg_len = CMSG_LEN(sizeof(int));
        memcpy(CMSG_DATA(cm), &pass_fd, sizeof(pass_fd));
    }
    ssize_t n;
    do { n = sendmsg(fd, &msg, MSG_NOSIGNAL); } while (n < 0 && errno == EINTR);
    return n == (ssize_t)(payload_len + 8u) ? 0 : -1;
}

static int wait_readable(int fd, int timeout_ms) {
    struct pollfd p = {.fd = fd, .events = POLLIN};
    int rc;
    do { rc = poll(&p, 1, timeout_ms); } while (rc < 0 && errno == EINTR);
    if (rc <= 0) return rc == 0 ? 0 : -1;
    return (p.revents & (POLLERR | POLLHUP | POLLNVAL)) ? -1 : 1;
}

static int read_exact(int fd, void *buffer, size_t length, int timeout_ms) {
    uint8_t *p = buffer;
    size_t done = 0;
    while (done < length) {
        int ready = wait_readable(fd, timeout_ms);
        if (ready <= 0) return -1;
        ssize_t n = read(fd, p + done, length - done);
        if (n < 0 && errno == EINTR) continue;
        if (n <= 0) return -1;
        done += (size_t)n;
    }
    return 0;
}

struct event { uint32_t object; uint16_t opcode; uint32_t size; uint8_t payload[RX_MAX - 8u]; };
static int read_event(int fd, struct event *ev, int timeout_ms) {
    uint8_t header[8];
    if (read_exact(fd, header, sizeof(header), timeout_ms) < 0) return -1;
    ev->object = get32(header);
    uint32_t word = get32(header + 4);
    ev->size = word >> 16;
    ev->opcode = (uint16_t)(word & 0xffffu);
    if (ev->size < 8u || ev->size > RX_MAX) return -1;
    return read_exact(fd, ev->payload, ev->size - 8u, timeout_ms);
}

static int parse_global(const struct event *ev, uint32_t *name,
                        char *interface_name, size_t interface_size, uint32_t *version) {
    if (ev->object != 2u || ev->opcode != 0u || ev->size < 24u) return 0;
    *name = get32(ev->payload);
    uint32_t n = get32(ev->payload + 4);
    if (n == 0 || n > interface_size || 8u + padded(n) + 4u > ev->size - 8u) return -1;
    memcpy(interface_name, ev->payload + 8, n);
    interface_name[n - 1] = '\0';
    *version = get32(ev->payload + 8u + padded(n));
    return 1;
}

static int send_bind(int fd, uint32_t registry, uint32_t global_name,
                     const char *interface_name, uint32_t version, uint32_t new_id) {
    uint8_t p[128] = {0};
    size_t n = strlen(interface_name) + 1u;
    put32(p, global_name);
    put32(p + 4, (uint32_t)n);
    memcpy(p + 8, interface_name, n);
    size_t at = 8u + padded(n);
    put32(p + at, version);
    put32(p + at + 4u, new_id);
    return send_request(fd, registry, 0, p, at + 8u, -1);
}

static int connect_wayland(const char *path) {
    int fd = socket(AF_UNIX, SOCK_STREAM | SOCK_CLOEXEC, 0);
    if (fd < 0) return -1;
    struct sockaddr_un addr = {.sun_family = AF_UNIX};
    if (strlen(path) >= sizeof(addr.sun_path)) { close(fd); errno = ENAMETOOLONG; return -1; }
    strcpy(addr.sun_path, path);
    if (connect(fd, (struct sockaddr *)&addr, sizeof(addr)) < 0) {
        int e = errno; close(fd); errno = e; return -1;
    }
    return fd;
}

/* P6 PPM parser. The temporary shared-memory file lives under /run and is
 * unlinked immediately; this path deliberately does not use memfd_create. */
static int ppm_token(FILE *input, char *out, size_t capacity) {
    int c;
    do {
        c = fgetc(input);
        if (c == '#') while (c != '\n' && c != EOF) c = fgetc(input);
    } while (c != EOF && (c == ' ' || c == '\t' || c == '\r' || c == '\n'));
    if (c == EOF) return -1;
    size_t used = 0;
    while (c != EOF && c != ' ' && c != '\t' && c != '\r' && c != '\n' && c != '#') {
        if (used + 1u >= capacity) return -1;
        out[used++] = (char)c;
        c = fgetc(input);
    }
    if (c == '#') while (c != '\n' && c != EOF) c = fgetc(input);
    else if (c == '\r') {
        int next = fgetc(input);
        if (next != '\n' && next != EOF) ungetc(next, input);
    }
    out[used] = '\0';
    return used ? 0 : -1;
}

static int load_ppm(const char *path, uint32_t *width, uint32_t *height,
                    uint32_t *stride, size_t *bytes, uint8_t **pixels) {
    FILE *input = fopen(path, "rb");
    if (!input) return -1;
    char token[64];
    unsigned long w, h, maxval;
    int ok = 0;
    if (ppm_token(input, token, sizeof(token)) < 0 || strcmp(token, "P6") != 0) goto done;
    if (ppm_token(input, token, sizeof(token)) < 0) goto done;
    char *end = NULL; w = strtoul(token, &end, 10); if (!end || *end) goto done;
    if (ppm_token(input, token, sizeof(token)) < 0) goto done;
    h = strtoul(token, &end, 10); if (!end || *end) goto done;
    if (ppm_token(input, token, sizeof(token)) < 0) goto done;
    maxval = strtoul(token, &end, 10); if (!end || *end) goto done;
    if (!w || !h || w > MAX_DIMENSION || h > MAX_DIMENSION || maxval != 255u) goto done;
    uint64_t row = (uint64_t)w * 4u;
    uint64_t total = row * h;
    if (row > UINT32_MAX || total > MAX_FRAME_BYTES) goto done;
    uint8_t *rgb = malloc((size_t)w * (size_t)h * 3u);
    uint8_t *xrgb = malloc((size_t)total);
    if (!rgb || !xrgb) { free(rgb); free(xrgb); goto done; }
    size_t source_bytes = (size_t)w * (size_t)h * 3u;
    if (fread(rgb, 1, source_bytes, input) != source_bytes) {
        free(rgb); free(xrgb); goto done;
    }
    for (size_t i = 0, j = 0; i < source_bytes; i += 3u, j += 4u) {
        xrgb[j] = rgb[i + 2u];
        xrgb[j + 1u] = rgb[i + 1u];
        xrgb[j + 2u] = rgb[i];
        xrgb[j + 3u] = 0;
    }
    free(rgb);
    *width = (uint32_t)w;
    *height = (uint32_t)h;
    *stride = (uint32_t)row;
    *bytes = (size_t)total;
    *pixels = xrgb;
    ok = 1;
done:
    fclose(input);
    return ok ? 0 : -1;
}

static int sync_roundtrip(int fd, uint32_t callback_id, int timeout_ms) {
    uint8_t payload[4];
    int done = 0, deleted = 0;
    put32(payload, callback_id);
    if (send_request(fd, 1, 0, payload, sizeof(payload), -1) < 0) return -1;
    while (!done || !deleted) {
        struct event ev;
        if (read_event(fd, &ev, timeout_ms) < 0) return -1;
        if (ev.object == callback_id && ev.opcode == 0u) done = 1;
        if (ev.object == 1u && ev.opcode == 1u && ev.size >= 12u
                && get32(ev.payload) == callback_id) deleted = 1;
        if (ev.object == 1u && ev.opcode == 0u) return -1;
    }
    return 0;
}

int main(int argc, char **argv) {
    const char *socket_path = "/run/apkarchy/wayland-0";
    const char *image_path = NULL;
    int timeout_ms = 10000;
    for (int i = 1; i < argc; i++) {
        if (!strcmp(argv[i], "--socket") && i + 1 < argc) socket_path = argv[++i];
        else if (!strcmp(argv[i], "--image-file") && i + 1 < argc) image_path = argv[++i];
        else if (!strcmp(argv[i], "--timeout-ms") && i + 1 < argc) timeout_ms = atoi(argv[++i]);
        else {
            fprintf(stderr, "usage: %s [--socket ABS_PATH] --image-file P6_PPM [--timeout-ms N]\n", argv[0]);
            return 2;
        }
    }
    if (!image_path || timeout_ms < 100 || timeout_ms > 30000) return 2;

    uint32_t width = 0, height = 0, stride = 0;
    size_t bytes = 0;
    uint8_t *pixels = NULL;
    if (load_ppm(image_path, &width, &height, &stride, &bytes, &pixels) < 0) {
        fprintf(stderr, "APKARCHY_WL_FRAME_FORWARD_FAIL reason=invalid-ppm-or-size path=%s\n", image_path);
        return 1;
    }

    const char *tmpdir = getenv("TMPDIR");
    if (!tmpdir || !*tmpdir) tmpdir = "/tmp";
    char shm_path[512];
    int path_length = snprintf(shm_path, sizeof(shm_path), "%s/apkarchy-wayland-frame-XXXXXX", tmpdir);
    if (path_length < 0 || (size_t)path_length >= sizeof(shm_path)) {
        fprintf(stderr, "temporary shm path is too long\n");
        free(pixels);
        return 1;
    }
    int shm_fd = mkstemp(shm_path);
    if (shm_fd < 0 || unlink(shm_path) < 0 || ftruncate(shm_fd, (off_t)bytes) < 0) {
        perror("temporary shm file");
        if (shm_fd >= 0) close(shm_fd);
        free(pixels);
        return 1;
    }
    void *mapping = mmap(NULL, bytes, PROT_READ | PROT_WRITE, MAP_SHARED, shm_fd, 0);
    if (mapping == MAP_FAILED) {
        perror("mmap");
        close(shm_fd); free(pixels); return 1;
    }
    memcpy(mapping, pixels, bytes);
    free(pixels);

    fprintf(stderr, "APKARCHY_WL_FRAME_FORWARD_CONNECT socket=%s size=%ux%u bytes=%zu\n",
            socket_path, width, height, bytes);
    int fd = connect_wayland(socket_path);
    if (fd < 0) { perror("Wayland connect"); munmap(mapping, bytes); close(shm_fd); return 1; }

    uint8_t payload[4]; put32(payload, 2);
    if (send_request(fd, 1, 1, payload, sizeof(payload), -1) < 0) goto fail;
    uint32_t compositor = 0, shm = 0;
    for (unsigned seen = 0; seen < 32u && (!compositor || !shm); seen++) {
        struct event ev; uint32_t name, version; char iface[64];
        if (read_event(fd, &ev, timeout_ms) < 0) goto fail;
        int parsed = parse_global(&ev, &name, iface, sizeof(iface), &version);
        if (parsed < 0) goto fail;
        if (parsed > 0) {
            if (!strcmp(iface, "wl_compositor")) compositor = name;
            if (!strcmp(iface, "wl_shm")) shm = name;
        }
    }
    if (!compositor || !shm) goto fail;
    if (send_bind(fd, 2, compositor, "wl_compositor", 1, 3) < 0
            || send_bind(fd, 2, shm, "wl_shm", 1, 4) < 0) goto fail;

    put32(payload, 5);
    if (send_request(fd, 3, 0, payload, 4, -1) < 0
            || sync_roundtrip(fd, 90, timeout_ms) < 0) goto fail;

    uint8_t pool[8]; put32(pool, 6); put32(pool + 4, (uint32_t)bytes);
    if (send_request(fd, 4, 0, pool, sizeof(pool), shm_fd) < 0
            || sync_roundtrip(fd, 91, timeout_ms) < 0) goto fail;

    uint8_t buffer[24];
    put32(buffer, 7); put32(buffer + 4, 0);
    put32(buffer + 8, width); put32(buffer + 12, height);
    put32(buffer + 16, stride); put32(buffer + 20, 1); /* XRGB8888 */
    if (send_request(fd, 6, 0, buffer, sizeof(buffer), -1) < 0
            || sync_roundtrip(fd, 92, timeout_ms) < 0) goto fail;

    uint8_t attach[12]; put32(attach, 7); put32(attach + 4, 0); put32(attach + 8, 0);
    uint8_t damage[16]; put32(damage, 0); put32(damage + 4, 0);
    put32(damage + 8, width); put32(damage + 12, height);
    uint8_t frame_callback[4]; put32(frame_callback, 8);
    if (send_request(fd, 5, 1, attach, sizeof(attach), -1) < 0
            || send_request(fd, 5, 2, damage, sizeof(damage), -1) < 0
            || send_request(fd, 5, 3, frame_callback, sizeof(frame_callback), -1) < 0
            || send_request(fd, 5, 6, NULL, 0, -1) < 0) goto fail;

    int released = 0, callback_done = 0;
    while (!released || !callback_done) {
        struct event ev;
        if (read_event(fd, &ev, timeout_ms) < 0) goto fail;
        if (ev.object == 7u && ev.opcode == 0u) released = 1;
        if (ev.object == 8u && ev.opcode == 0u) callback_done = 1;
        if (ev.object == 1u && ev.opcode == 0u) goto fail;
    }

    if (send_request(fd, 7, 0, NULL, 0, -1) < 0
            || send_request(fd, 6, 1, NULL, 0, -1) < 0
            || send_request(fd, 5, 0, NULL, 0, -1) < 0
            || sync_roundtrip(fd, 93, timeout_ms) < 0) goto fail;

    close(fd); munmap(mapping, bytes); close(shm_fd);
    fprintf(stderr, "APKARCHY_WL_FRAME_FORWARD_PASS width=%u height=%u bytes=%zu buffer_release=1 clean_disconnect=1\n",
            width, height, bytes);
    return 0;

fail:
    fprintf(stderr, "APKARCHY_WL_FRAME_FORWARD_FAIL reason=wayland-protocol-or-timeout errno=%d\n", errno);
    close(fd); munmap(mapping, bytes); close(shm_fd);
    return 1;
}
