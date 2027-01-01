#!/usr/bin/env bash
set -Eeuo pipefail

readonly HOSTFS=/mnt/apkarchy-hostfs
readonly AGENT_SOCKET=/run/apkarchy/wayland-0
readonly LOG_DIR=/run/apkarchy/hyprland-first-frame
readonly SHM_PREFIX=/var/tmp/apkarchy-hyprland
export SHM_PREFIX
readonly UID_NOW="$(id -u)"

fail() {
  printf 'APKARCHY_HYPRLAND_FIRST_FRAME_FAIL reason=%s\n' "$*" >&2
  exit 1
}

[[ "$UID_NOW" != 0 ]] || fail "run-as-existing-unprivileged-user-not-root"
for command in dbus-run-session timeout find stat awk grep sed head tail ls seq; do
  command -v "$command" >/dev/null 2>&1 || fail "missing-command-$command"
done
[[ -S "$AGENT_SOCKET" ]] || fail "debai-wayland-agent-not-listening"
readonly STREAMER="$HOSTFS/apkarchy-wayland-frame-streamer"
export STREAMER
[[ -x "$STREAMER" ]] || fail "continuous-frame-streamer-not-staged"
readonly FPS_DAMAGE_GENERATOR="$HOSTFS/apkarchy-fps-damage-generator"
export FPS_DAMAGE_GENERATOR
[[ -x "$FPS_DAMAGE_GENERATOR" ]] || fail "fps-damage-generator-not-staged"
[[ -x "$SHM_PREFIX/bin/Hyprland" ]] || fail "patched-hyprland-runtime-not-installed"
# Use a private volatile runtime directory. This avoids persistent rootfs
# changes and does not depend on logind/PAM creating /run/user/<uid>.
export XDG_RUNTIME_DIR="/run/apkarchy/user-$UID_NOW"
export XDG_CONFIG_HOME="/run/apkarchy/config-$UID_NOW"
export XDG_CACHE_HOME="/run/apkarchy/cache-$UID_NOW"
export XDG_STATE_HOME="/run/apkarchy/state-$UID_NOW"
export XDG_DATA_HOME="/run/apkarchy/data-$UID_NOW"
mkdir -p "$XDG_RUNTIME_DIR" "$XDG_CONFIG_HOME" "$XDG_CACHE_HOME" "$XDG_STATE_HOME" "$XDG_DATA_HOME" "$LOG_DIR"
chmod 0700 "$XDG_RUNTIME_DIR" "$XDG_CONFIG_HOME" "$XDG_CACHE_HOME" "$XDG_STATE_HOME" "$XDG_DATA_HOME"
[[ "$(stat -c '%u' "$XDG_RUNTIME_DIR")" == "$UID_NOW" ]] || fail "runtime-dir-owner-mismatch"
export TMPDIR="$LOG_DIR"

export LD_LIBRARY_PATH="$SHM_PREFIX/lib:$SHM_PREFIX/lib64:${LD_LIBRARY_PATH:-}"
[[ -f "$SHM_PREFIX/lib/libhyprgraphics.so.8" ]] || fail "hyprgraphics-runtime-library-not-staged"
printf 'APKARCHY_HYPRLAND_LD_LIBRARY_PATH=%s\n' "$LD_LIBRARY_PATH"
printf 'APKARCHY_HYPRLAND_REQUIRED_LIBRARY=%s\n' "$SHM_PREFIX/lib/libhyprgraphics.so.8"
export PATH="$SHM_PREFIX/bin:$PATH"
if [[ -x "$SHM_PREFIX/bin/hyprctl" ]]; then
  export APKARCHY_HYPRCTL="$SHM_PREFIX/bin/hyprctl"
  printf 'APKARCHY_HYPRCTL_PATH=%s\n' "$APKARCHY_HYPRCTL"
else
  APKARCHY_HYPRCTL="$(command -v hyprctl || true)"
  [[ -n "$APKARCHY_HYPRCTL" ]] || fail "missing-command-hyprctl"
  export APKARCHY_HYPRCTL
  printf 'APKARCHY_HYPRCTL_PATH=%s\n' "$APKARCHY_HYPRCTL"
