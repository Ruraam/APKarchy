#!/usr/bin/env bash
set -Eeuo pipefail

readonly ROOTFS_URL="${APKARCHY_ARCH_ROOTFS_URL:-http://os.archlinuxarm.org/os/ArchLinuxARM-aarch64-latest.tar.gz}"
readonly ROOTFS_SIG_URL="${ROOTFS_URL}.sig"
readonly SIGNING_FINGERPRINT="68B3537F39A313B3E574D06777193F152BDBE6A6"
readonly DEBAI_SOURCE_COMMIT="dbde5f2197716c35aaef3b2b83bd1284fe17c20b"
readonly OUTPUT_DIR="${APKARCHY_GUEST_OUTPUT_DIR:-guest}"
readonly IMAGE_NAME="rootfs.btrfs"

command -v curl >/dev/null
command -v gpg >/dev/null
command -v bsdtar >/dev/null
command -v btrfs >/dev/null
command -v mkfs.btrfs >/dev/null

work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
mkdir -p "$OUTPUT_DIR"

archive="$work/ArchLinuxARM-aarch64-latest.tar.gz"
signature="$work/ArchLinuxARM-aarch64-latest.tar.gz.sig"
key="$work/archlinuxarm-signing-key.asc"

curl --proto '=http' --proto-redir '=http' --fail --location --retry 4 --retry-all-errors "$ROOTFS_URL" --output "$archive"
curl --proto '=http' --proto-redir '=http' --fail --location --retry 4 --retry-all-errors "$ROOTFS_SIG_URL" --output "$signature"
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

archive_sha256="$(sha256sum "$archive" | awk '{print $1}')"
signature_sha256="$(sha256sum "$signature" | awk '{print $1}')"

rootfs="$work/rootfs"
mkdir -p "$rootfs"
sudo bsdtar -xpf "$archive" -C "$rootfs"
# The verified archive hashes are recorded above; discard the large source payload
# before pacman installs the Omarchy desktop into the extracted rootfs.
rm -f "$archive" "$signature" "$key"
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

# Install the pinned DebAI guest agent into the rootfs. The APK contains the
# host vhost backend; this guest-side process services guest Wayland clients
# and the versioned slot-release ioctl protocol.
debai_source="$work/debai-wl"
mkdir -p "$debai_source" "$rootfs/usr/share/apkarchy"
curl --fail --location --retry 3 \
  "https://raw.githubusercontent.com/Ruraam/DebAI-Launcher/$DEBAI_SOURCE_COMMIT/guest/debai-wl/agent.c" \
  --output "$debai_source/agent.c"
curl --fail --location --retry 3 \
  "https://raw.githubusercontent.com/Ruraam/DebAI-Launcher/$DEBAI_SOURCE_COMMIT/guest/debai-wl/debai_wl.h" \
  --output "$debai_source/debai_wl.h"
curl --fail --location --retry 3 \
  "https://raw.githubusercontent.com/Ruraam/DebAI-Launcher/$DEBAI_SOURCE_COMMIT/guest/debai-wl/g2-keymap.xkb" \
  --output "$rootfs/usr/share/apkarchy/g2-keymap.xkb"
grep -Fq 'DEBAI_WL_VERSION 2' "$debai_source/debai_wl.h"
gcc -O2 -Wall -Wextra -static -I "$debai_source" \
  -o "$rootfs/usr/local/lib/apkarchy/debai-wl-agent" "$debai_source/agent.c"
chmod 0755 "$rootfs/usr/local/lib/apkarchy/debai-wl-agent"
readelf -h "$rootfs/usr/local/lib/apkarchy/debai-wl-agent" | grep -q 'Machine:.*AArch64'
readelf -d "$rootfs/usr/local/lib/apkarchy/debai-wl-agent" 2>&1 | grep -q 'There is no dynamic section'
sha256sum "$rootfs/usr/local/lib/apkarchy/debai-wl-agent" \
  > "$rootfs/usr/share/apkarchy/debai-wl-agent.sha256"
cat > "$rootfs/usr/share/apkarchy/debai-agent-provenance.txt" <<DEBAI
source=Ruraam/DebAI-Launcher
commit=$DEBAI_SOURCE_COMMIT
abi=2
binary_sha256=$(awk '{print $1}' "$rootfs/usr/share/apkarchy/debai-wl-agent.sha256")
DEBAI

cat > "$rootfs/etc/systemd/system/apkarchy-debai-agent.service" <<'UNIT'
[Unit]
Description=APKarchy DebAI Wayland guest agent
Requires=apkarchy-ready.service
After=apkarchy-ready.service

[Service]
Type=simple
RuntimeDirectory=apkarchy
RuntimeDirectoryMode=0777
UMask=0000
ExecStartPre=/bin/sh -c 'i=0; while [ ! -c /dev/debai-wl ]; do i=$((i+1)); [ "$i" -lt 100 ] || exit 1; sleep 0.1; done'
ExecStart=/bin/sh -c 'touch /mnt/apkarchy-hostfs/apkarchy-debai-agent-launch-attempted; exec /usr/local/lib/apkarchy/debai-wl-agent /run/apkarchy/wayland-0 - /usr/share/apkarchy/g2-keymap.xkb'
Restart=on-failure
RestartSec=1

