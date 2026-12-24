#!/usr/bin/env bash
set -Eeuo pipefail

readonly ROOTFS_URL="${APKARCHY_ARCH_ROOTFS_URL:-https://fr.mirror.archlinuxarm.org/os/ArchLinuxARM-aarch64-latest.tar.gz}"
readonly ROOTFS_SIG_URL="${ROOTFS_URL}.sig"
readonly SIGNING_FINGERPRINT="68B3537F39A313B3E574D06777193F152BDBE6A6"
readonly OUTPUT_DIR="${APKARCHY_GUEST_OUTPUT_DIR:-guest}"
readonly IMAGE_NAME="rootfs.btrfs"

command -v curl >/dev/null
command -v gpg >/dev/null
command -v bsdtar >/dev/null
command -v btrfs >/dev/null
command -v mkfs.btrfs >/dev/null

work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
mkdir -p "$OUTPUT_DIR/rootfs"

archive="$work/ArchLinuxARM-aarch64-latest.tar.gz"
signature="$work/ArchLinuxARM-aarch64-latest.tar.gz.sig"
key="$work/archlinuxarm-signing-key.asc"

curl --fail --location --retry 4 --retry-all-errors "$ROOTFS_URL" --output "$archive"
curl --fail --location --retry 4 --retry-all-errors "$ROOTFS_SIG_URL" --output "$signature"
curl --fail --location --retry 3 \
  "https://keyserver.ubuntu.com/pks/lookup?op=get&search=0x${SIGNING_FINGERPRINT}" \
  --output "$key"

GNUPGHOME="$work/gnupg"
export GNUPGHOME
mkdir -m 0700 "$GNUPGHOME"
gpg --batch --import "$key"
status="$work/gpg-status"
gpg --batch --status-fd 1 --verify "$signature" "$archive" >"$status" 2>"$work/gpg-verify.log"
awk -v expected="$SIGNING_FINGERPRINT" '$2 == "VALIDSIG" && ($3 == expected || $NF == expected) { ok=1 } END { exit !ok }' "$status" || {
  cat "$work/gpg-verify.log" >&2
  echo "Arch Linux ARM rootfs signature does not match the pinned signing fingerprint" >&2
  exit 1
}

rootfs="$OUTPUT_DIR/rootfs"
sudo bsdtar -xpf "$archive" -C "$rootfs"
test -x "$rootfs/usr/lib/systemd/systemd"
test -x "$rootfs/usr/bin/pacman"
grep -Eq '^ID="?arch(arm)?"?$' "$rootfs/etc/os-release" || \
  grep -Eq '^NAME="?Arch Linux ARM"?$' "$rootfs/etc/os-release"

# UML supplies the kernel. Keep the upstream ARM64 userspace, but discard
# board boot artifacts that are not used by APKarchy.
rm -rf "$rootfs/boot/"*

mkdir -p "$rootfs/usr/local/lib/apkarchy" \
         "$rootfs/etc/systemd/system/multi-user.target.wants" \
         "$rootfs/mnt/apkarchy-hostfs" "$rootfs/run" "$rootfs/tmp" "$rootfs/dev/shm"
: > "$rootfs/etc/machine-id"
printf 'apkarchy\n' > "$rootfs/etc/hostname"

cat > "$rootfs/usr/local/lib/apkarchy/guest-ready.sh" <<'READY'
#!/bin/sh
set -eu

emit() {
  printf '%s\n' "$1" > /dev/console 2>/dev/null || true
}

root_type="$(findmnt -n -o FSTYPE / 2>/dev/null || true)"
root_options="$(findmnt -n -o OPTIONS / 2>/dev/null || true)"
[ "$root_type" = btrfs ] || { emit APKARCHY_ROOTFS_BTRFS_FAILED; exit 1; }
case ",$root_options," in
  *,rw,*) ;;
  *) emit APKARCHY_ROOTFS_RW_FAILED; exit 1 ;;
esac

pid1="$(cat /proc/1/comm 2>/dev/null || true)"
[ "$pid1" = systemd ] || { emit APKARCHY_SYSTEMD_PID1_FAILED; exit 1; }

