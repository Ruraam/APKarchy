#!/usr/bin/env bash
set -Eeuo pipefail

readonly AQUAMARINE_REPO=https://github.com/Ruraam/aquamarine.git
readonly AQUAMARINE_COMMIT=886f6322db9b3f02f15e4e790ddc7616221dc5cc
readonly HYPRLAND_REPO=https://github.com/Ruraam/Hyprland.git
readonly HYPRLAND_COMMIT=c94ca9b5d596b00e1d30559a7ec8c8c069fc4b7f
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
pacman -Syu --noconfirm --needed base-devel cmake ninja pkgconf git hyprland hyprwayland-scanner hyprland-protocols mesa

command -v cmake >/dev/null
command -v ninja >/dev/null
command -v git >/dev/null
command -v pkg-config >/dev/null
command -v readelf >/dev/null

git clone --filter=blob:none "$AQUAMARINE_REPO" aquamarine
git -C aquamarine fetch --depth=1 origin "$AQUAMARINE_COMMIT"
git -C aquamarine checkout --detach "$AQUAMARINE_COMMIT"
test "$(git -C aquamarine rev-parse HEAD)" = "$AQUAMARINE_COMMIT"

git clone --filter=blob:none "$HYPRLAND_REPO" Hyprland
git -C Hyprland fetch --depth=1 origin "$HYPRLAND_COMMIT"
git -C Hyprland checkout --detach "$HYPRLAND_COMMIT"
test "$(git -C Hyprland rev-parse HEAD)" = "$HYPRLAND_COMMIT"
git -C Hyprland submodule update --init --depth=1 -- subprojects/udis86
test -s Hyprland/subprojects/udis86/CMakeLists.txt

# Existing hyprtester client fixtures use memfd for unrelated protocol tests;
# the shipped compositor/renderer implementation must not introduce it.
if grep -R -n --exclude-dir=.git 'memfd_create' aquamarine/src aquamarine/include Hyprland/src Hyprland/include; then
  echo "Unexpected memfd_create reference in SHM source" >&2
  exit 1
fi

export LIBGL_ALWAYS_SOFTWARE=1
export EGL_PLATFORM=surfaceless
export PKG_CONFIG_PATH="$PREFIX/lib/pkgconfig:$PREFIX/lib64/pkgconfig:${PKG_CONFIG_PATH:-}"
export CMAKE_PREFIX_PATH="$PREFIX${CMAKE_PREFIX_PATH:+:$CMAKE_PREFIX_PATH}"

cmake -S aquamarine -B aquamarine/build -G Ninja \
  -DCMAKE_BUILD_TYPE=Release \
  -DCMAKE_INSTALL_PREFIX="$PREFIX" \
  -DCMAKE_INSTALL_LIBDIR=lib \
  -DBUILD_TESTING=ON
cmake --build aquamarine/build --parallel "$(nproc)"
ctest --test-dir aquamarine/build -R '^shmHeadless$' --output-on-failure
DESTDIR="$STAGE" cmake --install aquamarine/build

cmake -S Hyprland -B Hyprland/build -G Ninja \
  -DCMAKE_BUILD_TYPE=Release \
  -DCMAKE_INSTALL_PREFIX="$PREFIX" \
  -DCMAKE_INSTALL_LIBDIR=lib \
  -DCMAKE_INSTALL_RPATH="$PREFIX/lib" \
  -DCMAKE_BUILD_WITH_INSTALL_RPATH=ON \
  -DNO_XWAYLAND=ON \
  -DNO_SYSTEMD=ON \
  -DNO_UWSM=ON \
  -DWITH_TESTS=OFF
cmake --build Hyprland/build --parallel "$(nproc)"
DESTDIR="$STAGE" cmake --install Hyprland/build

readonly STAGED_PREFIX="$STAGE$PREFIX"
test -x "$STAGED_PREFIX/bin/Hyprland"
compgen -G "$STAGED_PREFIX/lib/libaquamarine.so*" >/dev/null
readelf -h "$STAGED_PREFIX/bin/Hyprland" | grep -q 'Machine:.*AArch64'
readelf -h "$(find "$STAGED_PREFIX/lib" -maxdepth 1 -type f -name 'libaquamarine.so*' | head -n 1)" | grep -q 'Machine:.*AArch64'
LD_LIBRARY_PATH="$STAGED_PREFIX/lib:$STAGED_PREFIX/lib64" ldd "$STAGED_PREFIX/bin/Hyprland" | tee "$OUT/hyprland-ldd.txt"
! grep -Fq 'not found' "$OUT/hyprland-ldd.txt"
LD_LIBRARY_PATH="$STAGED_PREFIX/lib:$STAGED_PREFIX/lib64" ldd "$STAGED_PREFIX/bin/Hyprland" | grep -F "$STAGED_PREFIX/lib/libaquamarine.so"

tar -C "$STAGE/mnt/apkarchy-hostfs" -czf "$OUT/apkarchy-shm-runtime.tar.gz" apkarchy-shm-runtime
tar -tzf "$OUT/apkarchy-shm-runtime.tar.gz" | grep -Fxq 'apkarchy-shm-runtime/bin/Hyprland'
tar -tzf "$OUT/apkarchy-shm-runtime.tar.gz" | grep -Eq '^apkarchy-shm-runtime/lib/libaquamarine\.so'

HYPRLAND_SHA256="$(sha256sum "$STAGED_PREFIX/bin/Hyprland" | awk '{print $1}')"
AQUAMARINE_LIB="$(find "$STAGED_PREFIX/lib" -maxdepth 1 -type f -name 'libaquamarine.so*' | sort | head -n 1)"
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
