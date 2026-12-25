# G2 Android Surface presenter — implementation boundary

## Reference architecture finding

The pinned DebAI-Launcher reference at
`Ruraam/DebAI-Launcher@4bb3b6ed49fa6f675b239a8a4efe63b07befb471`
does not make `DirectImage.kt` a standalone Android renderer. It creates a Wayland
client for the app-hosted Wayland compositor (`WaylandServer` / `WindowRenderer`).
APKarchy does not currently contain that compositor stack.

The first APKarchy presenter is therefore a narrower Android `ANativeWindow` path.
It consumes a validated `DebaiMemoryBridge.Frame` and copies XRGB8888 pixels into
an Android RGBA_8888 Surface buffer.

## Ownership contract

1. `DebaiMemoryBridge` owns the mapped guest-RAM region.
2. A delivered `Frame` owns a lease on that mapping and the guest slot.
3. `DebaiSurfacePresenter.present(frame)` synchronously reads the mapped slot.
4. It calls `ANativeWindow_lock`, converts XRGB8888 to RGBA_8888, then calls
   `ANativeWindow_unlockAndPost`.
5. The frame closes in a `finally` block. Only then is the slot returned and
   the mapping lease released.

The Surface buffer is independent gralloc storage after unlock/post, so returning
the guest slot after the synchronous copy does not depend on SurfaceFlinger
finishing scanout.

## Explicit limitations

- One CPU copy from guest shared memory to Android gralloc, including channel
  conversion. This is not zero-copy and is not the final optimized transport.
- The presenter is isolated; it is not instantiated by `UmlService`.
- The K5 headless service path now starts the vhost backend and connects
  `DebaiMemoryBridge` to the versioned release channel. Validated frames are
  currently released without display.
- No SurfaceView/Activity lifecycle, touch/key forwarding, or graphical-session
  readiness marker exists yet.
- K3 remains default. This code does not start K5, Hyprland, or Omarchy.

## Next integration gates

- Add an experimental graphics Activity/SurfaceView and bind its lifecycle to the presenter.
- Add a SurfaceView/Activity lifecycle and route validated bridge frames to
  `DebaiSurfacePresenter`; remove the headless drop policy only when the
  Surface owns a valid presentation target.
- Add Android instrumentation tests for Surface lifecycle and repeated frame presentation on S24+.
- Measure frame latency and CPU/memory bandwidth. Treat zero-copy or hardware-buffer
  import as a separate optimization gate; do not claim it based on this copy path.

The Android CI installs the pinned NDK/CMake toolchain, builds `libdebaipresenter.so`, and verifies that the ARM64 library is packaged in the experimental APK.