fi
printf 'APKARCHY_HOST_LOG_PATH=files/logs/uml.log (Android getFilesDir()/logs/uml.log)\n'
export LIBGL_ALWAYS_SOFTWARE=1
export LP_NUM_THREADS=4
export AQ_NO_KMS_REQUIREMENT=1
export HYPRLAND_NO_RT=1
export HYPRLAND_NO_SD_NOTIFY=1
export HYPRLAND_NO_SD_VARS=1
export XDG_SESSION_TYPE=wayland
export XDG_CURRENT_DESKTOP=Hyprland
export OMARCHY_PATH=/usr/share/omarchy
export HYPRLAND_CONFIG="$LOG_DIR/hyprland.lua"

# Load Omarchy's own compositor look-and-feel and software-rendering defaults,
# but deliberately skip its autostart/provisioning hook in this first-frame
# gate. No user profile or installed rootfs files are created or changed.
cat > "$LOG_DIR/hyprland.lua" <<'LUA'
package.path = (os.getenv("OMARCHY_PATH") or "/usr/share/omarchy") .. "/?.lua;" .. package.path
require("default.hypr.helpers")
require("default.hypr.looknfeel")
require("default.hypr.software-rendering")
-- Diagnostic r4: Hyprland disables file logs by default; PERF lines need them.
hl.config({ debug = { disable_logs = false, enable_stdout_logs = true } })
-- Optimisation rendu lot 1 (mesure PERF 2026-12-29 : render 214-318 ms)
hl.monitor({ output = "APKARCHY-HEADLESS", mode = "1920x1080@60", position = "0x0", scale = "1" })
hl.config({
  animations = { enabled = false },
  decoration = { blur = { enabled = false }, shadow = { enabled = false } },
})
LUA

readonly SOCKET_BASELINE="$LOG_DIR/wayland-sockets-before.txt"
find "$XDG_RUNTIME_DIR" -maxdepth 1 -type s -name 'wayland-*' -print 2>/dev/null \
  | sort > "$SOCKET_BASELINE"

printf 'APKARCHY_HYPRLAND_SOFTWARE_START requested_uid=%s runtime=%s renderer=software\n' \
  "$UID_NOW" "$XDG_RUNTIME_DIR"
printf 'APKARCHY_HYPRLAND_FRAME_PATH agent=%s capture=zwlr_screencopy_manager_v1-copy_with_damage bridge=wayland-shm\n' "$AGENT_SOCKET"
printf 'APKARCHY_HYPRLAND_ROOTFS_MUTATION=none\n'

# Run the compositor in its own D-Bus session. Capture is damage-driven via
# Hyprland's wlr-screencopy protocol; the bridge reuses wl_shm buffers and
# normally caps presentation at 30 fps. A UI-triggered bounded measurement
# may temporarily raise only that session's cap to 60 fps. No memfd or rootfs install.
cat > "$LOG_DIR/hyprland-session.sh" <<'APKARCHY_SESSION'
set -Eeuo pipefail
fail() {
  printf 'APKARCHY_HYPRLAND_FIRST_FRAME_FAIL reason=%s\n' "$*" >&2
  exit 1
}
hostfs=$1
agent_socket=$2
log_dir=$3
runtime=$4
baseline=$5
hyprctl_bin=${APKARCHY_HYPRCTL:?APKARCHY_HYPRCTL must be exported by launcher}

snapshot_guest_memory() {
  {
    printf 'APKARCHY_GUEST_MEMORY_SAMPLE uptime='
    awk '{print $1}' /proc/uptime
    awk '/^(MemTotal|MemFree|MemAvailable|SwapTotal|SwapFree):/ {print "APKARCHY_GUEST_MEMINFO " $0}' /proc/meminfo
    if [[ -r /proc/pressure/memory ]]; then
      while IFS= read -r line; do printf 'APKARCHY_GUEST_PSI %s\n' "$line"; done < /proc/pressure/memory
    else
      echo 'APKARCHY_GUEST_PSI unavailable'
    fi
    awk '/^(oom_kill|oom|pgscan_direct|allocstall)/ {print "APKARCHY_GUEST_VMSTAT " $0}' /proc/vmstat
  } >> "$log_dir/guest-memory-pressure.log" 2>&1
}
snapshot_guest_memory

"$SHM_PREFIX/bin/Hyprland" >"$log_dir/hyprland.log" 2>&1 &
hypr_pid=$!
cleanup() {
  if kill -0 "$hypr_pid" 2>/dev/null; then
    kill -TERM "$hypr_pid" 2>/dev/null || true
    for _ in $(seq 1 40); do
      kill -0 "$hypr_pid" 2>/dev/null || break
      sleep 0.1
    done
    kill -KILL "$hypr_pid" 2>/dev/null || true
  fi
  wait "$hypr_pid" 2>/dev/null || true
}
trap cleanup EXIT INT TERM

