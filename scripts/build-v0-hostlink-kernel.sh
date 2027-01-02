#!/usr/bin/env bash
set -Eeuo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
WORK="$ROOT/build/v0-hostlink"
KERNEL="$WORK/linux-um-arm64"
DEBAI="$WORK/DebAI-Launcher"
JNI="$ROOT/app/src/main/jniLibs/arm64-v8a"
KERNEL_SHA="32e5e10b81d8882bdaf77b71e4106a941840c750"
DEBAI_SHA="4ee8eaff82fb0fd399fb6c3262b4408cd4e49a05"
ANDROID_HOME_DIR="${ANDROID_HOME:-/usr/local/lib/android/sdk}"

mkdir -p "$WORK" "$JNI"
rm -rf "$KERNEL"
git clone --filter=blob:none https://github.com/zalexdev/linux-um-arm64.git "$KERNEL"
git -C "$KERNEL" checkout "$KERNEL_SHA"
if [[ ! -d "$DEBAI/.git" ]]; then
  git clone --filter=blob:none https://github.com/Ruraam/DebAI-Launcher.git "$DEBAI"
  git -C "$DEBAI" checkout "$DEBAI_SHA"
fi
test "$(git -C "$KERNEL" rev-parse HEAD)" = "$KERNEL_SHA"
test "$(git -C "$DEBAI" rev-parse HEAD)" = "$DEBAI_SHA"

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
# Reproduce K5 base config/patches (same as pinned DebAI variant script for K5).
bash "$DEBAI/scripts/uml-kernel-variant.sh" K5 .

# DroidX hostlink patches (GPLv2, ecooxai/droidx@bc0e3cc), imported with provenance.
# Applied AFTER K5 base is prepared.
for p in \
  0001-um-dev-hostlink-sockets-fds-and-memory-of-the-host-f.patch \
  0003-um-guest-memory-in-a-memfd-SIGIO-for-hostlink-by-the.patch \
  0004-um-hostlink-files-of-host-memory-have-its-size.patch; do
  git -C "$KERNEL" apply --check "$ROOT/patches/uml/hostlink/$p"
  git -C "$KERNEL" apply "$ROOT/patches/uml/hostlink/$p"
done

# 0005 may have context offset on process.c depending on base; apply with fallback.
if git -C "$KERNEL" apply --check "$ROOT/patches/uml/hostlink/0005-um-hostlink-mappings-share-the-file-s-fd-and-are-nev.patch" 2>/dev/null; then
  git -C "$KERNEL" apply "$ROOT/patches/uml/hostlink/0005-um-hostlink-mappings-share-the-file-s-fd-and-are-nev.patch"
