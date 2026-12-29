# G2 — minimal Wayland client transport spike

Status: implementation spike; manual S24+ qualification pending.

## Purpose

Exercise the guest Wayland server at `/run/apkarchy/wayland-0` with a deterministic
client before introducing Hyprland. The probe uses the core Wayland wire protocol
directly and has no dependency on libwayland, X11, PTY control, or a full desktop.

The client:

1. connects to the configured Unix socket;
2. discovers and binds `wl_compositor` and `wl_shm`;
3. creates one `wl_surface`, one shared-memory pool, and one XRGB8888 buffer;
4. uses `wl_display.sync` barriers around surface and FD-bearing pool creation
   so the stream's SCM_RIGHTS descriptor is consumed by the correct request;
5. repeatedly attaches, damages, requests a frame callback, and commits;
6. waits for both the callback event and the matching `wl_buffer.release`;
7. destroys its objects and disconnects cleanly.

The APK stages the statically linked ARM64 probe into the per-session UML hostfs
as `/mnt/apkarchy-hostfs/apkarchy-wayland-probe`. The existing guest rootfs is
not modified. Run it manually from the guest's interactive console after the
agent reports that it is listening:

```sh
/mnt/apkarchy-hostfs/apkarchy-wayland-probe --socket /run/apkarchy/wayland-0 --frames 8 --timeout-ms 5000
```

The interactive console remains a terminal only; it is not the agent control
channel. No PTY is used for graphics transport or agent control.

## Evidence and interpretation

Client markers:

- `APKARCHY_WL_PROBE_GLOBAL`: registry discovery.
- `APKARCHY_WL_PROBE_BOUND`: compositor and shm bound.
- `APKARCHY_WL_PROBE_FRAME`: commit sent, frame callback received, and buffer
  release received for that buffer.
- `APKARCHY_WL_PROBE_PASS`: all requested cycles completed and the client
  disconnected cleanly.

Correlate these with the guest agent log:

- `transport: frame slot=... seq=...` — committed Wayland buffer submitted to
  the DebAI VirtIO transport.
- `transport: slot ... frame ... released` — the matching host release was
  received and ACKed by the guest agent.

Correlate the same release with the Android host `debai-wl: release_wait_rx`
and `release_wait_tx` records. A successful `posted=true` alone is not proof
of ACK; sequence, slot, status, and the guest's released marker must agree.

## Important limits

The pinned guest agent sends `wl_callback.done` immediately when it receives
the frame request; this callback is not a vblank or physical-display timestamp.
The `wl_buffer.release` event confirms that the agent consumed the buffer after
processing the surface commit and submitting the transport operation. The
current APKarchy `DebaiMemoryBridge` still closes validated host frames with
`action=release-without-surface`; this spike therefore qualifies the Wayland
client-to-transport and release/ACK path, **not Android display presentation**.

The CI integration test builds the pinned guest agent for the host, runs three
client cycles against the real agent in capture-only mode (no `/dev/debai-wl`),
and verifies three captured frames plus clean disconnect. This checks the
Wayland wire client and server path; it does not qualify the UML driver/backend.
The S24+ run remains required for RX/TX, release ACK, and zero `wait release`
errors under actual transport load.

Hyprland remains blocked until the minimal client passes on S24+ and the
separate Android Surface presentation lifecycle is implemented and qualified.