mkdir -p /mnt/apkarchy-hostfs
mount -t hostfs hostfs /mnt/apkarchy-hostfs 2>/dev/null || {
  emit APKARCHY_HOSTFS_MOUNT_FAILED
  exit 1
}
printf 'ready=1\ninit=systemd\nroot_fstype=%s\nroot_options=%s\n' "$root_type" "$root_options" \
  > /mnt/apkarchy-hostfs/guest-ready.txt
sync
emit APKARCHY_HOSTFS_READY_WRITTEN

if [ -e /root/apkarchy-witness.txt ]; then
  emit APKARCHY_WITNESS_PRESENT
else
  printf 'created=%s\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)" > /root/apkarchy-witness.txt
  sync
  emit APKARCHY_WITNESS_CREATED
fi

cpu_count="$(grep -c '^processor' /proc/cpuinfo 2>/dev/null || true)"
mem_total_kb="$(awk '/^MemTotal:/ {print $2; exit}' /proc/meminfo 2>/dev/null || true)"
emit "APKARCHY_SYSTEMD_PID1=systemd"
emit "APKARCHY_ROOT_FSTYPE=$root_type"
emit "APKARCHY_ROOT_OPTIONS=$root_options"
emit APKARCHY_ROOTFS_BTRFS_MOUNTED
emit APKARCHY_ROOTFS_RW_OK
emit "APKARCHY_CPU_COUNT=$cpu_count"
emit "APKARCHY_MEM_TOTAL_KB=$mem_total_kb"
emit APKARCHY_SYSTEMD_READY
emit APKARCHY_GUEST_READY
READY
chmod 0755 "$rootfs/usr/local/lib/apkarchy/guest-ready.sh"

cat > "$rootfs/usr/local/lib/apkarchy/shutdown-watch.sh" <<'SHUTDOWN'
#!/bin/sh
set -eu
while :; do
  if [ -e /mnt/apkarchy-hostfs/apkarchy-shutdown.request ]; then
    rm -f /mnt/apkarchy-hostfs/apkarchy-shutdown.request
    sync
    systemctl poweroff
    exit 0
  fi
  sleep 1
done
SHUTDOWN
chmod 0755 "$rootfs/usr/local/lib/apkarchy/shutdown-watch.sh"

cat > "$rootfs/init" <<'INIT'
#!/bin/sh
echo APKARCHY_GUEST_INIT_STARTED
mount -t proc proc /proc 2>/dev/null || true
mount -t sysfs sysfs /sys 2>/dev/null || true
mount -t devtmpfs devtmpfs /dev 2>/dev/null || true
mkdir -p /dev/pts /dev/shm /run /tmp /root
mount -t devpts devpts /dev/pts 2>/dev/null || true
exec /usr/lib/systemd/systemd
INIT
chmod 0755 "$rootfs/init"

cat > "$rootfs/etc/systemd/system/apkarchy-ready.service" <<'UNIT'
[Unit]
Description=APKarchy guest readiness witness
After=local-fs.target
Before=multi-user.target

[Service]
Type=oneshot
ExecStart=/usr/local/lib/apkarchy/guest-ready.sh
RemainAfterExit=yes

[Install]
WantedBy=multi-user.target
UNIT
ln -sfn ../apkarchy-ready.service \
  "$rootfs/etc/systemd/system/multi-user.target.wants/apkarchy-ready.service"

cat > "$rootfs/etc/systemd/system/apkarchy-shutdown-watch.service" <<'UNIT'
[Unit]
Description=APKarchy host-requested orderly guest shutdown
After=apkarchy-ready.service
Requires=apkarchy-ready.service

[Service]
Type=simple
ExecStart=/usr/local/lib/apkarchy/shutdown-watch.sh
Restart=on-failure
RestartSec=1

[Install]
WantedBy=multi-user.target
UNIT
ln -sfn ../apkarchy-shutdown-watch.service \
  "$rootfs/etc/systemd/system/multi-user.target.wants/apkarchy-shutdown-watch.service"

# This first A2 image intentionally boots to a text multi-user target.
ln -sfn /usr/lib/systemd/system/multi-user.target "$rootfs/etc/systemd/system/default.target"