else
  echo "V0_PATCH_0005_DIRECT_APPLY=failed; trying --3way"
  git -C "$KERNEL" apply --3way "$ROOT/patches/uml/hostlink/0005-um-hostlink-mappings-share-the-file-s-fd-and-are-nev.patch" || {
    echo "V0_PATCH_0005_3WAY_FAILED; trying reject+manual fix"
    git -C "$KERNEL" apply --reject "$ROOT/patches/uml/hostlink/0005-um-hostlink-mappings-share-the-file-s-fd-and-are-nev.patch" || true
    # Manual fix for process.c hunk (0005): mark err=0 before wait and treat SIGSYS as flush error.
    python3 - <<'PY2'
from pathlib import Path
p = Path("arch/um/os-Linux/skas/process.c")
s = p.read_text()
if 'sig == SIGTRAP || sig == SIGSYS' in s and 'proc_data->err = 0;' in s:
    print("process.c hunk already present")
else:
    lines = s.splitlines()
    out = []
    i = 0
    done = False
    while i < len(lines):
        line = lines[i]
        if (not done
            and 'proc_data->syscall_data_len = mm_id->syscall_data_len;' in line
            and i+8 < len(lines)
            and 'wait_stub_done_seccomp(mm_id, 0, 0);' in ''.join(lines[i:i+6])
            and 'if (sig == SIGTRAP && proc_data->err != 0)' in ''.join(lines[i:i+10])):
            out.append(line)
            out.append(line[:line.find('proc_data->syscall_data_len')] + 'proc_data->err = 0;')
            i += 1
            while i < len(lines) and 'if (sig == SIGTRAP && proc_data->err != 0)' not in lines[i]:
                out.append(lines[i]); i += 1
            if i >= len(lines):
                raise SystemExit('process.c if-line not found')
            indent = lines[i][:lines[i].find('if (')]
            out.append(indent + '/*')
            out.append(indent + ' * The stub reports a failed mapping as SIGSYS, with the')
            out.append(indent + ' * registers of the last stop still in place. Taken for')
            out.append(indent + ' * a call, that would run the last call again, forever.')
            out.append(indent + ' */')
            out.append(lines[i].replace('if (sig == SIGTRAP && proc_data->err != 0) {',
                                        'if ((sig == SIGTRAP || sig == SIGSYS) && proc_data->err != 0) {'))
            i += 1
            done = True
            continue
        out.append(line); i += 1
    if not done:
        s2 = s.replace('if (sig == SIGTRAP && proc_data->err != 0) {',
                       'if ((sig == SIGTRAP || sig == SIGSYS) && proc_data->err != 0) {', 1)
        if s2 == s:
            raise SystemExit('process.c hunk not found')
        s = s2
        print('process.c minimal semantic fix applied')
    else:
        s = '\n'.join(out) + ('\n' if s.endswith('\n') else '')
        print('process.c hunk applied manually (line-based)')
    p.write_text(s)
PY2
    rm -f "$KERNEL/arch/um/os-Linux/skas/process.c.rej" || true
    REJ="$(find "$KERNEL" -name '*.rej' -print || true)"
    if [ -n "$REJ" ]; then
      echo "V0_PATCH_0005_REJECTS_REMAIN:"
      echo "$REJ"
      find "$KERNEL" -name '*.rej' -print -exec sed -n '1,120p' {} \; || true
      exit 1
    fi
  }
fi

# Local APKarchy security hardening: never 0666.
if git -C "$KERNEL" apply --check "$ROOT/patches/uml/hostlink/0006-apkarchy-hostlink-restrict-permissions.patch" 2>/dev/null; then
  git -C "$KERNEL" apply "$ROOT/patches/uml/hostlink/0006-apkarchy-hostlink-restrict-permissions.patch"
else
  sed -i 's/\.mode[[:space:]]*=[[:space:]]*0666/.mode = 0600/' "$KERNEL/arch/um/drivers/hostlink_kern.c"
fi
grep -Eq '\.mode[[:space:]]*=[[:space:]]*0600,' "$KERNEL/arch/um/drivers/hostlink_kern.c"
! grep -Eq '\.mode[[:space:]]*=[[:space:]]*0666,' "$KERNEL/arch/um/drivers/hostlink_kern.c"
grep -Fq 'hostlink' "$KERNEL/arch/um/drivers/hostlink_kern.c"

# Ensure hostlink config enabled (variant script ran olddefconfig for K5 already).
scripts/config --enable UML_HOSTLINK
make ARCH=um SUBARCH=arm64 LLVM=1 CLANG_TARGET_FLAGS_arm64=aarch64-linux-android30 CC="$wrapper" HOSTCC=clang HOSTCXX=clang++ olddefconfig
cp .config "$ROOT/V0-hostlink.config"
python3 "$ROOT/scripts/compare-k5-v0-config.py" "$ROOT/K5.config" .config "$ROOT/k5-v0-config-diff.txt"
grep -Fq 'RESULT=PASS' "$ROOT/k5-v0-config-diff.txt"
grep -q '^CONFIG_UML_HOSTLINK=y$' .config
grep -q '^CONFIG_SECCOMP=y$' .config
grep -q '^CONFIG_SECCOMP_FILTER=y$' .config
grep -q '^CONFIG_BTRFS_FS=y$' .config
grep -q '^CONFIG_VIRTIO_DEBAI_WL=y$' .config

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
