# APKarchy — terminal transport design (spike 1)

Date: 2026-12-24  
Base: `feat/android-uml-bootstrap`

## Decision

Start with the UML-native **console-to-host-PTY** path. Do not port DebAI's full guest supervisor/network protocol for the first interactive console.

The pinned UML kernel's `arch/um/configs/arm64_defconfig` already enables:
- `CONFIG_PTY_CHAN=y`
- `CONFIG_TTY_CHAN=y`
- `CONFIG_SSL=y`
- `CONFIG_UNIX98_PTYS=y`

The current UML command already sets `con=null` and `con0=fd:0,fd:1`. Add a specific override:

```text
con1=pts
```

UML channel specificity means `con1` overrides the global `con=null` for console 1. UML's PTY channel allocates a host PTY, announces the slave path in the kernel log, and attaches guest console 1 to its master. The host app can open the announced `/dev/pts/N` slave path to exchange bytes with the guest's tty1/getty. The Arch guest already reports that getty on tty1 starts.

References:
- Linux UML HOWTO, console/serial channel syntax and host PTY attachment: https://www.kernel.org/doc/html/v5.9/virt/uml/user_mode_linux.html
- Pinned kernel's `arch/um/configs/arm64_defconfig`: PTY channel and TTY channel are enabled.
- Pinned kernel's `arch/um/drivers/pty.c`: `pts_open()` allocates the host PTY, obtains `ptsname()`, and announces the device path.
- DebAI-Launcher reference at `06b402588c49eb92d80a82d4ac3ca14d1dd8a5c0`: its larger supervisor protocol creates guest-side PTYs for arbitrary shell jobs. That machinery is not required merely to connect to the existing tty1/getty.

## Why this first

- No kernel rebuild should be required: `PTY_CHAN` and `TTY_CHAN` are already enabled in the pinned ARM64 defconfig.
- No new native helper, FD inheritance mechanism, socket protocol, guest daemon, or supervisor image is required for a first login console.
- The UML process remains owned by `UmlService`; the activity only attaches to the PTY endpoint.
- Kernel boot logs remain redirected to the existing persistent log. The PTY is a separate channel.

## Implementation boundary

The first spike should:
1. Add `con1=pts` to `UmlKernelCommand`.
2. Detect and validate the announced `/dev/pts/N` path for console 1 in the current UML session.
3. Open the PTY only after the guest reaches readiness, using app-private service-owned I/O streams.
4. Expose a narrow service API for byte input and output listeners; do not expose the Android shell or host command execution.
5. Add an Android guest-console screen with output, UTF-8 input, Enter, and Ctrl-C.
6. Close the PTY streams when the guest exits or the service is destroyed. Keep orderly shutdown on the existing hostfs/systemd path.

The first UI iteration is a line-oriented console, not yet a full VT emulator. Full-screen TUI support, ANSI cursor/alternate-screen rendering, reliable terminal resize/SIGWINCH, multiple terminal tabs, and reconnect semantics are follow-up work after the direct PTY path is proven on the S24+.

## Validation gates

- CI: APK compiles and packages correctly without rebuilding UML.
- Device: log identifies console 1's host PTY; app opens it without permission/SELinux errors.
- Device: login prompt/output appears in the APKarchy console screen.
- Device: typed input reaches guest tty1; verify with `id`, `uname -a`, and `cat /etc/os-release`.
- Device: Ctrl-C interrupts a foreground command without killing UML.
- Device: closing/reopening the console screen does not stop the guest; explicit Stop still performs the existing systemd orderly shutdown.
- No claim of full terminal-emulator compatibility until VT/resize/TUI tests pass.
