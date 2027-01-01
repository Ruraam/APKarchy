#define _GNU_SOURCE
#include <errno.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>
#include <sys/time.h>
#include <sys/un.h>
#include <time.h>
#include <unistd.h>

#define MCONSOLE_MAGIC 0xcafebabeU
#define MCONSOLE_VERSION 2U
#define MCONSOLE_MAX_DATA 512

struct mconsole_request {
    uint32_t magic;
    uint32_t version;
    uint32_t len;
    char data[MCONSOLE_MAX_DATA];
};

struct mconsole_reply {
    uint32_t err;
    uint32_t more;
    uint32_t len;
    char data[MCONSOLE_MAX_DATA];
};

static void usage(const char *argv0) {
    fprintf(stderr,
            "usage: %s <mconsole-socket> <version|proc-sys-printk|proc-cmdline|proc:PATH>\n",
            argv0);
}

static uint64_t now_ms(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (uint64_t)ts.tv_sec * 1000ULL + (uint64_t)ts.tv_nsec / 1000000ULL;
}

static int set_timeouts(int fd, int ms) {
    struct timeval tv;
    tv.tv_sec = ms / 1000;
    tv.tv_usec = (ms % 1000) * 1000;
    if (setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO, &tv, sizeof(tv)) != 0) return -1;
    if (setsockopt(fd, SOL_SOCKET, SO_SNDTIMEO, &tv, sizeof(tv)) != 0) return -1;
    return 0;
}

static const char *cmd_for_arg(const char *arg) {
    if (strcmp(arg, "version") == 0) return "version";
    if (strcmp(arg, "proc-sys-printk") == 0) return "proc sys/kernel/printk";
    if (strcmp(arg, "proc-cmdline") == 0) return "proc cmdline";
    if (strncmp(arg, "proc:", 5) == 0 && arg[5] != '\0') {
        /* build "proc <path>" static buffer */
        static char buf[MCONSOLE_MAX_DATA];
        snprintf(buf, sizeof(buf), "proc %s", arg + 5);
        return buf;
    }
    return NULL;
}

