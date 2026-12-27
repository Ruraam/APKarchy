#!/usr/bin/env bash
set -Eeuo pipefail
if [[ $# -ne 3 ]]; then
  echo "usage: $0 AGENT CLIENT KEYMAP" >&2
  exit 2
fi
agent=$1
client=$2
keymap=$3
for f in "$agent" "$client" "$keymap"; do test -s "$f"; done
work=$(mktemp -d)
pid=''
cleanup() {
  if [[ -n "$pid" ]] && kill -0 "$pid" 2>/dev/null; then
    kill -TERM "$pid" 2>/dev/null || true
    wait "$pid" 2>/dev/null || true
  fi
  rm -rf "$work"
}
trap cleanup EXIT
socket="$work/wayland-0"
"$agent" "$socket" "$work/frame" "$keymap" >"$work/agent.log" 2>&1 &
pid=$!
for _ in $(seq 1 100); do
  [[ -S "$socket" ]] && break
  kill -0 "$pid" 2>/dev/null || { cat "$work/agent.log" >&2; exit 1; }
  sleep 0.05
done
[[ -S "$socket" ]] || { cat "$work/agent.log" >&2; exit 1; }
"$client" --socket "$socket" --frames 3 --timeout-ms 5000 >"$work/client.log" 2>&1 || {
  cat "$work/client.log" >&2
  cat "$work/agent.log" >&2
  exit 1
}
kill -TERM "$pid"
wait "$pid" || true
pid=''
if grep -Eiq 'protocol error|unknown id=|unknown object' "$work/agent.log"; then
  echo 'WAYLAND_PROBE_INTEGRATION_FAIL agent reported a Wayland protocol/object-lifecycle error' >&2
  cat "$work/agent.log" >&2
  exit 1
fi
grep -Fq 'APKARCHY_WL_PROBE_GLOBAL name=wl_compositor' "$work/client.log"
grep -Fq 'APKARCHY_WL_PROBE_GLOBAL name=wl_shm' "$work/client.log"
grep -Fq 'APKARCHY_WL_PROBE_SURFACE id=5 buffers=3 size=64x64' "$work/client.log"
grep -Fq 'APKARCHY_WL_PROBE_PASS frames=3 buffers=3 clean_disconnect=1' "$work/client.log"
test "$(grep -c 'APKARCHY_WL_PROBE_FRAME' "$work/client.log")" -eq 3
test "$(grep -c 'APKARCHY_P4_PROBE_FRAME' "$work/client.log")" -eq 3
grep -Fq 'rotating=3' "$work/client.log"
test "$(find "$work" -maxdepth 1 -name 'frame-*.ppm' -type f | wc -l)" -eq 3
test "$(grep -c 'frame surface=' "$work/agent.log")" -eq 3
grep -Fq 'buffer_release=1' "$work/client.log"
echo 'WAYLAND_PROBE_INTEGRATION_PASS frames=3 server_capture=3 clean_disconnect=1'
cat "$work/client.log"
