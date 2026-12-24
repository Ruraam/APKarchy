# APKarchy Android UML bootstrap

## Current implementation

- Standalone Android app with a dedicated foreground service.
- Android-native UML kernel and stub are built from the pinned source
  `zalexdev/linux-um-arm64@32e5e10b81d8882bdaf77b71e4106a941840c750`.
- K3 patch/build recipe is reused from
  `Ruraam/DebAI-Launcher@06b402588c49eb92d80a82d4ac3ca14d1dd8a5c0`.
- The build explicitly enables the ARM64 16 KiB UML guest page size and Btrfs.
- CI creates a minimal ARM64 BusyBox guest image formatted as Btrfs. No ext4
  root image or PRoot fallback is part of APKarchy.
- The APK embeds `libuml.so`, `libumlstub.so`, and the Btrfs guest image.
- The service copies the guest image into private app storage on first launch,
  checks the Btrfs superblock, and starts the UML kernel as an Android app
  process. Logs are written to the app-private `files/logs/uml.log`.

## Qualification boundaries

The workflow must pass before an APK artifact is claimed. APK compilation does
not prove Android device execution. Device qualification must separately prove:
1. Android loads and executes the embedded UML ET_EXEC binary.
2. UML creates its host-side stub processes.
3. The 16 KiB guest kernel starts.
4. The Btrfs root image mounts and `/init` emits `APKARCHY_GUEST_INIT_OK`.
5. The guest shell remains usable and stops cleanly.

No device installation or guest boot is claimed by this source change.