int main(int argc, char **argv) {
    if (argc != 3) {
        usage(argv[0]);
        return 2;
    }
    const char *sock_path = argv[1];
    const char *cmd = cmd_for_arg(argv[2]);
    if (!cmd) {
        usage(argv[0]);
        return 2;
    }
    size_t cmd_len = strlen(cmd);
    if (cmd_len == 0 || cmd_len >= MCONSOLE_MAX_DATA) {
        fprintf(stderr, "ERR invalid command length=%zu\n", cmd_len);
        return 2;
    }

    char client_path[108];
    snprintf(client_path, sizeof(client_path), "/tmp/mconsole-client.%ld.%d.sock",
             (long)getpid(), (int)getpid());
    /* prefer app-writable location relative to cwd if /tmp not usable; caller can set TMPDIR */
    const char *tmp = getenv("TMPDIR");
    if (tmp && tmp[0]) {
        snprintf(client_path, sizeof(client_path), "%s/mconsole-client.%ld.sock", tmp, (long)getpid());
    }
    unlink(client_path);

    int fd = socket(AF_UNIX, SOCK_DGRAM, 0);
    if (fd < 0) {
        fprintf(stderr, "ERR socket: %s\n", strerror(errno));
        return 1;
    }

    struct sockaddr_un local;
    memset(&local, 0, sizeof(local));
    local.sun_family = AF_UNIX;
    if (strlen(client_path) >= sizeof(local.sun_path)) {
        fprintf(stderr, "ERR client path too long\n");
        close(fd);
        return 1;
    }
    snprintf(local.sun_path, sizeof(local.sun_path), "%s", client_path);
    if (bind(fd, (struct sockaddr *)&local, sizeof(local)) != 0) {
        fprintf(stderr, "ERR bind(%s): %s\n", client_path, strerror(errno));
        close(fd);
        return 1;
    }

    /* per-read timeout 2000ms, global 5000ms */
    if (set_timeouts(fd, 2000) != 0) {
        fprintf(stderr, "ERR setsockopt timeout: %s\n", strerror(errno));
        unlink(client_path);
        close(fd);
        return 1;
    }

    struct sockaddr_un target;
    memset(&target, 0, sizeof(target));
    target.sun_family = AF_UNIX;
    if (strlen(sock_path) >= sizeof(target.sun_path)) {
        fprintf(stderr, "ERR target path too long\n");
        unlink(client_path);
        close(fd);
        return 1;
    }
    snprintf(target.sun_path, sizeof(target.sun_path), "%s", sock_path);

    struct mconsole_request req;
    memset(&req, 0, sizeof(req));
    req.magic = MCONSOLE_MAGIC;
    req.version = MCONSOLE_VERSION;
    req.len = (uint32_t)cmd_len;
    memcpy(req.data, cmd, cmd_len);

    ssize_t sent = sendto(fd, &req, sizeof(req), 0,
                          (struct sockaddr *)&target, sizeof(target));
    if (sent < 0) {
        fprintf(stderr, "ERR sendto(%s): %s\n", sock_path, strerror(errno));
        unlink(client_path);
        close(fd);
        return 1;
    }

    printf("META cmd=%s\n", cmd);
    printf("META socket=%s\n", sock_path);
    printf("META client_socket=%s\n", client_path);
    printf("META sent_bytes=%zd\n", sent);

    uint64_t start = now_ms();
    int packets = 0;
    int saw_final = 0;
    for (;;) {
        uint64_t elapsed = now_ms() - start;
        if (elapsed > 5000) {
            fprintf(stderr, "ERR global-timeout elapsed_ms=%llu\n", (unsigned long long)elapsed);
            unlink(client_path);
            close(fd);
            return 1;
        }
        struct mconsole_reply rep;
        struct sockaddr_un from;
        socklen_t fromlen = sizeof(from);
        memset(&rep, 0, sizeof(rep));
        memset(&from, 0, sizeof(from));
        ssize_t n = recvfrom(fd, &rep, sizeof(rep), 0, (struct sockaddr *)&from, &fromlen);
        if (n < 0) {
            fprintf(stderr, "ERR recvfrom: %s elapsed_ms=%llu packets=%d\n",
                    strerror(errno), (unsigned long long)(now_ms() - start), packets);
            unlink(client_path);
            close(fd);
            return 1;
        }
        packets++;
        if (n < (ssize_t)(sizeof(uint32_t) * 3)) {
            fprintf(stderr, "ERR short-packet bytes=%zd\n", n);
            unlink(client_path);
            close(fd);
            return 1;
        }
        size_t header = sizeof(uint32_t) * 3;
        size_t payload_avail = (size_t)n - header;
        if (rep.len > MCONSOLE_MAX_DATA) {
            fprintf(stderr, "ERR invalid-reply-len field=%u avail=%zu\n", rep.len, payload_avail);
            unlink(client_path);
            close(fd);
            return 1;
        }
        if (rep.len > payload_avail) {
            fprintf(stderr, "ERR reply-len-exceeds-datagram field=%u avail=%zu\n", rep.len, payload_avail);
            unlink(client_path);
            close(fd);
            return 1;
        }
        /* reply.len includes trailing NUL added by server; payload chars = len-1 when len>0 */
        size_t text_len = (rep.len > 0) ? (size_t)rep.len - 1 : 0;
        printf("PKT n=%d bytes=%zd err=%u more=%u len=%u from=%.*s\n",
               packets, n, rep.err, rep.more, rep.len,
               (int)(fromlen > sizeof(sa_family_t) ? strnlen(from.sun_path, sizeof(from.sun_path)) : 0),
               from.sun_path);
        printf("DATA_BEGIN\n");
        fwrite(rep.data, 1, text_len, stdout);
        printf("\nDATA_END\n");
        fflush(stdout);

        if (rep.err != 0) {
            fprintf(stderr, "ERR reply-error err=%u\n", rep.err);
            unlink(client_path);
            close(fd);
            return 1;
        }
        if (rep.more == 0) {
            saw_final = 1;
            break;
        }
        if (packets > 128) {
            fprintf(stderr, "ERR too-many-packets\n");
            unlink(client_path);
            close(fd);
            return 1;
        }
    }

    printf("META packets=%d saw_final=%d elapsed_ms=%llu\n",
           packets, saw_final, (unsigned long long)(now_ms() - start));
    unlink(client_path);
    close(fd);
    return saw_final ? 0 : 1;
}
