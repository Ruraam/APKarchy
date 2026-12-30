// SPDX-License-Identifier: MIT
#define _GNU_SOURCE
#include <errno.h>
#include <fcntl.h>
#include <inttypes.h>
#include <linux/dma-buf.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/mman.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/un.h>
#include <unistd.h>
#define M0_MAGIC 0x304d4244u
#define M0_VERSION 1u
struct packet { uint32_t magic, version; uint64_t dev, ino, size, offset, length; };
static int error(const char *op) { fprintf(stderr,"M0_ERROR operation=%s errno=%d detail=%s\n",op,errno,strerror(errno)); return 1; }
static int receive_fd(int c) {
 struct packet p; struct iovec iov={&p,sizeof(p)};
 union { struct cmsghdr h; unsigned char b[CMSG_SPACE(sizeof(int)*4)]; } ctl;
 struct msghdr m; memset(&m,0,sizeof(m)); memset(&ctl,0,sizeof(ctl));
 m.msg_iov=&iov; m.msg_iovlen=1; m.msg_control=ctl.b; m.msg_controllen=sizeof(ctl.b);
 ssize_t n=recvmsg(c,&m,MSG_CMSG_CLOEXEC);
 if(n<0)return error("recvmsg");
 if(n!=(ssize_t)sizeof(p)||(m.msg_flags&(MSG_TRUNC|MSG_CTRUNC))||p.magic!=M0_MAGIC||p.version!=M0_VERSION||!p.length||p.length>SIZE_MAX||p.offset>INT64_MAX||p.length>UINT64_MAX-p.offset){errno=EPROTO;return error("packet_validation");}
 int fd=-1; unsigned count=0;
 for(struct cmsghdr *h=CMSG_FIRSTHDR(&m);h;h=CMSG_NXTHDR(&m,h)){
  if(h->cmsg_level!=SOL_SOCKET||h->cmsg_type!=SCM_RIGHTS||h->cmsg_len<CMSG_LEN(sizeof(int)))continue;
  size_t cnt=(h->cmsg_len-CMSG_LEN(0))/sizeof(int); int *fds=(int*)CMSG_DATA(h);
  for(size_t i=0;i<cnt;i++){if(count++==0)fd=fds[i];else close(fds[i]);}
 }
 if(count!=1||fd<0){if(fd>=0)close(fd);errno=EPROTO;return error("exactly_one_scm_rights_fd_required");}
 struct stat st; if(fstat(fd,&st)){close(fd);return error("fstat");}
 printf("M0_FD dev=%"PRIu64" ino=%"PRIu64" size=%"PRIu64"\n",(uint64_t)st.st_dev,(uint64_t)st.st_ino,(uint64_t)st.st_size);
 if((uint64_t)st.st_dev!=p.dev||(uint64_t)st.st_ino!=p.ino||(uint64_t)st.st_size!=p.size||p.offset+p.length>(uint64_t)st.st_size){close(fd);errno=ESTALE;return error("identity_or_bounds");}
 long ps=sysconf(_SC_PAGESIZE); if(ps<=0||p.offset%(uint64_t)ps){close(fd);errno=EINVAL;return error("offset_alignment");}
 void *map=mmap(NULL,(size_t)p.length,PROT_READ,MAP_SHARED,fd,(off_t)p.offset);
 if(map==MAP_FAILED){close(fd);return error("mmap_dma_buf");}
 struct dma_buf_sync sync={.flags=DMA_BUF_SYNC_START|DMA_BUF_SYNC_READ};
 if(ioctl(fd,DMA_BUF_IOCTL_SYNC,&sync)){int e=errno;munmap(map,(size_t)p.length);close(fd);errno=e;return error("dma_buf_sync_start");}
 volatile const unsigned char *b=map; unsigned char first=b[0],last=b[p.length-1];
 sync.flags=DMA_BUF_SYNC_END|DMA_BUF_SYNC_READ;
 if(ioctl(fd,DMA_BUF_IOCTL_SYNC,&sync)){int e=errno;munmap(map,(size_t)p.length);close(fd);errno=e;return error("dma_buf_sync_end");}
 printf("M0_MAP=PASS length=%"PRIu64" first=%02x last=%02x\n",p.length,first,last);
 munmap(map,(size_t)p.length);close(fd);puts("M0_RESULT=PASS");return 0;
}
int main(int argc,char **argv){
 if(argc!=2){fprintf(stderr,"usage: %s /absolute/socket-path\n",argv[0]);return 2;}
 if(strlen(argv[1])>=sizeof(((struct sockaddr_un*)0)->sun_path)){errno=ENAMETOOLONG;return error("socket_path");}
 int s=socket(AF_UNIX,SOCK_SEQPACKET|SOCK_CLOEXEC,0);if(s<0)return error("socket");
 struct sockaddr_un a;memset(&a,0,sizeof(a));a.sun_family=AF_UNIX;memcpy(a.sun_path,argv[1],strlen(argv[1])+1);
 unlink(argv[1]);if(bind(s,(struct sockaddr*)&a,sizeof(a))||chmod(argv[1],0600)||listen(s,1)){int e=errno;close(s);unlink(argv[1]);errno=e;return error("bind_chmod_listen");}
 puts("M0_LISTEN=READY");int c=accept4(s,NULL,NULL,SOCK_CLOEXEC);if(c<0){int e=errno;close(s);unlink(argv[1]);errno=e;return error("accept");}
 int rc=receive_fd(c);close(c);close(s);unlink(argv[1]);return rc;
}