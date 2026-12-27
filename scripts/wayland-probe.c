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

#define RX_MAX 4096
#define WIDTH 64u
#define HEIGHT 64u
#define STRIDE (WIDTH * 4u)
#define FRAME_BYTES (STRIDE * HEIGHT)
#define PROBE_BUFFERS 3u
#define PROBE_BYTES (FRAME_BYTES * PROBE_BUFFERS)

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

struct event { uint32_t object; uint16_t opcode; uint32_t size; uint8_t payload[RX_MAX - 8]; };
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

static void log_completed_frames(const uint32_t *buffer_ids, const unsigned *sequences,
                                  int *released, int *callbacks_done, int *in_flight) {
    for (unsigned i = 0; i < PROBE_BUFFERS; i++) {
        if (in_flight[i] && released[i] && callbacks_done[i]) {
            fprintf(stderr, "APKARCHY_WL_PROBE_FRAME_DONE seq=%u buffer=%u callback=done buffer_release=1\n",
                    sequences[i], buffer_ids[i]);
            in_flight[i] = 0;
        }
    }
}

static int parse_global(const struct event *ev, uint32_t *name,
                        char *interface_name, size_t interface_size, uint32_t *version) {
    if (ev->object != 2u || ev->opcode != 0u || ev->size < 24u) return 0;
    *name = get32(ev->payload);
    uint32_t n = get32(ev->payload + 4);
    if (n == 0 || n > interface_size || 8u + padded(n) + 4u > ev->size - 8u) return -1;
    memcpy(interface_name, ev->payload + 8, n);
    interface_name[n - 1] = '\0';
    *version = get32(ev->payload + 8 + padded(n));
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
    put32(p + at + 4, new_id);
    return send_request(fd, registry, 0, p, at + 8u, -1);
}

static int connect_wayland(const char *path) {
    int fd = socket(AF_UNIX, SOCK_STREAM | SOCK_CLOEXEC, 0);
    if (fd < 0) return -1;
    struct sockaddr_un addr = {.sun_family = AF_UNIX};
    if (strlen(path) >= sizeof(addr.sun_path)) { close(fd); errno = ENAMETOOLONG; return -1; }
    strcpy(addr.sun_path, path);
    if (connect(fd, (struct sockaddr *)&addr, sizeof(addr)) < 0) { int e = errno; close(fd); errno = e; return -1; }
    return fd;
}

static int make_shm(void **mapping) {
    int fd = memfd_create("apkarchy-wayland-probe", MFD_CLOEXEC);
    if (fd < 0 || ftruncate(fd, (off_t)PROBE_BYTES) < 0) { if (fd >= 0) close(fd); return -1; }
    *mapping = mmap(NULL, PROBE_BYTES, PROT_READ | PROT_WRITE, MAP_SHARED, fd, 0);
    if (*mapping == MAP_FAILED) { close(fd); return -1; }
    memset(*mapping, 0, PROBE_BYTES);
    return fd;
}

static void fill_pattern(void *mapping, unsigned sequence) {
    uint32_t *pixels = mapping;
    for (uint32_t y = 0; y < HEIGHT; y++) for (uint32_t x = 0; x < WIDTH; x++) {
        uint8_t r = (uint8_t)(x * 4u + sequence * 17u);
        uint8_t g = (uint8_t)(y * 4u + sequence * 29u);
        uint8_t b = (uint8_t)((x ^ y) * 4u + sequence * 43u);
        pixels[y * WIDTH + x] = ((uint32_t)r << 16) | ((uint32_t)g << 8) | b;
    }
    for (unsigned bit = 0; bit < 32; bit++)
        pixels[bit] = (sequence & (1u << bit)) ? 0x00ffffffu : 0x00000000u;
}

static int64_t monotonic_ms(void) {
    struct timespec ts;
    if (clock_gettime(CLOCK_MONOTONIC, &ts) < 0) return -1;
    return (int64_t)ts.tv_sec * 1000 + ts.tv_nsec / 1000000;
}

static int sync_roundtrip(int fd, uint32_t callback_id, int timeout_ms) {
    uint8_t payload[4];
    int got_done = 0, got_delete_id = 0;
    put32(payload, callback_id);
    if (send_request(fd, 1, 0, payload, sizeof(payload), -1) < 0) return -1;
    while (!got_done || !got_delete_id) {
        struct event ev;
        if (read_event(fd, &ev, timeout_ms) < 0) return -1;
        if (ev.object == callback_id && ev.opcode == 0u) got_done = 1;
        if (ev.object == 1u && ev.opcode == 1u && ev.size >= 12u
                && get32(ev.payload) == callback_id) got_delete_id = 1;
        if (ev.object == 1u && ev.opcode == 0u) return -1;
    }
    return 0;
}

