#!/usr/bin/env bash
set -Eeuo pipefail
if [[ $# -ne 4 ]]; then
  echo "usage: $0 AGENT CLIENT KEYMAP IMAGE_FORWARDER" >&2
  exit 2
fi
agent=$1
client=$2
keymap=$3
forwarder=$4
for f in "$agent" "$client" "$keymap" "$forwarder"; do test -s "$f"; done
work=$(mktemp -d)
pid=''
dump_logs() {
  for log in "$work/client.log" "$work/forwarder.log" "$work/agent.log"; do
    if [[ -f "$log" ]]; then
      echo "--- $log ---" >&2
      cat "$log" >&2
    else
      echo "--- $log (not created) ---" >&2
    fi
  done
}
fail() {
  echo "WAYLAND_PROBE_INTEGRATION_FAIL: $*" >&2
  dump_logs
  exit 1
}
assert_contains() {
  local pattern=$1
  local file=$2
  grep -Fq "$pattern" "$file" || fail "missing '$pattern' in $file"
}
assert_count() {
  local pattern=$1
  local expected=$2
  local file=$3
  local actual
  actual=$(grep -Fc "$pattern" "$file" || true)
  [[ "$actual" -eq "$expected" ]] || fail "expected $expected occurrences of '$pattern' in $file, got $actual"
}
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
  kill -0 "$pid" 2>/dev/null || fail "agent exited before creating Wayland socket"
  sleep 0.05
done
[[ -S "$socket" ]] || fail "agent did not create Wayland socket"
"$client" --socket "$socket" --frames 3 --timeout-ms 5000 >"$work/client.log" 2>&1 || fail "probe client exited non-zero"
# The pinned agent restarts its per-surface capture serial at zero for each
# Wayland client. Preserve the three probe captures before the forwarder creates
# its own surface, otherwise frame-00000000.ppm is overwritten.
probe_ppm_count=$(find "$work" -type f -name 'frame-*.ppm' | wc -l)
[[ "$probe_ppm_count" -eq 3 ]] || fail "expected 3 probe frame PPM files, got $probe_ppm_count"
probe_captures="$work/probe-captures"
mkdir -p "$probe_captures"
mv "$work"/frame-*.ppm "$probe_captures"/
{
  printf 'P6\n2 2\n255\n'
  printf '\377\000\000\000\377\000\000\000\377\377\377\377'
} > "$work/input.ppm"
TMPDIR="$work" "$forwarder" --socket "$socket" --image-file "$work/input.ppm" \
  --timeout-ms 5000 >"$work/forwarder.log" 2>&1 || fail "image forwarder exited non-zero"
assert_contains 'APKARCHY_WL_FRAME_FORWARD_PASS width=2 height=2 bytes=16 buffer_release=1 clean_disconnect=1' "$work/forwarder.log"
captured=$(find "$work" -maxdepth 1 -name 'frame-*.ppm' -type f -printf '%T@ %p\n' | sort -nr | head -n 1 | cut -d' ' -f2-)
[[ -n "$captured" ]] || fail "image forwarder did not produce an agent capture"
cmp <(tail -c 12 "$work/input.ppm") <(tail -c 12 "$captured") || fail "forwarded PPM pixel bytes differ from input"
kill -TERM "$pid"
wait "$pid" || true
pid=''
if grep -Eiq 'protocol error|unknown id=|unknown object' "$work/agent.log"; then
  fail "agent reported a Wayland protocol/object-lifecycle error"
fi
assert_contains 'APKARCHY_WL_PROBE_GLOBAL name=wl_compositor' "$work/client.log"
assert_contains 'APKARCHY_WL_PROBE_GLOBAL name=wl_shm' "$work/client.log"
assert_contains 'APKARCHY_WL_PROBE_SURFACE id=5 buffers=3 size=64x64' "$work/client.log"
assert_contains 'APKARCHY_WL_PROBE_PASS frames=3 buffers=3 clean_disconnect=1' "$work/client.log"
assert_count 'APKARCHY_WL_PROBE_FRAME frame=' 3 "$work/client.log"
assert_count 'APKARCHY_WL_PROBE_FRAME_DONE seq=' 3 "$work/client.log"
assert_count 'APKARCHY_P4_PROBE_FRAME' 3 "$work/client.log"
assert_contains 'rotating=3' "$work/client.log"
ppm_count=$(find "$work" -maxdepth 1 -name 'frame-*.ppm' -type f | wc -l)
[[ "$ppm_count" -eq 4 ]] || fail "expected 4 captured frame PPM files (3 probe + 1 image), got $ppm_count"
assert_count 'frame surface=' 4 "$work/agent.log"
assert_contains 'buffer_release=1' "$work/client.log"
echo 'WAYLAND_PROBE_INTEGRATION_PASS probe_frames=3 image_frames=1 server_capture=4 clean_disconnect=1'
cat "$work/client.log"
cat "$work/forwarder.log"
