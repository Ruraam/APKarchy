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
resolver_touched=0
resolver_had_original=0
resolver_target="$ROOTFS/etc/resolv.conf"
resolver_backup="$work/resolv.conf.original"
cleanup() {
  local i
  for ((i=${#mounted[@]}-1; i>=0; i--)); do
    umount "${mounted[i]}" 2>/dev/null || umount -l "${mounted[i]}" 2>/dev/null || true
  done
  if (( resolver_touched )); then
    rm -f "$resolver_target"
    if (( resolver_had_original )); then
      cp -a "$resolver_backup" "$resolver_target"
    fi
  fi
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
# These files are a bootstrap source for pacman-key; the official
# omarchy-keyring package owns them in the final installed rootfs.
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

# pacman is operating on a directory-backed chroot, not a mounted guest disk.
# Its mount-point space check and unprivileged cache staging are invalid here;
# disable them only for this build transaction, then restore the official file.
sed -i -e '/^[[:space:]]*CheckSpace[[:space:]]*$/d' \
       -e '/^[[:space:]]*DownloadUser[[:space:]]*=/d' \
  "$ROOTFS/etc/pacman.conf"

# The extracted Arch rootfs may point resolv.conf into /run/systemd, which is
# deliberately not mounted in the chroot. Temporarily copy the runner's resolver
# configuration and restore the rootfs's original file or symlink on exit.
if [[ -e "$resolver_target" || -L "$resolver_target" ]]; then
  cp -a "$resolver_target" "$resolver_backup"
  resolver_had_original=1
fi
cp -L /etc/resolv.conf "$work/resolv.conf.host"
install -m 0644 "$work/resolv.conf.host" "$resolver_target"
resolver_touched=1

# Native aarch64 chroot. Bind only the top-level kernel interfaces; recursive
# /dev mounts would carry nested mqueue/pts mounts into the temporary rootfs.
# Never bind /run, which would expose the runner's systemd manager.
for fs in proc sys dev; do
  mount --bind "/$fs" "$ROOTFS/$fs"
  mounted+=("$ROOTFS/$fs")
done

run_guest() {
  chroot "$ROOTFS" /usr/bin/env -i \
    HOME=/root TERM=xterm PATH=/usr/local/sbin:/usr/local/bin:/usr/bin:/usr/sbin \
    LANG=C.UTF-8 "$@"
}

run_guest /usr/bin/pacman-key --init
run_guest /usr/bin/pacman-key --populate archlinuxarm omarchy

# pacman-key has imported the Omarchy trust material into its local GnuPG
# keyring. Remove the bootstrap copies now so pacman can install the official
# omarchy-keyring package, which owns these exact paths, without file conflicts.
rm -f "$ROOTFS/usr/share/pacman/keyrings/omarchy.gpg" \
      "$ROOTFS/usr/share/pacman/keyrings/omarchy-trusted" \
      "$ROOTFS/usr/share/pacman/keyrings/omarchy-revoked"

# The UML kernel is supplied by APKarchy's Android native library, not by the
# guest distribution. Remove Arch's board kernel before the full system update.
if run_guest /usr/bin/pacman -Qq linux-aarch64 >/dev/null 2>&1; then
  run_guest /usr/bin/pacman -R --noconfirm linux-aarch64
fi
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

# Omarchy's meta-package can install maplemono-nf-cn, while the official
# aarch64 defaults select maplemono-nf-cn-basic. They declare a package
# conflict, so replace the meta-package's variant explicitly before the
# non-interactive bulk transaction instead of relying on pacman's default N.
if printf '%s\n' "${packages[@]}" | grep -Fxq maplemono-nf-cn-basic; then
  if run_guest /usr/bin/pacman -Qq maplemono-nf-cn >/dev/null 2>&1; then
    run_guest /usr/bin/pacman -Rdd --noconfirm maplemono-nf-cn
  fi
fi

# Arch Linux ARM may provide vi through ex-vi-compat, while Omarchy's
# computed package set explicitly requests the full vi package. Replace the
# compatibility provider before the non-interactive transaction.
if printf '%s\n' "${packages[@]}" | grep -Fxq vi; then
  if run_guest /usr/bin/pacman -Qq ex-vi-compat >/dev/null 2>&1; then
    run_guest /usr/bin/pacman -R --noconfirm ex-vi-compat
  fi
fi

run_guest /usr/bin/pacman -S --needed --noconfirm -- "${packages[@]}"

# Verify the core desktop before packing. Do not change APKarchy's multi-user
# default target: G2 owns the first graphical boot and Android display transport.
for package in omarchy omarchy-settings hyprland quickshell uwsm; do
  run_guest /usr/bin/pacman -Q "$package" >/dev/null
done
run_guest /usr/bin/test -s /usr/share/omarchy/version

# Restore Omarchy's unmodified ARM64 stable pacman configuration for runtime.
install -m 0644 "$work/omarchy/default/pacman/aarch64/pacman-stable.conf" \
  "$ROOTFS/etc/pacman.conf"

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
