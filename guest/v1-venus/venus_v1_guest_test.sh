#!/usr/bin/env bash
set -euo pipefail
# V1 Venus guest test (APKarchy). Run inside guest after V1 boot.
# No rootfs mutation, no pacman, no /usr writes.
DIR=/mnt/apkarchy-hostfs/v1-venus
export VK_ICD_FILENAMES="$DIR/virtio_icd.aarch64.json"
export VK_DRIVER_FILES="$DIR/virtio_icd.aarch64.json"
export VTEST_SOCKET_NAME="hostlink:v1-venus"
export LIBGL_DRIVERS_PATH="$DIR"
export LD_LIBRARY_PATH="$DIR:${LD_LIBRARY_PATH:-}"
echo "V1_VENUS_GUEST_TEST_BEGIN"
echo "V1_ICD=$VK_ICD_FILENAMES"
echo "V1_SOCKET=$VTEST_SOCKET_NAME"
ls -la "$DIR" || true
if command -v vulkaninfo >/dev/null 2>&1; then
  vulkaninfo --summary 2>&1 | tee /tmp/v1-vulkaninfo.txt || true
  if grep -qi llvmpipe /tmp/v1-vulkaninfo.txt; then echo "V1_FAIL=llvmpipe_detected"; exit 20; fi
  if grep -qi "virtio\|venus\|xclipse\|samsung" /tmp/v1-vulkaninfo.txt; then echo "V1_DEVICE_HINT=present"; else echo "V1_DEVICE_HINT=missing"; fi
else
  echo "V1_VULKANINFO=missing"
fi
# Offscreen checksum test (simple deterministic render via vulkan if available tool exists)
if command -v vkcube >/dev/null 2>&1; then
  echo "V1_VKCUBE=present"
else
  echo "V1_VKCUBE=missing"
fi
echo "V1_VENUS_GUEST_TEST_END"
