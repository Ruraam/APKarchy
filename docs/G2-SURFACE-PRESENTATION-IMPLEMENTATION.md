# G2 Android Surface Presentation — implementation report

Base: `6ece54f153a0d3dea629aee7a1a002ba139d3b16`

## Frozen pixel decisions

- Guest source: XRGB8888, little-endian bytes B,G,R,X.
- Android destination: `WINDOW_FORMAT_RGBA_8888`, bytes R,G,B,A.
- Conversion: R=source[2], G=source[1], B=source[0], A=0xff; guest X is ignored.
- Scaling: centered letterbox, uniform aspect-preserving scale, no crop or distortion, opaque-black bars. Nearest-neighbor sampling is used for the initial deterministic CPU path.

## S1 — Activity / service ownership

- `UmlService` owns the presenter and exposes attach/resize/detach through its existing LocalBinder.
- `MainActivity` owns a `SurfaceView` and `SurfaceHolder.Callback`; it binds while visible, attaches on create/change, and detaches on pause/destroy.
- Each attach and each actual Presenter replacement receives a monotonically increasing generation. A no-op resize with unchanged dimensions preserves the generation; MainActivity stores the generation returned by a real resize. Detach invalidates it. Stale resize/detach callbacks are ignored.
- Surface loss does not stop UML or the vhost transport.

## S2 — bounded copy and asynchronous post

- The bridge callback copies mapped guest memory synchronously into a bounded pool of three staging arrays.
- `Frame.close()` runs immediately after the copy attempt, before any ANativeWindow post. Slot release is independent of post success.
- A dedicated `apkarchy-surface-present` thread consumes a queue bounded to two pending frames.
- At most three staging arrays may exist across the free pool, pending queue, and active copy/post. Oversized arrays are reused after dimension changes; if all three are in flight, the incoming frame is dropped instead of allocating a fourth. On queue pressure, the oldest pending staging frame is discarded (latest-frame-wins); drops and post failures are logged.
- The JNI copy validates the byte count and copies the full validated stride. JNI presentation converts XRGB8888 to RGBA8888 and applies centered letterboxing.
- `APKARCHY_PRESENT_COPIED` precedes `APKARCHY_BUFFER_RELEASED`; `APKARCHY_PRESENT_POSTED` is emitted only after successful `ANativeWindow_unlockAndPost`. This marker is not proof of SurfaceFlinger scanout. If a locked buffer has a known writable layout but violates the requested geometry/format, the native path clears it to opaque black before the mandatory unlock/post and reports `fallback=opaque-black-posted`. If the buffer bits or pixel layout are unavailable/unknown, Android provides no cancel-unlock operation: unlock/post remains mandatory, no safe write is possible, and the previous/undefined contents may be posted; the log reports `fallback=unwritable-buffer-posted contents=previous-or-undefined`. If unlock/post itself fails, a distinct `...unlock-failed` marker is emitted. Source-validation, lock, and ordinary post failures use `fallback=post-not-confirmed`. None of these error paths emits `APKARCHY_PRESENT_POSTED`.

## S3 — bridge integration and headless fallback

- Validated frames use the service-owned presenter when a valid Surface is attached.
- Without a Surface, the service logs `action=release-without-surface` and closes the frame immediately so the guest slot cannot remain occupied.
- Presenter closure rejects new frames, interrupts the presentation worker, drains pending work, and releases the native window on the worker thread.

## Validation boundary

No Gradle build, Android build, CI, or S24+ runtime test was run as part of this preparation. This branch is implementation work awaiting Muse review. In particular, Surface lifecycle races, native compilation, memory-pressure behavior, and visible pixel output remain unqualified until local/build and device tests are separately authorized.
