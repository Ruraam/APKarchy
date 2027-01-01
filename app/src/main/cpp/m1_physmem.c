#include <jni.h>
#include <android/hardware_buffer.h>
#include <android/log.h>
#include <errno.h>
#include <fcntl.h>
#include <inttypes.h>
#include <stddef.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/un.h>
#include <unistd.h>

#define M1_TAG "APKarchy-M1"
#define M0_PACKET_MAGIC 0x304d4244u
#define M0_ACK_MAGIC 0x30414d44u
#define M1_SIZE 8294400ull
#define M1_SOCKET_NAME "apkarchy-m1-physmem"

#ifndef NATIVE_HANDLE_VERSION
typedef struct native_handle {
    int version;
    int numFds;
    int numInts;
    int data[0];
} native_handle_t;
#endif

/* NDK may not declare this for all API levels in the header guard. */
extern const native_handle_t* AHardwareBuffer_getNativeHandle(const AHardwareBuffer* buffer);

typedef struct {
    uint32_t magic;
    uint32_t version;
    uint64_t dev;
    uint64_t ino;
    uint64_t size;
    uint64_t offset;
    uint64_t length;
} __attribute__((packed)) M0Packet;

typedef struct {
    uint32_t magic;
    uint32_t status;
    int32_t error;
    char operation[64];
} __attribute__((packed)) M0Ack;

static jstring jstr(JNIEnv *env, const char *s) {
    return (*env)->NewStringUTF(env, s ? s : "");
}

static void logi(const char *msg) {
    __android_log_print(ANDROID_LOG_INFO, M1_TAG, "%s", msg);
}
static void loge(const char *msg) {
    __android_log_print(ANDROID_LOG_ERROR, M1_TAG, "%s", msg);
}

static int send_fd_packet(int sock, int fd, const M0Packet *pkt) {
    struct iovec iov = { .iov_base = (void *)pkt, .iov_len = sizeof(*pkt) };
    union {
        struct cmsghdr h;
        unsigned char b[CMSG_SPACE(sizeof(int))];
    } ctl;
    memset(&ctl, 0, sizeof(ctl));
    struct msghdr msg;
    memset(&msg, 0, sizeof(msg));
    msg.msg_iov = &iov;
    msg.msg_iovlen = 1;
    msg.msg_control = ctl.b;
    msg.msg_controllen = sizeof(ctl.b);
    struct cmsghdr *cm = CMSG_FIRSTHDR(&msg);
    cm->cmsg_level = SOL_SOCKET;
    cm->cmsg_type = SCM_RIGHTS;
    cm->cmsg_len = CMSG_LEN(sizeof(int));
    memcpy(CMSG_DATA(cm), &fd, sizeof(fd));
    ssize_t n = sendmsg(sock, &msg, MSG_NOSIGNAL);
    return (n == (ssize_t)sizeof(*pkt)) ? 0 : -1;
}

static int connect_abstract_retry(const char *name, int timeout_ms) {
    size_t namelen = strlen(name);
    struct sockaddr_un addr;
    memset(&addr, 0, sizeof(addr));
    addr.sun_family = AF_UNIX;
    addr.sun_path[0] = '\0';
    memcpy(addr.sun_path + 1, name, namelen);
    socklen_t addrlen = (socklen_t)(offsetof(struct sockaddr_un, sun_path) + 1 + namelen);
    int elapsed = 0;
    while (elapsed <= timeout_ms) {
        int sock = socket(AF_UNIX, SOCK_SEQPACKET | SOCK_CLOEXEC, 0);
        if (sock < 0) return -1;
        if (connect(sock, (struct sockaddr *)&addr, addrlen) == 0) return sock;
        int e = errno;
        close(sock);
        if (e != ECONNREFUSED && e != ENOENT) {
            errno = e;
            return -1;
        }
        usleep(250000);
        elapsed += 250;
    }
    errno = ETIMEDOUT;
    return -1;
}

