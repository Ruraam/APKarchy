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

## Interactive guest console — first implementation

- UML command now assigns `con1=pts` while keeping the boot/log console on `con0=fd:0,fd:1`.
- The pinned ARM64 defconfig already enables `CONFIG_PTY_CHAN` and `CONFIG_TTY_CHAN`; this console transport does not require a kernel rebuild.
- `UmlService` detects the announced host PTY for UML console 1, opens it, and exposes UTF-8 input/output through a local binder API.
- `TerminalActivity` provides a line-oriented guest console with command input and Ctrl+C. The service remains the owner of the UML process.
- Architecture and validation gates: [TERMINAL-TRANSPORT-DESIGN.md](TERMINAL-TRANSPORT-DESIGN.md).
- The installed S24+ build passes `con1=pts` in the actual `APKARCHY_CMD` line.
- The current Java connector waits for the UML announcement and then attempts to open the announced `/dev/pts/N` path. Hardware testing returned `ENOENT`; no PTY allocation announcement was found in the user's inspected logs.
- Diagnostic instrumentation now records whether console 1 was announced, whether tty1 getty started, and whether UML reported failures opening `/dev/ptmx`, granting or unlocking the PTY. It also copies matching kernel evidence into explicit `APKARCHY_TERMINAL_DIAG_*` log markers after the 60-second wait.
- This is diagnostic-only: no UML kernel rebuild, rootfs change, or change to the validated boot configuration.

**Not yet qualified on hardware:** PTY allocation, path access, login prompt delivery, guest input/output, Ctrl+C, and console detach/reopen. This first UI is not a full VT emulator; full-screen TUI rendering and reliable terminal resize/SIGWINCH are deferred.

## Other qualification boundaries

- A clean-install / cleared-app-data first-launch rootfs download test on physical hardware.
- Wayland, Hyprland, Omarchy, graphical acceleration, and long-duration stability.
- Formal security validation beyond the observed UML seccomp boot indicators.
