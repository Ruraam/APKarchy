#!/usr/bin/env bash
set -Eeuo pipefail

readonly AQUAMARINE_REPO=https://github.com/Ruraam/aquamarine.git
readonly AQUAMARINE_COMMIT=886f6322db9b3f02f15e4e790ddc7616221dc5cc
readonly HYPRLAND_REPO=https://github.com/Ruraam/Hyprland.git
readonly HYPRLAND_COMMIT=df8952b1a3b0cc96ec5ce35aff8530b7e823eea2
readonly RELEASE_TAG="shm-runtime-aq-${AQUAMARINE_COMMIT:0:8}-hy-${HYPRLAND_COMMIT:0:8}-r5"
readonly PREFIX=/mnt/apkarchy-hostfs/apkarchy-shm-runtime
readonly STAGE="${RUNNER_TEMP:-/tmp}/apkarchy-shm-stage"
readonly OUT="${APKARCHY_SHM_OUTPUT_DIR:-shm-runtime-output}"
readonly API=https://api.github.com/repos/Ruraam/APKarchy

is_glibc_runtime_library() {
  case "$1" in
    ld-linux-aarch64.so.1|libc.so.6|libm.so.6|libpthread.so.0|libdl.so.2|librt.so.1|libresolv.so.2|libutil.so.1|libanl.so.1|libnss_*.so.2|libthread_db.so.1|libBrokenLocale.so.1)
      return 0 ;;
    *)
      return 1 ;;
  esac
}

