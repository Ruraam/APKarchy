#!/usr/bin/env bash
set -Eeuo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
WORK="$ROOT/build/v0-hostlink"
KERNEL="$WORK/linux-um-arm64"
JNI="$ROOT/app/src/main/jniLibs/arm64-v8a"
KERNEL_SHA="32e5e10b81d8882bdaf77b71e4106a941840c750"
ANDROID_HOME_DIR="${ANDROID_HOME:-/usr/local/lib/android/sdk}"

mkdir -p "$WORK" "$JNI"
rm -rf "$KERNEL"
git clone --filter=blob:none https://github.com/zalexdev/linux-um-arm64.git "$KERNEL"
git -C "$KERNEL" checkout "$KERNEL_SHA"
test "$(git -C "$KERNEL" rev-parse HEAD)" = "$KERNEL_SHA"

ndk="$ANDROID_HOME_DIR/ndk/27.0.12077973"
if [[ ! -x "$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin/clang" ]]; then
  sdkmanager="$ANDROID_HOME_DIR/cmdline-tools/latest/bin/sdkmanager"
  test -x "$sdkmanager"
  "$sdkmanager" --install "ndk;27.0.12077973" </dev/null >/dev/null
fi
tool="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
wrapper="$RUNNER_TEMP/clang-no-pie"
test -x "$tool/aarch64-linux-android30-clang"

install -m 644 "$ROOT/K5.config" "$KERNEL/.config"

# Base patch used by K5/M1 (already proven) - keep identical.
git -C "$KERNEL" apply --check "$ROOT/patches/uml/defer-sigio-irq-free.patch"
git -C "$KERNEL" apply "$ROOT/patches/uml/defer-sigio-irq-free.patch"

# DroidX hostlink patches (GPLv2, ecooxai/droidx@bc0e3cc), imported with provenance.
for p in \
  0001-um-dev-hostlink-sockets-fds-and-memory-of-the-host-f.patch \
  0003-um-guest-memory-in-a-memfd-SIGIO-for-hostlink-by-the.patch \
  0004-um-hostlink-files-of-host-memory-have-its-size.patch \
  0005-um-hostlink-mappings-share-the-file-s-fd-and-are-nev.patch; do
  git -C "$KERNEL" apply --check "$ROOT/patches/uml/hostlink/$p"
  git -C "$KERNEL" apply "$ROOT/patches/uml/hostlink/$p"
done

# Local APKarchy security hardening: never 0666.
if git -C "$KERNEL" apply --check "$ROOT/patches/uml/hostlink/0006-apkarchy-hostlink-restrict-permissions.patch" 2>/dev/null; then
  git -C "$KERNEL" apply "$ROOT/patches/uml/hostlink/0006-apkarchy-hostlink-restrict-permissions.patch"
else
  sed -i 's/.mode = 0666,/.mode\t= 0600,/' "$KERNEL/arch/um/drivers/hostlink_kern.c"
fi
grep -Fq '.mode	= 0600,' "$KERNEL/arch/um/drivers/hostlink_kern.c"
! grep -Fq '.mode = 0666,' "$KERNEL/arch/um/drivers/hostlink_kern.c"
grep -Fq 'hostlink' "$KERNEL/arch/um/drivers/hostlink_kern.c"

cat > "$wrapper" <<EOF
#!/bin/sh
REAL="$tool/aarch64-linux-android30-clang"
for a in "\$@"; do case "\$a" in -c|-E|-S|-M|-MM) exec "\$REAL" "\$@";; esac; done
exec "\$REAL" "\$@" -no-pie
EOF
chmod +x "$wrapper"

export PATH="$tool:$PATH"
export CC="$wrapper"
export CLANG_TARGET_FLAGS_arm64=aarch64-linux-android30
export HOSTCC=clang
export HOSTCXX=clang++

cd "$KERNEL"
scripts/config --enable UML_HOSTLINK
make ARCH=um SUBARCH=arm64 LLVM=1 CLANG_TARGET_FLAGS_arm64=aarch64-linux-android30 CC="$wrapper" HOSTCC=clang HOSTCXX=clang++ olddefconfig
cp .config "$ROOT/V0-hostlink.config"
python3 "$ROOT/scripts/compare-k5-v0-config.py" "$ROOT/K5.config" .config "$ROOT/k5-v0-config-diff.txt"
grep -Fq 'RESULT=PASS' "$ROOT/k5-v0-config-diff.txt"
grep -q '^CONFIG_UML_HOSTLINK=y$' .config
grep -q '^CONFIG_SECCOMP=y$' .config
grep -q '^CONFIG_SECCOMP_FILTER=y$' .config
grep -q '^CONFIG_BTRFS_FS=y$' .config

sed -i 's/-Wl,-n -Wl,--no-rosegment -static/-Wl,--no-rosegment -Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384 -static/' arch/um/kernel/skas/Makefile
grep -q 'max-page-size=16384' arch/um/kernel/skas/Makefile
make ARCH=um SUBARCH=arm64 LLVM=1 CLANG_TARGET_FLAGS_arm64=aarch64-linux-android30 CC="$wrapper" HOSTCC=clang HOSTCXX=clang++ KBUILD_LDFLAGS="-z norelro" -j"$(nproc)"

find . -maxdepth 8 -name stub_exe -type f -print -exec cp {} "$JNI/libumlstub-v0-hostlink.so" \;
test -s linux
test -s "$JNI/libumlstub-v0-hostlink.so"
cp linux "$JNI/libuml-v0-hostlink.so"

for binary in "$JNI/libuml-v0-hostlink.so" "$JNI/libumlstub-v0-hostlink.so"; do
  file "$binary"
  llvm-strip "$binary" || true
  llvm-readelf -h "$binary" | grep -q "Type:.*EXEC"
  ! llvm-readelf -l "$binary" | grep -q INTERP
  ! llvm-readelf -d "$binary" 2>/dev/null | grep -q NEEDED
  for align in $(llvm-readelf -lW "$binary" | awk '$1 == "LOAD" { print $NF }'); do
    [ "$((align))" -ge 16384 ] || { echo "LOAD alignment below 16 KiB: $align"; exit 1; }
  done
done

cp .config "$ROOT/V0-hostlink.config"
echo "V0_HOSTLINK_KERNEL_BUILD=PASS base=$KERNEL_SHA"
