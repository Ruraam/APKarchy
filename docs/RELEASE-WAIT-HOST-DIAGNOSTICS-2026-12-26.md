# APKarchy — RELEASE_WAIT host-backend diagnostics

Date: 2026-12-26

## Evidence motivating this lot

S24+ APK #259 changed the observed failure from `EPROTO` to `ETIMEDOUT`, but at least one request per session still timed out. The temporary K5 probe marker did not appear in the APK-collected log. This lot therefore moves observability to the host backend process, whose `debai-wl:` stderr is already collected.

## Scope

- Keep the K5 wake-sequence driver behavior and distinct `-ETIMEDOUT` result from #259.
- Remove the temporary `APKARCHY_G2_WAIT_RELEASE_V1` probe marker from the driver overlay.
- Apply a deterministic, anchor-checked source transformation to the pinned `Ruraam/DebAI-Launcher@7dd61861b7503072c75d73bda4a21e370285d424` Rust vhost backend before its tests/build.
- Log bounded samples of each direction: guest `RELEASE_WAIT` received by the backend, and its response after the event-queue post attempt.
- No ABI, guest agent, Android Java backend, rootfs, or pinned DebAI source changes.

## Diagnostic contract

Receive line:
`debai-wl: release_wait_rx seq={} pending={} sample={} suppressed={}`

Response line:
`debai-wl: release_wait_tx seq={} done_seq={} status={} posted={} error={} sample={} suppressed={}`

The response line is emitted after `post_done` returns. `posted=true` means a complete Done payload was copied into a writable event descriptor and the used queue was signaled. `posted=false` distinguishes a missing/undersized writable event descriptor. `error` carries a queue/posting error if one occurred. The response includes both request sequence and completion sequence, plus status.

Each direction logs the first 32 events and then one sample every 128 events. Counters expose the sample index and number of events beyond the initial burst, preventing unbounded per-request log growth while retaining early-session detail.

## Workflow

The workflow applies `scripts/patch-debai-release-wait-diagnostics.py` to the exact pinned source. Every replacement anchor must occur exactly once; drift fails closed. Cargo tests and the Android ARM64 backend build then run against the transformed source. The K5 cache key already includes the driver overlay hash; removing the probe marker changes that overlay and correctly invalidates the old K5 artifact.

## Validation boundary

Preparation only. No local Rust compilation, APK build, CI run, merge, tag, or release was performed. CI must validate the source transformation, Rust tests, ARM64 build, and APK packaging. The S24+ test must then correlate `release_wait_rx` and `release_wait_tx` for the same `seq`.

## Hardware closure criteria

- Boot normal with existing rootfs unchanged.
- Confirm the backend emits visible `release_wait_rx` records.
- For every logged receive, inspect the matching `release_wait_tx` sequence, `done_seq`, `status`, and `posted`.
- Idle at prompt for at least 120 seconds, record whether timeouts persist.
- Clean shutdown, exit 0.
- If an RX has no matching TX, investigate backend processing/queue flow; if TX has `posted=false`, investigate event queue availability; if TX is posted with mismatched sequence/status, investigate driver completion consumption.

No push to the CI-triggering branch or CI execution is authorized by this preparation.