ldd_dependency_paths() {
  awk '
    /=>/ {
      if ($3 ~ /^\//) print $3
      next
    }
    /^[[:space:]]*\// {
      line=$0
      sub(/^[[:space:]]+/, "", line)
      split(line, fields, /[[:space:]]+/)
      if (fields[1] ~ /^\//) print fields[1]
    }
  ' "$1" | sort -u
}

verify_runtime_dependency_closure() {
  local prefix="$1" report="$2" name resolved
  LD_LIBRARY_PATH="$prefix/lib:$prefix/lib64:${LD_LIBRARY_PATH:-}" \
    ldd "$prefix/bin/Hyprland" > "$report"
  if grep -Fq 'not found' "$report"; then
    echo "Unresolved Hyprland dependency in staged runtime:" >&2
    grep -F 'not found' "$report" >&2
    return 1
  fi
  while read -r name resolved; do
    [[ -n "$name" && -n "$resolved" ]] || continue
    # ldd reports the ELF interpreter as an absolute path, unlike SONAME entries.
    # Normalize both forms so the guest-provided glibc loader is excluded.
    name="${name##*/}"
    [[ "$resolved" == "$prefix/"* ]] && continue
    if is_glibc_runtime_library "$name"; then
      continue
    fi
    echo "Hyprland dependency is not bundled: $name => $resolved" >&2
    return 1
  done < <(awk '/=>/ && $3 ~ /^\// {print $1, $3}' "$report")
  test -f "$prefix/lib/libhyprgraphics.so.8" || {
    echo "Required Hyprland dependency missing from runtime: libhyprgraphics.so.8" >&2
    return 1
  }
  grep -Fq "$prefix/lib/libhyprgraphics.so.8" "$report" || {
    echo "libhyprgraphics.so.8 did not resolve from the SHM runtime prefix" >&2
    return 1
  }
  grep -Fq "$prefix/lib/libaquamarine.so.15" "$report" || {
    echo "libaquamarine.so.15 did not resolve from the SHM runtime prefix" >&2
    return 1
  }
}

bundle_runtime_dependency_closure() {
  local prefix="$1" prebundle_report="$2" dep name resolved
  LD_LIBRARY_PATH="$prefix/lib:$prefix/lib64:${LD_LIBRARY_PATH:-}" \
    ldd "$prefix/bin/Hyprland" > "$prebundle_report"
  if grep -Fq 'not found' "$prebundle_report"; then
    echo "Cannot collect dependencies: build environment has unresolved libraries" >&2
    grep -F 'not found' "$prebundle_report" >&2
    return 1
  fi
  while IFS= read -r dep; do
    [[ -n "$dep" ]] || continue
    [[ "$dep" == "$prefix/"* ]] && continue
    name="$(basename "$dep")"
    is_glibc_runtime_library "$name" && continue
    resolved="$(readlink -f "$dep")"
    [[ -f "$resolved" ]] || {
      echo "Resolved dependency is not a regular file: $dep -> $resolved" >&2
      return 1
    }
    install -m 0644 "$resolved" "$prefix/lib/$name"
    printf 'BUNDLED_HYPRLAND_DEPENDENCY %s source=%s destination=%s/lib/%s\n' \
      "$name" "$resolved" "$prefix" "$name"
  done < <(ldd_dependency_paths "$prebundle_report")
  verify_runtime_dependency_closure "$prefix" "$STAGE/hyprland-ldd-bundled.txt"
}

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
  grep -Fxq "runtime_release_tag=$RELEASE_TAG" "$OUT/shm-runtime.manifest"
  grep -Fxq 'hyprland_dependency_policy=non-glibc-closure-bundled' "$OUT/shm-runtime.manifest"
  grep -Fxq 'hyprland_required_library=libhyprgraphics.so.8' "$OUT/shm-runtime.manifest"
  ! grep -Fq 'not found' "$OUT/hyprland-ldd.txt"
  tar -tzf "$OUT/apkarchy-shm-runtime.tar.gz" > "$STAGE/archive-list.txt"
  grep -Fxq 'apkarchy-shm-runtime/bin/Hyprland' "$STAGE/archive-list.txt"
  grep -Eq '^apkarchy-shm-runtime/lib/libaquamarine\.so' "$STAGE/archive-list.txt"
  grep -Fxq 'apkarchy-shm-runtime/lib/libhyprgraphics.so.8' "$STAGE/archive-list.txt"
  mkdir -p "$STAGE/mnt/apkarchy-hostfs"
  tar -xzf "$OUT/apkarchy-shm-runtime.tar.gz" -C "$STAGE/mnt/apkarchy-hostfs"
  STAGED_PREFIX="$STAGE/mnt/apkarchy-hostfs/apkarchy-shm-runtime"
  readelf -h "$STAGED_PREFIX/bin/Hyprland" > "$STAGE/hyprland-elf.txt"
  grep -Eq 'Machine:.*AArch64' "$STAGE/hyprland-elf.txt"
  AQUAMARINE_LIB="$(find "$STAGED_PREFIX/lib" -maxdepth 1 -type f -name 'libaquamarine.so*' -print -quit)"
  test -n "$AQUAMARINE_LIB"
  readelf -h "$AQUAMARINE_LIB" > "$STAGE/aquamarine-elf.txt"
  grep -Eq 'Machine:.*AArch64' "$STAGE/aquamarine-elf.txt"
  verify_runtime_dependency_closure "$STAGED_PREFIX" "$STAGE/current-ldd.txt"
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
bundle_runtime_dependency_closure "$STAGED_PREFIX" "$STAGE/hyprland-ldd-prebundle.txt"

tar -C "$STAGE/mnt/apkarchy-hostfs" -czf "$OUT/apkarchy-shm-runtime.tar.gz" apkarchy-shm-runtime
tar -tzf "$OUT/apkarchy-shm-runtime.tar.gz" > "$STAGE/archive-list.txt"
grep -Fxq 'apkarchy-shm-runtime/bin/Hyprland' "$STAGE/archive-list.txt"
grep -Eq '^apkarchy-shm-runtime/lib/libaquamarine\.so' "$STAGE/archive-list.txt"
grep -Fxq 'apkarchy-shm-runtime/lib/libhyprgraphics.so.8' "$STAGE/archive-list.txt"

# Re-extract the exact archive and verify its dependency closure, not the build host.
mkdir -p "$STAGE/archive-verify"
tar -xzf "$OUT/apkarchy-shm-runtime.tar.gz" -C "$STAGE/archive-verify"
readonly ARCHIVE_PREFIX="$STAGE/archive-verify/apkarchy-shm-runtime"
verify_runtime_dependency_closure "$ARCHIVE_PREFIX" "$OUT/hyprland-ldd.txt"
BUNDLED_DEPENDENCY_COUNT="$(awk -v prefix="$ARCHIVE_PREFIX/lib/" '/=>/ && index($3, prefix) == 1 {count++} END {print count+0}' "$OUT/hyprland-ldd.txt")"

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
runtime_release_tag=$RELEASE_TAG
hyprland_dependency_policy=non-glibc-closure-bundled
hyprland_dependency_count=$BUNDLED_DEPENDENCY_COUNT
hyprland_required_library=libhyprgraphics.so.8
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
