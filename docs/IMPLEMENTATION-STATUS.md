# APKarchy — implementation status

## Runtime baseline

**Validated on physical Samsung Galaxy S24+ (SM-S926B, Android 16):**
- Android-native application process launches the ARM64 UML kernel and boots Arch Linux ARM64.
- Guest root filesystem is Btrfs and mounted read-write; ext4 and PRoot are not runtime fallbacks.
- systemd 261.2-1-arch is PID 1; the guest reaches systemd readiness.
- 4 guest CPUs and approximately 512 MiB guest memory are observed.
- UML seccomp userspace mode is reported by the kernel; no PTRACE fallback is observed in the validated session.
- The guest remains running in the background for at least five minutes in the observed test.
- Host stop request is relayed through hostfs; systemd unmounts filesystems and powers off; UML exits with status 0.

Full evidence: [RUNTIME-BOOT-02-REPORT.md](RUNTIME-BOOT-02-REPORT.md).

## Build and release separation

- Arch ARM64 Btrfs root image is built and published independently in GitHub Release `arch-rootfs-51654181280`.
- The app pins the guest release tag and compressed-image SHA-256, downloads it into app-private storage on first use, verifies the compressed digest, decompresses it, and validates the Btrfs superblock.
- UML kernel and stub are published separately in Release `uml-kernel-k3-v1`.
- Android APK CI downloads and checksum-verifies the precompiled UML binaries; it does not compile the kernel or bundle the Arch guest image.
- Successful workflow evidence: UML kernel run `51655835407`; Android APK run `51657202827`.

## Not yet qualified

- A clean-install / cleared-app-data first-launch rootfs download test on physical hardware.
- A true interactive Android terminal attached to a guest TTY.
- Wayland, Hyprland, Omarchy, graphical acceleration, and long-duration stability.
- Formal security validation beyond the observed UML seccomp boot indicators.

## Next implementation target

Design and implement the bidirectional Android-host-to-guest terminal transport. The current UML invocation uses `con0=fd:0,fd:1` while stdout/stderr are redirected to the persistent log; the current UI is a log viewer, not a terminal. Investigate PTY/FD attachment and UML mconsole before choosing the transport. Preserve the service as the single owner of the UML process and ensure terminal input is delivered to the guest TTY, not to an Android shell.
