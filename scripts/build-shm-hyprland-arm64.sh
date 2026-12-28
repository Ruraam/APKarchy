#!/usr/bin/env bash
set -Eeuo pipefail

readonly AQUAMARINE_REPO=https://github.com/Ruraam/aquamarine.git
readonly AQUAMARINE_COMMIT=886f6322db9b3f02f15e4e790ddc7616221dc5cc
readonly HYPRLAND_REPO=https://github.com/Ruraam/Hyprland.git
readonly HYPRLAND_COMMIT=c94ca9b5d596b00e1d30559a7ec8c8c069fc4b7f
readonly RELEASE_TAG="shm-runtime-aq-${AQUAMARINE_COMMIT:0:8}-hy-${HYPRLAND_COMMIT:0:8}"
readonly PREFIX=/mnt/apkarchy-hostfs/apkarchy-shm-runtime
readonly STAGE="${RUNNER_TEMP:-/tmp}/apkarchy-shm-stage"
readonly OUT="${APKARCHY_SHM_OUTPUT_DIR:-shm-runtime-output}"
readonly API=https://api.github.com/repos/Ruraam/APKarchy

command -v pacman >/dev/null || { echo "Required tool missing before package bootstrap: pacman" >&2; exit 1; }
command -v pacman-key >/dev/null || { echo "Required tool missing before package bootstrap: pacman-key" >&2; exit 1; }

pacman-key --init
pacman -Sy --noconfirm archlinuxarm-keyring
pacman-key --populate archlinuxarm
pacman -Syu --noconfirm --needed base-devel cmake ninja pkgconf git curl jq hyprland hyprwayland-scanner hyprland-protocols mesa

for tool in cmake ninja git pkg-config readelf ldd curl jq tar sha256sum grep find awk basename nproc ctest; do
  command -v "$tool" >/dev/null || { echo "Required tool missing after package install: $tool" >&2; exit 1; }
done
: "${GH_TOKEN:?GH_TOKEN is required for pinned release access}"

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
pacman -Syu --noconfirm --needed base-devel cmake ninja pkgconf git curl jq hyprland hyprwayland-scanner hyprland-protocols mesa

for tool in cmake ninja git pkg-config readelf ldd curl jq; do
  command -v "$tool" >/dev/null || { echo "Required tool missing after package install: $tool" >&2; exit 1; }
done

# A release hit is immutable: download, verify, stage, and exit without rebuilding.
HTTP_CODE="$(curl --silent --show-error --output "$STAGE/release.json" --write-out '%{http_code}' \
  -H "Authorization: Bearer $GH_TOKEN" -H "Accept: application/vnd.github+json" \
  "$API/releases/tags/$RELEASE_TAG")"
if [[ "$HTTP_CODE" == "200" ]]; then
  for asset in apkarchy-shm-runtime.tar.gz shm-runtime.manifest hyprland-ldd.txt SHA256SUMS; do
    ASSET_ID="$(jq -er --arg name "$asset" '.assets[] | select(.name == $name) | .id' "$STAGE/release.json")"
    curl --fail --location --silent --show-error --retry 5 --retry-all-errors \
      -H "Authorization: Bearer $GH_TOKEN" -H "Accept: application/octet-stream" \
      "$API/releases/assets/$ASSET_ID" -o "$OUT/$asset"
    test -s "$OUT/$asset"
  done
  (cd "$OUT" && sha256sum -c SHA256SUMS)
  grep -Fxq "aquamarine_commit=$AQUAMARINE_COMMIT" "$OUT/shm-runtime.manifest"
  grep -Fxq "hyprland_commit=$HYPRLAND_COMMIT" "$OUT/shm-runtime.manifest"
  grep -Fxq 'architecture=aarch64' "$OUT/shm-runtime.manifest"
  grep -Fxq 'memfd_create=absent' "$OUT/shm-runtime.manifest"
  grep -Fxq 'rootfs_mutation=none' "$OUT/shm-runtime.manifest"
  ! grep -Fq 'not found' "$OUT/hyprland-ldd.txt"
  tar -tzf "$OUT/apkarchy-shm-runtime.tar.gz" > "$STAGE/archive-list.txt"
  grep -Fxq 'apkarchy-shm-runtime/bin/Hyprland' "$STAGE/archive-list.txt"
  grep -Eq '^apkarchy-shm-runtime/lib/libaquamarine\.so' "$STAGE/archive-list.txt"
  mkdir -p "$STAGE/mnt/apkarchy-hostfs"
  tar -xzf "$OUT/apkarchy-shm-runtime.tar.gz" -C "$STAGE/mnt/apkarchy-hostfs"
  STAGED_PREFIX="$STAGE/mnt/apkarchy-hostfs/apkarchy-shm-runtime"
  readelf -h "$STAGED_PREFIX/bin/Hyprland" > "$STAGE/hyprland-elf.txt"
  grep -Eq 'Machine:.*AArch64' "$STAGE/hyprland-elf.txt"
  AQUAMARINE_LIB="$(find "$STAGED_PREFIX/lib" -maxdepth 1 -type f -name 'libaquamarine.so*' -print -quit)"
  test -n "$AQUAMARINE_LIB"
  readelf -h "$AQUAMARINE_LIB" > "$STAGE/aquamarine-elf.txt"
  grep -Eq 'Machine:.*AArch64' "$STAGE/aquamarine-elf.txt"
  LD_LIBRARY_PATH="$STAGED_PREFIX/lib:$STAGED_PREFIX/lib64" ldd "$STAGED_PREFIX/bin/Hyprland" > "$STAGE/current-ldd.txt"
  ! grep -Fq 'not found' "$STAGE/current-ldd.txt"
  grep -F "$STAGED_PREFIX/lib/libaquamarine.so" "$STAGE/current-ldd.txt"
  echo "Verified existing pinned release: $RELEASE_TAG"
  (cd "$OUT" && sha256sum apkarchy-shm-runtime.tar.gz shm-runtime.manifest hyprland-ldd.txt)
  exit 0
