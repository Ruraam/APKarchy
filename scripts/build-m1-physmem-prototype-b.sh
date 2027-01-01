#!/usr/bin/env bash
set -Eeuo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
WORK="$ROOT/build/m1-physmem-prototype-b"
KERNEL="$WORK/linux-um-arm64"
DEBAI="$WORK/DebAI-Launcher"
JNI="$ROOT/app/src/main/jniLibs/arm64-v8a"
PHASE="${1:-kernel}"
KERNEL_SHA="32e5e10b81d8882bdaf77b71e4106a941840c750"
DEBAI_SHA="4ee8eaff82fb0fd399fb6c3262b4408cd4e49a05"
ANDROID_HOME_DIR="${ANDROID_HOME:-/usr/local/lib/android/sdk}"

case "$PHASE" in
  kernel|backend) ;;
  *) echo "usage: $0 [kernel|backend]" >&2; exit 2 ;;
esac

build_kernel() {
  local ndk tool wrapper sdkmanager
  mkdir -p "$WORK" "$JNI"
  rm -rf "$KERNEL"
  git clone --filter=blob:none https://github.com/zalexdev/linux-um-arm64.git "$KERNEL"
  git -C "$KERNEL" checkout "$KERNEL_SHA"
  if [[ ! -d "$DEBAI/.git" ]]; then
    git clone --filter=blob:none https://github.com/Ruraam/DebAI-Launcher.git "$DEBAI"
    git -C "$DEBAI" checkout "$DEBAI_SHA"
  fi
  ndk="$ANDROID_HOME_DIR/ndk/27.0.12077973"
  if [[ ! -x "$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin/clang" ]]; then
    sdkmanager="$ANDROID_HOME_DIR/cmdline-tools/latest/bin/sdkmanager"
    test -x "$sdkmanager"
    "$sdkmanager" --install "ndk;27.0.12077973" </dev/null >/dev/null
  fi
  tool="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
  wrapper="$RUNNER_TEMP/clang-no-pie"
  test -x "$tool/aarch64-linux-android30-clang"
  test "$(git -C "$KERNEL" rev-parse HEAD)" = "$KERNEL_SHA"
  test "$(git -C "$DEBAI" rev-parse HEAD)" = "$DEBAI_SHA"

  install -m 644 "$ROOT/K5.config" "$KERNEL/.config"
  git -C "$KERNEL" apply --check "$ROOT/patches/uml/defer-sigio-irq-free.patch"
  git -C "$KERNEL" apply "$ROOT/patches/uml/defer-sigio-irq-free.patch"
  grep -Fq 'schedule_work(&free_irqs_work)' "$KERNEL/arch/um/drivers/chan_kern.c"
  grep -Fq 'flush_free_irqs();' "$KERNEL/arch/um/kernel/irq.c"

  cat > "$wrapper" <<EOF
#!/bin/sh
REAL="$tool/aarch64-linux-android30-clang"
for a in "\$@"; do case "\$a" in -c|-E|-S|-M|-MM) exec "\$REAL" "\$@";; esac; done
exec "\$REAL" "\$@" -no-pie
EOF
  chmod +x "$wrapper"
  mkdir -p "$WORK"
  set +e
  "$wrapper" -### -x c -c /dev/null -o "$WORK/android-api-probe.o" > "$WORK/android-api-probe.log" 2>&1
  probe_status=$?
  set -e
  echo "M1_CLANG_PROBE_EXIT=$probe_status"
  echo "M1_CLANG_PROBE_RAW_BEGIN"
  cat "$WORK/android-api-probe.log"
  echo "M1_CLANG_PROBE_RAW_END"
  if [[ "$probe_status" -ne 0 ]]; then
    echo "M1_CLANG_PROBE=FAIL clang -### returned $probe_status"
    exit "$probe_status"
  fi
  if ! grep -Eq 'aarch64(-unknown)?-linux-android30' "$WORK/android-api-probe.log"; then
    echo "M1_CLANG_PROBE=FAIL expected Android API 30 target"
    exit 1
  fi
  EFFECTIVE_TARGET="$(awk 'match($0, /aarch64(-unknown)?-linux-android30/) { print substr($0, RSTART, RLENGTH); exit }' "$WORK/android-api-probe.log")"
  test -n "$EFFECTIVE_TARGET"
  : > "$ROOT/m1-compile.log"
  cat "$WORK/android-api-probe.log" >> "$ROOT/m1-compile.log"
  printf 'M1_EFFECTIVE_CLANG_TARGET=PASS %s\n' "$EFFECTIVE_TARGET" >> "$ROOT/m1-compile.log"
  echo "M1_CLANG_PROBE=PASS normalized_target=$EFFECTIVE_TARGET"
  export PATH="$tool:$PATH"
  export CC="$wrapper"
  export CLANG_TARGET_FLAGS_arm64=aarch64-linux-android30
  export HOSTCC=clang
  export HOSTCXX=clang++

  cd "$KERNEL"
  bash "$DEBAI/scripts/uml-kernel-variant.sh" M1 .
  python3 "$ROOT/scripts/apply-m1-physmem-prototype-b.py" "$KERNEL"
  scripts/config --enable MISC_DEVICES --enable DEBAI_M1_PHYSMEM
  make ARCH=um SUBARCH=arm64 LLVM=1 CLANG_TARGET_FLAGS_arm64=aarch64-linux-android30 CC="$wrapper" HOSTCC=clang HOSTCXX=clang++ olddefconfig
  cp .config "$ROOT/M1.config"
  python3 "$ROOT/scripts/compare-k5-m1-config.py" "$ROOT/K5.config" .config "$ROOT/k5-m1-config-diff.txt"
  grep -Fxq 'allowed_difference_count=4' "$ROOT/k5-m1-config-diff.txt"
  grep -Fxq 'RESULT=PASS' "$ROOT/k5-m1-config-diff.txt"
  grep -q '^CONFIG_DEBAI_M1_PHYSMEM=y$' .config
  grep -q '^CONFIG_SECCOMP=y$' .config
  grep -q '^CONFIG_SECCOMP_FILTER=y$' .config
  grep -q '^CONFIG_BTRFS_FS=y$' .config

  sed -i 's/-Wl,-n -Wl,--no-rosegment -static/-Wl,--no-rosegment -Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384 -static/' arch/um/kernel/skas/Makefile
  grep -q 'max-page-size=16384' arch/um/kernel/skas/Makefile
  make ARCH=um SUBARCH=arm64 LLVM=1 CLANG_TARGET_FLAGS_arm64=aarch64-linux-android30 CC="$wrapper" HOSTCC=clang HOSTCXX=clang++ KBUILD_LDFLAGS="-z norelro" -j"$(nproc)" 2>&1 | tee -a "$ROOT/m1-compile.log"

  find . -maxdepth 8 -name stub_exe -type f -print -exec cp {} "$JNI/libumlstub-m1-physmem.so" \;
  test -s linux
  test -s "$JNI/libumlstub-m1-physmem.so"
  cp linux "$JNI/libuml-m1-physmem.so"

  for binary in "$JNI/libuml-m1-physmem.so" "$JNI/libumlstub-m1-physmem.so"; do
    file "$binary"
    llvm-strip "$binary" || true
    llvm-readelf -h "$binary" | grep -q "Type:.*EXEC"
    ! llvm-readelf -l "$binary" | grep -q INTERP
    ! llvm-readelf -d "$binary" 2>/dev/null | grep -q NEEDED
    ! llvm-readelf -n "$binary" | grep -Eq 'ABI:.*GNU/Linux'
    ! llvm-readelf -Ws "$binary" | grep -Eq '(__libc_early_init|__rtld_static_init|__pthread_tunables_init|__res_init)'
    for align in $(llvm-readelf -lW "$binary" | awk '$1 == "LOAD" { print $NF }'); do
      [ "$((align))" -ge 16384 ] || { echo "LOAD alignment below 16 KiB: $align"; exit 1; }
    done
  done

  cp .config "$ROOT/M1.config"
  {
    echo "M1_KERNEL_NDK=27.0.12077973"
    echo "M1_CONFIG_COMPARISON=PASS allowed_difference_count=4"
  } >> "$ROOT/m1-compile.log"
}

