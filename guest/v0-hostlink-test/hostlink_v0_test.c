/*
 * V0 hostlink spike test (guest side) - APKarchy.
 * Uses the real hostlink UAPI from the ported DroidX/Linux patch (GPLv2 provenance):
 *   patches/uml/hostlink/0001-um-dev-hostlink-sockets-fds-and-memory-of-the-host-f.patch
 * Wayland-only spike; no X11.
 */
#include <errno.h>
#include <fcntl.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <unistd.h>

#define HOSTLINK_MAX_FDS 4

struct hostlink_connect {
    char name[60];      /* socket name in hostlink= folder */
    uint32_t type;      /* SOCK_STREAM or SOCK_SEQPACKET */
};

/* One sendmsg or recvmsg. fds are hostlink-made fds. */
struct hostlink_msg {
    uint64_t data;
    uint32_t size;
    uint32_t fd_count;  /* receiving: room before, number after */
    int32_t fds[HOSTLINK_MAX_FDS];
    uint32_t flags;     /* 1: do not wait */
    uint32_t reserved;
};

/* On /dev/hostlink; both return a new fd. */
#define HOSTLINK_CONNECT _IOW('h', 0xe0, struct hostlink_connect)
#define HOSTLINK_MEMORY  _IOW('h', 0xe1, uint64_t)
/* On a connected hostlink fd; both return number of bytes. */
#define HOSTLINK_SEND    _IOW('h', 0xe2, struct hostlink_msg)
#define HOSTLINK_RECEIVE _IOWR('h', 0xe3, struct hostlink_msg)

static int hl_open_dev(void) { return open("/dev/hostlink", O_RDWR | O_CLOEXEC); }

static int hl_connect_name(const char *name, uint32_t type) {
    int dev = hl_open_dev();
    if (dev < 0) return -1;
    struct hostlink_connect c;
    memset(&c, 0, sizeof(c));
    strncpy(c.name, name, sizeof(c.name) - 1);
    c.type = type;
    int fd = ioctl(dev, HOSTLINK_CONNECT, &c);
    int saved = errno;
    close(dev);
    errno = saved;
    return fd; /* hostlink fd (>=0) on success */
}

static int hl_memory(uint64_t size) {
    int dev = hl_open_dev();
    if (dev < 0) return -1;
    int fd = ioctl(dev, HOSTLINK_MEMORY, &size);
    int saved = errno;
    close(dev);
    errno = saved;
    return fd;
}

static int hl_send(int fd, const void *buf, uint32_t size, const int32_t *fds, uint32_t fd_count) {
    struct hostlink_msg m;
    memset(&m, 0, sizeof(m));
    m.data = (uint64_t)(uintptr_t)buf;
    m.size = size;
    m.fd_count = fd_count;
    if (fds && fd_count > 0) {
        if (fd_count > HOSTLINK_MAX_FDS) { errno = EINVAL; return -1; }
        memcpy(m.fds, fds, fd_count * sizeof(int32_t));
    }
    return (int)ioctl(fd, HOSTLINK_SEND, &m);
}

static int hl_recv(int fd, void *buf, uint32_t size, int32_t *out_fds, uint32_t *inout_fd_count) {
    struct hostlink_msg m;
    memset(&m, 0, sizeof(m));
    m.data = (uint64_t)(uintptr_t)buf;
    m.size = size;
    m.fd_count = inout_fd_count ? *inout_fd_count : 0;
    int n = (int)ioctl(fd, HOSTLINK_RECEIVE, &m);
    if (n >= 0 && out_fds && inout_fd_count) {
        uint32_t count = m.fd_count;
        if (count > *inout_fd_count) count = *inout_fd_count;
        memcpy(out_fds, m.fds, count * sizeof(int32_t));
        *inout_fd_count = m.fd_count;
    }
    return n;
}

static void print_mode(const char *path) {
    struct stat st;
    if (stat(path, &st) == 0) printf("V0_GUEST_HOSTLINK_MODE=%o\n", (unsigned)(st.st_mode & 07777));
    else printf("V0_GUEST_HOSTLINK_MODE_ERR=%d\n", errno);
}

int main(int argc, char **argv) {
    const char *name = (argc > 1) ? argv[1] : "v0-hostlink-test";
    printf("V0_GUEST_BEGIN sock=%s\n", name);
    print_mode("/dev/hostlink");

    /* Unauthorized/absent name must not succeed (real auth is socket-dir 0600 on host). */
    errno = 0;
    int bad = hl_connect_name("not-allowed", 1 /* SOCK_STREAM */);
    if (bad >= 0) { printf("V0_GUEST_UNAUTHORIZED_CONNECT_UNEXPECTED_SUCCESS fd=%d\n", bad); close(bad); return 20; }
    printf("V0_GUEST_UNAUTHORIZED_CONNECT_DENIED=1 errno=%d\n", errno);

    errno = 0;
    int cfd = hl_connect_name(name, 1 /* SOCK_STREAM */);
    if (cfd < 0) { printf("V0_GUEST_CONNECT_FAIL errno=%d\n", errno); return 2; }
    printf("V0_GUEST_CONNECTED fd=%d\n", cfd);

    /* Shared memory via hostlink MEMORY ioctl (driver returns hostlink fd; mmapable). */
    const uint64_t mem_size = 4096;
    errno = 0;
    int mfd = hl_memory(mem_size);
    if (mfd < 0) { printf("V0_GUEST_MEMORY_FAIL errno=%d\n", errno); return 3; }
    void *map = mmap(NULL, mem_size, PROT_READ | PROT_WRITE, MAP_SHARED, mfd, 0);
    if (map == MAP_FAILED) { printf("V0_GUEST_MMAP_FAIL errno=%d\n", errno); return 4; }
    const char *pattern = "APKARCHY_V0_HOSTLINK_PATTERN_2027";
    memset(map, 0, mem_size);
    memcpy(map, pattern, strlen(pattern));
    printf("V0_GUEST_MEMFD_WRITTEN bytes=%zu\n", strlen(pattern));

    /* Send message + shared-memory fd over hostlink socket. */
    const char *hello = "V0_HELLO";
    int32_t fds[1] = { mfd };
    int sn = hl_send(cfd, hello, (uint32_t)strlen(hello), fds, 1);
    if (sn < 0) { printf("V0_GUEST_SEND_FAIL errno=%d\n", errno); return 5; }
    printf("V0_GUEST_SENT bytes=%d fd=%d\n", sn, mfd);

    /* Receive reply. */
    char buf[256]; memset(buf, 0, sizeof(buf));
    int32_t rfds[HOSTLINK_MAX_FDS]; uint32_t rfd_count = HOSTLINK_MAX_FDS;
    int rn = hl_recv(cfd, buf, sizeof(buf) - 1, rfds, &rfd_count);
    if (rn < 0) { printf("V0_GUEST_RECV_FAIL errno=%d\n", errno); return 6; }
    printf("V0_GUEST_RECV bytes=%d msg=%.*s fd_count=%u\n", rn, rn, buf, rfd_count);

    munmap(map, mem_size);
    close(mfd);
    close(cfd);
    printf("V0_GUEST_END=PASS\n");
    return 0;
}
