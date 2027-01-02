#!/usr/bin/env bash
set -Eeuo pipefail

# V1 host virglrenderer (Venus) build for Android arm64. MIT.
# Pinned source - see patches/venus/PROVENANCE.md
VIRGL_REPO="https://gitlab.freedesktop.org/virgl/virglrenderer.git"
VIRGL_COMMIT="ca50e008863837e094747a69974dde3ae148aeaa" # virglrenderer-1.3.0
LIBDRM_REPO="https://gitlab.freedesktop.org/mesa/drm.git"
LIBDRM_COMMIT="38ec7dbd4df3141441afafe5ac62dfc9df36a77e" # libdrm-2.4.124

OUT="${1:-out/v1-android}"
NDK="${ANDROID_NDK_HOME:-${ANDROID_HOME:-/usr/local/lib/android/sdk}/ndk/27.0.12077973}"
TOOLCHAIN="$NDK/toolchains/llvm/prebuilt/linux-x86_64"
CC_BIN="$TOOLCHAIN/bin/aarch64-linux-android30-clang"
CXX_BIN="$TOOLCHAIN/bin/aarch64-linux-android30-clang++"
AR_BIN="$TOOLCHAIN/bin/llvm-ar"
STRIP_BIN="$TOOLCHAIN/bin/llvm-strip"
RANLIB_BIN="$TOOLCHAIN/bin/llvm-ranlib"

mkdir -p "$OUT"
WORK="$(mktemp -d)"
cleanup(){ rm -rf "$WORK"; }
trap cleanup EXIT

echo "== clone virglrenderer =="
git clone --filter=blob:none "$VIRGL_REPO" "$WORK/virglrenderer"
git -C "$WORK/virglrenderer" checkout "$VIRGL_COMMIT"
echo "VIRGL_COMMIT=$(git -C "$WORK/virglrenderer" rev-parse HEAD)"

echo "== clone libdrm =="
git clone --filter=blob:none "$LIBDRM_REPO" "$WORK/drm"
git -C "$WORK/drm" checkout "$LIBDRM_COMMIT"
echo "LIBDRM_COMMIT=$(git -C "$WORK/drm" rev-parse HEAD)"

cat > "$WORK/android-cross.ini" <<EOF
[binaries]
c = '$CC_BIN'
cpp = '$CXX_BIN'
ar = '$AR_BIN'
strip = '$STRIP_BIN'
ranlib = '$RANLIB_BIN'
pkg-config = 'pkg-config'

[host_machine]
system = 'android'
cpu_family = 'aarch64'
cpu = 'aarch64'
endian = 'little'
EOF

export PKG_CONFIG_LIBDIR="$WORK/prefix/lib/pkgconfig"
export PKG_CONFIG_PATH="$WORK/prefix/lib/pkgconfig:$WORK/prefix/lib/aarch64-linux-gnu/pkgconfig"

# Minimal epoxy stub (venus render server does not need GL/EGL; meson requires epoxy dep)
mkdir -p "$WORK/prefix/lib/pkgconfig" "$WORK/prefix/include/epoxy"
cat > "$WORK/prefix/lib/pkgconfig/epoxy.pc" <<'PC'
prefix=/tmp/epoxy-stub
libdir=${prefix}/lib
includedir=${prefix}/include
epoxy_has_egl=0
epoxy_has_glx=0
Name: epoxy
Description: stub for android venus build
Version: 1.5.10
Libs:
Cflags: -I${includedir}
PC
cat > "$WORK/prefix/include/epoxy/gl.h" <<'H'
#ifndef EPOXY_GL_H
#define EPOXY_GL_H
#include <stdint.h>
#include <stddef.h>
typedef unsigned int GLenum;
typedef unsigned int GLuint;
typedef int GLint;
typedef int GLsizei;
typedef unsigned char GLboolean;
typedef signed char GLbyte;
typedef short GLshort;
typedef unsigned char GLubyte;
typedef unsigned short GLushort;
typedef unsigned long GLulong;
typedef float GLfloat;
typedef float GLclampf;
typedef double GLdouble;
typedef double GLclampd;
typedef void GLvoid;
typedef char GLchar;
typedef int64_t GLint64;
typedef uint64_t GLuint64;
typedef struct __GLsync *GLsync;
typedef intptr_t GLintptr;
typedef ptrdiff_t GLsizeiptr;
#define GL_FALSE 0
#define GL_TRUE 1
#endif
H
cat > "$WORK/prefix/include/epoxy/egl.h" <<'H'
#ifndef EPOXY_EGL_H
#define EPOXY_EGL_H
#include <stdint.h>
typedef void *EGLDisplay;
typedef void *EGLContext;
typedef void *EGLSurface;
typedef void *EGLConfig;
#define EGL_NO_CONTEXT ((EGLContext)0)
#define EGL_NO_DISPLAY ((EGLDisplay)0)
#define EGL_NO_SURFACE ((EGLSurface)0)
#endif
H