[Install]
WantedBy=multi-user.target
UNIT
ln -sfn ../apkarchy-debai-agent.service \
  "$rootfs/etc/systemd/system/multi-user.target.wants/apkarchy-debai-agent.service"

mkdir -p "$rootfs/etc/profile.d"
cat > "$rootfs/etc/profile.d/apkarchy-wayland.sh" <<'PROFILE'
# Absolute socket path exported for guest Wayland clients.
export WAYLAND_DISPLAY=/run/apkarchy/wayland-0
PROFILE
chmod 0644 "$rootfs/etc/profile.d/apkarchy-wayland.sh"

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

# Integrate the pinned official Omarchy ARM64 package set into this Arch rootfs.
# The installer keeps APKarchy's UML init, hostfs services and multi-user target.
bash scripts/install-omarchy-guest.sh "$rootfs"

# Pacman package archives are build-time inputs, not runtime dependencies.
# Keep the installed package database and sync metadata, but discard downloaded
# archives so the immutable guest release does not carry a second copy of every
# installed package. Record the impact for CI diagnostics.
pacman_cache="$rootfs/var/cache/pacman/pkg"
if [[ -d "$pacman_cache" ]]; then
  cache_before_mib="$(du -sm "$pacman_cache" | awk '{print $1}')"
  find "$pacman_cache" -mindepth 1 -maxdepth 1 -type f -delete
  cache_after_mib="$(du -sm "$pacman_cache" | awk '{print $1}')"
  printf 'APKARCHY_PACMAN_CACHE_MIB_BEFORE=%s\n' "$cache_before_mib"
  printf 'APKARCHY_PACMAN_CACHE_MIB_AFTER=%s\n' "$cache_after_mib"
fi

# Keep the initial guest small and independent of board-specific daemons.
rm -f "$rootfs/etc/systemd/system/multi-user.target.wants/sshd.service" \
      "$rootfs/etc/systemd/system/multi-user.target.wants/haveged.service"

# Capture a reproducible package and filesystem audit before image creation.
# This is diagnostic only: no package is removed based on orphan status or size.
audit="$OUTPUT_DIR/package-audit.txt"
{
  printf 'omarchy_tag=%s\n' "${APKARCHY_OMARCHY_TAG:-v4.6.3}"
  printf '\n== Installed packages (pacman -Q) ==\n'
  chroot "$rootfs" /usr/bin/pacman -Q
  printf '\n== Orphan packages (pacman -Qdt; review only) ==\n'
  chroot "$rootfs" /usr/bin/pacman -Qdt || true
  printf '\n== Explicitly installed packages (pacman -Qe) ==\n'
  chroot "$rootfs" /usr/bin/pacman -Qe
  printf '\n== Installed package metadata and sizes (pacman -Qi) ==\n'
  while read -r package _; do
    chroot "$rootfs" /usr/bin/pacman -Qi "$package"
  done < <(chroot "$rootfs" /usr/bin/pacman -Q)
  printf '\n== Rootfs directory sizes ==\n'
  du -x -h -d 2 "$rootfs" 2>/dev/null | sort -h
  printf '\n== Largest regular files (top 150) ==\n'
  find "$rootfs" -xdev -type f -printf '%s\t%p\n' |
    sort -nr > "$work/largest-files.txt"
  head -n 150 "$work/largest-files.txt"
} > "$audit"
printf 'APKARCHY_PACKAGE_AUDIT=%s\n' "$audit"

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
archive_sha256=$archive_sha256
signature_sha256=$signature_sha256
rootfs_size_mib=$used_mib
image_size_mib=$image_mib
filesystem=btrfs
init=/usr/lib/systemd/systemd
default_target=multi-user.target
EOF
sha256sum "$image" > "$OUTPUT_DIR/rootfs.btrfs.sha256"
chmod 0755 "$OUTPUT_DIR"
chmod 0644 "$image" "$OUTPUT_DIR/arch-rootfs-provenance.txt" "$OUTPUT_DIR/rootfs.btrfs.sha256" "$debai_source/debai_wl.h"
gcc -O2 -Wall -Wextra -static -I "$debai_source" \
  -o "$rootfs/usr/local/lib/apkarchy/debai-wl-agent" "$debai_source/agent.c"
chmod 0755 "$rootfs/usr/local/lib/apkarchy/debai-wl-agent"
sha256sum "$rootfs/usr/local/lib/apkarchy/debai-wl-agent" \
  > "$rootfs/usr/share/apkarchy/debai-wl-agent.sha256"
cat > "$rootfs/usr/share/apkarchy/debai-agent-provenance.txt" <<DEBAI
source=Ruraam/DebAI-Launcher
commit=$DEBAI_SOURCE_COMMIT
abi=2
binary_sha256=$(awk '{print $1}' "$rootfs/usr/share/apkarchy/debai-wl-agent.sha256")
DEBAI

