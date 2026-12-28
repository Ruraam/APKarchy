# APKarchy — Phase 2 prototype SHMAllocator (sans memfd)

GO de Rom le 2026-12-28, après phase 1 faisable avec patch renderer borné. Branche isolée sans CI, aucun push branche CI, rootfs/K5/agent/transport intouchés, aucun accès appareil. Arrêt avant intégration.

## Contrainte memfd
Décision Rom 2026-12-28 : memfd seulement après la partie graphique terminée. Stockage SHM sans memfd : fichier tmpfs ou mmap anonyme. Aucun memfd_create dans le prototype, ni direct ni via bibliothèque.

## Périmètre (phase 1)
Aquamarine 0.16.0 : CSHMAllocator/CSHMBuffer, sélection SHM pour headless sans DRM uniquement, swapchain compatible SSHMAttrs. Hyprland 0.57.2 : EGL surfaceless, renderbuffer FBO indépendant DMA-BUF, readback glReadPixels vers SHM, synchronisation logicielle optionnelle sans affaiblir le chemin matériel.

## Preuves exigées
Backend headless sans DRM/seat ; allocateur et swapchain SHM créés/reconfigurés ; format/stride/taille validés ; EGL surfaceless initialisé, pilote logiciel réel nommé ; Hyprland démarre, image connue rendue, readback vérifié au contenu ; cycles allocation/publication/libération répétés sans blocage ni fuite. Tests exécutés, résultats bruts.

## Livrable
Branche isolée, diff complet des deux dépôts, taille du patch, stratégie de rebase/coût fork, limitations. Qualification S24+ seulement après GO distinct, Iceman ADB uniquement.

## Amendement 2026-12-28 — CI de preuve sur les forks
Forks créés par Rom : Ruraam/aquamarine, Ruraam/Hyprland. Environnement ChatGPT sans réseau Git ni compilation locale : CI GitHub Actions autorisée sur les branches isolées des deux forks uniquement, comme environnement de compilation et de preuve. Aucune CI APKarchy, rootfs/K5/agent/transport intouchés, sans memfd, arrêt avant intégration. Dépôt mélangé Aquamarine/Hyprland écarté par Rom sur avis Muse : forks séparés pour rebase et provenance.
