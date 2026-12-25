# G2 — UML service integration (headless transport gate)

Date: 2026-12-25
Branch: `feat/g2-virtio-debai`

## Scope

The explicit **Démarrer K5 — G2 headless** action selects K5. The ordinary
Démarrer action continues to select K3. K5 is never selected by default.

For K5, `UmlService` performs this order:

1. Prepare the guest image and private runtime directory.
2. Start the pinned Android vhost-user backend and wait for its control and
   vhost sockets. The vhost socket is not probed with a client connection.
3. Create `DebaiMemoryBridge` with a release callback bound to the backend's
   bidirectional control socket.
4. Launch UML with `libuml-k5.so` and the exact vhost socket path in
   `virtio_uml.device`.
5. On shutdown or startup failure, close the bridge and stop the backend.

K3 continues to pass a null vhost socket and does not start the backend.

## Deliberate headless frame policy

The current K5 integration is a transport-validation path, not a graphical
session. The bridge validates the memory region, slot geometry, and FNV hash.
A validated frame is logged and immediately closed, which submits its exact
`(slot_id, frame_sequence)` release. It is not displayed.

The Android Surface presenter remains a separate component and is not wired
into an Activity/Surface lifecycle. There is no claim of Wayland presentation,
zero-copy, Hyprland startup, Omarchy startup, or S24+ runtime validation.

## Failure and ownership behavior

- Backend startup failure aborts K5 startup; it does not fall back to K3.
- A failed release is logged. The backend/guest protocol does not mark that
  slot reusable without the matching agent ACK.
- The frame lease is closed even when release submission fails, preventing a
  host mapping/descriptor leak. The guest slot remains unavailable.
- The bridge is closed before the backend process is stopped.
- The guest console `con1=pts` remains the existing terminal console only.
  DebAI agent control does not use stdin or a PTY.

## Validation boundary

CI can validate Java compilation/tests, native packaging, and K5 payload
verification. It cannot validate Android runtime socket permissions,
SCM_RIGHTS delivery, actual VirtIO device negotiation, memory-region mapping,
or guest release ACKs. Those require a controlled K5 run on the S24+ and log
inspection. No Hyprland/Omarchy session is part of this gate.
