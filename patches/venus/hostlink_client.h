/* APKarchy hostlink userspace client (guest side) - rewritten from V0 UAPI.
 * SPDX-License-Identifier: MIT
 * Provenance: APKarchy (reimplemented from Linux hostlink UAPI used by V0 spike).
 * No DroidX code copied.
 */
#ifndef APKARCHY_HOSTLINK_CLIENT_H
#define APKARCHY_HOSTLINK_CLIENT_H
#include <errno.h>
#include <fcntl.h>
#include <stdbool.h>
#include <stdint.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/socket.h>
#include <unistd.h>

#define HOSTLINK_MAX_FDS 4
struct hostlink_connect { char name[60]; uint32_t type; };
struct hostlink_msg {
    uint64_t data; uint32_t size; uint32_t fd_count;
    int32_t fds[HOSTLINK_MAX_FDS]; uint32_t flags; uint32_t reserved;
};
#define HOSTLINK_CONNECT _IOW('h', 0xe0, struct hostlink_connect)
#define HOSTLINK_MEMORY  _IOW('h', 0xe1, uint64_t)
#define HOSTLINK_SEND    _IOW('h', 0xe2, struct hostlink_msg)
#define HOSTLINK_RECEIVE _IOWR('h', 0xe3, struct hostlink_msg)

static inline int hostlink_connect(const char *name, int type) {
    int dev = open("/dev/hostlink", O_RDWR | O_CLOEXEC);
    if (dev < 0) return -1;
    struct hostlink_connect c; memset(&c, 0, sizeof(c));
    strncpy(c.name, name, sizeof(c.name) - 1);
    c.type = (uint32_t)type;
    int fd = ioctl(dev, HOSTLINK_CONNECT, &c);
    int saved = errno; close(dev); errno = saved;
    return fd;
}
static inline ssize_t hostlink_send(int fd, const void *buf, uint32_t size,
                                    const int *fds, uint32_t fd_count) {
    struct hostlink_msg m; memset(&m, 0, sizeof(m));
    m.data = (uint64_t)(uintptr_t)buf; m.size = size; m.fd_count = fd_count;
    if (fds && fd_count) {
        if (fd_count > HOSTLINK_MAX_FDS) { errno = EINVAL; return -1; }
        for (uint32_t i = 0; i < fd_count; i++) m.fds[i] = fds[i];
    }
    return (ssize_t)ioctl(fd, HOSTLINK_SEND, &m);
}
static inline ssize_t hostlink_receive(int fd, void *buf, uint32_t size,
                                       int *fds, int *fd_count, int max_fds) {
    struct hostlink_msg m; memset(&m, 0, sizeof(m));
    m.data = (uint64_t)(uintptr_t)buf; m.size = size;
    m.fd_count = (max_fds > HOSTLINK_MAX_FDS) ? HOSTLINK_MAX_FDS : (uint32_t)max_fds;
    int n = (int)ioctl(fd, HOSTLINK_RECEIVE, &m);
    if (n >= 0 && fds && fd_count) {
        int c = (int)m.fd_count; if (c > max_fds) c = max_fds;
        for (int i = 0; i < c; i++) fds[i] = m.fds[i];
        *fd_count = c;
    }
    return n;
}
#endif
