# G2 — DebAI agent control channel

Date: 2026-12-25
Branch: `feat/g2-virtio-debai`

## Decision

**No PTY and no UML console for DebAI control.** The K5 command line must not add `con2=pts`. The existing `con1=pts` remains solely the pre-existing interactive guest console.

The release path is a distinct, request/response operation over the existing DebAI VirtIO device. It does not overload `READ`, `WRITE`, or `DESTROY`, and does not add a third virtqueue.

## Audit of the pinned ABI

Reference source: DebAI-Launcher `dbde5f2197716c35aaef3b2b83bd1284fe17c20b` (ABI v2).

- `ctrl` is guest-to-host and carries `debwl_hdr` requests.
- `event` carries the `debwl_done` response for a request submitted on `ctrl`. The guest driver callback stores that response, wakes the waiting ioctl, then reposts the event buffer.
- `DEBAI_WL_IOC_SEND` is serialized by `ioctl_lock`; one request/response is in flight at a time.
- Existing ioctls are `CREATE`, `DESTROY`, `SEND`, and `STATS`. `DESTROY` removes the slot and frees its pages; it is not a reusable-slot release.
- The Rust backend exposes two queues and writes `mem` and `slot2` notifications to the Android control socket. The Unix stream is bidirectional; the Android side sends `release2` records while an independent Rust reader thread enqueues them.
- The Android control reader parses `mem` and `slot2`; Android writes `release2` records on the same socket.
- The guest agent no longer reads stdin for any control operation. It polls `DEBAI_WL_IOC_WAIT_RELEASE` and acknowledges with `DEBAI_WL_IOC_ACK_RELEASE`; keyboard/pointer injection will require a separate non-PTY transport.

This means the existing `event` queue must remain a response queue. Treating its buffers as unsolicited commands would race with the driver's completion waiter.

## Proposed release protocol

Use the existing control socket for Android → backend release notifications, and a distinct guest ioctl for the agent to retrieve them. The agent retrieves a release by issuing a normal VirtIO request; the corresponding response remains on the existing `event` queue.

### Android → backend

Extend the existing line protocol with:

```text
release2 <slot_id> <frame_seq>\n
```

The backend must:
- parse a bounded newline-delimited stream, handling fragmented and coalesced reads;
- reject malformed and out-of-range records;
- queue release notifications in a bounded FIFO; stale/duplicate records are discarded when dequeued or rejected at ACK;
- preserve the frame sequence from the original guest `debwl_hdr.seq` in the Android `slot` notification;
- never mark a slot reusable merely because Android submitted a release request.

The backend emits `slot2 <slot_id> <gpa> <size> <contiguous> <hash> <flags> <frame_seq>`. Android's `ControlMessage`, `DebaiVhostBackend.Listener`, `DebaiMemoryBridge.Frame`, and `SlotReleaser` must preserve that sequence end-to-end.

### Guest agent ↔ driver ↔ backend

The pinned transport ABI is version 2 and adds explicit operations, separate from the existing pixel-transfer commands:

- `DEBAI_WL_IOC_WAIT_RELEASE`: performs a non-blocking dequeue; returns `-EAGAIN` when no release is queued, otherwise `slot_id` and `frame_seq`. The agent polls this ioctl from its existing event loop (5 ms poll timeout); it does not wait inside the vhost event loop.
- `DEBAI_WL_IOC_ACK_RELEASE`: acknowledges that the agent consumed the release event. The backend changes the slot state from busy to reusable only after validating the matching slot and sequence.
- Internal VirtIO command values for `RELEASE_WAIT` and `RELEASE_ACK`; these are not aliases for `READ`, `WRITE`, or `DESTROY`.

The response to `WAIT_RELEASE` is still a response to a guest request, so the existing `event` queue completion mechanism remains unambiguous. ABI version 2 extends the completion record with explicit `slot` and `frame_seq` fields; it does not overload the existing hash/byte counters. The backend's Android socket reader runs independently of the VirtIO request handler and enqueues bounded release records. `RELEASE_WAIT` is polled and never blocks the vhost event loop or socket reader.

The UAPI v2 completion record is 48 bytes and carries explicit `slot` and `frame_seq` fields. `STATUS_EMPTY` maps to `-EAGAIN`; stale ACKs map to `-ESTALE`. These fields are named in both Rust and kernel structures.

### Ownership and state machine

A slot is not reusable until all of these conditions hold:

1. Guest sends a frame and backend records `(slot_id, frame_seq)` as busy.
2. Android validates and presents the frame.
3. The synchronous presenter has finished reading/copying the pixels.
4. Android submits `release(slot_id, frame_seq)`.
5. Agent receives the matching release event.
6. Agent acknowledges it; backend validates the exact outstanding pair and transitions the slot to reusable.

Duplicate, stale, unknown, and out-of-order notifications must not release a newer use of the same slot. A failed release path leaves the slot busy; it must never be silently recycled. Release submission must not occur while memory-map locks are held.

## Required tests

- Stream parser: fragmented lines, multiple lines in one read, CRLF, oversized line, malformed numbers.
- Slot lifecycle: matching release, duplicate release, stale sequence, unknown slot, unknown sequence, double ACK.
- Queue/request behavior: timeout, interruption, backend disconnect while waiting, guest shutdown with queued releases.
- Ownership: no release before presenter completion; exactly one reusable transition per `(slot_id, frame_seq)`.
- Regression: existing `SEND` completion behavior and `DESTROY` semantics unchanged.

## Gates

1. Keep all DebAI control independent of PTY; retain existing `con1=pts` console unchanged.
2. Keep the versioned UAPI and Rust wire structures pinned together; add automated ABI and lifecycle tests.
3. Implemented Android bidirectional `release2` framing and sequence propagation.
4. Implemented guest `WAIT_RELEASE`/`ACK_RELEASE` without terminal stdin or PTY-based agent input.
5. Verify bounded queueing, disconnect, duplicate, stale, timeout, and shutdown behavior.
6. Only then connect `DebaiMemoryBridge` and the presenter to the real release path.

No Hyprland/Omarchy graphical session may start as part of these channel tests. K3 remains the runtime default. No S24+ validation is claimed by this design.
