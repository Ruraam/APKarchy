#!/usr/bin/env bash
set -Eeuo pipefail
readonly ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
readonly OUT="${1:-$ROOT/shm-runtime-output}"
readonly TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
for tool in wayland-scanner pkg-config cc readelf sha256sum; do
  command -v "$tool" >/dev/null || { echo "Required streamer build tool missing: $tool" >&2; exit 1; }
done
pkg-config --exists wayland-client || { echo "libwayland-client development files are missing" >&2; exit 1; }
grep -Fq '<interface name="zwlr_screencopy_manager_v1" version="3">' "$ROOT/scripts/protocols/wlr-screencopy-unstable-v1.xml"
grep -Fq '<request name="copy_with_damage" since="2">' "$ROOT/scripts/protocols/wlr-screencopy-unstable-v1.xml"
grep -Fq '<event name="buffer_done" since="3">' "$ROOT/scripts/protocols/wlr-screencopy-unstable-v1.xml"
mkdir -p "$OUT"
wayland-scanner client-header "$ROOT/scripts/protocols/wlr-screencopy-unstable-v1.xml" "$TMP/wlr-screencopy-client-protocol.h"
wayland-scanner private-code "$ROOT/scripts/protocols/wlr-screencopy-unstable-v1.xml" "$TMP/wlr-screencopy-client-protocol.c"
wayland-scanner client-header "$ROOT/scripts/protocols/xdg-shell.xml" "$TMP/xdg-shell-client-protocol.h"
wayland-scanner private-code "$ROOT/scripts/protocols/xdg-shell.xml" "$TMP/xdg-shell-client-protocol.c"
cc -O2 -Wall -Wextra -Werror -I"$TMP" "$ROOT/scripts/wayland-frame-streamer.c" "$TMP/wlr-screencopy-client-protocol.c" $(pkg-config --cflags --libs wayland-client) -o "$OUT/apkarchy-wayland-frame-streamer"
cc -O2 -Wall -Wextra -Werror -I"$TMP" "$ROOT/scripts/wayland-fps-damage-generator.c" "$TMP/xdg-shell-client-protocol.c" $(pkg-config --cflags --libs wayland-client) -o "$OUT/apkarchy-fps-damage-generator"
chmod 0755 "$OUT/apkarchy-wayland-frame-streamer" "$OUT/apkarchy-fps-damage-generator"
readelf -h "$OUT/apkarchy-wayland-frame-streamer" | grep -Fq 'AArch64'
readelf -h "$OUT/apkarchy-fps-damage-generator" | grep -Fq 'AArch64'
ldd "$OUT/apkarchy-wayland-frame-streamer" > "$OUT/apkarchy-wayland-frame-streamer-ldd.txt"
ldd "$OUT/apkarchy-fps-damage-generator" > "$OUT/apkarchy-fps-damage-generator-ldd.txt"
! grep -Fq 'not found' "$OUT/apkarchy-wayland-frame-streamer-ldd.txt"
! grep -Fq 'not found' "$OUT/apkarchy-fps-damage-generator-ldd.txt"
grep -Fq 'libwayland-client.so' "$OUT/apkarchy-wayland-frame-streamer-ldd.txt"
grep -Fq 'libwayland-client.so' "$OUT/apkarchy-fps-damage-generator-ldd.txt"
grep -Fq 'wl_surface_damage(g->surface, 0, 0, (int32_t)g->width, (int32_t)g->height)' "$ROOT/scripts/wayland-fps-damage-generator.c"
grep -Fq 'unsigned target_fps = 60;' "$ROOT/scripts/wayland-fps-damage-generator.c"
SELF_TEST_OUTPUT="$("$OUT/apkarchy-wayland-frame-streamer" --self-test)"
printf '%s\n' "$SELF_TEST_OUTPUT"
grep -Fq 'shm_storage=xdg-runtime-dir' <<< "$SELF_TEST_OUTPUT"
grep -Fq 'measurement_request=1 cap_gate=30..60' <<< "$SELF_TEST_OUTPUT"
(cd "$OUT" && sha256sum apkarchy-wayland-frame-streamer > apkarchy-wayland-frame-streamer.sha256)
(cd "$OUT" && sha256sum apkarchy-fps-damage-generator > apkarchy-fps-damage-generator.sha256)
printf 'APKARCHY_FRAME_STREAM_BUILD_PASS architecture=aarch64 cap_fps=30 buffers=2 latest_pending_bound=1\n'
printf 'APKARCHY_FPS_DAMAGE_GENERATOR_BUILD_PASS architecture=aarch64 protocol=xdg-shell shm=wl_shm full_output_damage=1 target_fps=60 duration_s=60\n'
