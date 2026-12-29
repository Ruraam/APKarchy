# Première frame Hyprland SHM — PASS S24+ (2026-12-29 ~03:45 CET)

Rapport Iceman relayé par Rom, qualification v10 (mandat
`docs/audits-muse@3270a1a`).

- APK `dev.ruraam.apkarchy` versionCode 10, démarrage guest frais
  03:43:25 CET, guest-ready systemd Btrfs RW, agent `event-release v3`.
- `MemTotal 2075504 kB`, swap intact.
- Lanceur stagé 12 904 octets, runtime r3, forwarder 706 704.
- Signature `c94ca9b5..._1798512328_1468760439` source journal,
  IPC réel `/run/apkarchy/user-1000/hypr/<signature>/.socket.sock`.
- Output `APKARCHY-HEADLESS` 1920x1080@60, XRGB8888, backend headless,
  grim explicite, PPM 6 220 817 octets.
- `APKARCHY_HYPRLAND_FIRST_FRAME_PASS output=APKARCHY-HEADLESS
  socket=/run/apkarchy/user-1000/wayland-1`, rc=0, aucun HYPRCTL_ERROR,
  aucun FALLBACK.
- Hyprland laissé actif (`KEEP_ALIVE=1`). ADB tombé offline après la
  capture des artefacts : journal hôte et capture écran Android non
  relevés, état final non relu en live.
- Rootfs 19 793 969 152 octets au préflight, empreinte release
  inchangée, aucun memfd, aucune maintenance.

Chaîne prouvée sur matériel : Arch ARM64 sous UML K5, Hyprland 0.57.2
patché SHMAllocator Aquamarine headless sans DRM/GPU/memfd, output
headless créé par hyprctl, capture grim PPM, frame transmise à l'agent
DebAI par le forwarder wl_shm.
