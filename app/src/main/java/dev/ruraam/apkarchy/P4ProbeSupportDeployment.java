package dev.ruraam.apkarchy;

/** Generates the explicit, reversible K5 maintenance operation for the shared Hyprland/P4 watcher. */
final class P4ProbeSupportDeployment {
    private P4ProbeSupportDeployment() {}

    static String script(String mode) {
        if (!"install".equals(mode) && !"rollback".equals(mode)) {
            throw new IllegalArgumentException("Unsupported watcher maintenance mode");
        }
        StringBuilder s = new StringBuilder();
        s.append("#!/bin/sh\nset -eu\n")
         .append("HOST=/mnt/apkarchy-hostfs\n")
         .append("RESULT=$HOST/apkarchy-p4-probe-maintenance.result\n")
         .append("DIR=/usr/local/lib/apkarchy\n")
         .append("SCRIPT=$DIR/p4-probe-watch.sh\n")
         .append("UNIT=/etc/systemd/system/apkarchy-p4-probe-watch.service\n")
         .append("WANTS=/etc/systemd/system/multi-user.target.wants/apkarchy-p4-probe-watch.service\n")
         .append("BACKUP=$DIR/p4-probe-watch.backup\n")
         .append("mkdir -p \"$DIR\" \"$(dirname \"$WANTS\")\" \"$BACKUP\"\n");
        if ("install".equals(mode)) {
            s.append("[ -s \"$HOST/apkarchy-p4-probe-watch.sh\" ] || exit 20\n")
             .append("[ -s \"$HOST/apkarchy-p4-probe-watch.service\" ] || exit 21\n")
             .append("if [ -e \"$SCRIPT\" ] && [ ! -e \"$BACKUP/watch.sh\" ]; then cp -a \"$SCRIPT\" \"$BACKUP/watch.sh\"; fi\n")
             .append("if [ -e \"$UNIT\" ] && [ ! -e \"$BACKUP/watch.service\" ]; then cp -a \"$UNIT\" \"$BACKUP/watch.service\"; fi\n")
             .append("if [ -L \"$WANTS\" ] && [ ! -e \"$BACKUP/wants\" ]; then cp -a \"$WANTS\" \"$BACKUP/wants\"; fi\n")
             .append("install -m 0755 \"$HOST/apkarchy-p4-probe-watch.sh\" \"$SCRIPT.new\"\n")
             .append("install -m 0644 \"$HOST/apkarchy-p4-probe-watch.service\" \"$UNIT.new\"\n")
             .append("mv -f \"$SCRIPT.new\" \"$SCRIPT\"\n")
             .append("mv -f \"$UNIT.new\" \"$UNIT\"\n")
             .append("ln -sfn ../apkarchy-p4-probe-watch.service \"$WANTS\"\n")
             .append("systemctl daemon-reload\n")
             .append("printf 'result=installed\\n' > \"$RESULT\"\n");
        } else {
            s.append("rm -f \"$WANTS\"\n")
             .append("if [ -L \"$BACKUP/wants\" ]; then cp -a \"$BACKUP/wants\" \"$WANTS\"; fi\n")
             .append("if [ -e \"$BACKUP/watch.sh\" ]; then cp -a \"$BACKUP/watch.sh\" \"$SCRIPT.restore\"; mv -f \"$SCRIPT.restore\" \"$SCRIPT\"; else rm -f \"$SCRIPT\"; fi\n")
             .append("if [ -e \"$BACKUP/watch.service\" ]; then cp -a \"$BACKUP/watch.service\" \"$UNIT.restore\"; mv -f \"$UNIT.restore\" \"$UNIT\"; else rm -f \"$UNIT\"; fi\n")
             .append("systemctl daemon-reload\n")
             .append("printf 'result=rolled-back\\n' > \"$RESULT\"\n");
        }
        s.append("sync\n");
        return s.toString();
    }
}
