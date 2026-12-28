# APKarchy — Spike SHMAllocator Aquamarine

GO de Rom le 2026-12-28 : analyse puis prototype isolé. Branche isolée sans CI, aucun push branche CI, rootfs intouchable, aucun accès appareil, K5 inchangé. Arrêt avant intégration, GO distinct requis.

## Contexte
Spike Aquamarine clos : headless sans allocateur, parent wlroots exige dmabuf+DRM, vkms incompatible UML NO_IOMEM/K5 sans DRM, seat secondaire. Voie retenue : allocateur logiciel CPU/SHM, buffers accessibles, rendu logiciel, frames vers agent DebAI wl_shm. Inconnue décisive : le renderer Hyprland 0.57.2 peut-il rendre dans des buffers CPU génériques sans dépendance GBM cachée ?

## Phase 1 — Analyse (preuves fichier:ligne, Aquamarine 0.16.0 / Hyprland 0.57.2)
1. Interface IAllocator et swapchain : contrat exact, formats, modifiers, synchronisation, ce qu'un SHMAllocator doit implémenter.
2. Renderer Hyprland : chemins GLES/llvmpipe/pixman éventuels, où les buffers sont consommés, dépendances GBM/EGL cachées, import CPU possible ou non.
3. Point d'injection minimal : où créer l'allocateur SHM quand aucun FD DRM (Backend.cpp), patch le plus petit possible, coût de maintenance du fork à chaque montée de version.
4. Verdict phase 1 : faisable / faisable avec patch renderer borné / infaisable, avec preuves. Si infaisable : arrêt, rapport, aucun prototype.

## Phase 2 — Prototype isolé (seulement si phase 1 faisable)
1. Branche isolée, patch minimal Aquamarine (+ Hyprland si phase 1 l'exige, borné et justifié).
2. Preuve locale/CI-less : Hyprland démarre headless sans DRM/seat, swapchain SHM créée, frame rendue et capturée, cycles publication/libération répétés sans blocage ni fuite.
3. Rapport : diff complet, tests exécutés résultats bruts, limitations, taille du patch et stratégie de rebase.

## Critères de sortie
Première frame logicielle prouvée hors appareil ; aucun rootfs, K5, transport ou agent modifié ; qualification S24+ seulement après GO distinct de Rom, Iceman ADB uniquement.
