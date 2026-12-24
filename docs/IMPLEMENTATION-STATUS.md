# APKarchy implementation bootstrap

Status: initial Android application skeleton, not yet built or runtime-qualified.

## Reused technical baseline

- UML Android implementation and NDK build workflow are in
  `Ruraam/DebAI-Launcher`, branch `feat/linux-runtime-experimental`.
- The later S1 branch contains the Android-side UML runtime, kernel command
  construction, probe UI and instrumentation test.
- UML source is pinned in the existing workflow to
  `zalexdev/linux-um-arm64@32e5e10b81d8882bdaf77b71e4106a941840c750`.
- APKarchy must remain independent of OmaLauncher and DebAI Launcher.
- Andromarchy remains an architectural reference only; no code is copied.

## First APK skeleton

- Standalone Android application, Java Activity and foreground service.
- Native UML payload is expected under Android's extracted native library
  directory: `libuml.so` and `libumlstub.so`.
- Guest image path is private app storage:
  `files/guest/rootfs.btrfs`.
- The service checks the Btrfs superblock magic before launch. It refuses
  ext4 and does not fall back to PRoot.
- The service launches UML as an Android app process and writes output to
  `files/logs/uml.log`.

## Explicitly not claimed

- This skeleton has not yet been compiled.
- No native UML binaries are bundled in this commit.
- No guest image is bundled.
- No UML process or guest boot is claimed.
- Btrfs, initramfs, kernel 16K, SELinux, seccomp, process lifecycle and
  Android foreground-service behavior still require device qualification.
