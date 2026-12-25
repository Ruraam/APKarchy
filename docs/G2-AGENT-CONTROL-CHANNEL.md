# G2 — DebAI agent control channel

## Scope and invariants

The experimental K5 path connects the pinned DebAI VirtIO device to an Android vhost-user backend and the Arch guest agent.

- K3 remains the production/default kernel path. K5 is opt-in through the explicit G2 action.
- No PTY, UML console, stdin, or terminal stream is used for agent control.
- The interactive guest console uses UML `con1=fd:0,fd:1` over Android process pipes; no PTY console is allocated.
- No Waypipe fallback is permitted in APKarchy.
- `APKARCHY_DEBAI_AGENT_READY` means the guest agent reached its listening loop. It does not mean a desktop, compositor, or Omarchy session is ready.
- No Hyprland/Omarchy startup is part of G2 transport qualification.

## Pinned implementation

- Kernel: `zalexdev/linux-um-arm64@32e5e10b81d8882bdaf77b71e4106a941840c750`.
- DebAI-Launcher ABI v2 source: `Ruraam/DebAI-Launcher@dbde5f2197716c35aaef3b2b83bd1284fe17c20b`.
- VirtIO device ID: `0xDEBA1001` (decimal `3736735745`).
- Android backend: `libdebaivhost.so`, using separate filesystem Unix sockets for vhost-user and the bidirectional control stream.
- Guest agent: static AArch64 `/usr/local/lib/apkarchy/debai-wl-agent`, started by `apkarchy-debai-agent.service` only when the K5 kernel command line contains `virtio_uml.device=...`.

The UML command-line parser in the pinned kernel accepts `virtio_uml.device=<socket>:<virtio_id>[:<platform_id>]`; APKarchy supplies the socket path and decimal device ID in that format.

## ABI v2 release lifecycle

The host backend emits:

```text
mem <guest_physical_start> <length> <file_offset>
slot2 <slot_id> <gpa> <size> <contiguous> <hash> <flags> <frame_seq>
```

The `mem` notification carries its memory descriptor through `SCM_RIGHTS`. Android registers the mapping, validates slot geometry and FNV, and preserves `frame_seq` from notification to frame ownership.

After synchronous frame consumption, Android sends:

```text
release2 <slot_id> <frame_seq>
```

The guest agent polls `DEBAI_WL_IOC_WAIT_RELEASE`, validates the exact outstanding slot/sequence pair, and acknowledges it with `DEBAI_WL_IOC_ACK_RELEASE`. The backend marks a slot reusable only after the matching ACK. The v2 completion record is 48 bytes and carries explicit slot and sequence fields; an empty release queue maps to `-EAGAIN`, and stale acknowledgements are rejected.

The control stream is bounded. The Android reader caps line length, total buffered bytes, and pending descriptors. SCM_RIGHTS-to-line FIFO association remains a runtime qualification item: Android's actual stream read boundaries and ancillary descriptor delivery must be exercised on-device, including fragmented and coalesced control messages.

## Current APKarchy integration state

Implemented in the experimental branch:

1. K5 kernel command construction and explicit vhost socket configuration.
2. Android vhost backend process lifecycle and bidirectional control socket.
3. ABI v2 `slot2` parsing, frame-sequence propagation, and `release2` serialization.
4. Guest-memory mapping leases, overflow-safe slot validation, and FNV verification.
5. Bridge frame ownership; closing a frame submits the exact slot/sequence release.
6. Guest agent installation and systemd activation in the Arch rootfs.
7. Guest agent `WAIT_RELEASE` / `ACK_RELEASE` handling without stdin or PTY control.
8. An experimental synchronous Android Surface presenter that performs one CPU copy from XRGB8888 into an RGBA8888 Surface buffer.

The current K5 service path connects the backend to `DebaiMemoryBridge`. It validates frames and then releases them using the headless `release-without-surface` path. `DebaiSurfacePresenter` is not wired into the Activity/Service lifecycle. The presenter is a CPU-copy prototype, not zero-copy and not a port of the DebAI Android Wayland compositor.

## Evidence and limits

CI verifies source ABI markers, builds the Android ARM64 backend and static guest agent, runs Rust backend tests and Android unit tests, packages the experimental payloads, and builds the Arch guest image. A green CI run does not prove that the S24+ kernel connected to vhost, that SCM_RIGHTS descriptors were paired correctly on Android, or that a frame traversed the release cycle at runtime.

The following remain unqualified on physical hardware:

- K5 UML connects to the vhost-user socket and negotiates the expected VirtIO device.
- The guest exposes `/dev/debai-wl` and starts the pinned agent.
- Guest RAM descriptors arrive with correct SCM_RIGHTS association under stream fragmentation/coalescence.
- At least one real slot is mapped, validated, and hash-checked.
- Android sends the matching `release2`; the guest agent receives it, ACKs it, and the same slot becomes reusable exactly once.
- Disconnect, shutdown, stale release, duplicate release, and backpressure paths fail closed without reusing a busy slot.

## Next gates

1. On-device headless K5 run: establish backend startup, UML vhost connection, guest device creation, and agent readiness.
2. On-device release-cycle run: capture one or more slot notifications, verify descriptor association and frame hash, then prove matching release and ACK in both host and guest logs.
3. Stress the slot lifecycle with repeated frames, slot reuse, and controlled disconnect/shutdown.
4. Only after these gates pass, wire the Android Surface lifecycle to the presenter and validate presentation on the S24+.
5. Only after presentation qualification, consider the separate G2/A3 gates required before any graphical Omarchy startup.

Do not infer a passed gate from compilation, packaging, agent startup, or a single readiness marker. Keep K3 as default until the hardware evidence is complete.
