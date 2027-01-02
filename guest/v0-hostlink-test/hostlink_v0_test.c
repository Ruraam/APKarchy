/*
 * V0 hostlink spike test (guest side) - APKarchy.
 * Reimplements minimal hostlink client calls from Linux UAPI (GPLv2 patch provenance).
 * No DroidX code copied. Wayland-only spike; no X11.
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

#ifndef HOSTLINK_IOC_MAGIC
#define HOSTLINK_IOC_MAGIC 0xC3
struct hostlink_connect { char name[108]; uint32_t type; };
struct hostlink_msg { uint64_t data; uint32_t size; uint32_t fd_count; uint32_t flags; int32_t fds[8]; };
#define HOSTLINK_CONNECT _IOW(HOSTLINK_IOC_MAGIC, 1, struct hostlink_connect)
#define HOSTLINK_MEMORY  _IOW(HOSTLINK_IOC_MAGIC, 2, uint64_t)
#define HOSTLINK_SEND    _IOWR(HOSTLINK_IOC_MAGIC, 3, struct hostlink_msg)
#define HOSTLINK_RECEIVE _IOWR(HOSTLINK_IOC_MAGIC, 4, struct hostlink_msg)
#endif

static int hl_open(void){ return open("/dev/hostlink", O_RDWR|O_CLOEXEC); }
static int hl_connect_dev(const char *name, int type){
    int d=hl_open(); if(d<0) return -1;
    struct hostlink_connect c; memset(&c,0,sizeof(c)); strncpy(c.name,name,sizeof(c.name)-1); c.type=(uint32_t)type;
    int fd=ioctl(d, HOSTLINK_CONNECT, &c); int e=errno; close(d); errno=e; return fd;
}

int main(int argc, char **argv){
    const char *sock = (argc>1)?argv[1]:"v0-hostlink-test";
    const char *pattern = "APKARCHY_V0_HOSTLINK_PATTERN_2027";
    fprintf(stderr,"V0_GUEST_BEGIN sock=%s\n", sock);
    /* permission check: /dev/hostlink must not be world-accessible (0600 expected) */
    struct stat st;
    if (stat("/dev/hostlink", &st) == 0) {
        unsigned mode = st.st_mode & 0777;
        fprintf(stderr,"V0_GUEST_HOSTLINK_MODE=%o\n", mode);
        if (mode & 0006) { fprintf(stderr,"V0_GUEST_PERM_FAIL=world_accessible\n"); return 9; }
        if (mode & 0060) { fprintf(stderr,"V0_GUEST_PERM_WARN=group_accessible mode=%o\n", mode); }
        if (mode != 0600) { fprintf(stderr,"V0_GUEST_PERM_WARN=expected_0600 mode=%o\n", mode); }
    } else {
        perror("V0_GUEST_HOSTLINK_STAT_FAIL");
    }
    /* unauthorized/absent socket must fail */
    int bad = hl_connect_dev("no-such-v0-socket", 1);
    if (bad >= 0) { close(bad); fprintf(stderr,"V0_GUEST_UNAUTHORIZED_CONNECT_UNEXPECTED=PASS\n"); return 8; }
    fprintf(stderr,"V0_GUEST_UNAUTHORIZED_CONNECT_DENIED=1 errno=%d\n", errno);
    int s = hl_connect_dev(sock, 1 /*SOCK_STREAM*/);
    if (s < 0){ perror("V0_GUEST_CONNECT_FAIL"); return 10; }
    /* send hello */
    struct hostlink_msg m; memset(&m,0,sizeof(m));
    char hello[64]; snprintf(hello,sizeof(hello),"V0_HELLO");
    m.data=(uint64_t)(uintptr_t)hello; m.size=(uint32_t)strlen(hello);
    if (ioctl(s, HOSTLINK_SEND, &m) < 0){ perror("V0_GUEST_SEND_FAIL"); return 11; }
    /* receive fd */
    char buf[64]; memset(buf,0,sizeof(buf)); memset(&m,0,sizeof(m));
    m.data=(uint64_t)(uintptr_t)buf; m.size=sizeof(buf); m.fd_count=1;
    int r = ioctl(s, HOSTLINK_RECEIVE, &m);
    if (r < 0){ perror("V0_GUEST_RECV_FAIL"); return 12; }
    if (m.fd_count < 1){ fprintf(stderr,"V0_GUEST_NO_FD\n"); return 13; }
    int memfd = m.fds[0];
    size_t len = 4096;
    void *p = mmap(NULL,len,PROT_READ|PROT_WRITE,MAP_SHARED,memfd,0);
    if (p==MAP_FAILED){ perror("V0_GUEST_MMAP_FAIL"); return 14; }
    memcpy(p, pattern, strlen(pattern)+1);
    msync(p,len,MS_SYNC);
    /* reply */
    char ok[32]; snprintf(ok,sizeof(ok),"V0_WROTE");
    memset(&m,0,sizeof(m)); m.data=(uint64_t)(uintptr_t)ok; m.size=(uint32_t)strlen(ok);
    ioctl(s, HOSTLINK_SEND, &m);
    fprintf(stderr,"V0_GUEST_OK pattern=%s\n", pattern);
    munmap(p,len); close(memfd); close(s);
    return 0;
}
