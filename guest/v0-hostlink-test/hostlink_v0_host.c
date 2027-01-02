/* V0 hostlink spike host-side test (runs on Android/Linux host side).
 * Creates a unix socket in hostlink dir, accepts guest connection, sends a
 * shared fd (tmpfile), reads back pattern written by guest. No X11.
 */
#include <errno.h>
#include <fcntl.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/un.h>
#include <unistd.h>

static int send_fd(int sock, int fd, const void *buf, size_t len){
    struct msghdr msg; memset(&msg,0,sizeof(msg));
    struct iovec io = { (void*)buf, len };
    char cbuf[CMSG_SPACE(sizeof(int))]; memset(cbuf,0,sizeof(cbuf));
    msg.msg_iov=&io; msg.msg_iovlen=1; msg.msg_control=cbuf; msg.msg_controllen=sizeof(cbuf);
    struct cmsghdr *cmsg=CMSG_FIRSTHDR(&msg);
    cmsg->cmsg_level=SOL_SOCKET; cmsg->cmsg_type=SCM_RIGHTS; cmsg->cmsg_len=CMSG_LEN(sizeof(int));
    memcpy(CMSG_DATA(cmsg), &fd, sizeof(int));
    return sendmsg(sock,&msg,0) >= 0 ? 0 : -1;
}

int main(int argc, char **argv){
    if (argc < 3){ fprintf(stderr,"usage: %s <socket_dir> <socket_name>\n", argv[0]); return 2; }
    const char *dir=argv[1]; const char *name=argv[2];
    char path[108]; snprintf(path,sizeof(path),"%s/%s",dir,name);
    unlink(path);
    int srv=socket(AF_UNIX,SOCK_STREAM,0); if(srv<0){perror("socket"); return 3;}
    struct sockaddr_un addr; memset(&addr,0,sizeof(addr)); addr.sun_family=AF_UNIX;
    strncpy(addr.sun_path,path,sizeof(addr.sun_path)-1);
    if(bind(srv,(struct sockaddr*)&addr,sizeof(addr))<0){perror("bind"); return 4;}
    listen(srv,1);
    fprintf(stderr,"V0_HOST_LISTEN path=%s\n", path);
    int c = accept(srv,NULL,NULL); if(c<0){perror("accept"); return 5;}
    char buf[64]; ssize_t n=recv(c,buf,sizeof(buf)-1,0); if(n<=0){perror("recv"); return 6;} buf[n]=0;
    fprintf(stderr,"V0_HOST_HELLO=%s\n", buf);
    char tpath[256]; snprintf(tpath,sizeof(tpath),"%s/v0-shared.bin",dir);
    int mfd=open(tpath,O_RDWR|O_CREAT|O_TRUNC,0600); if(mfd<0){perror("open"); return 7;}
    ftruncate(mfd,4096);
    char *msg="V0_FD"; if(send_fd(c,mfd,msg,strlen(msg))<0){perror("send_fd"); return 8;}
    /* wait for guest write */
    char ack[64]; ssize_t n2=recv(c,ack,sizeof(ack)-1,0); if(n2>0){ack[n2]=0; fprintf(stderr,"V0_HOST_ACK=%s\n",ack);} 
    char out[64]; memset(out,0,sizeof(out)); pread(mfd,out,sizeof(out)-1,0);
    fprintf(stderr,"V0_HOST_PATTERN=%s\n", out);
    int ok = (strstr(out,"APKARCHY_V0_HOSTLINK_PATTERN_2027")!=NULL);
    fprintf(stderr,"V0_HOST_RESULT=%s copies=0(shared_fd_mapping)\n", ok?"PASS":"FAIL");
    close(mfd); close(c); close(srv); unlink(path); unlink(tpath);
    return ok?0:20;
}
