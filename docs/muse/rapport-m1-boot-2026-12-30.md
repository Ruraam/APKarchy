# APKarchy M1 physmem — premier boot matériel, 2026-12-30

## Verdict

Kernel M1 **gardé et épinglé** sur décision de Rom (2026-12-30, 22:37 CET) :
« On garde ce kernel ». Preuve partielle, pas un PASS M1 complet.

Prouvé sur Galaxy S24+ (SM-S926B, Android 16) :

- CI #31 verte, run 52830608675, commit `e6a38e286a061dda9a6d2dc15302b332b3596cc6`
  sur `exp/m1-physmem-prototype-b`, APK 0.1.9 versionCode 23.
- Session 2026-12-30T21:31:28Z, PID 9695, variante M1-PHYSMEM,
  rootfs 19 793 969 152 octets inchangé, seccomp demandé.
- `M1_INIT` complet : sigsys-handler, checks page-size/coredump/stub-sigstack/
  tmpexec/close-range/stub-cycles, `init-seccomp` OK, `Userspace mode: SECCOMP`.
- Physmem : `physmem-window-check len=2147483648 reserve=16777216`,
  `physmem-mmap size=2130706432`, `memblock-reserved`, `physmem-complete`.
- Guest systemd jusqu'au login : `APKARCHY_STATE=guest-ready-systemd`,
  `Omarchy 7.2.0-rc4-g32e5e10b81d8-dirty (tty1)`, `apkarchy login:`.
- Écran noir normal : M1 est un test mémoire, pas l'affichage Hyprland.

Pas prouvé (critères PASS M1 restants) :

- `M1_FD_RECEIVED`, motifs croisés, identité memtable, `M1_RESULT=PASS` :
  aucun marqueur probe dans le journal.
- `APKARCHY_DEBAI_DEVICE_TIMEOUT=1 node=/dev/debai-wl`.

## Cause des échecs précédents (v20-v22, exit 159)

Le binaire M1 était construit glibc (`aarch64-linux-gnu` imposé par
`LLVM=1` + `scripts/Makefile.clang`), puis android29, au lieu de la chaîne
K5 exacte : NDK 27.0.12077973, cible `aarch64-linux-android30`, bionic,
wrapper no-PIE. Android tuait le processus au premier syscall (SIGSYS,
exit 159, zéro sortie). Config M1 = config K5 + seule option fonctionnelle
`CONFIG_DEBAI_M1_PHYSMEM=y` (1233 options K5, 1234 M1).

## Épinglage

- Source : `exp/m1-physmem-prototype-b@e6a38e2`, CI run 52830608675.
- Artefact kernel : `apkarchy-m1-kernel-payload` de ce run.
- Hashes des binaires : voir manifeste ajouté après téléchargement vérifié.
- Règle : réutiliser ce kernel sans recompilation ; recompiler seulement
  si le kernel change vraiment. K5 inchangé (release `k5-uml-arm64`).

## Prochaine étape

Diagnostiquer pourquoi le probe M1 ne se déclenche pas (fd DMA-BUF,
motifs croisés) et le timeout `/dev/debai-wl`, correctif groupé,
CI 100 % verte avant toute installation. Aucun merge sans GO distinct.

### Hashes vérifiés (artefact téléchargé et recalculé)

- `apkarchy-m1-kernel-payload.zip` : `b7a1eae65963cd3557e0d72295c2d03eed26835c19e08fdec62e8254b0d2cef2` (digest GitHub identique)
- `libuml-m1-physmem.so` : `47895ce0f3d5ce673d8b2bf036561e763cf725212c323bc59ac351217e334780`
- `libumlstub-m1-physmem.so` : `2fe92cfd72e82f6eb37c5647fcbc63472e750ec210f0fda404d0ea94c3a72d24` (identique au stub K5)
- `M1.config` : `f837c30b2520797e40d53df9fc51edd95699a8674f7d971d0d422e291857f2f8`
- Source noyau : `zalexdev/linux-um-arm64@32e5e10b81d8882bdaf77b71e4106a941840c750`
- Cible : `aarch64-linux-android30`, NDK noyau 27.0.12077973
- DebAI : `Ruraam/DebAI-Launcher@4ee8eaff82fb0fd399fb6c3262b4408cd4e49a05`
