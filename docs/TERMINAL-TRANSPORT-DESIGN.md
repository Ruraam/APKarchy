# APKarchy — terminal transport design

Date: 2026-12-25
Base: `feat/g2-virtio-debai`

## Decision

Use UML console 1 / guest tty1 over the Android `Process` stdin/stdout pipes. Do not allocate a host PTY and do not attempt to open `/dev/pts/N` from the Android application.

The UML command keeps:

```text
con=null
con1=fd:0,fd:1
```

It must not add `con1=pts`, `con2=pts`, or any other PTY-backed console.

## Host implementation

- `ProcessBuilder` leaves stdout connected to a pipe and merges stderr into it.
- `UmlService` reads `Process.getInputStream()`, mirrors the bytes to the persistent UML log, and publishes decoded output to terminal listeners.
- Terminal input is written to `Process.getOutputStream()`, which is UML console 0 stdin.
- The service owns both streams and closes them when the UML process exits or the service is destroyed.
- The log mirror and APKarchy diagnostic lines share a lock so concurrent writes cannot corrupt the file.
- No PTY path parsing, host `/dev/pts` open, or PTY-not-found timeout is part of the runtime.

## Separation from G2

The terminal pipe is only the interactive UML console. It is not the DebAI agent control channel. G2 agent control remains the dedicated VirtIO/vhost-user protocol and must never depend on stdin, stdout, or a PTY.

## Validation gates

- CI: UML command contract tests prove that console 0 uses `fd:0,fd:1` and no PTY channel is configured.
- CI: Android unit tests and APK build pass.
- Device: terminal output is received through the process pipe; input reaches the guest console.
- Device: the UML log contains no `APKARCHY_TERMINAL_PTY_NOT_FOUND`, `APKARCHY_TERMINAL_OPEN_RETRY`, or PTY-open failures.
- Device: orderly shutdown closes the pipe without a read/write error.
- This console transport is not the graphical transport and does not qualify G2 frame exchange or Omarchy graphical startup.
