#!/usr/bin/env bash
set -Eeuo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
WORK="$ROOT/build/m1-physmem-prototype-b"
KERNEL="$WORK/linux-um-arm64"
DEBAI="$WORK/DebAI-Launcher"
JNI="$ROOT/app/src/main/jniLibs/arm64-v8a"
NDK="$(printenv ANDROID_NDK_HOME || true)"
ANDROID_HOME_DIR="$(printenv ANDROID_HOME || true)"
if [[ -z "$NDK" ]]; then
  if [[ -z "$ANDROID_HOME_DIR" ]]; then
    echo "BLOCKED: set ANDROID_NDK_HOME or ANDROID_HOME" >&2
    exit 2
  fi
  NDK="$ANDROID_HOME_DIR/ndk/27.2.12479018"
fi
TOOLBIN="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
KERNEL_SHA="32e5e10b81d8882bdaf77b71e4106a941840c750"
DEBAI_SHA="b656ad404230482604eb3440bf1f3307ab318c95"

if [[ ! -x "$TOOLBIN/clang" ]]; then
  echo "BLOCKED: NDK r27c clang not found at $TOOLBIN" >&2
  exit 2
fi
mkdir -p "$WORK" "$JNI"
rm -rf "$KERNEL" "$DEBAI"
git clone --filter=blob:none https://github.com/zalexdev/linux-um-arm64.git "$KERNEL"
git -C "$KERNEL" checkout "$KERNEL_SHA"
# Seed M1 from the exact K5 configuration restored and hash-verified by CI.
install -m 644 "$ROOT/K5.config" "$KERNEL/.config"
git clone --filter=blob:none https://github.com/Ruraam/DebAI-Launcher.git "$DEBAI"
git -C "$DEBAI" fetch origin exp/m1-physmem-prototype-b
git -C "$DEBAI" checkout -B exp/m1-physmem-prototype-b origin/exp/m1-physmem-prototype-b

test "$(git -C "$KERNEL" rev-parse HEAD)" = "$KERNEL_SHA"
test "$(git -C "$DEBAI" rev-parse HEAD)" = "$DEBAI_SHA"

git -C "$KERNEL" apply --check "$ROOT/patches/uml/defer-sigio-irq-free.patch"
git -C "$KERNEL" apply "$ROOT/patches/uml/defer-sigio-irq-free.patch"
(
  cd "$KERNEL"
  bash "$DEBAI/scripts/uml-kernel-variant.sh" M1 .
)
python3 "$ROOT/scripts/apply-m1-physmem-prototype-b.py" "$KERNEL"

cd "$KERNEL"
scripts/config --enable MISC_DEVICES
scripts/config --enable DEBAI_M1_PHYSMEM
scripts/config --enable VIRTIO_UML
scripts/config --enable VIRTIO_DEBAI_WL
export PATH="$TOOLBIN:$PATH"
make ARCH=um SUBARCH=arm64 LLVM=1 olddefconfig
cp .config "$ROOT/M1.config"
python3 "$ROOT/scripts/compare-k5-m1-config.py" "$ROOT/K5.config" .config "$ROOT/k5-m1-config-diff.txt"
grep -q '^CONFIG_DEBAI_M1_PHYSMEM=y

export CC="$TOOLBIN/clang --target=aarch64-linux-android29"
export HOSTCC="$TOOLBIN/clang"
export HOSTCXX="$TOOLBIN/clang++"
export LD="$TOOLBIN/ld.lld"
export AR="$TOOLBIN/llvm-ar"
export NM="$TOOLBIN/llvm-nm"
export OBJCOPY="$TOOLBIN/llvm-objcopy"
export OBJDUMP="$TOOLBIN/llvm-objdump"
export STRIP="$TOOLBIN/llvm-strip"
make -j"$(nproc)" ARCH=um SUBARCH=arm64 LLVM=1

install -m 755 linux "$JNI/libuml-m1-physmem.so"
install -m 755 stub_exe "$JNI/libumlstub-m1-physmem.so"

export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$TOOLBIN/aarch64-linux-android29-clang"
export CC_aarch64_linux_android="$TOOLBIN/aarch64-linux-android29-clang"
export CARGO_TARGET_DIR="$DEBAI/target"
env -u CC cargo test --locked --manifest-path "$DEBAI/host/vhost/Cargo.toml"
cargo build --locked --release --manifest-path "$DEBAI/host/vhost/Cargo.toml" --target aarch64-linux-android
install -m 755 "$CARGO_TARGET_DIR/aarch64-linux-android/release/debai-vhost" "$JNI/libdebaivhost.so"

echo "M1_BUILD=PASS kernel=$KERNEL_SHA backend=$DEBAI_SHA"
echo "M1_CONFIG_COMPARISON=PASS report=$ROOT/k5-m1-config-diff.txt"
echo "M1_LIBS=$JNI/libuml-m1-physmem.so,$JNI/libumlstub-m1-physmem.so,$JNI/libdebaivhost.so"
echo "NEXT=package only via the existing permanent-signing workflow; never install a debug-signed APK over the installed signed app"
 .config || {
  echo "BLOCKED: DEBAI_M1_PHYSMEM was dropped by olddefconfig" >&2
  exit 3
}