elif [[ "$HTTP_CODE" != "404" ]]; then
  echo "GitHub release lookup failed with HTTP $HTTP_CODE" >&2
  cat "$STAGE/release.json" >&2
  exit 1
fi

# Cache miss: build the exact pinned sources once, then publish the immutable release.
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

# Audit shipped production sources only; hyprtester fixtures are not shipped.
if grep -R -n --exclude-dir=.git 'memfd_create' aquamarine/src aquamarine/include Hyprland/src Hyprland/include; then
  echo "Unexpected memfd_create reference in SHM production sources" >&2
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
AQUAMARINE_LIB="$(find "$STAGED_PREFIX/lib" -maxdepth 1 -type f -name 'libaquamarine.so*' -print -quit)"
test -n "$AQUAMARINE_LIB"
readelf -h "$STAGED_PREFIX/bin/Hyprland" > "$STAGE/hyprland-elf.txt"
readelf -h "$AQUAMARINE_LIB" > "$STAGE/aquamarine-elf.txt"
grep -Eq 'Machine:.*AArch64' "$STAGE/hyprland-elf.txt"
grep -Eq 'Machine:.*AArch64' "$STAGE/aquamarine-elf.txt"
LD_LIBRARY_PATH="$STAGED_PREFIX/lib:$STAGED_PREFIX/lib64" ldd "$STAGED_PREFIX/bin/Hyprland" > "$OUT/hyprland-ldd.txt"
! grep -Fq 'not found' "$OUT/hyprland-ldd.txt"
grep -F "$STAGED_PREFIX/lib/libaquamarine.so" "$OUT/hyprland-ldd.txt"

tar -C "$STAGE/mnt/apkarchy-hostfs" -czf "$OUT/apkarchy-shm-runtime.tar.gz" apkarchy-shm-runtime
tar -tzf "$OUT/apkarchy-shm-runtime.tar.gz" > "$STAGE/archive-list.txt"
grep -Fxq 'apkarchy-shm-runtime/bin/Hyprland' "$STAGE/archive-list.txt"
grep -Eq '^apkarchy-shm-runtime/lib/libaquamarine\.so' "$STAGE/archive-list.txt"

HYPRLAND_SHA256="$(sha256sum "$STAGED_PREFIX/bin/Hyprland" | awk '{print $1}')"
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
(cd "$OUT" && sha256sum apkarchy-shm-runtime.tar.gz shm-runtime.manifest hyprland-ldd.txt > SHA256SUMS)
cat "$OUT/shm-runtime.manifest"
cat "$OUT/SHA256SUMS"

RELEASE_BODY="Pinned ARM64 SHM runtime. Aquamarine $AQUAMARINE_COMMIT; Hyprland $HYPRLAND_COMMIT. SHA256SUMS covers runtime and provenance assets."
jq -n --arg tag "$RELEASE_TAG" --arg body "$RELEASE_BODY" \
  '{tag_name:$tag,name:$tag,body:$body,draft:false,prerelease:false}' > "$STAGE/release-create.json"
curl --fail --silent --show-error --retry 5 --retry-all-errors \
  -X POST -H "Authorization: Bearer $GH_TOKEN" -H "Accept: application/vnd.github+json" \
  -H "Content-Type: application/json" --data-binary "@$STAGE/release-create.json" \
  "$API/releases" -o "$STAGE/release-created.json"
UPLOAD_URL="$(jq -er '.upload_url | sub("\\{.*$"; "")' "$STAGE/release-created.json")"
for asset in apkarchy-shm-runtime.tar.gz shm-runtime.manifest hyprland-ldd.txt SHA256SUMS; do
  curl --fail --silent --show-error --retry 5 --retry-all-errors \
    -X POST -H "Authorization: Bearer $GH_TOKEN" -H "Accept: application/vnd.github+json" \
    -H "Content-Type: application/octet-stream" --data-binary "@$OUT/$asset" \
    "$UPLOAD_URL?name=$asset" >/dev/null
done
curl --fail --silent --show-error -H "Authorization: Bearer $GH_TOKEN" \
  -H "Accept: application/vnd.github+json" "$API/releases/tags/$RELEASE_TAG" \
  -o "$STAGE/release-verified.json"
for asset in apkarchy-shm-runtime.tar.gz shm-runtime.manifest hyprland-ldd.txt SHA256SUMS; do
  jq -e --arg name "$asset" '.assets[] | select(.name == $name)' "$STAGE/release-verified.json" >/dev/null
done
echo "Published and verified pinned release: $RELEASE_TAG"
