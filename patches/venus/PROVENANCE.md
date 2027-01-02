# V1b Venus/hostlink provenance (APKarchy)

## Upstream sources (pinned)

| Component | Version/tag | Commit | Repo | License |
|---|---|---:|---|---|
| Mesa | mesa-25.3.6 | `06f9e28304d5d3f109c33535c1c25b9df5769af2` | https://gitlab.freedesktop.org/mesa/mesa.git | MIT |
| virglrenderer | virglrenderer-1.3.0 | `ca50e008863837e094747a69974dde3ae148aeaa` | https://gitlab.freedesktop.org/virgl/virglrenderer.git | MIT |
| libdrm (build dep) | libdrm-2.4.124 | `38ec7dbd4df3141441afafe5ac62dfc9df36a77e` | https://gitlab.freedesktop.org/mesa/drm.git | MIT |

## APKarchy-authored files (this repo)

| File | License | Notes |
|---|---|---|
| `patches/venus/hostlink_client.h` | MIT | Rewritten from APKarchy V0 hostlink UAPI; no DroidX code copied. |
| `scripts/apply-v1-mesa-hostlink.py` | MIT | Minimal vtest transport adaptation (`hostlink:NAME`) for `vn_renderer_vtest.c`; no DroidX DBX/camera/buffer code. |
| `scripts/build-v1-mesa-venus-guest.sh` | MIT | Reproducible CI build script (pinned commit). |
| `scripts/build-v1-virglrenderer-android.sh` | MIT | Reproducible CI build script (pinned commit). |
| `guest/v1-venus/venus_v1_guest_test.sh` | MIT | Guest-side test commands (no rootfs mutation). |

## Reference (not copied)

DroidX `ecooxai/droidx@bc0e3cc` (`guest/mesa.patch`) was inspected as behavioral reference for the vtest hostlink transport idea (`hostlink:NAME` connect/send/receive fd). No DroidX code was copied into this repo; the adaptation was rewritten against Mesa 25.3.6.

## Scope

- Transport: hostlink V0 (already proven). No virtio-gpu kernel required.
- No X11/Xorg/Aurora/DAMAGE/WSI X11.
- No rootfs mutation, no pacman, no /usr writes.
