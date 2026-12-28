# APKarchy — Analyse prioritaire Omamobile (aucune implémentation)

Décision de Rom le 2026-12-28 : analyser Omamobile en priorité, ne rien implémenter tant que nous ne sommes pas sûrs. Lecture seule : aucun code, aucune branche de code, aucune CI, rootfs intouchable, aucun accès appareil.

## Contexte
Première frame Hyprland FAIL sur S24+ le 2026-12-28 (rapport Iceman docs/audits-muse@faacd8b) : Hyprland 0.57.2 / Aquamarine 0.16.0 crash CBackend::create() failed, no allocator available ; pas de seatd/logind/DRM dans l'UML, backend Wayland sans compositeur parent, agent DebAI en wl_shm seul. Omamobile = Arch + Hyprland mobile, même famille qu'Omarchy ; question : sa recette de lancement contient-elle la pièce transposable à l'UML ?

## Questions, preuves à l'appui (dépôt, fichier:ligne, version)
1. Comment Omamobile lance-t-il Hyprland ? Lanceur, services systemd, seatd/logind, variables d'environnement Aquamarine/Hyprland, backend choisi, config de sortie.
2. Sur quel matériel et quelle pile graphique tourne-t-il réellement (DRM/KMS, GPU, Mesa, rendu logiciel possible) ? Mode headless/logiciel documenté ou prouvé ?
3. Quelles pièces supposent le matériel réel et sont donc non transposables à l'UML sans DRM ni seat ? Quelles pièces sont transposables telles quelles ?
4. Son shell mobile et sa config Hyprland : réutilisables dans APKarchy une fois la première frame passée ? Licence et provenance.
5. Comparaison honnête avec les voies déjà identifiées : parent wlroots headless, vkms dans K5, dmabuf dans l'agent. Omamobile change-t-il l'arbitrage, et pourquoi ?

## Livrable
Rapport d'analyse avec mécanisme prouvé, pas d'hypothèse présentée comme fait ; recommandation d'arbitrage chiffrée en périmètre ; arrêt avant toute implémentation, GO distinct de Rom requis.
