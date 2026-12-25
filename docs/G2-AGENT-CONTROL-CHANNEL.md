# G2 — DebAI agent control channel

Date: 2026-12-25
Branch: `feat/g2-virtio-debai`

## Decision

**Do not use a PTY or UML console as the DebAI agent control channel.** The K5 command line must not add `con2=pts`. The existing `con1=pts` remains solely the pre-existing interactive guest console; it is not part of the DebAI protocol.

The release path must be a dedicated control protocol carried by the DebAI VirtIO transport. The current implementation is not yet complete: the Android backend receives memory-region and slot notifications, but APKarchy does not yet have a verified host-to-agent release path.

## Current pinned ABI

The pinned guest agent reads newline-delimited commands from stdin, including `release <slot>`. That is a reference implementation detail, not an architectural requirement for APKarchy.

The pinned VirtIO driver currently exposes `CREATE`, `DESTROY`, `SEND` and `STATS` ioctls. `DESTROY` frees the slot and is not equivalent to returning a busy slot to the agent's reusable pool. The driver has `ctrl` and `event` virtqueues, but its current userspace API does not expose a dedicated release command from Android to the agent.

The existing vhost-user control socket carries memory-region and slot notifications. It must not be treated as a release channel unless its protocol is explicitly extended and versioned.

## Proposed APKarchy protocol direction

Extend the DebAI VirtIO ABI with a dedicated host-to-guest control message for slot release. The implementation must provide:

- a bounded, versioned message containing at least message type, slot ID and sequence number;
- delivery from the Android backend through a dedicated VirtIO control path;
- a guest driver interface allowing the agent to receive the command without terminal stdin;
- an acknowledgement or explicit error for unknown, already-released or unavailable slots;
- exactly-once state transition from busy to reusable;
- teardown semantics that reject new releases and drain or fail outstanding commands.

Before implementation, inspect the pinned backend's queue ownership and synchronization, then define the wire format and driver/userspace API together. Do not overload `DESTROY`, `READ` or `WRITE` with release semantics.

## Frame ownership and release ordering

A frame slot remains leased until Android presentation has finished consuming its pixels. Only then may the bridge submit the release command. A failed command must remain a transport failure; the bridge must not silently mark the slot as returned. Release submission must not occur while holding memory-map locks.

The current Android Surface presenter performs a synchronous CPU copy. Its frame close path is the intended release trigger after the copy completes, but the actual VirtIO release transport is not connected yet.

## Gates

1. Remove all DebAI control dependence on `con2=pts`; retain the existing `con1=pts` console unchanged.
2. Specify and test the versioned release message and acknowledgement semantics.
3. Implement the driver queue/API and backend forwarding path.
4. Implement the guest agent receiver without a PTY or terminal stdin.
5. Test duplicate, unknown, delayed and out-of-order release messages, backend disconnect, and guest shutdown.
6. Verify each slot becomes reusable exactly once and never before presentation has completed.

No Hyprland/Omarchy graphical session may start as part of these channel tests. K3 remains the runtime default. No S24+ validation is claimed by this design change.