export CC="$TOOLBIN/clang --target=aarch64-linux-android29"
export HOSTCC="$TOOLBIN/clang"
export HOSTCXX="$TOOLBIN/clang++"
export LD="$TOOLBIN/ld.lld"
export AR="$TOOLBIN/llvm-ar"
export NM="$TOOLBIN/llvm-nm"
export OBJCOPY="$TOOLBIN/llvm-objcopy"
export OBJDUMP="$TOOLBIN/llvm-objdump"
export STRIP="$TOOLBIN/llvm-strip"
make -j"$(nproc)" ARCH=um SUBARCH=arm64 LLVM=1

install -m 755 linux "$JNI/libuml-m1-physmem.so"
install -m 755 stub_exe "$JNI/libumlstub-m1-physmem.so"

export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$TOOLBIN/aarch64-linux-android29-clang"
export CC_aarch64_linux_android="$TOOLBIN/aarch64-linux-android29-clang"
export CARGO_TARGET_DIR="$DEBAI/target"
env -u CC cargo test --locked --manifest-path "$DEBAI/host/vhost/Cargo.toml"
cargo build --locked --release --manifest-path "$DEBAI/host/vhost/Cargo.toml" --target aarch64-linux-android
install -m 755 "$CARGO_TARGET_DIR/aarch64-linux-android/release/debai-vhost" "$JNI/libdebaivhost.so"

echo "M1_BUILD=PASS kernel=$KERNEL_SHA backend=$DEBAI_SHA"
echo "M1_LIBS=$JNI/libuml-m1-physmem.so,$JNI/libumlstub-m1-physmem.so,$JNI/libdebaivhost.so"
echo "NEXT=package only via the existing permanent-signing workflow; never install a debug-signed APK over the installed signed app"
 .config || {
  echo "BLOCKED: DEBAI_M1_PHYSMEM was dropped by olddefconfig" >&2
  exit 3
}

export CC="$TOOLBIN/clang --target=aarch64-linux-android29"
export HOSTCC="$TOOLBIN/clang"
export HOSTCXX="$TOOLBIN/clang++"
export LD="$TOOLBIN/ld.lld"
export AR="$TOOLBIN/llvm-ar"
export NM="$TOOLBIN/llvm-nm"
export OBJCOPY="$TOOLBIN/llvm-objcopy"
export OBJDUMP="$TOOLBIN/llvm-objdump"
export STRIP="$TOOLBIN/llvm-strip"
make -j"$(nproc)" ARCH=um SUBARCH=arm64 LLVM=1

install -m 755 linux "$JNI/libuml-m1-physmem.so"
install -m 755 stub_exe "$JNI/libumlstub-m1-physmem.so"

export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$TOOLBIN/aarch64-linux-android29-clang"
export CC_aarch64_linux_android="$TOOLBIN/aarch64-linux-android29-clang"
export CARGO_TARGET_DIR="$DEBAI/target"
env -u CC cargo test --locked --manifest-path "$DEBAI/host/vhost/Cargo.toml"
cargo build --locked --release --manifest-path "$DEBAI/host/vhost/Cargo.toml" --target aarch64-linux-android
install -m 755 "$CARGO_TARGET_DIR/aarch64-linux-android/release/debai-vhost" "$JNI/libdebaivhost.so"

echo "M1_BUILD=PASS kernel=$KERNEL_SHA backend=$DEBAI_SHA"
echo "M1_CONFIG_COMPARISON=PASS report=$ROOT/k5-m1-config-diff.txt"
echo "M1_LIBS=$JNI/libuml-m1-physmem.so,$JNI/libumlstub-m1-physmem.so,$JNI/libdebaivhost.so"
echo "NEXT=package only via the existing permanent-signing workflow; never install a debug-signed APK over the installed signed app"
 .config || {
  echo "BLOCKED: DEBAI_M1_PHYSMEM was dropped by olddefconfig" >&2
  exit 3
}

export CC="$TOOLBIN/clang --target=aarch64-linux-android29"
export HOSTCC="$TOOLBIN/clang"
export HOSTCXX="$TOOLBIN/clang++"
export LD="$TOOLBIN/ld.lld"
export AR="$TOOLBIN/llvm-ar"
export NM="$TOOLBIN/llvm-nm"
export OBJCOPY="$TOOLBIN/llvm-objcopy"
export OBJDUMP="$TOOLBIN/llvm-objdump"
export STRIP="$TOOLBIN/llvm-strip"
make -j"$(nproc)" ARCH=um SUBARCH=arm64 LLVM=1

install -m 755 linux "$JNI/libuml-m1-physmem.so"
install -m 755 stub_exe "$JNI/libumlstub-m1-physmem.so"

export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$TOOLBIN/aarch64-linux-android29-clang"
export CC_aarch64_linux_android="$TOOLBIN/aarch64-linux-android29-clang"
export CARGO_TARGET_DIR="$DEBAI/target"
env -u CC cargo test --locked --manifest-path "$DEBAI/host/vhost/Cargo.toml"
cargo build --locked --release --manifest-path "$DEBAI/host/vhost/Cargo.toml" --target aarch64-linux-android
install -m 755 "$CARGO_TARGET_DIR/aarch64-linux-android/release/debai-vhost" "$JNI/libdebaivhost.so"

echo "M1_BUILD=PASS kernel=$KERNEL_SHA backend=$DEBAI_SHA"
echo "M1_LIBS=$JNI/libuml-m1-physmem.so,$JNI/libumlstub-m1-physmem.so,$JNI/libdebaivhost.so"
echo "NEXT=package only via the existing permanent-signing workflow; never install a debug-signed APK over the installed signed app"
