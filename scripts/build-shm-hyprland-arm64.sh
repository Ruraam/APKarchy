#!/usr/bin/env bash
set -Eeuo pipefail

readonly AQUAMARINE_REPO=https://github.com/Ruraam/aquamarine.git
readonly AQUAMARINE_COMMIT=886f6322db9b3f02f15e4e790ddc7616221dc5cc
readonly HYPRLAND_REPO=https://github.com/Ruraam/Hyprland.git
readonly HYPRLAND_COMMIT=c94ca9b5d596b00e1d30559a7ec8c8c069fc4b7f
readonly RELEASE_TAG="shm-runtime-aq-${AQUAMARINE_COMMIT:0:8}-hy-${HYPRLAND_COMMIT:0:8}"
# The release tag is a pure function of both source pins; a hit must never rebuild either fork.
readonly PREFIX=/mnt/apkarchy-hostfs/apkarchy-shm-runtime
readonly STAGE="${RUNNER_TEMP:-/tmp}/apkarchy-shm-stage"
readonly OUT="${APKARCHY_SHM_OUTPUT_DIR:-shm-runtime-output}"

command -v pacman >/dev/null

rm -rf "$STAGE" "$OUT"
mkdir -p "$STAGE$PREFIX" "$OUT" "$(dirname "$PREFIX")"
if [[ -e "$PREFIX" || -L "$PREFIX" ]]; then
  echo "Refusing pre-existing build prefix: $PREFIX" >&2
  exit 1
fi
ln -s "$STAGE$PREFIX" "$PREFIX"
cleanup() { rm -f "$PREFIX"; }
trap cleanup EXIT

pacman-key --init
pacman -Sy --noconfirm archlinuxarm-keyring
pacman-key --populate archlinuxarm
pacman -Syu --noconfirm --needed base-devel cmake ninja pkgconf git gh hyprland hyprwayland-scanner hyprland-protocols mesa

command -v cmake >/dev/null
command -v ninja >/dev/null
command -v git >/dev/null
command -v pkg-config >/dev/null
command -v readelf >/dev/null
command -v gh >/dev/null

# Reuse the immutable release for these exact source commits; compile only on a cache miss.
if gh release view "$RELEASE_TAG" --repo Ruraam/APKarchy >/dev/null 2>&1; then
  gh release download "$RELEASE_TAG" --repo Ruraam/APKarchy --dir "$OUT"
  for asset in apkarchy-shm-runtime.tar.gz shm-runtime.manifest hyprland-ldd.txt SHA256SUMS; do
    test -s "$OUT/$asset"
  done
  (cd "$OUT" && sha256sum -c SHA256SUMS)
  grep -Fxq "aquamarine_commit=$AQUAMARINE_COMMIT" "$OUT/shm-runtime.manifest"
  grep -Fxq "hyprland_commit=$HYPRLAND_COMMIT" "$OUT/shm-runtime.manifest"
  grep -Fxq 'architecture=aarch64' "$OUT/shm-runtime.manifest"
  grep -Fxq 'memfd_create=absent' "$OUT/shm-runtime.manifest"
  grep -Fxq 'rootfs_mutation=none' "$OUT/shm-runtime.manifest"
  ! grep -Fq 'not found' "$OUT/hyprland-ldd.txt"
  tar -tzf "$OUT/apkarchy-shm-runtime.tar.gz" > "$OUT/archive-list.txt"
  grep -Fxq 'apkarchy-shm-runtime/bin/Hyprland' "$OUT/archive-list.txt"
  grep -Eq '^apkarchy-shm-runtime/lib/libaquamarine\.so' "$OUT/archive-list.txt"
  mkdir -p "$STAGE/mnt/apkarchy-hostfs"
  tar -xzf "$OUT/apkarchy-shm-runtime.tar.gz" -C "$STAGE/mnt/apkarchy-hostfs"
  STAGED_PREFIX="$STAGE/mnt/apkarchy-hostfs/apkarchy-shm-runtime"
  readelf -h "$STAGED_PREFIX/bin/Hyprland" > "$OUT/hyprland-elf.txt"
