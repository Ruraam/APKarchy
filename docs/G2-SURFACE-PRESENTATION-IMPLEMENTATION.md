# G2 Android Surface Presentation — implementation decisions

Base: `6ece54f153a0d3dea629aee7a1a002ba139d3b16`

## Frozen pixel contract

- Guest source pixels are XRGB8888 in little-endian memory order (byte sequence B, G, R, X).
- Android presentation buffers use `WINDOW_FORMAT_RGBA_8888` (byte sequence R, G, B, A).
- Conversion is explicit: copy B/G/R into R/G/B and force alpha to 0xff. The guest X byte is ignored.
- Scaling policy: centered letterbox. Preserve source aspect ratio, use uniform scale, center the image, and clear unused destination pixels to opaque black. Never stretch non-uniformly or crop.

## Ownership and ordering

- `UmlService` owns the presenter; `MainActivity` owns its `SurfaceView` and `Surface`.
- Surface attach/resize/detach uses a monotonically increasing generation. Stale callbacks cannot detach or resize a newer Surface.
- The guest frame lease is held only through the synchronous copy into an independent Android staging buffer. `Frame.close()` and slot return happen immediately after that copy, independently of `ANativeWindow_unlockAndPost`.
- Presentation runs on a dedicated thread with a bounded staging pool and latest-frame-wins queue. Dropped staging frames are logged and their already-returned guest slots are not reacquired.
- No Surface means journal `release-without-surface` and close the frame so transport cannot stall.

## Current implementation gate

S1 wires Activity/Surface lifecycle to a service-owned presenter. S2 implements staging, asynchronous presentation, conversion and letterboxing. S3 routes validated bridge frames through the presenter and retains the headless release path.
