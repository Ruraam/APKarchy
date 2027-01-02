#!/usr/bin/env python3
"""Apply minimal hostlink vtest transport adaptation to Mesa vn_renderer_vtest.c.

APKarchy V1b (MIT, rewritten). No DroidX code copied.
Upstream source: Mesa (MIT) pinned by build script.
Adaptation: when VTEST_SOCKET_NAME starts with "hostlink:", connect/receive via
/dev/hostlink UAPI instead of AF_UNIX socket/SCM_RIGHTS.
"""
import pathlib, sys

mesa = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else '.')
src = mesa / 'src/virtio/vulkan/vn_renderer_vtest.c'
hdr_dst = mesa / 'src/virtio/vulkan/hostlink_client.h'
hdr_src = pathlib.Path(__file__).resolve().parents[1] / 'patches/venus/hostlink_client.h'

s = src.read_text()
if 'APKARCHY_HOSTLINK_VTEST' in s:
    print('MESA_HOSTLINK_PATCH=already_applied')
    sys.exit(0)

# copy header
hdr_dst.write_text(hdr_src.read_text())

old = '''static int
vtest_connect_socket(struct vn_instance *instance, const char *path)
{
   struct sockaddr_un un;
   int sock;'''
new = '''/* APKARCHY_HOSTLINK_VTEST: hostlink:NAME transport (no virtio-gpu kernel). */
#include "hostlink_client.h"
static bool vtest_hostlink;

static int
vtest_connect_socket(struct vn_instance *instance, const char *path)
{
   if (path && strncmp(path, "hostlink:", 9) == 0) {
      vtest_hostlink = true;
      return hostlink_connect(path + 9, SOCK_STREAM);
   }
   struct sockaddr_un un;
   int sock;'''
assert old in s, 'connect anchor not found'
s = s.replace(old, new)

old2 = '''static int
vtest_receive_fd(struct vtest *vtest)
{
   char cmsg_buf[CMSG_SPACE(sizeof(int))];
   char dummy;
   struct msghdr msg = {
      .msg_iov =
         &(struct iovec){
            .iov_base = &dummy,
            .iov_len = sizeof(dummy),
         },
      .msg_iovlen = 1,
      .msg_control = cmsg_buf,
      .msg_controllen = sizeof(cmsg_buf),
   };

   if (recvmsg(vtest->sock_fd, &msg, 0) < 0) {
      vn_log(vtest->instance, "recvmsg failed: %s", strerror(errno));
      abort();
   }

   struct cmsghdr *cmsg = CMSG_FIRSTHDR(&msg);
   if (!cmsg || cmsg->cmsg_level != SOL_SOCKET ||
       cmsg->cmsg_type != SCM_RIGHTS) {
      vn_log(vtest->instance, "invalid cmsghdr");
      abort();
   }

   return *((int *)CMSG_DATA(cmsg));
}'''
new2 = '''static int
vtest_receive_fd(struct vtest *vtest)
{
   if (vtest_hostlink) {
      int fd = -1, count = 1;
      char dummy = 0;
      ssize_t n = hostlink_receive(vtest->sock_fd, &dummy, 1, &fd, &count, 1);
      if (n < 1 || count != 1 || fd < 0) {
         vn_log(vtest->instance, "hostlink receive fd failed n=%zd count=%d errno=%d", n, count, errno);
         abort();
      }
      return fd;
   }
   char cmsg_buf[CMSG_SPACE(sizeof(int))];
   char dummy;
   struct msghdr msg = {
      .msg_iov =
         &(struct iovec){
            .iov_base = &dummy,
            .iov_len = sizeof(dummy),
         },
      .msg_iovlen = 1,
      .msg_control = cmsg_buf,
      .msg_controllen = sizeof(cmsg_buf),
   };

   if (recvmsg(vtest->sock_fd, &msg, 0) < 0) {
      vn_log(vtest->instance, "recvmsg failed: %s", strerror(errno));
      abort();
   }

   struct cmsghdr *cmsg = CMSG_FIRSTHDR(&msg);
   if (!cmsg || cmsg->cmsg_level != SOL_SOCKET ||
       cmsg->cmsg_type != SCM_RIGHTS) {
      vn_log(vtest->instance, "invalid cmsghdr");
      abort();
   }

   return *((int *)CMSG_DATA(cmsg));
}'''
assert old2 in s, 'receive_fd anchor not found'
s = s.replace(old2, new2)

src.write_text(s)
print('MESA_HOSTLINK_PATCH=applied')
