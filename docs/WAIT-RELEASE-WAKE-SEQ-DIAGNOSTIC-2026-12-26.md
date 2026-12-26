# APKarchy — WAIT_RELEASE wake-sequence diagnostics

Date: 2026-12-26

## Scope

APKarchy-local K5 driver overlay and workflow assertions only. The pinned DebAI-Launcher source remains `Ruraam/DebAI-Launcher@7dd61861b7503072c75d73bda4a21e370285d424`. No ABI, vhost backend, guest agent, or rootfs changes. No client Wayland test in this lot.

## Driver contract

- Every event-queue completion increments the monotone `completion.wake_seq`, including stale and undersized events, then wakes the waiter.
- A full-size completion whose sequence matches the active request is delivered to the waiter even if its magic is invalid. The waiter then returns `-EPROTO` with a dedicated diagnostic. A wrong-sequence or short event is a wake without a corresponding completion.
- `debwl_send_locked()` uses one absolute `DEBWL_TIMEOUT` deadline. It observes the wake-sequence delta, counts wakes without a matching completion, emits a rate-limited diagnostic, and resumes with the remaining time.
- Return contract: success (0), matching-sequence invalid magic (`-EPROTO`), deadline (`-ETIMEDOUT`), signal (`-ERESTARTSYS`), or device removal (`-ENODEV`).
- Device removal sets the flag under the driver lock and wakes all waiters.

## Diagnostics

All driver diagnostics use error level. The probe emits one temporary `dev_err` visibility marker:
`APKARCHY_G2_WAIT_RELEASE_V1`.
This marker is intentionally temporary and must be removed in the closure lot. It proves kernel-to-APK log visibility only if it appears in the APK-collected log from the same boot.

The completion, stale-wake, and removal messages include command, expected sequence, observed sequence, magic, removal state, remaining jiffies, and the per-request unmatched-wakeup count. Rate limiting can suppress repeated lines; the count in each emitted line remains cumulative for that request.

## Cache

The K5 cache key includes the SHA-256-derived `hashFiles()` value for this overlay and has no `restore-keys` fallback. The overlay hash changes, so an old K5 artifact cannot match the new exact key. Cache namespace remains `k5-r2`.

## CI evidence boundary

An authorized CI run can prove `git apply --check`, source assertions, K5 compilation, APK assembly, and payload verification. It cannot prove the visibility marker reaches the APK log collector, nor the 120-second hardware idle/shutdown criterion.

## S24+ closure gate

With the existing rootfs preserved and unchanged:
1. Normal boot and all four agent witnesses.
2. Visibility marker appears in the APK log for that boot.
3. At least 120 seconds idle at the prompt with zero `wait release` lines.
4. Clean shutdown, exit 0.
5. If WAIT_RELEASE fails, the corresponding diagnostic and field values must appear in the APK log.

No CI run, merge, tag, or release is authorized by this preparation.