# Keep the initial guest small and independent of board-specific daemons.
rm -f "$rootfs/etc/systemd/system/multi-user.target.wants/sshd.service" \
      "$rootfs/etc/systemd/system/multi-user.target.wants/haveged.service"

used_mib="$(du -sm "$rootfs" | awk '{print $1}')"
image_mib="${APKARCHY_GUEST_IMAGE_MIB:-$(( ((used_mib * 140 / 100 + 511) / 512) * 512 ))}"
if [ "$image_mib" -lt "$((used_mib + 256))" ]; then
  echo "Guest image size ${image_mib}MiB is too small for ${used_mib}MiB rootfs" >&2
  exit 1
fi

archive_sha256="$(sha256sum "$archive" | awk '{print $1}')"
signature_sha256="$(sha256sum "$signature" | awk '{print $1}')"

image="$OUTPUT_DIR/$IMAGE_NAME"
rm -f "$image"
truncate -s "${image_mib}M" "$image"
mkfs.btrfs -f -L APKARCHY_ROOT -r "$rootfs" "$image"
btrfs check --readonly "$image"
test "$(od -An -tc -j $((0x10040)) -N 8 "$image" | tr -d ' \n')" = "_BHRfS_M"

cat > "$OUTPUT_DIR/arch-rootfs-provenance.txt" <<EOF
distribution=Arch Linux ARM
architecture=aarch64
source=$ROOTFS_URL
signing_fingerprint=$SIGNING_FINGERPRINT
archive_sha256=$archive_sha256
signature_sha256=$signature_sha256
rootfs_size_mib=$used_mib
image_size_mib=$image_mib
filesystem=btrfs
init=/usr/lib/systemd/systemd
default_target=multi-user.target
EOF
sha256sum "$image" > "$OUTPUT_DIR/rootfs.btrfs.sha256"
 "$rootfs/etc/os-release" || \
  grep -Eq '^NAME="?Arch Linux ARM"?

# UML supplies the kernel. Keep the upstream ARM64 userspace, but discard
# board boot artifacts that are not used by APKarchy.
rm -rf "$rootfs/boot/"*

mkdir -p "$rootfs/usr/local/lib/apkarchy" \
         "$rootfs/etc/systemd/system/multi-user.target.wants" \
         "$rootfs/mnt/apkarchy-hostfs" "$rootfs/run" "$rootfs/tmp" "$rootfs/dev/shm"
: > "$rootfs/etc/machine-id"
printf 'apkarchy\n' > "$rootfs/etc/hostname"

cat > "$rootfs/usr/local/lib/apkarchy/guest-ready.sh" <<'READY'
#!/bin/sh
set -eu

emit() {
  printf '%s\n' "$1" > /dev/console 2>/dev/null || true
}

root_type="$(findmnt -n -o FSTYPE / 2>/dev/null || true)"
root_options="$(findmnt -n -o OPTIONS / 2>/dev/null || true)"
[ "$root_type" = btrfs ] || { emit APKARCHY_ROOTFS_BTRFS_FAILED; exit 1; }
case ",$root_options," in
  *,rw,*) ;;
  *) emit APKARCHY_ROOTFS_RW_FAILED; exit 1 ;;
esac

pid1="$(cat /proc/1/comm 2>/dev/null || true)"
[ "$pid1" = systemd ] || { emit APKARCHY_SYSTEMD_PID1_FAILED; exit 1; }

mkdir -p /mnt/apkarchy-hostfs
mount -t hostfs hostfs /mnt/apkarchy-hostfs 2>/dev/null || {
  emit APKARCHY_HOSTFS_MOUNT_FAILED
  exit 1
}
printf 'ready=1\ninit=systemd\nroot_fstype=%s\nroot_options=%s\n' "$root_type" "$root_options" \
  > /mnt/apkarchy-hostfs/guest-ready.txt
sync
emit APKARCHY_HOSTFS_READY_WRITTEN

if [ -e /root/apkarchy-witness.txt ]; then
  emit APKARCHY_WITNESS_PRESENT
