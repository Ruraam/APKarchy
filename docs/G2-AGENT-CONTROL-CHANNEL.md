# G2 — DebAI agent control channel

Date: 2026-12-25
Branch: `feat/g2-virtio-debai`

## Decision

Use a **second UML PTY channel** for the DebAI agent command stream. Keep:
- `con1=pts` for the interactive guest console (tty1);
- `con2=pts` for the agent control stream (guest tty2);
- `con0=fd:0,fd:1` for UML boot diagnostics.

K5 now requests `con2=pts`; K3 does not. This is a command-line reservation only. It does not start the agent, open the host PTY, or activate K5 in `UmlService`.

## PTY versus hostfs FIFO

A hostfs FIFO would avoid another UML console, but its end-to-end semantics are not yet qualified for this Android/Bionic hostfs build: FIFO creation, guest inode exposure, blocking open behavior, reconnect behavior, and cleanup would all need device-level tests. The existing terminal transport already establishes a UML-native PTY allocation and host-side PTY discovery pattern. A second PTY therefore reuses a known UML mechanism while isolating the command stream from the user terminal.

The agent's pinned source reads newline-delimited commands from stdin using `poll()` and `fgets()`. Its existing command grammar includes `release <slot>`, `type`, `key`, `motion`, `button`, and `axis`. No new guest protocol is required.

## Guest-side attachment contract

The guest service must attach the agent's stdin to the guest device corresponding to UML console 2 (expected `/dev/tty2`), not to tty1 and not to the systemd journal. The implementation must:
- start only after `apkarchy-ready.service` has mounted the confined hostfs directory;
- launch the pinned, verified agent binary from the app-private hostfs payload;
- use a dedicated tty2 service endpoint with no getty competing for it;
- keep stdout/stderr separate from the command stream;
- stop the agent before tearing down the UML process.

The tty2 device mapping is a test gate, not an assumption to report as validated. Confirm the guest device and host PTY announcement on the pinned K5 kernel before enabling the unit.

## Host-side attachment contract

The Android service must discover the console-2 PTY path from the current UML session log, never from a stale previous session. It must:
- match the console-2 announcement only;
- validate the path is under `/dev/pts/` and has a numeric basename;
- open it only after the current K5 process has announced the PTY;
- serialize writes and append exactly one newline per command;
- bound command length and reject embedded CR/LF/NUL;
- fail closed if the PTY disappears or the owning UML process exits;
- close the descriptor during every stop/error path.

The existing console-1 connector must remain unchanged and must not consume console-2 announcements.

## Release ordering

A frame slot remains leased until the Android Surface copy has completed. Only then may the frame close path emit `release <slot>` through this dedicated control PTY. The release writer must not run while holding memory-map locks. A failed write is a transport failure: do not silently mark the slot as returned.

## Gates

1. Unit tests: K5 includes `con2=pts`; K3 excludes it; `con1=pts` remains present in both.
2. Guest-image build: install a tty2-bound agent unit and verify it has no getty conflict.
3. K5 boot: observe a fresh console-2 PTY announcement and confirm guest tty2 is attached to the agent stdin.
4. Host PTY: send a harmless diagnostic command and verify the agent receives it without appearing in the tty1 shell.
5. Slot lifecycle: verify a slot is released exactly once after presentation and never before buffer consumption completes.
6. Stop/error: close the PTY, stop the agent, then stop UML; verify no orphan process or stale PTY state.

No Hyprland/Omarchy graphical session may start as part of these channel tests. K3 remains the runtime default. No S24+ validation is claimed by this design change.