socket=
output=
signature=
hypr_socket=
memory_sample_tick=0
for _ in $(seq 1 200); do
  memory_sample_tick=$((memory_sample_tick + 1))
  if (( memory_sample_tick % 4 == 0 )); then
    {
      printf 'APKARCHY_GUEST_HYPRLAND_SAMPLE pid=%s ' "$hypr_pid"
      if [[ -r "/proc/$hypr_pid/status" ]]; then
        awk '/^(State|VmPeak|VmSize|VmRSS|VmHWM|Threads):/ {printf "%s=%s%s ", $1, $2, $3}' "/proc/$hypr_pid/status"
      else
        echo 'state=not-present'
      fi
    } >> "$log_dir/guest-memory-pressure.log"
    snapshot_guest_memory
  fi
  if ! kill -0 "$hypr_pid" 2>/dev/null; then
    echo "APKARCHY_HYPRLAND_FIRST_FRAME_FAIL reason=hyprland-exited-before-ready" >&2
    tail -n 100 "$log_dir/hyprland.log" >&2 || true
    tail -n 160 "$log_dir/guest-memory-pressure.log" >&2 || true
    exit 1
  fi
  for candidate in "$runtime"/wayland-*; do
    [[ -S "$candidate" ]] || continue
    if ! grep -Fxq "$candidate" "$baseline"; then
      socket=$candidate
      break
    fi
  done
  if [[ -z "$signature" ]]; then
    for socket_path in "$runtime"/hypr/*/.socket.sock /tmp/hypr/*/.socket.sock; do
      [[ -S "$socket_path" ]] || continue
      signature=${socket_path%/.socket.sock}
      signature=${signature##*/}
      hypr_socket=$socket_path
      export HYPRLAND_INSTANCE_SIGNATURE="$signature"
      printf 'APKARCHY_HYPRLAND_SIGNATURE=%s source=%s\n' "$signature" "$socket_path"
      break
    done
    if [[ -z "$signature" && -s "$log_dir/hyprland.log" ]]; then
      journal_instance_path=$(grep -Eo '/hypr/[^/]+/hyprland\.log' "$log_dir/hyprland.log" | tail -n 1 || true)
      if [[ -n "$journal_instance_path" ]]; then
        signature=${journal_instance_path%/hyprland.log}
        signature=${signature##*/}
        export HYPRLAND_INSTANCE_SIGNATURE="$signature"
        printf 'APKARCHY_HYPRLAND_SIGNATURE=%s source=hyprland-log path=%s\n' "$signature" "$journal_instance_path"
      fi
    fi
  fi
  # The journal can announce the instance before Hyprland creates its IPC
  # endpoint. Keep waiting for the real socket instead of treating the
  # signature alone as readiness.
  if [[ -n "$signature" && ! -S "$hypr_socket" ]]; then
    candidate="$runtime/hypr/$signature/.socket.sock"
    if [[ -S "$candidate" ]]; then
      hypr_socket=$candidate
    fi
  fi
  if [[ -n "$socket" && -n "$signature" && -S "$hypr_socket" ]]; then
    break
  fi
  sleep 0.25
done
if [[ -z "$socket" ]]; then
  echo "APKARCHY_HYPRLAND_FIRST_FRAME_FAIL reason=hyprland-wayland-socket-timeout" >&2
  echo "APKARCHY_HYPRLAND_RUNTIME_HYPR_LISTING_BEGIN path=$runtime/hypr/" >&2
  ls -la "$runtime/hypr/" >&2 || true
  find "$runtime/hypr/" -maxdepth 3 -printf '%y %p\n' >&2 || true
  echo "APKARCHY_HYPRLAND_RUNTIME_HYPR_LISTING_END" >&2
  tail -n 100 "$log_dir/hyprland.log" >&2 || true
  tail -n 160 "$log_dir/guest-memory-pressure.log" >&2 || true
  exit 1
fi
export WAYLAND_DISPLAY="$socket"
if [[ -n "$signature" && -S "$hypr_socket" ]]; then
  export HYPRLAND_INSTANCE_SIGNATURE="$signature"
  printf 'APKARCHY_HYPRLAND_IPC_SOCKET=%s\n' "$hypr_socket"
else
  fail "hyprland-ipc-socket-not-ready"
fi
monitors_ready=0
if [[ -n "$signature" && -S "$hypr_socket" ]]; then
  for _ in $(seq 1 40); do
    if timeout 1 "$hyprctl_bin" -i "$signature" -j monitors >"$log_dir/monitors.json" 2>"$log_dir/hyprctl.stderr"; then
      monitors_ready=1
      break
    else
      status=$?
      printf 'APKARCHY_HYPRCTL_ERROR phase=initial-monitors status=%s signature=%s\n' "$status" "$signature" >&2
      cat "$log_dir/hyprctl.stderr" >&2 || true
    fi
    sleep 0.25
  done
fi
if (( monitors_ready == 0 )); then : > "$log_dir/monitors.json"; fi
output=$(sed -n "s/.*\"name\"[[:space:]]*:[[:space:]]*\"\([^\"]*\)\".*/\1/p" \
  "$log_dir/monitors.json" | head -n 1 || true)
if [[ -z "$output" && "$monitors_ready" == 1 ]]; then
  if "$hyprctl_bin" -i "$signature" output create headless APKARCHY-HEADLESS >"$log_dir/hyprctl-create.stdout" 2>"$log_dir/hyprctl-create.stderr"; then
    :
  else
    status=$?
    printf 'APKARCHY_HYPRCTL_ERROR phase=create-headless status=%s\n' "$status" >&2
    cat "$log_dir/hyprctl-create.stderr" >&2 || true
  fi
  for _ in $(seq 1 40); do
    if timeout 1 "$hyprctl_bin" -i "$signature" -j monitors >"$log_dir/monitors.json" 2>"$log_dir/hyprctl.stderr"; then
      :
    else
      status=$?
      printf 'APKARCHY_HYPRCTL_ERROR phase=refresh-monitors status=%s\n' "$status" >&2
      cat "$log_dir/hyprctl.stderr" >&2 || true
    fi
    output=$(sed -n 's/.*"name"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p' "$log_dir/monitors.json" | head -n 1 || true)
    [[ -n "$output" ]] && break
    sleep 0.25
  done
fi
[[ -n "$output" ]] || {
  echo "APKARCHY_FRAME_STREAM_FAIL reason=headless-output-not-found" >&2
  exit 1
}
# Diagnostic r4: PERF lines go to the Hyprland instance log, mirror them to
# the HostFS journal so they are visible in the copied log.
if [[ -n "$signature" ]]; then
  ( tail -n +1 -F "$runtime/hypr/$signature/hyprland.log" 2>/dev/null | grep --line-buffered 'APKARCHY_HYPR_PERF' ) &
fi
echo "APKARCHY_FRAME_STREAM_OUTPUT_SELECTION=explicit output=$output"
set +e
"$STREAMER" --hyprland-socket "$socket" --agent-socket "$agent_socket" \
  --output "$output" --stop-file "$hostfs/apkarchy-hyprland.stop" \
  --hyprland-pid "$hypr_pid" --fps-cap 30 --damage-generator "$FPS_DAMAGE_GENERATOR" --measurement-cap-max 60 \
  >"$log_dir/frame-streamer.stdout.log" 2>"$log_dir/frame-streamer.stderr.log"
streamer_rc=$?
set -e
echo "APKARCHY_FRAME_STREAM_EXIT rc=$streamer_rc output=$output"
tail -n 40 "$log_dir/frame-streamer.stderr.log" 2>/dev/null | sed 's/^/APKARCHY_FRAME_STREAM_STDERR: /' || true
tail -n 20 "$log_dir/frame-streamer.stdout.log" 2>/dev/null | sed 's/^/APKARCHY_FRAME_STREAM_STDOUT: /' || true
cp "$log_dir/frame-streamer.stderr.log" "$hostfs/apkarchy-frame-streamer.stderr.log" 2>/dev/null || true
cp "$log_dir/frame-streamer.stdout.log" "$hostfs/apkarchy-frame-streamer.stdout.log" 2>/dev/null || true
cp "$log_dir/hyprland.log" "$hostfs/apkarchy-hyprland.log" 2>/dev/null || true
echo "APKARCHY_HYPRLAND_SESSION_STOPPED source=streamer_exit rc=$streamer_rc guest_kept_running=true"
APKARCHY_SESSION
chmod 0700 "$LOG_DIR/hyprland-session.sh"
dbus-run-session -- bash "$LOG_DIR/hyprland-session.sh" "$HOSTFS" "$AGENT_SOCKET" "$LOG_DIR" "$XDG_RUNTIME_DIR" "$SOCKET_BASELINE"
