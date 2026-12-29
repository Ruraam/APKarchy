# Mandat ChatGPT — rebase + squash des forks pour PR amont (2026-12-29)

Référence : dossier `docs/audits-muse@ebb70ee`
(`docs/muse/dossier-pr-amont-shm-2026-12-29.md`), première frame PASS
`9425a30`. GO de Rom le 2026-12-29 ~03:51 CET pour la préparation,
**pas** pour l'ouverture des PR.

## Règles

- Branches prototype intactes, jamais réécrites :
  `Ruraam/aquamarine prototype/shm-allocator-phase2@886f6322`,
  `Ruraam/Hyprland prototype/shm-renderer-phase2@c94ca9b5`.
  Le runtime APKarchy épinglé en dépend, on n'y touche pas.
- Nouvelles branches : `upstream-pr/shm-allocator` (aquamarine),
  `upstream-pr/shm-renderer` (Hyprland), rebasées sur les `main`
  amont actuels hyprwm, hash de base rapporté.
- Aucune PR ouverte, aucun commentaire amont, arrêt avant ouverture.
- Corrections CI groupées : verdict complet, un lot, un run par dépôt.

## Aquamarine — série cible, 4 commits maximum

1. `allocator: add tmpfs-backed SHM allocator` (interface + implémentation)
2. `backend: select SHM allocator for DRM-less headless`
3. `allocator: report dedicated SHM allocator type` (si distinct en amont)
4. `test: headless SHM swapchain lifecycle` (128 cycles, fd accounting)

Retirer tous les commits CI de déclenchement et correctifs de test
intermédiaires, les fondre dans les commits ci-dessus.

## Hyprland — série cible, 5 commits maximum

1. `renderer: track SHM renderbuffer mode`
2. `renderer: render into SHM buffers with GL readback`
3. `egl: initialize DRM-less surfaceless EGL`
4. `egl: optional native fences on software path, hardware preserved`
5. `test: DRM-less SHM headless VM proof`

Correctif hyprpaper `1532b9e` : vérifier s'il existe déjà en amont ;
si absent, branche séparée `upstream-pr/hyprpaper-applying-error`,
un commit, pas mélangé à la série SHM. Retirer CI/formatage intermédiaires.

## Vérifications et rapport

- Diff final par branche : fichiers, insertions/suppressions, aucun
  fichier CI de déclenchement, aucun chemin matériel affaibli
  (sélection SHM uniquement headless sans DRM, fences matérielles
  conservées), à affirmer fichier par fichier.
- CI des forks verte sur les deux nouvelles branches, runs cités.
- Rapport : branches, hash de base amont, liste des commits finaux,
  diffs résumés, runs, conflits de rebase rencontrés et résolutions.
- Arrêt avant ouverture des PR, GO distinct de Rom ensuite.
