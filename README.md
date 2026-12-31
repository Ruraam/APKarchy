<p align="center">
  <img src="assets/apkarchy-icon.svg" width="360" alt="APKarchy logo">
</p>

<h1 align="center">APKarchy</h1>

<p align="center">
  <img src="https://img.shields.io/badge/Android-ARM64-A8D85A?style=flat-square&logo=android&logoColor=white" alt="Android ARM64">
  <img src="https://img.shields.io/badge/Arch_Linux-Omarchy-8B9CF9?style=flat-square&logo=archlinux&logoColor=white" alt="Arch Linux Omarchy">
  <img src="https://img.shields.io/badge/Kernel-UML_7.2.0--rc4-6FA8DC?style=flat-square&logo=linux&logoColor=white" alt="UML kernel">
  <img src="https://img.shields.io/badge/Root-not_required-A8D85A?style=flat-square" alt="No root">
  <img src="https://img.shields.io/badge/Filesystem-Btrfs-8B9CF9?style=flat-square" alt="Btrfs">
</p>


**Omarchy on Android, powered by User-Mode Linux (UML).**

APKarchy is an independent, installable Android application designed to run an Omarchy-based Arch Linux ARM64 environment on Android devices **without root access** and without depending on OmaLauncher.

Android remains the host operating system. APKarchy starts and manages its own UML Linux environment and presents its own integrated interface.

> **Project status:** working prototype, validated on a Galaxy S24+ (SM-S926B, Android 16). Not a public release yet.

> Already proven on real hardware:
> - Arch Linux ARM64 boots in the UML kernel (K5) from a standalone APK, no root, no flashing; the Btrfs rootfs is downloaded on first launch, never embedded in the APK.
> - Hyprland renders through the shared-memory path: first frame on 2026-12-29, then a continuous session (30 fps cap, 0 fps at idle).
> - GPU side: [Ruraam-Xclipse](https://github.com/Ruraam/Ruraam-Xclipse) provides hardware Vulkan (Mesa RADV + Zink, ~9x llvmpipe) on the S24+ Xclipse 940, host-side.
> - Zero-copy DMA-BUF path, latest milestone: the UML guest reads and writes the *same* DMA-BUF exported from an AHardwareBuffer, cross-pattern verified host↔guest with 0 bytes of copy/shadow/staging.
>
> Not done yet, honestly:
> - The full GPU pipeline in the guest (DMA-BUF → RADV import) is not qualified end to end; software rendering (llvmpipe) is ~1.4 fps under load, which is exactly why the DMA-BUF work exists.
> - Touch/keyboard/resize and the complete Omarchy shell are the next slices.
> - No public APK release yet: builds are qualified on the reference device first, CI 100% green or nothing gets installed.

## Project goals

- Bring the Omarchy desktop experience to Android through a standalone APK.
- Use an adapted **Omarchy / Arch Linux ARM64** userspace as the guest system.
- Run the Linux environment through **User-Mode Linux (UML)**, without replacing Android, flashing a ROM, or requiring root.
- Use **Btrfs** for the guest system disk, including subvolumes and snapshots.
- Provide compatibility with **ULPM** and its LPK application format.
- Use **zram** in the guest for compressed memory.
- Integrate the desktop and application lifecycle directly into APKarchy rather than using OmaLauncher as an intermediary.

## Target architecture

| Layer | Target |
|---|---|
| Android host | Installable APK; no root |
| Application | APKarchy launcher, lifecycle management, storage and integrated UI |
| Linux execution | UML kernel running as an Android application process |
| Distribution | Omarchy adapted to an Arch Linux ARM64 userspace |
| Guest storage | Btrfs, with separated subvolumes and snapshot support |
| Application management | ULPM and signed LPK packages |
| Memory | Guest zram, subject to Android host memory limits |
| Desktop | Omarchy desktop components adapted to the UML environment |

### Btrfs layout (proposed)

The guest disk is intended to use Btrfs. A possible subvolume layout is:

- `@` — base Omarchy system
- `@home` — user data
- `@var` — variable system data
- `@ulpm` — ULPM state, metadata and application data
- `@snapshots` — system snapshots and rollback points

The final layout will be specified and tested during implementation.

## ULPM compatibility requirements

APKarchy aims to provide the guest-kernel and userspace capabilities needed by ULPM, including:

- **Bubblewrap (`bwrap`)** and unprivileged sandbox execution.
- Linux namespaces: user, mount, PID, network, IPC, UTS and cgroup namespaces where supported.
- **cgroup v2** and the controllers required for application resource management.
- **SquashFS** support for LPK images.
- **FUSE** and **squashfuse** for userspace filesystem mounting.
- **zram** for compressed guest memory.
- The supporting permissions, device nodes, mount operations and kernel configuration required by these features.

ULPM compatibility is not considered complete merely because a kernel option is enabled. The relevant operations must pass runtime tests inside the actual APKarchy UML environment on Android.

## Existing experimental evidence

The development work on the separate Debian UML environment has already demonstrated that:

- Bubblewrap (`bwrap`) works.
- Linux namespaces work.
- FUSE works.

These are existing experimental results from Debian UML, **not yet a claim that the Omarchy-based APKarchy environment has passed qualification**.

The following still require validation in the APKarchy target environment:

- Btrfs operation and recovery inside UML.
- cgroup v2 and the required controllers.
- SquashFS and squashfuse, including LPK mount workflows.
- zram configuration and memory behaviour under Android.
- End-to-end ULPM installation, execution, isolation, update and removal workflows.

## Important technical boundaries

- APKarchy is an **Android application**, not an Android replacement OS.
- It does not replace the bootloader, firmware or Android system.
- Root access is not a requirement or an intended installation mode.
- UML runs as a process on the Android host. Guest resource limits do not bypass Android's own process and memory limits.
- Omarchy must be adapted to UML's available devices, kernel interfaces and graphics/display path. A standard PC image or ISO cannot be assumed to boot unchanged.
- GPU acceleration, audio, networking, suspend/resume and background execution must be qualified on real target devices; they are not assumed to work automatically.

## Project principles

- Keep APKarchy independent from OmaLauncher.
- Preserve the Omarchy identity while adapting components that assume conventional PC hardware.
- Keep the guest system, user data and ULPM-managed applications clearly separated.
- Prefer reproducible image construction, explicit compatibility tests and verifiable releases.
- Do not describe a feature as supported until it has passed a test in the actual Android + UML target environment.

## Related projects

- [Omarchy](https://omarchy.org/) — upstream desktop environment and distribution configuration.
- [User-Mode Linux](https://www.kernel.org/doc/html/latest/virt/uml/index.html) — Linux running as a userspace process.
- [ULPM](https://github.com/Ruraam/ulpm) — Ruraam's Linux package management project.

---

APKarchy is an independent Ruraam project. It is not an official Omarchy project and is not affiliated with or endorsed by the Omarchy maintainers.