else
  printf 'created=%s\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)" > /root/apkarchy-witness.txt
  sync
  emit APKARCHY_WITNESS_CREATED
fi

cpu_count="$(grep -c '^processor' /proc/cpuinfo 2>/dev/null || true)"
mem_total_kb="$(awk '/^MemTotal:/ {print $2; exit}' /proc/meminfo 2>/dev/null || true)"
emit "APKARCHY_SYSTEMD_PID1=systemd"
emit "APKARCHY_ROOT_FSTYPE=$root_type"
emit "APKARCHY_ROOT_OPTIONS=$root_options"
emit APKARCHY_ROOTFS_BTRFS_MOUNTED
emit APKARCHY_ROOTFS_RW_OK
emit "APKARCHY_CPU_COUNT=$cpu_count"
emit "APKARCHY_MEM_TOTAL_KB=$mem_total_kb"
emit APKARCHY_SYSTEMD_READY
emit APKARCHY_GUEST_READY
READY
chmod 0755 "$rootfs/usr/local/lib/apkarchy/guest-ready.sh"

cat > "$rootfs/usr/local/lib/apkarchy/shutdown-watch.sh" <<'SHUTDOWN'
#!/bin/sh
set -eu
while :; do
  if [ -e /mnt/apkarchy-hostfs/apkarchy-shutdown.request ]; then
    rm -f /mnt/apkarchy-hostfs/apkarchy-shutdown.request
    sync
    systemctl poweroff
    exit 0
  fi
  sleep 1
done
SHUTDOWN
chmod 0755 "$rootfs/usr/local/lib/apkarchy/shutdown-watch.sh"

cat > "$rootfs/init" <<'INIT'
#!/bin/sh
echo APKARCHY_GUEST_INIT_STARTED
mount -t proc proc /proc 2>/dev/null || true
mount -t sysfs sysfs /sys 2>/dev/null || true
mount -t devtmpfs devtmpfs /dev 2>/dev/null || true
mkdir -p /dev/pts /dev/shm /run /tmp /root
mount -t devpts devpts /dev/pts 2>/dev/null || true
exec /usr/lib/systemd/systemd
INIT
chmod 0755 "$rootfs/init"

cat > "$rootfs/etc/systemd/system/apkarchy-ready.service" <<'UNIT'
[Unit]
Description=APKarchy guest readiness witness
After=local-fs.target
Before=multi-user.target

[Service]
Type=oneshot
ExecStart=/usr/local/lib/apkarchy/guest-ready.sh
RemainAfterExit=yes

[Install]
WantedBy=multi-user.target
UNIT
ln -sfn ../apkarchy-ready.service \
  "$rootfs/etc/systemd/system/multi-user.target.wants/apkarchy-ready.service"

cat > "$rootfs/etc/systemd/system/apkarchy-shutdown-watch.service" <<'UNIT'
[Unit]
Description=APKarchy host-requested orderly guest shutdown
After=apkarchy-ready.service
Requires=apkarchy-ready.service

[Service]
Type=simple
ExecStart=/usr/local/lib/apkarchy/shutdown-watch.sh
Restart=on-failure
RestartSec=1

[Install]
WantedBy=multi-user.target
UNIT
ln -sfn ../apkarchy-shutdown-watch.service \
  "$rootfs/etc/systemd/system/multi-user.target.wants/apkarchy-shutdown-watch.service"

# This first A2 image intentionally boots to a text multi-user target.
ln -sfn /usr/lib/systemd/system/multi-user.target "$rootfs/etc/systemd/system/default.target"

# Keep the initial guest small and independent of board-specific daemons.
rm -f "$rootfs/etc/systemd/system/multi-user.target.wants/sshd.service" \
      "$rootfs/etc/systemd/system/multi-user.target.wants/haveged.service"

used_mib="$(du -sm "$rootfs" | awk '{print $1}')"
image_mib="${APKARCHY_GUEST_IMAGE_MIB:-$(( ((used_mib * 140 / 100 + 511) / 512) * 512 ))}"
if [ "$image_mib" -lt "$((used_mib + 256))" ]; then
  echo "Guest image size ${image_mib}MiB is too small for ${used_mib}MiB rootfs" >&2
  exit 1