build_backend() {
  local ndk tool
  test "$(git -C "$DEBAI" rev-parse HEAD)" = "$DEBAI_SHA"
  if git -C "$DEBAI" apply --check "$ROOT/patches/uml/m1-backend-protocol-features.patch" 2>/dev/null; then
    git -C "$DEBAI" apply "$ROOT/patches/uml/m1-backend-protocol-features.patch"
  else
    echo "M1_BACKEND_PATCH=skip_apply (already applied or not applicable); verifying expected markers"
    grep -Fq 'M1_WAIT_FOR_MEMTABLE=PASS' "$DEBAI/host/vhost/src/m1.rs"
    grep -Fq 'M1_SET_REGIONS_UPDATE=BEGIN' "$DEBAI/host/vhost/src/main.rs"
  fi
  ndk="$ANDROID_HOME_DIR/ndk/27.2.12479018"
  tool="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
  test -x "$tool/aarch64-linux-android29-clang"
  export CC_aarch64_linux_android="$tool/aarch64-linux-android29-clang"
  export AR_aarch64_linux_android="$tool/llvm-ar"
  export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$tool/aarch64-linux-android29-clang"
  export CARGO_TARGET_DIR="$DEBAI/target"
  env -u CC cargo test --locked --manifest-path "$DEBAI/host/vhost/Cargo.toml"
  cargo build --locked --release --manifest-path "$DEBAI/host/vhost/Cargo.toml" --target aarch64-linux-android
  install -m 755 "$CARGO_TARGET_DIR/aarch64-linux-android/release/debai-vhost" "$JNI/libdebaivhost.so"
  echo "M1_BACKEND_NDK=27.2.12479018 K5_BACKEND_TARGET=aarch64-linux-android29"
}

case "$PHASE" in
  kernel) build_kernel ;;
  backend) build_backend ;;
esac

echo "M1_BUILD=PASS phase=$PHASE kernel=$KERNEL_SHA backend=$DEBAI_SHA"