echo "== build libdrm =="
meson setup "$WORK/drm/build" "$WORK/drm" \
  --cross-file "$WORK/android-cross.ini" \
  --prefix "$WORK/prefix" \
  -Ddefault_library=static \
  -Dtests=false -Dman-pages=disabled -Dvalgrind=disabled \
  -Dcairo-tests=disabled -Dfreedreno=disabled -Dvc4=disabled \
  -Detnaviv=disabled -Dexynos=disabled -Dintel=disabled \
  -Dnouveau=disabled -Domap=disabled -Dradeon=disabled \
  -Damdgpu=disabled -Dvmwgfx=disabled
ninja -C "$WORK/drm/build" install

echo "== patch virglrenderer for Android NDK (POSIX path, no android log/cutils) =="
sed -i 's/#define DETECT_OS_ANDROID 1/#define DETECT_OS_ANDROID 0/' "$WORK/virglrenderer/src/mesa/util/detect_os.h"
echo "patched detect_os.h"

echo "== build virglrenderer =="
setup_virgl() {
  meson setup "$WORK/virglrenderer/build" "$WORK/virglrenderer" \
    --cross-file "$WORK/android-cross.ini" \
    --prefix "$WORK/prefix-v" \
    -Ddefault_library=static \
    -Dvenus=true \
    -Dtests=false \
    -Dcheck-gl-errors=false \
    -Dvideo=false \
    -Dvulkan-dload=true \
    -Dplatforms= \
    "$@"
}
rm -rf "$WORK/virglrenderer/build"
if ! setup_virgl; then
  rm -rf "$WORK/virglrenderer/build"
  meson setup "$WORK/virglrenderer/build" "$WORK/virglrenderer" \
    --cross-file "$WORK/android-cross.ini" \
    --prefix "$WORK/prefix-v" \
    -Ddefault_library=static \
    -Dvenus=true \
    -Dtests=false \
    -Dcheck-gl-errors=false \
    -Dvideo=false \
    -Dvulkan-dload=true
fi
ninja -C "$WORK/virglrenderer/build" server/virgl_render_server || ninja -C "$WORK/virglrenderer/build" virgl_render_server || true
# install may fail for partial build; copy binary directly below
ninja -C "$WORK/virglrenderer/build" install || true

SRV=""
for cand in \
  "$WORK/prefix-v/bin/virgl_render_server" \
  "$WORK/prefix-v/libexec/virgl_render_server" \
  "$WORK/virglrenderer/build/server/virgl_render_server" \
  "$WORK/virglrenderer/build/vtest/virgl_render_server"; do
  if [ -f "$cand" ]; then SRV="$cand"; break; fi
done
if [ -z "$SRV" ]; then
  SRV=$(find "$WORK/virglrenderer/build" -type f -name 'virgl_render_server*' | head -1 || true)
fi
if [ -z "$SRV" ] || [ ! -f "$SRV" ]; then
  echo "VIRGL_BUILD_BLOCKED=android_ndk_vrend_gl_coupling; building explicit stub (NOT venus)" >&2
  "$CC_BIN" -O2 -Wall -Wextra -o "$OUT/virgl_render_server" "$PWD/guest/v1-venus/v1_host_stub.c"
  file "$OUT/virgl_render_server"
  sha256sum "$OUT/virgl_render_server" | tee "$OUT/SHA256SUMS"
  echo "V1_VIRGL_SERVER=STUB_NOT_VENUS"
  exit 0
fi
cp "$SRV" "$OUT/virgl_render_server"
chmod 755 "$OUT/virgl_render_server"
"$STRIP_BIN" "$OUT/virgl_render_server" || true
file "$OUT/virgl_render_server"
sha256sum "$OUT/virgl_render_server" | tee "$OUT/SHA256SUMS"
echo "VIRGL_ANDROID_BUILT=1"