fi

image="$OUTPUT_DIR/$IMAGE_NAME"
rm -f "$image"
truncate -s "${image_mib}M" "$image"
mkfs.btrfs -f -L APKARCHY_ROOT -r "$rootfs" "$image"
btrfs check --readonly "$image"
test "$(od -An -tc -j $((0x10040)) -N 8 "$image" | tr -d ' \n')" = "_BHRfS_M"

cat > "$OUTPUT_DIR/arch-rootfs-provenance.txt" <<EOF
distribution=Arch Linux ARM
architecture=aarch64
source=$ROOTFS_URL
signing_fingerprint=$SIGNING_FINGERPRINT
rootfs_size_mib=$used_mib
image_size_mib=$image_mib
filesystem=btrfs
init=/usr/lib/systemd/systemd
default_target=multi-user.target
EOF
sha256sum "$image" > "$OUTPUT_DIR/rootfs.btrfs.sha256"
 "$rootfs/etc/os-release"

# UML supplies the kernel. Keep the upstream ARM64 userspace, but discard
# board boot artifacts that are not used by APKarchy.
rm -rf "$rootfs/boot/"*

mkdir -p "$rootfs/usr/local/lib/apkarchy" \
         "$rootfs/etc/systemd/system/multi-user.target.wants" \
         "$rootfs/mnt/apkarchy-hostfs" "$rootfs/run" "$rootfs/tmp" "$rootfs/dev/shm"
: > "$rootfs/etc/machine-id"
printf 'apkarchy\n' > "$rootfs/etc/hostname"

cat > "$rootfs/usr/local/lib/apkarchy/guest-ready.sh" <<'READY'
#!/bin/sh
set -eu

emit() {
  printf '%s\n' "$1" > /dev/console 2>/dev/null || true
}

root_type="$(findmnt -n -o FSTYPE / 2>/dev/null || true)"
root_options="$(findmnt -n -o OPTIONS / 2>/dev/null || true)"
[ "$root_type" = btrfs ] || { emit APKARCHY_ROOTFS_BTRFS_FAILED; exit 1; }
case ",$root_options," in
  *,rw,*) ;;
  *) emit APKARCHY_ROOTFS_RW_FAILED; exit 1 ;;
esac

pid1="$(cat /proc/1/comm 2>/dev/null || true)"
[ "$pid1" = systemd ] || { emit APKARCHY_SYSTEMD_PID1_FAILED; exit 1; }

mkdir -p /mnt/apkarchy-hostfs
mount -t hostfs hostfs /mnt/apkarchy-hostfs 2>/dev/null || {
  emit APKARCHY_HOSTFS_MOUNT_FAILED
  exit 1
}
printf 'ready=1\ninit=systemd\nroot_fstype=%s\nroot_options=%s\n' "$root_type" "$root_options" \
  > /mnt/apkarchy-hostfs/guest-ready.txt
sync
emit APKARCHY_HOSTFS_READY_WRITTEN

if [ -e /root/apkarchy-witness.txt ]; then
  emit APKARCHY_WITNESS_PRESENT
else
  printf 'created=%s\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)" > /root/apkarchy-witness.txt
  sync
  emit APKARCHY_WITNESS_CREATED
fi

cpu_count="$(grep -c '^processor' /proc/cpuinfo 2>/dev/null || true)"
mem_total_kb="$(awk '/^MemTotal:/ {print $2; exit}' /proc/meminfo 2>/dev/null || true)"
emit "APKARCHY_SYSTEMD_PID1=systemd"
emit "APKARCHY_ROOT_FSTYPE=$root_type"
emit "APKARCHY_ROOT_OPTIONS=$root_options"
emit APKARCHY_ROOTFS_BTRFS_MOUNTED
emit APKARCHY_ROOTFS_RW_OK
emit "APKARCHY_CPU_COUNT=$cpu_count"
emit "APKARCHY_MEM_TOTAL_KB=$mem_total_kb"
emit APKARCHY_SYSTEMD_READY
emit APKARCHY_GUEST_READY
READY
chmod 0755 "$rootfs/usr/local/lib/apkarchy/guest-ready.sh"

