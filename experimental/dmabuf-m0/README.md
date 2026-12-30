# DMA-BUF M0 receiver

Standalone Android/Linux receiver for the M0 gate. It is not a vhost-user
backend and is not wired into APKarchy startup or DebAI-WL.

## Contract

Listen on one filesystem AF_UNIX/SOCK_SEQPACKET socket. The sender sends
one fixed-size packet (layout in receiver.c) and exactly one SCM_RIGHTS FD.
The packet contains the sender fstat tuple (st_dev, st_ino, st_size), a
page-aligned offset and mapping length.

The receiver checks FD count, fstat identity, bounds, mmap(MAP_SHARED) and
DMA_BUF_IOCTL_SYNC START/END READ. Failures report errno. No backing
substitution is implemented. Keep the AHB, Vulkan allocation and exported
DMA-BUF alive until the receiver exits.

## Build with NDK r27c

    "$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android29-clang" -std=c11 -O2 -Wall -Wextra -Werror -fPIE -pie receiver.c -o dmabuf-m0-receiver

## Limits

This only probes host-side CPU mapping. It does not prove UML guest mapping,
virtio-gpu integration, or zero-copy. Some exporters may reject mmap or
DMA_BUF_IOCTL_SYNC; report UNKNOWN/UNSUPPORTED and stop. No memfd, SHM,
staging or shadow fallback is allowed.

The receiver samples the first and last mapped bytes. A sender and Vulkan
cross-check remain separate work. No APKarchy product integration, kernel
or rootfs change, CI workflow, device deployment, merge or release.
