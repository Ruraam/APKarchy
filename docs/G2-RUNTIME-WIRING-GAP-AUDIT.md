# G2 runtime wiring gap audit

Date: 2026-12-25
Branch: `feat/g2-virtio-debai`
Audited head: `f95b9da50c0c2474adda891bb038bed1d4f42573`

## Result

G2's build and isolated components are CI-green, but there is no end-to-end K5 runtime path. Do not describe the transport as integrated or qualified, and do not enable Hyprland/Omarchy.

K3 remains the only runtime path in `UmlService`.

## Verified source findings

1. **UML selection remains K3.** `UmlService.startGuest()` constructs `UmlKernelCommand.Config` with `KERNEL_K3, null`. It never selects K5 or supplies the vhost-user socket.
2. **The backend is not lifecycle-owned.** `DebaiVhostBackend` is a standalone process/socket owner. No service field starts it before UML, stops it after UML, or coordinates failure between the two processes.
3. **Hostfs is deliberately empty.** `resetHostfs()` deletes and recreates the hostfs directory and verifies that it contains no entries. The packaged guest agent and keymap are not copied there or launched.
4. **No guest-agent launch contract exists in APKarchy.** The current service monitors UML and a guest tty PTY, but it does not provision or supervise `debai-wl-agent`.
5. **Slot release is not connected.** `DebaiMemoryBridge` accepts a `SlotReleaser`, but no runtime implementation is supplied. The pinned DebAI agent reads commands from stdin; its source accepts `release <slot-id>\n` and marks that transport slot reusable.
6. **The reference release mechanism depends on a guest process channel.** The pinned DebAI-Launcher `DirectRuntime.startDebaiWl()` sends release commands through its guest backend PTY using `ptyInputBytes()`. APKarchy does not currently have an equivalent supervised agent PTY/process API.
7. **Surface lifecycle is absent.** `DebaiSurfacePresenter` can synchronously copy a validated frame into an Android `Surface`, but there is no Activity/SurfaceView owner, surface-created/destroyed handling, frame-thread dispatch, or input forwarding wired to the guest agent.
8. **No graphical readiness state exists.** UML/systemd readiness must not be interpreted as guest Wayland-agent readiness or an Omarchy graphical session.

## Required runtime ownership model

A K5-only runtime coordinator must own the complete dependency graph:

- backend process and control socket;
- K5 UML process and its vhost-user socket;
- guest RAM mappings and outstanding frame leases;
- guest agent process and its command/release channel;
- Android Surface presenter and Surface lifecycle.

Startup ordering:

1. Validate the explicit experimental K5 request and all packaged payloads.
2. Prepare a fresh private runtime directory and hostfs payloads.
3. Start the vhost backend and await control-socket plus vhost-socket readiness.
4. Start UML K5 with the exact decimal device ID and vhost socket path.
5. Confirm the guest VirtIO device/ABI before launching the agent.
6. Launch and supervise the guest agent; establish its input and release channel.
7. Attach an Android Surface and begin frame delivery only after every preceding stage is ready.

Shutdown ordering:

1. Stop accepting new frames.
2. Drain or reject queued slots and close every outstanding frame lease.
3. Stop the guest agent and close its command channel.
4. Stop UML and await process exit.
5. Stop the vhost backend, close the control socket, and remove stale sockets.
6. Close the memory map and presenter; publish a terminal state with the actual failure/exit reason.

Any startup failure must unwind already-started components in reverse order. A backend failure must terminate the K5 UML attempt; it must never fall back silently to K3 or Waypipe.

## Release-channel decision still required

The pinned reference writes `release <slot-id>\n` to the guest agent's stdin through a backend-managed PTY. APKarchy must provide an equivalent reliable channel before the bridge can be wired.

Candidate mechanisms to investigate:

- a dedicated supervised guest PTY/process API;
- a hostfs FIFO with explicit open/close, buffering, and shutdown semantics.

Do not choose a FIFO merely because hostfs is already available: verify FIFO semantics across UML hostfs on Android, blocking behavior, reconnect behavior, and whether writes can be lost during guest shutdown. Do not reuse the interactive tty1 console as the graphics control channel.

The same channel must carry bounded input events (keyboard/pointer) or a separate, explicitly owned input channel must be designed.

## Blocking tests before K5 runtime enablement

- Android LocalSocket SCM_RIGHTS integration test with fragmented/coalesced control frames and multiple memory descriptors.
- Backend process death, control disconnect, timeout, and reverse-order cleanup tests.
- Guest-side test proving agent startup, Wayland socket readiness, release command delivery, slot reuse, and agent termination.
- Surface lifecycle instrumentation test covering create/destroy/recreate, repeated frames, presenter errors, and frame release exactly once.
- K5 UML boot test proving the device ABI is available before agent launch.
- S24+ hardware qualification for buffer presentation, input, repeated updates, memory pressure, and clean stop.

## Current safe boundary

- K3 remains default and unchanged.
- K5 kernel/backend/agent/presenter remain experimental packaged components.
- No K5 runtime toggle is exposed.
- No Hyprland or Omarchy graphical startup is permitted.
- A successful APK build or guest-ready marker is not a graphical-session qualification.
