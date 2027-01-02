/* APKarchy V1 host stub (NOT virglrenderer/Venus). MIT.
 * Placeholder executable to validate Android packaging/exec/socket-dir path only.
 * Does NOT implement Venus/virglrenderer protocol; V1 Vulkan proof requires real virglrenderer.
 */
#include <errno.h>
#include <stdio.h>
#include <string.h>
#include <sys/socket.h>
#include <sys/un.h>
#include <unistd.h>
int main(int argc,char**argv){
  const char*dir = argc>1?argv[1]:".";
  const char*name = argc>2?argv[2]:"v1-venus";
  char path[256]; snprintf(path,sizeof(path),"%s/%s",dir,name); unlink(path);
  int fd=socket(AF_UNIX,SOCK_STREAM,0); if(fd<0){perror("socket"); return 2;}
  struct sockaddr_un sun; memset(&sun,0,sizeof(sun)); sun.sun_family=AF_UNIX;
  strncpy(sun.sun_path,path,sizeof(sun.sun_path)-1);
  if(bind(fd,(struct sockaddr*)&sun,sizeof(sun))<0){perror("bind"); return 3;}
  if(listen(fd,8)<0){perror("listen"); return 4;}
  printf("V1_HOST_STUB_LISTENING path=%s\n", path); fflush(stdout);
  for(;;){ int c=accept(fd,NULL,NULL); if(c<0){ if(errno==EINTR) continue; perror("accept"); break;} close(c); }
  close(fd); unlink(path); return 0;
}