cat > "$rootfs/etc/systemd/system/apkarchy-debai-agent.service" <<'UNIT'
[Unit]
Description=APKarchy DebAI Wayland guest agent
ConditionKernelCommandLine=virtio_uml.device=*
Requires=apkarchy-ready.service
After=apkarchy-ready.service systemd-udev-settle.service
Wants=systemd-udev-settle.service

[Service]
Type=simple
RuntimeDirectory=apkarchy
RuntimeDirectoryMode=0777
UMask=0000
ExecStartPre=/bin/sh -c 'i=0; while [ ! -c /dev/debai-wl ]; do i=$((i+1)); [ "$i" -lt 100 ] || exit 1; sleep 0.1; done'
ExecStart=/bin/sh -c 'touch /mnt/apkarchy-hostfs/apkarchy-debai-agent-launch-attempted; exec /usr/local/lib/apkarchy/debai-wl-agent /run/apkarchy/wayland-0 - /usr/share/apkarchy/g2-keymap.xkb'
Restart=on-failure
RestartSec=1

[Install]
WantedBy=multi-user.target
UNIT
ln -sfn ../apkarchy-debai-agent.service \
  "$rootfs/etc/systemd/system/multi-user.target.wants/apkarchy-debai-agent.service"

cat > "$rootfs/etc/profile.d/apkarchy-wayland.sh" <<'PROFILE'
# Set when the APKarchy DebAI guest Wayland endpoint is available.
if [ -d /run/apkarchy ]; then
  export XDG_RUNTIME_DIR=/run/apkarchy
  export WAYLAND_DISPLAY=/run/apkarchy/wayland-0
fi
PROFILE
chmod 0644 "$rootfs/etc/profile.d/apkarchy-wayland.sh"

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

# Integrate the pinned official Omarchy ARM64 package set into this Arch rootfs.
# The installer keeps APKarchy's UML init, hostfs services and multi-user target.
bash scripts/install-omarchy-guest.sh "$rootfs"

# Pacman package archives are build-time inputs, not runtime dependencies.
# Keep the installed package database and sync metadata, but discard downloaded
# archives so the immutable guest release does not carry a second copy of every
# installed package. Record the impact for CI diagnostics.
pacman_cache="$rootfs/var/cache/pacman/pkg"
if [[ -d "$pacman_cache" ]]; then
  cache_before_mib="$(du -sm "$pacman_cache" | awk '{print $1}')"
  find "$pacman_cache" -mindepth 1 -maxdepth 1 -type f -delete
  cache_after_mib="$(du -sm "$pacman_cache" | awk '{print $1}')"
  printf 'APKARCHY_PACMAN_CACHE_MIB_BEFORE=%s\n' "$cache_before_mib"
  printf 'APKARCHY_PACMAN_CACHE_MIB_AFTER=%s\n' "$cache_after_mib"
fi

# Keep the initial guest small and independent of board-specific daemons.
rm -f "$rootfs/etc/systemd/system/multi-user.target.wants/sshd.service" \
      "$rootfs/etc/systemd/system/multi-user.target.wants/haveged.service"

# Capture a reproducible package and filesystem audit before image creation.
# This is diagnostic only: no package is removed based on orphan status or size.
audit="$OUTPUT_DIR/package-audit.txt"
{
  printf 'omarchy_tag=%s\n' "${APKARCHY_OMARCHY_TAG:-v4.6.3}"
  printf '\n== Installed packages (pacman -Q) ==\n'
  chroot "$rootfs" /usr/bin/pacman -Q
  printf '\n== Orphan packages (pacman -Qdt; review only) ==\n'
  chroot "$rootfs" /usr/bin/pacman -Qdt || true
  printf '\n== Explicitly installed packages (pacman -Qe) ==\n'
  chroot "$rootfs" /usr/bin/pacman -Qe
  printf '\n== Installed package metadata and sizes (pacman -Qi) ==\n'
  while read -r package _; do
    chroot "$rootfs" /usr/bin/pacman -Qi "$package"
  done < <(chroot "$rootfs" /usr/bin/pacman -Q)
  printf '\n== Rootfs directory sizes ==\n'
  du -x -h -d 2 "$rootfs" 2>/dev/null | sort -h
  printf '\n== Largest regular files (top 150) ==\n'
  find "$rootfs" -xdev -type f -printf '%s\t%p\n' |
    sort -nr > "$work/largest-files.txt"
  head -n 150 "$work/largest-files.txt"
} > "$audit"
printf 'APKARCHY_PACKAGE_AUDIT=%s\n' "$audit"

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
archive_sha256=$archive_sha256
signature_sha256=$signature_sha256
rootfs_size_mib=$used_mib
image_size_mib=$image_mib
filesystem=btrfs
init=/usr/lib/systemd/systemd
default_target=multi-user.target
EOF
sha256sum "$image" > "$OUTPUT_DIR/rootfs.btrfs.sha256"
chmod 0755 "$OUTPUT_DIR"
chmod 0644 "$image" "$OUTPUT_DIR/arch-rootfs-provenance.txt" "$OUTPUT_DIR/rootfs.btrfs.sha256"