JNIEXPORT jstring JNICALL
Java_dev_ruraam_apkarchy_M1PhysmemProducer_nativeProduceAndSend(JNIEnv *env, jclass clazz) {
    (void)clazz;
    char buf[512];
    logi("APKARCHY_M1_PRODUCER_BEGIN");
    AHardwareBuffer_Desc desc;
    memset(&desc, 0, sizeof(desc));
    desc.width = (uint32_t)M1_SIZE;
    desc.height = 1;
    desc.layers = 1;
    desc.format = AHARDWAREBUFFER_FORMAT_BLOB;
    desc.usage = AHARDWAREBUFFER_USAGE_CPU_READ_OFTEN | AHARDWAREBUFFER_USAGE_CPU_WRITE_OFTEN;
    AHardwareBuffer *ahb = NULL;
    int rc = AHardwareBuffer_allocate(&desc, &ahb);
    if (rc != 0 || ahb == NULL) {
        snprintf(buf, sizeof(buf), "APKARCHY_M1_PRODUCER_FAIL stage=ahb_allocate rc=%d errno=%d", rc, errno);
        loge(buf);
        return jstr(env, buf);
    }
    logi("APKARCHY_M1_PRODUCER_AHB_ALLOCATED size=8294400");

    const native_handle_t *handle = AHardwareBuffer_getNativeHandle(ahb);
    if (handle == NULL || handle->numFds < 1) {
        snprintf(buf, sizeof(buf), "APKARCHY_M1_PRODUCER_FAIL stage=native_handle fds=%d", handle ? handle->numFds : -1);
        loge(buf);
        AHardwareBuffer_release(ahb);
        return jstr(env, buf);
    }
    int fd = handle->data[0];
    struct stat st;
    if (fstat(fd, &st) != 0) {
        snprintf(buf, sizeof(buf), "APKARCHY_M1_PRODUCER_FAIL stage=fstat errno=%d", errno);
        loge(buf);
        AHardwareBuffer_release(ahb);
        return jstr(env, buf);
    }
    M0Packet pkt;
    memset(&pkt, 0, sizeof(pkt));
    pkt.magic = M0_PACKET_MAGIC;
    pkt.version = 1;
    pkt.dev = (uint64_t)st.st_dev;
    pkt.ino = (uint64_t)st.st_ino;
    pkt.size = (uint64_t)st.st_size;
    pkt.offset = 0;
    pkt.length = (uint64_t)st.st_size;
    snprintf(buf, sizeof(buf),
             "APKARCHY_M1_PRODUCER_FD_READY dev=%" PRIu64 " ino=%" PRIu64 " size=%" PRIu64 " fd=%d",
             pkt.dev, pkt.ino, pkt.size, fd);
    logi(buf);

    if (pkt.size != M1_SIZE || pkt.length != M1_SIZE) {
        snprintf(buf, sizeof(buf), "APKARCHY_M1_PRODUCER_FAIL stage=size_mismatch size=%" PRIu64 " expected=%" PRIu64, pkt.size, (uint64_t)M1_SIZE);
        loge(buf);
        AHardwareBuffer_release(ahb);
        return jstr(env, buf);
    }

    int sock = connect_abstract_retry(M1_SOCKET_NAME, 90000);
    if (sock < 0) {
        snprintf(buf, sizeof(buf), "APKARCHY_M1_PRODUCER_FAIL stage=connect errno=%d detail=%s", errno, strerror(errno));
        loge(buf);
        AHardwareBuffer_release(ahb);
        return jstr(env, buf);
    }
    logi("APKARCHY_M1_PRODUCER_CONNECTED socket=@apkarchy-m1-physmem");

    if (send_fd_packet(sock, fd, &pkt) != 0) {
        snprintf(buf, sizeof(buf), "APKARCHY_M1_PRODUCER_FAIL stage=sendmsg errno=%d detail=%s", errno, strerror(errno));
        loge(buf);
        close(sock);
        AHardwareBuffer_release(ahb);
        return jstr(env, buf);
    }
    logi("APKARCHY_M1_PRODUCER_SENT fd+packet");

    M0Ack ack;
    memset(&ack, 0, sizeof(ack));
    ssize_t rn = recv(sock, &ack, sizeof(ack), 0);
    if (rn != (ssize_t)sizeof(ack) || ack.magic != M0_ACK_MAGIC) {
        snprintf(buf, sizeof(buf), "APKARCHY_M1_PRODUCER_FAIL stage=ack recv=%zd magic=0x%08x status=%u err=%d", rn, ack.magic, ack.status, ack.error);
        loge(buf);
        close(sock);
        AHardwareBuffer_release(ahb);
        return jstr(env, buf);
    }
    snprintf(buf, sizeof(buf),
             "APKARCHY_M1_PRODUCER_ACK status=%u err=%d op=%.63s dev=%" PRIu64 " ino=%" PRIu64 " size=%" PRIu64,
             ack.status, ack.error, ack.operation, pkt.dev, pkt.ino, pkt.size);
    logi(buf);
    close(sock);
    /* Keep AHB alive until process exit? No: backend has its own fd dup; but keep a while is safer.
     * Release here; dmabuf fd was duped by SCM_RIGHTS and by backend. */
    AHardwareBuffer_release(ahb);
    if (ack.status == 1) {
        snprintf(buf, sizeof(buf), "APKARCHY_M1_PRODUCER_OK dev=%" PRIu64 " ino=%" PRIu64 " size=%" PRIu64, pkt.dev, pkt.ino, pkt.size);
        logi(buf);
        return jstr(env, buf);
    }
    snprintf(buf, sizeof(buf), "APKARCHY_M1_PRODUCER_FAIL stage=ack_status status=%u err=%d op=%.63s", ack.status, ack.error, ack.operation);
    loge(buf);
    return jstr(env, buf);
}
