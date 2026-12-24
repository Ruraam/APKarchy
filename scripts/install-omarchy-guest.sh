#!/usr/bin/env bash
set -Eeuo pipefail

# Install the official Omarchy ARM64 package set into an extracted Arch Linux
# ARM rootfs. APKarchy retains ownership of UML boot and graphics startup.

readonly OMARCHY_TAG="${APKARCHY_OMARCHY_TAG:-v4.6.3}"
readonly OMARCHY_COMMIT="${APKARCHY_OMARCHY_COMMIT:-470ba00c2fc246eaa5903863d9a81c48225687e1}"
readonly OMARCHY_PKGS_COMMIT="${APKARCHY_OMARCHY_PKGS_COMMIT:-20495e57bd9b6cbd6a5121cb0d2dea2bc9a49271}"
readonly ROOTFS="${1:?usage: install-omarchy-guest.sh <extracted-rootfs>}"
readonly KEYRING_BASE="https://raw.githubusercontent.com/omacom/omarchy-pkgs/${OMARCHY_PKGS_COMMIT}/pkgbuilds/omarchy-keyring"
readonly SOURCE_URL="https://github.com/omacom/omarchy.git"

[[ ${EUID} -eq 0 ]] || { echo "Run as root" >&2; exit 1; }
[[ -d "$ROOTFS/usr/bin" && -x "$ROOTFS/usr/bin/pacman" ]] || {
  echo "Not an extracted Arch Linux ARM rootfs: $ROOTFS" >&2
  exit 1
}
command -v curl >/dev/null
command -v git >/dev/null
command -v mount >/dev/null
command -v chroot >/dev/null

work="$(mktemp -d)"
mounted=()
cleanup() {
  local i
  for ((i=${#mounted[@]}-1; i>=0; i--)); do
    umount -R "${mounted[i]}" 2>/dev/null || true
  done
  rm -rf "$work"
}
trap cleanup EXIT

# Pin the official Omarchy source to the commit recorded by its v4.6.3 package.
git clone --quiet --depth 1 --branch "$OMARCHY_TAG" "$SOURCE_URL" "$work/omarchy"
actual_commit="$(git -C "$work/omarchy" rev-parse HEAD)"
[[ "$actual_commit" == "$OMARCHY_COMMIT" ]] || {
  echo "Omarchy source mismatch: expected $OMARCHY_COMMIT, got $actual_commit" >&2
  exit 1
}

# Seed official package-signing keys from the pinned omarchy-pkgs revision.
install -d -m 0755 "$ROOTFS/usr/share/pacman/keyrings"
curl --fail --location --retry 3 "$KEYRING_BASE/omarchy.gpg" \
  --output "$ROOTFS/usr/share/pacman/keyrings/omarchy.gpg"
curl --fail --location --retry 3 "$KEYRING_BASE/omarchy-trusted" \
  --output "$ROOTFS/usr/share/pacman/keyrings/omarchy-trusted"
: > "$ROOTFS/usr/share/pacman/keyrings/omarchy-revoked"
chmod 0644 "$ROOTFS/usr/share/pacman/keyrings/omarchy.gpg" \
  "$ROOTFS/usr/share/pacman/keyrings/omarchy-trusted" \
  "$ROOTFS/usr/share/pacman/keyrings/omarchy-revoked"

# Use Omarchy's own aarch64 stable templates. These select the Omarchy ARM
# mirror plus Arch Linux ARM core/extra/alarm; no x86_64 or multilib packages.
install -m 0644 "$work/omarchy/default/pacman/aarch64/pacman-stable.conf" \
  "$ROOTFS/etc/pacman.conf"
install -D -m 0644 "$work/omarchy/default/pacman/aarch64/mirrorlist-stable" \
  "$ROOTFS/etc/pacman.d/mirrorlist"

# This step runs on a native aarch64 Actions runner. Do not bind /run: that
# would expose the runner's systemd manager to package scriptlets in the chroot.
for fs in proc sys dev; do
  mount --rbind "/$fs" "$ROOTFS/$fs"
  mount --make-rslave "$ROOTFS/$fs"
  mounted+=("$ROOTFS/$fs")
done

run_guest() {
  chroot "$ROOTFS" /usr/bin/env -i \
    HOME=/root TERM=xterm PATH=/usr/local/sbin:/usr/local/bin:/usr/bin:/usr/sbin \
    LANG=C.UTF-8 "$@"
}

run_guest /usr/bin/pacman-key --init
run_guest /usr/bin/pacman-key --populate archlinuxarm omarchy
run_guest /usr/bin/pacman -Syyu --noconfirm

# Install the Omarchy meta-package first. Its declared dependencies pin the
# matching settings package and bring in the real Hyprland/Quickshell session.
run_guest /usr/bin/pacman -S --needed --noconfirm omarchy

# Let Omarchy compute the complete generic ARM64 package set. This applies
# upstream's x86_64-only exclusions and aarch64 additions instead of keeping a
# stale package list in APKarchy.
package_list="$(run_guest /usr/bin/env OMARCHY_PATH=/usr/share/omarchy \
  PATH=/usr/share/omarchy/bin:/usr/bin /usr/bin/omarchy-pkg-defaults aarch64)"
[[ -n "$package_list" ]] || { echo "Omarchy returned an empty aarch64 package set" >&2; exit 1; }
mapfile -t packages <<<"$package_list"
run_guest /usr/bin/pacman -S --needed --noconfirm -- "${packages[@]}"

# Verify the core desktop before packing. Do not change APKarchy's multi-user
# default target: G2 owns the first graphical boot and Android display transport.
for package in omarchy omarchy-settings hyprland quickshell uwsm; do
  run_guest /usr/bin/pacman -Q "$package" >/dev/null
done
run_guest /usr/bin/test -s /usr/share/omarchy/version

install -d -m 0755 "$ROOTFS/usr/share/apkarchy"
cat > "$ROOTFS/usr/share/apkarchy/omarchy-provenance.txt" <<PROVENANCE
omarchy_tag=$OMARCHY_TAG
omarchy_commit=$OMARCHY_COMMIT
omarchy_packages_keyring_commit=$OMARCHY_PKGS_COMMIT
architecture=aarch64
channel=stable
source=$SOURCE_URL
package_repository=https://pkgs.omarchy.org/stable/aarch64
boot_owner=APKarchy-UML
rootfs=Arch-Linux-ARM64-Btrfs
PROVENANCE
chmod 0644 "$ROOTFS/usr/share/apkarchy/omarchy-provenance.txt"

printf 'APKARCHY_OMARCHY_INSTALLED=%s\n' "$OMARCHY_TAG"
printf 'APKARCHY_OMARCHY_COMMIT=%s\n' "$OMARCHY_COMMIT"
printf 'APKARCHY_OMARCHY_PACKAGE_COUNT=%s\n' "${#packages[@]}"
