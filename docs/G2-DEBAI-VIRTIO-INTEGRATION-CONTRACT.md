# G2 — DebAI VirtIO / vhost-user integration contract

Status: implementation preparation; no graphical session is enabled by this document.

## Scope and invariants

- Keep the existing K3/K4 kernel path as the stable default.
- K5 is an isolated experimental kernel variant carrying `virtio_debai_wl`.
- Do not start Hyprland or any Omarchy graphical session until the G2 transport is qualified on the S24+.
- Do not use Waypipe, X11, VNC, PRoot, root, or a terminal PTY as the graphical transport.
- Do not report `Omarchy démarré` until `APKARCHY_OMARCHY_SESSION_READY` is observed. UML/systemd readiness alone is not graphical readiness.
- The guest rootfs remains independent of the Android kernel and is not modified by the transport bring-up.

## Pinned implementation reference

Repository: [Ruraam/DebAI-Launcher](https://github.com/Ruraam/DebAI-Launcher/tree/feat/debai-direct-spike)

- Reference snapshot: `4bb3b6ed49fa6f675b239a8a4efe63b07befb471` (DebAI-Launcher `feat/debai-direct-spike` HEAD at integration start). All source and build inputs must be read from this immutable commit, not the moving branch.
- Kernel patch: `patches/uml/debai-wl-g1.patch`.
- VirtIO device ID: `0xDEBA1001` (`VIRTIO_ID_DEBAI_WL`).
- Guest device node: `/dev/debai-wl`.
- Kernel UAPI: `include/uapi/linux/debai_wl.h`.
- Android backend: `host/vhost` (Rust vhost-user backend).
- Android process/socket controller: `DirectVhost.kt`.
- Guest Wayland agent: `guest/debai-wl/agent.c`.
- Android Wayland image bridge: `DirectImage.kt`.

## Required boot ordering

1. Prepare private runtime directory and remove stale vhost/control sockets.
2. Start the Android ARM64 `libdebaivhost.so` process with two filesystem Unix sockets:
   - vhost-user socket: `vhost.sock`
   - control socket: `vhost-ctl.sock`
3. Wait until the backend has accepted the control connection and the vhost-user socket exists.
4. Start UML K5 with the exact device argument:
   `virtio_uml.device=<absolute-vhost-socket-path>:3736735745`
5. Kernel `virtio_uml` connects to the vhost-user socket; `virtio_debai_wl` probes and creates `/dev/debai-wl`.
6. Confirm the guest device exists and responds to the version-1 ioctl ABI before launching the guest agent.
7. Start the guest agent from APKarchy hostfs and connect its Wayland socket to the Android compositor bridge.
8. Only after buffer exchange, input, release and shutdown checks pass may the graphical transport be marked qualified.

If backend startup fails, K5 must not silently continue as if graphics were available. The caller must stop the partially started backend and report a transport-specific failure.

## vhost-user memory/control contract

The Rust backend exports two virtqueues (`ctrl`, `event`) and negotiates `VIRTIO_F_VERSION_1`. Its control socket emits:

- `mem <guest-physical-start> <region-length> <file-offset>\n` with the corresponding guest RAM file descriptor passed via SCM_RIGHTS.
- `slot <id> <guest-physical-address> <size> <contiguous-0-or-1> <FNV-hash> <flags>\n` for completed slot operations.

The Android side must preserve FD-to-message association, duplicate received FDs before retaining them, map only validated guest-memory ranges, and close mappings/FDs on region replacement and backend shutdown. APKarchy's controller currently uses an ordered FD queue paired with parsed memory frames; this needs a real Android socket integration test before it can be treated as qualified.

The current reference `DirectImage` rejects non-contiguous slots, out-of-range guest addresses, non-16-KiB-aligned file offsets, invalid geometry and hash mismatches. APKarchy's memory mapper removes the hard-coded 16-KiB assumption by querying the host page size and mapping from an aligned file offset while preserving the original in-region delta. `DebaiSlotLayout` now validates contiguity, UAPI slot bounds, GPA containment, dimensions, stride and signed 32-bit Wayland pool offsets. `DebaiMemoryMap.Lease` verifies the exact pinned FNV variant using positional reads, and `DebaiMemoryBridge` owns the memory/slot listener path, transfers leases to a frame consumer, and releases rejected slots. The Wayland client/presenter and real guest-agent release channel remain unported.

## Kernel artifact contract

APKarchy expects the Android ARM64 UML payload as:

- `libuml.so`
- `libumlstub.so`

Both must be executable, static/no-interpreter, and have ELF PT_LOAD alignment of at least 16 KiB. K5 must additionally prove:

- `CONFIG_VIRTIO=y`
- `CONFIG_VIRTIO_UML=y`
- `CONFIG_VIRTIO_DEBAI_WL=y`
- `CONFIG_NR_CPUS=4`
- UAPI device ID matches `0xDEBA1001`
- `drivers/virtio/virtio_debai_wl.c` is present in the built source tree.

The device ID is defined by the driver as hexadecimal `0xDEBA1001`, but UML parses the command-line field with `sscanf("%u")`; therefore the kernel argument must use decimal `3736735745`. Do not pass the hexadecimal spelling in the UML command line.\n\nThe K5 binaries must remain a separately pinned experimental payload. Never overwrite the K3 release or replace APKarchy's stable native libraries until the K5 artifact, provenance, APK packaging and rollback path have all been verified.

## APKarchy implementation sequence

- [x] Add an explicit experimental kernel selection; default remains K3.
- [x] Add a G2-only CI packaging path for the pinned Rust vhost-user backend and static guest agent; the payload is packaged but not started by the app.
- [x] Add an Android backend process owner with bounded startup, control-socket readiness, process-death detection, explicit stop/kill and stale-socket cleanup. It is not yet wired into `UmlService`; K3 remains the only runtime path.
- [ ] Pass the vhost-user socket and device ID to UML only when K5 is selected.
- [ ] Add the guest UAPI/agent installer and launch contract; the ARM64 agent and keymap are currently packaged as experimental APK assets with checksums, but are not yet copied into hostfs or launched.
- [x] Add the APKarchy shared-memory mapping foundation: page-size-aware aligned mmap offsets, overflow-safe guest/file range arithmetic, overlapping-region rejection, and reference-counted leases that defer unmap/FD close until consumers release a region. `DebaiMemoryLayoutTest` covers arithmetic and boundaries.
- [x] Connect backend memory/slot callbacks to `DebaiMemoryMap` through `DebaiMemoryBridge`; validate slot geometry and GPA/file bounds, verify the pinned FNV hash, and retain memory leases through the presenter callback. The bridge remains an isolated component: it is not wired into `UmlService`, and its slot-release callback is an interface until the guest agent lifecycle is implemented.
- [ ] Port the Wayland client/presentation path and connect frame release to the guest agent's stdin/ioctl release channel. The reference `DirectImage.kt` is not yet ported.
- [x] Add JVM contract tests for control-frame parsing, memory-range overflow, slot flags, image geometry, Wayland pool bounds, and the pinned FNV variant. [ ] Add device/integration tests for SCM_RIGHTS delivery across fragmented reads, region replacement, hash mismatch, disconnect and cleanup.
- [ ] Build and inspect the APK payload; verify K3 remains unchanged.
- [ ] Run S24+ hardware qualification for guest device probe, buffer presentation, touch/input, repeated updates, memory pressure and clean stop.
- [ ] Keep Hyprland/Omarchy graphical startup blocked until all preceding G2 checks pass.

## Known qualification limits

The reference implementation demonstrates a guest-RAM-to-Android shared-memory path, not end-to-end zero-copy rendering. The `DirectImage` route uses Wayland shared-memory buffers; copies may still occur in the agent, compositor, or display pipeline. Performance claims must be based on measured frame latency, CPU load, memory bandwidth and dropped frames on the target device.

The documented historical S24+ window/latency result is evidence from the reference project only. It is not a new APKarchy qualification result.
