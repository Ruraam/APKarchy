package dev.ruraam.apkarchy;

/** Generates reversible K5 maintenance for the Hyprland hostfs request watcher. */
final class HyprlandWatcherDeployment {
    private HyprlandWatcherDeployment() {}

    static String service() {
        return "[Unit]\n"
                + "Description=APKarchy Hyprland HostFS request watcher\n"
                + "After=apkarchy-ready.service apkarchy-debai-agent.service\n"
                + "Wants=apkarchy-ready.service apkarchy-debai-agent.service\n"
                + "\n"
                + "[Service]\n"
                + "Type=simple\n"
                + "ExecStart=/usr/local/lib/apkarchy/hyprland-watch.sh\n"
                + "Restart=on-failure\n"
                + "RestartSec=1\n"
                + "NoNewPrivileges=no\n"
                + "ProtectSystem=full\n"
                + "ReadWritePaths=/run/apkarchy /mnt/apkarchy-hostfs\n"
                + "\n"
                + "[Install]\n"
                + "WantedBy=multi-user.target\n";
    }

    static String watchScript() {
        return "#!/bin/sh\n"
                + "set -eu\n"
                + "HOST=/mnt/apkarchy-hostfs\n"
                + "REQ=$HOST/apkarchy-hyprland.request\n"
                + "RUNNING=$HOST/apkarchy-hyprland.running\n"
                + "STOP=$HOST/apkarchy-hyprland.stop\n"
                + "READY=$HOST/apkarchy-hyprland-service-ready\n"
                + "LAUNCHER=$HOST/apkarchy-hyprland-first-frame.sh\n"
                + "LOG=/run/apkarchy/hyprland-watch.log\n"
                + "mkdir -p /run/apkarchy\n"
                + "printf 'APKARCHY_HYPRLAND_WATCHER_READY=1 ts=%s\\n' \"$(date -u +%Y-%m-%dT%H:%M:%SZ 2>/dev/null || echo unknown)\" >> \"$LOG\"\n"
                + "printf 'ready\\n' > \"$READY\" 2>/dev/null || true\n"
                + "while :; do\n"
                + "  if [ -f \"$REQ\" ]; then\n"
                + "    id=$(grep '^id=' \"$REQ\" 2>/dev/null | head -1 | cut -d= -f2- || true)\n"
                + "    [ -n \"$id\" ] || id=unknown\n"
                + "    mv -f \"$REQ\" \"$RUNNING\" 2>/dev/null || cp \"$REQ\" \"$RUNNING\" || true\n"
                + "    printf 'APKARCHY_HYPRLAND_WATCHER_REQUEST_CONSUMED id=%s ts=%s\\n' \"$id\" \"$(date -u +%Y-%m-%dT%H:%M:%SZ 2>/dev/null || echo unknown)\" >> \"$LOG\"\n"
                + "    rm -f \"$STOP\" 2>/dev/null || true\n"
                + "    if [ ! -x \"$LAUNCHER\" ]; then\n"
                + "      printf 'APKARCHY_HYPRLAND_WATCHER_FAIL id=%s reason=launcher-missing\\n' \"$id\" >> \"$LOG\"\n"
                + "      sleep 1; continue\n"
                + "    fi\n"
                + "    printf 'APKARCHY_HYPRLAND_WATCHER_EXEC id=%s launcher=%s\\n' \"$id\" \"$LAUNCHER\" >> \"$LOG\"\n"
                + "    if id alarm >/dev/null 2>&1; then runuser -u alarm -- /bin/sh \"$LAUNCHER\" >> \"$LOG\" 2>&1 || printf 'APKARCHY_HYPRLAND_WATCHER_EXIT id=%s rc=%s\\n' \"$id\" \"$?\" >> \"$LOG\"; \n"
                + "    else /bin/sh \"$LAUNCHER\" >> \"$LOG\" 2>&1 || printf 'APKARCHY_HYPRLAND_WATCHER_EXIT id=%s rc=%s\\n' \"$id\" \"$?\" >> \"$LOG\"; fi\n"
                + "    printf 'APKARCHY_HYPRLAND_WATCHER_DONE id=%s ts=%s\\n' \"$id\" \"$(date -u +%Y-%m-%dT%H:%M:%SZ 2>/dev/null || echo unknown)\" >> \"$LOG\"\n"
                + "  fi\n"
                + "  sleep 1\n"
                + "done\n";
    }

    static String script(String mode) {
        if (!"install".equals(mode) && !"rollback".equals(mode)) {
            throw new IllegalArgumentException("Unsupported watcher maintenance mode");
        }
        StringBuilder s = new StringBuilder();
        s.append("#!/bin/sh\nset -eu\n")
         .append("HOST=/mnt/apkarchy-hostfs\n")
         .append("RESULT=$HOST/apkarchy-hyprland-watcher-maintenance.result\n")
         .append("DIR=/usr/local/lib/apkarchy\n")
         .append("SCRIPT=$DIR/hyprland-watch.sh\n")
         .append("UNIT=/etc/systemd/system/apkarchy-hyprland-watch.service\n")
         .append("WANTS=/etc/systemd/system/multi-user.target.wants/apkarchy-hyprland-watch.service\n")
         .append("BACKUP=$DIR/hyprland-watch.backup\n")
         .append("mkdir -p \"$DIR\" \"$(dirname \"$WANTS\")\" \"$BACKUP\"\n");
        if ("install".equals(mode)) {
            s.append("[ -s \"$HOST/apkarchy-hyprland-watch.sh\" ] || exit 20\n")
             .append("[ -s \"$HOST/apkarchy-hyprland-watch.service\" ] || exit 21\n")
             .append("if [ -e \"$SCRIPT\" ] && [ ! -e \"$BACKUP/watch.sh\" ]; then cp -a \"$SCRIPT\" \"$BACKUP/watch.sh\"; fi\n")
             .append("if [ -e \"$UNIT\" ] && [ ! -e \"$BACKUP/watch.service\" ]; then cp -a \"$UNIT\" \"$BACKUP/watch.service\"; fi\n")
             .append("if [ -L \"$WANTS\" ] && [ ! -e \"$BACKUP/wants\" ]; then cp -a \"$WANTS\" \"$BACKUP/wants\"; fi\n")
             .append("install -m 0755 \"$HOST/apkarchy-hyprland-watch.sh\" \"$SCRIPT.new\"\n")
             .append("install -m 0644 \"$HOST/apkarchy-hyprland-watch.service\" \"$UNIT.new\"\n")
             .append("mv -f \"$SCRIPT.new\" \"$SCRIPT\"\n")
             .append("mv -f \"$UNIT.new\" \"$UNIT\"\n")
             .append("ln -sfn ../apkarchy-hyprland-watch.service \"$WANTS\"\n")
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