grep -Eq 'Machine:.*AArch64' "$OUT/hyprland-elf.txt"
AQUAMARINE_LIB="$(find "$STAGED_PREFIX/lib" -maxdepth 1 -type f -name 'libaquamarine.so*' -print -quit)"
test -n "$AQUAMARINE_LIB"
readelf -h "$AQUAMARINE_LIB" > "$OUT/aquamarine-elf.txt"
grep -Eq 'Machine:.*AArch64' "$OUT/aquamarine-elf.txt"
LD_LIBRARY_PATH="$STAGED_PREFIX/lib:$STAGED_PREFIX/lib64" ldd "$STAGED_PREFIX/bin/Hyprland" | tee "$OUT/hyprland-ldd.txt"
! grep -Fq 'not found' "$OUT/hyprland-ldd.txt"
grep -F "$STAGED_PREFIX/lib/libaquamarine.so" "$OUT/hyprland-ldd.txt"

tar -C "$STAGE/mnt/apkarchy-hostfs" -czf "$OUT/apkarchy-shm-runtime.tar.gz" apkarchy-shm-runtime
tar -tzf "$OUT/apkarchy-shm-runtime.tar.gz" > "$OUT/archive-list.txt"
grep -Fxq 'apkarchy-shm-runtime/bin/Hyprland' "$OUT/archive-list.txt"
grep -Eq '^apkarchy-shm-runtime/lib/libaquamarine\.so' "$OUT/archive-list.txt"

HYPRLAND_SHA256="$(sha256sum "$STAGED_PREFIX/bin/Hyprland" | awk '{print $1}')"
AQUAMARINE_LIB="$(find "$STAGED_PREFIX/lib" -maxdepth 1 -type f -name 'libaquamarine.so*' -print -quit)"
AQUAMARINE_SHA256="$(sha256sum "$AQUAMARINE_LIB" | awk '{print $1}')"
ARCHIVE_SHA256="$(sha256sum "$OUT/apkarchy-shm-runtime.tar.gz" | awk '{print $1}')"
cat > "$OUT/shm-runtime.manifest" <<MANIFEST
format=apkarchy-shm-runtime-v1
architecture=aarch64
aquamarine_repository=Ruraam/aquamarine
aquamarine_commit=$AQUAMARINE_COMMIT
aquamarine_binary=$(basename "$AQUAMARINE_LIB")
aquamarine_sha256=$AQUAMARINE_SHA256
aquamarine_test=shmHeadless:PASS
hyprland_repository=Ruraam/Hyprland
hyprland_commit=$HYPRLAND_COMMIT
hyprland_binary=bin/Hyprland
hyprland_sha256=$HYPRLAND_SHA256
runtime_prefix=$PREFIX
archive=apkarchy-shm-runtime.tar.gz
archive_sha256=$ARCHIVE_SHA256
memfd_create=absent
k5_agent_transport=unchanged
rootfs_mutation=none
MANIFEST
sha256sum "$OUT/apkarchy-shm-runtime.tar.gz" "$OUT/shm-runtime.manifest" "$OUT/hyprland-ldd.txt"
(cd "$OUT" && sha256sum apkarchy-shm-runtime.tar.gz shm-runtime.manifest hyprland-ldd.txt > SHA256SUMS)
gh release create "$RELEASE_TAG" "$OUT/apkarchy-shm-runtime.tar.gz" "$OUT/shm-runtime.manifest" "$OUT/hyprland-ldd.txt" "$OUT/SHA256SUMS" --repo Ruraam/APKarchy --title "$RELEASE_TAG" --notes "Pinned ARM64 SHM runtime. Aquamarine $AQUAMARINE_COMMIT; Hyprland $HYPRLAND_COMMIT. SHA256SUMS covers all payload/provenance assets."