static int wait_frame_events(int fd, const uint32_t *buffer_ids,
                             const uint32_t *callback_ids, int *released,
                             int *callbacks_done, unsigned target, int timeout_ms) {
    int64_t deadline = monotonic_ms() + timeout_ms;
    while (!released[target] || !callbacks_done[target]) {
        int remaining = (int)(deadline - monotonic_ms());
        if (remaining <= 0) return -1;
        struct event ev;
        if (read_event(fd, &ev, remaining) < 0) return -1;
        for (unsigned i = 0; i < PROBE_BUFFERS; i++) {
            if (ev.object == buffer_ids[i] && ev.opcode == 0u) released[i] = 1;
            if (ev.object == callback_ids[i] && ev.opcode == 0u) callbacks_done[i] = 1;
        }
        if (ev.object == 1u && ev.opcode == 0u) return -1;
    }
    return 0;
}

int main(int argc, char **argv) {
    const char *path = getenv("WAYLAND_DISPLAY");
    if (!path || path[0] != '/') path = "/run/apkarchy/wayland-0";
    unsigned frames = 8;
    int timeout_ms = 5000;
    for (int i = 1; i < argc; i++) {
        if (!strcmp(argv[i], "--socket") && i + 1 < argc) path = argv[++i];
        else if (!strcmp(argv[i], "--frames") && i + 1 < argc) frames = (unsigned)strtoul(argv[++i], NULL, 10);
        else if (!strcmp(argv[i], "--timeout-ms") && i + 1 < argc) timeout_ms = atoi(argv[++i]);
        else { fprintf(stderr, "usage: %s [--socket ABS_PATH] [--frames 1..10000] [--timeout-ms N]\n", argv[0]); return 2; }
    }
    if (!frames || frames > 10000 || timeout_ms < 100 || timeout_ms > 30000) return 2;
    fprintf(stderr, "APKARCHY_WL_PROBE_CONNECT path=%s frames=%u\n", path, frames);
    int fd = connect_wayland(path);
    if (fd < 0) { perror("wayland connect"); return 1; }

    uint8_t p[4]; put32(p, 2);
    if (send_request(fd, 1, 1, p, sizeof(p), -1) < 0) { perror("get_registry"); close(fd); return 1; }
    uint32_t compositor_name = 0, shm_name = 0;
    for (unsigned seen = 0; seen < 32 && (!compositor_name || !shm_name); seen++) {
        struct event ev; uint32_t name, version; char iface[64];
        if (read_event(fd, &ev, timeout_ms) < 0) { fprintf(stderr, "APKARCHY_WL_PROBE_FAIL globals-timeout\n"); close(fd); return 1; }
        int parsed = parse_global(&ev, &name, iface, sizeof(iface), &version);
        if (parsed < 0) { fprintf(stderr, "APKARCHY_WL_PROBE_FAIL malformed-global\n"); close(fd); return 1; }
        if (parsed > 0) {
            fprintf(stderr, "APKARCHY_WL_PROBE_GLOBAL name=%s version=%u\n", iface, version);
            if (!strcmp(iface, "wl_compositor")) compositor_name = name;
            if (!strcmp(iface, "wl_shm")) shm_name = name;
        }
    }
    if (!compositor_name || !shm_name) { fprintf(stderr, "APKARCHY_WL_PROBE_FAIL required-globals-missing\n"); close(fd); return 1; }
    if (send_bind(fd, 2, compositor_name, "wl_compositor", 1, 3) < 0
            || send_bind(fd, 2, shm_name, "wl_shm", 1, 4) < 0) { perror("registry.bind"); close(fd); return 1; }
    fprintf(stderr, "APKARCHY_WL_PROBE_BOUND compositor=3 shm=4\n");

    put32(p, 5);
    if (send_request(fd, 3, 0, p, 4, -1) < 0
            || sync_roundtrip(fd, 90, timeout_ms) < 0) {
        perror("create_surface/sync"); close(fd); return 1;
    }
    void *mapping = NULL;
    int shm_fd = make_shm(&mapping);
    if (shm_fd < 0) { perror("memfd/mmap"); close(fd); return 1; }
    uint8_t pool[8]; put32(pool, 6); put32(pool + 4, PROBE_BYTES);
    if (send_request(fd, 4, 0, pool, sizeof(pool), shm_fd) < 0
            || sync_roundtrip(fd, 91, timeout_ms) < 0) {
        perror("create_pool/sync"); munmap(mapping, PROBE_BYTES); close(shm_fd); close(fd); return 1;
    }
    uint32_t buffer_ids[PROBE_BUFFERS], callback_ids[PROBE_BUFFERS] = {0};
    int released[PROBE_BUFFERS] = {0}, callbacks_done[PROBE_BUFFERS] = {0};
    int in_flight[PROBE_BUFFERS] = {0};
    unsigned slot_sequences[PROBE_BUFFERS] = {0};
    for (unsigned i = 0; i < PROBE_BUFFERS; i++) {
        uint8_t buffer[24];
        buffer_ids[i] = 7u + i;
        put32(buffer, buffer_ids[i]); put32(buffer + 4, i * FRAME_BYTES);
        put32(buffer + 8, WIDTH); put32(buffer + 12, HEIGHT);
        put32(buffer + 16, STRIDE); put32(buffer + 20, 1); /* XRGB8888 */
        if (send_request(fd, 6, 0, buffer, sizeof(buffer), -1) < 0) {
            perror("create_buffer"); munmap(mapping, PROBE_BYTES); close(shm_fd); close(fd); return 1;
        }
    }
    if (sync_roundtrip(fd, 92, timeout_ms) < 0) {
        perror("create_buffers/sync"); munmap(mapping, PROBE_BYTES); close(shm_fd); close(fd); return 1;
    }
    fprintf(stderr, "APKARCHY_WL_PROBE_SURFACE id=5 buffers=3 size=%ux%u\n", WIDTH, HEIGHT);

    for (unsigned frame = 1; frame <= frames; frame++) {
        unsigned slot = (frame - 1u) % PROBE_BUFFERS;
        if (in_flight[slot]) {
            if (!released[slot] || !callbacks_done[slot]) {
                if (wait_frame_events(fd, buffer_ids, callback_ids, released,
                                      callbacks_done, slot, timeout_ms) < 0) {
                    fprintf(stderr, "APKARCHY_WL_PROBE_FAIL reuse_wait seq=%u slot=%u\n", frame, slot);
                    munmap(mapping, PROBE_BYTES); close(shm_fd); close(fd); return 1;
                }
            }
            log_completed_frames(buffer_ids, slot_sequences, released, callbacks_done, in_flight);
        }
        void *pixels = (uint8_t *)mapping + slot * FRAME_BYTES;
        fill_pattern(pixels, frame);
        callback_ids[slot] = 100u + frame;
        released[slot] = 0;
        callbacks_done[slot] = 0;
        uint8_t attach[12]; put32(attach, buffer_ids[slot]); put32(attach + 4, 0); put32(attach + 8, 0);
        uint8_t damage[16]; put32(damage, 0); put32(damage + 4, 0); put32(damage + 8, WIDTH); put32(damage + 12, HEIGHT);
        uint8_t callback[4]; put32(callback, callback_ids[slot]);
        if (send_request(fd, 5, 1, attach, sizeof(attach), -1) < 0
                || send_request(fd, 5, 2, damage, sizeof(damage), -1) < 0
                || send_request(fd, 5, 3, callback, sizeof(callback), -1) < 0
                || send_request(fd, 5, 6, NULL, 0, -1) < 0) {
            perror("surface commit"); munmap(mapping, PROBE_BYTES); close(shm_fd); close(fd); return 1;
        }
        slot_sequences[slot] = frame;
        fprintf(stderr, "APKARCHY_P4_PROBE_FRAME seq=%u buffer=%u pattern=sequence\n", frame, buffer_ids[slot]);
        fprintf(stderr, "APKARCHY_WL_PROBE_FRAME frame=%u commit=1 buffer=%u rotating=3\n",
                frame, buffer_ids[slot]);
        in_flight[slot] = 1;
    }
    for (unsigned slot = 0; slot < PROBE_BUFFERS; slot++) {
        if (in_flight[slot] && (!released[slot] || !callbacks_done[slot])) {
            if (wait_frame_events(fd, buffer_ids, callback_ids, released,
                                  callbacks_done, slot, timeout_ms) < 0) {
                fprintf(stderr, "APKARCHY_WL_PROBE_FAIL drain slot=%u release=%d callback=%d\n",
                        slot, released[slot], callbacks_done[slot]);
                munmap(mapping, PROBE_BYTES); close(shm_fd); close(fd); return 1;
            }
        }
        log_completed_frames(buffer_ids, slot_sequences, released, callbacks_done, in_flight);
    }

    /* Destroy all rotating buffers and their pool/surface. */
    int cleanup_failed = 0;
    for (unsigned i = 0; i < PROBE_BUFFERS; i++)
        if (send_request(fd, buffer_ids[i], 0, NULL, 0, -1) < 0) cleanup_failed = 1;
    if (cleanup_failed || send_request(fd, 6, 1, NULL, 0, -1) < 0
            || send_request(fd, 5, 0, NULL, 0, -1) < 0
            || sync_roundtrip(fd, 93, timeout_ms) < 0) {
        fprintf(stderr, "APKARCHY_WL_PROBE_FAIL cleanup-sync\n");
        munmap(mapping, PROBE_BYTES); close(shm_fd); close(fd); return 1;
    }
    munmap(mapping, PROBE_BYTES); close(shm_fd); close(fd);
    fprintf(stderr, "APKARCHY_WL_PROBE_PASS frames=%u buffers=3 clean_disconnect=1\n", frames);
    return 0;
}
