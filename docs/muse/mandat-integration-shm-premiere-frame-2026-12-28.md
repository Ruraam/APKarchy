# Mandat — Intégration SHM Aquamarine/Hyprland et première frame S24+

Date : 2026-12-28. GO de Rom donné le 2026-12-28 après cycle CI 100 % vert des forks.

## État prouvé (phase 2 close)

- Fork `Ruraam/aquamarine`, branche `prototype/shm-allocator-phase2`, HEAD `886f632` : allocateur SHM sans memfd (fichier temporaire `/dev/shm`), test `shmHeadless` vert (headless sans DRM/seat, swapchain, 128 cycles, aucun FD fui).
- Fork `Ruraam/Hyprland`, branche `prototype/shm-renderer-phase2` : EGL surfaceless sans DRM, FBO indépendant DMA-BUF, readback `glReadPixels` vers SHM, synchronisation logicielle. Suite complète verte : 309/309 hyprtester, 853/853 Google Tests, builds Arch et Nix, Code Style, Security. Preuves brutes : `DRMFD: -1`, 432 buffers SHM acquis, 11 495 readbacks vérifiés, zéro pixel nul, aucun memfd.

## Objectif du lot

Première frame Hyprland affichée sur l'écran Android du S24+, via la chaîne existante : Hyprland headless logiciel dans le guest UML → capture/forwarder → agent DebAI (`/run/apkarchy/wayland-0`, transport lot 2 qualifié) → présentation Android (P1-P4 qualifiés).

## Périmètre

1. Construire Aquamarine et Hyprland patchés pour le guest Arch ARM64 (rootfs Omarchy 4.6.3 existant), versions épinglées aux forks ci-dessus.
2. Déployer dans le rootfs existant en place, sans le remplacer ni le retélécharger (19 793 969 152 octets, marqueur à vérifier avant/après).
3. Réutiliser le lanceur première frame existant (`feat/hyprland-software-first-frame`, CI #293) en remplaçant le binaire Hyprland stock par le binaire patché ; une seule frame, pas de boucle continue, pas de clavier/tactile/resize/Quickshell.
4. Branche CI APKarchy uniquement après relecture Muse ; même signature APK, installation par-dessus, jamais désinstallation.
5. Qualification appareil par Iceman ADB uniquement, après GO distinct de Rom sur l'APK candidat.

## Garde-fous

- Aucun memfd (décision Rom : memfd seulement après la partie graphique terminée).
- K5 inchangé, agent et transport intouchés, rootfs jamais remplacé/retéléchargé, aucun `pm clear`.
- Arrêt avant fusion sur main ; rapport avec logs bruts, hashes, matrice de preuves.
- Tout échec = arrêt et soumission à Rom, aucun repli silencieux.

## Critères de réussite

- Hyprland démarre en headless logiciel dans le guest, sans seatd/logind/DRM.
- Une frame rendue, capturée, transmise à l'agent DebAI et affichée sur l'écran Android.
- État final propre : guest et agent prêts, rootfs intact (taille et marqueur inchangés).