cat > "$rootfs/usr/local/lib/apkarchy/shutdown-watch.sh" <<'SHUTDOWN'
#!/bin/sh
set -eu
while :; do
  if [ -e /mnt/apkarchy-hostfs/apkarchy-shutdown.request ]; then
    rm -f /mnt/apkarchy-hostfs/apkarchy-shutdown.request
    sync
    systemctl poweroff
    exit 0
  fi
  sleep 1
done
SHUTDOWN
chmod 0755 "$rootfs/usr/local/lib/apkarchy/shutdown-watch.sh"

cat > "$rootfs/init" <<'INIT'
#!/bin/sh
echo APKARCHY_GUEST_INIT_STARTED
mount -t proc proc /proc 2>/dev/null || true
mount -t sysfs sysfs /sys 2>/dev/null || true
mount -t devtmpfs devtmpfs /dev 2>/dev/null || true
mkdir -p /dev/pts /dev/shm /run /tmp /root
mount -t devpts devpts /dev/pts 2>/dev/null || true
exec /usr/lib/systemd/systemd
INIT
chmod 0755 "$rootfs/init"

cat > "$rootfs/etc/systemd/system/apkarchy-ready.service" <<'UNIT'
[Unit]
Description=APKarchy guest readiness witness
After=local-fs.target
Before=multi-user.target

[Service]
Type=oneshot
ExecStart=/usr/local/lib/apkarchy/guest-ready.sh
RemainAfterExit=yes

[Install]
WantedBy=multi-user.target
UNIT
ln -sfn ../apkarchy-ready.service \
  "$rootfs/etc/systemd/system/multi-user.target.wants/apkarchy-ready.service"

cat > "$rootfs/etc/systemd/system/apkarchy-shutdown-watch.service" <<'UNIT'
[Unit]
Description=APKarchy host-requested orderly guest shutdown
After=apkarchy-ready.service
Requires=apkarchy-ready.service

[Service]
Type=simple
ExecStart=/usr/local/lib/apkarchy/shutdown-watch.sh
Restart=on-failure
RestartSec=1

[Install]
WantedBy=multi-user.target
UNIT
ln -sfn ../apkarchy-shutdown-watch.service \
  "$rootfs/etc/systemd/system/multi-user.target.wants/apkarchy-shutdown-watch.service"

# This first A2 image intentionally boots to a text multi-user target.
ln -sfn /usr/lib/systemd/system/multi-user.target "$rootfs/etc/systemd/system/default.target"

# Keep the initial guest small and independent of board-specific daemons.
rm -f "$rootfs/etc/systemd/system/multi-user.target.wants/sshd.service" \
      "$rootfs/etc/systemd/system/multi-user.target.wants/haveged.service"

used_mib="$(du -sm "$rootfs" | awk '{print $1}')"
image_mib="${APKARCHY_GUEST_IMAGE_MIB:-$(( ((used_mib * 140 / 100 + 511) / 512) * 512 ))}"
if [ "$image_mib" -lt "$((used_mib + 256))" ]; then
  echo "Guest image size ${image_mib}MiB is too small for ${used_mib}MiB rootfs" >&2
  exit 1
fi

image="$OUTPUT_DIR/$IMAGE_NAME"
rm -f "$image"
truncate -s "${image_mib}M" "$image"
mkfs.btrfs -f -L APKARCHY_ROOT -r "$rootfs" "$image"
btrfs check --readonly "$image"
test "$(od -An -tc -j $((0x10040)) -N 8 "$image" | tr -d ' \n')" = "_BHRfS_M"

cat > "$OUTPUT_DIR/arch-rootfs-provenance.txt" <<EOF
distribution=Arch Linux ARM
architecture=aarch64
source=$ROOTFS_URL
signing_fingerprint=$SIGNING_FINGERPRINT
rootfs_size_mib=$used_mib
image_size_mib=$image_mib
filesystem=btrfs
init=/usr/lib/systemd/systemd
default_target=multi-user.target
EOF
sha256sum "$image" > "$OUTPUT_DIR/rootfs.btrfs.sha256"
