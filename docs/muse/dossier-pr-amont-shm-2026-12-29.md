# Dossier PR amont — SHMAllocator Aquamarine + renderer Hyprland (2026-12-29)

Préparé sur décision de Rom après première frame PASS S24+
(`docs/audits-muse@9425a30`). Rien n'est ouvert en amont : ce dossier
prépare, l'ouverture des PR demande un GO distinct de Rom.

## État des branches (relu le 2026-12-29)

- `Ruraam/aquamarine` `prototype/shm-allocator-phase2` @ `886f6322`,
  base v0.16.0 `b77d6764`, 19 commits dont ~10 de CI/test.
- `Ruraam/Hyprland` `prototype/shm-renderer-phase2` @ `c94ca9b5`,
  base v0.57.2 `11cbc6c5`, 25 commits dont ~14 de CI/test/formatage.

## Nettoyage avant PR (obligatoire)

1. Rebase des deux branches sur les `main` amont actuels
   (hyprwm/aquamarine, hyprwm/Hyprland), pas sur les tags épinglés.
2. Squash en séries lisibles :
   - Aquamarine : interface+implémentation allocateur SHM tmpfs,
     sélection headless sans DRM, type d'allocateur dédié, test
     lifecycle headless. Retirer les commits CI de déclenchement.
   - Hyprland : mode renderbuffer SHM, readback GL, EGL surfaceless
     sans DRM, fences optionnelles côté logiciel (exigence matérielle
     conservée), tests VM. Retirer CI/formatage, garder le correctif
     hyprpaper `1532b9e` en PR séparée si toujours absent en amont.
3. Vérifier qu'aucun chemin matériel n'est affaibli : DRM/GBM inchangés,
   sélection SHM uniquement headless sans DRM.
4. CI des forks verte après rebase, puis seulement ouverture.

## PR 1 — hyprwm/aquamarine

Titre proposé : `allocator: add SHM allocator for DRM-less headless backend`

Corps (EN, prêt à coller) :

> The headless backend currently has no allocator of its own: without a
> DRM fd or a parent Wayland compositor exposing linux-dmabuf, backend
> creation fails with "no allocator available". This adds a tmpfs-backed
> SHM allocator (CSHMAllocator/CSHMBuffer) selected only for DRM-less
> headless, with swapchain support and a lifecycle test (128
> reconfigure cycles, fd accounting).
>
> Hardware paths are untouched. Proven in CI and on real hardware:
> Hyprland running headless in a UML guest on an Android phone
> (Galaxy S24+, no root), first frame captured 2026-12-29.

## PR 2 — hyprwm/Hyprland

Titre proposé : `renderer: support SHM buffers via surfaceless EGL + readback`

Corps (EN, prêt à coller) :

> Companion to the Aquamarine SHM allocator PR. When buffers are SHM
> (DRM-less headless), initialize EGL surfaceless, render into an
> independent FBO and read back into the SHM buffer with glReadPixels.
> Native fence entry points become optional on the software path only;
> hardware requirements are preserved.
>
> Tests: 309/309 hyprtester, 853/853 Google Tests in the Nix VM,
> readback content verified non-blank. Real hardware: first frame on
> Galaxy S24+ inside UML, 2026-12-29, output 1920x1080.

## Ordre et risques

- Aquamarine d'abord, Hyprland ensuite en référençant la première.
- Risque principal : refus de principe du readback logiciel en amont.
  Réponse préparée : chemin strictement opt-in headless sans DRM,
  aucun coût sur le chemin matériel, compatibilité élargie
  (conteneurs, VM sans GPU, Android/UML, CI).
- Si refus : forks épinglés conservés, doctrine builds épinglés
  inchangée, aucun blocage APKarchy.
