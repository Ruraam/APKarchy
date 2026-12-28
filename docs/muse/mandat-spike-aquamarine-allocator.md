# APKarchy — Spike Aquamarine : allocator, seat, wlroots vs vkms

GO de Rom le 2026-12-28. Analyse seule : aucun code, aucune branche de code, aucune CI, rootfs intouchable, aucun accès appareil. Ne rien implémenter tant que nous ne sommes pas sûrs.

## Contexte
Première frame Hyprland FAIL S24+ 2026-12-28 (Iceman docs/audits-muse@faacd8b) : Aquamarine 0.16.0, CBackend::create() failed, no allocator available, pas de seatd/logind/DRM, backend Wayland sans parent, agent DebAI wl_shm seul. Analyse Omamobile close : pile matérielle réelle, ne change pas l'arbitrage ; session logind transposable pour le seat, shell/config mobile après première frame.

## Questions, preuves à l'appui (source Aquamarine 0.16.0 / Hyprland 0.57.2, fichier:ligne)
1. Création de backend Aquamarine : ordre d'essai DRM/Wayland/headless, conditions exactes de chaque backend, où naît « no allocator available », quels allocateurs existent (GBM, dmabuf, shm) et leurs prérequis.
2. Backend headless Aquamarine : existe-t-il en 0.16, comment s'active-t-il, quel allocateur utilise-t-il, peut-il fonctionner sans DRM ni parent Wayland ? Preuve par le code, pas par la doc seule.
3. Parent wlroots headless : un compositeur wlroots headless en rendu logiciel expose-t-il zwp_linux_dmabuf_v1 utilisable par Aquamarine niché ? Quels paquets dans le rootfs Arch actuel (cage/sway/labwc), versions, périmètre d'intégration.
4. vkms dans K5 : config requise, allocateur GBM/Mesa sur vkms en logiciel, seat requis ou contournable, impact sur la référence K5 stable, périmètre rebuild/requalification.
5. Seat : session logind réelle faisable dans l'UML (systemd-logind présent, /run/seatd.sock, groupes video/input) ? Le seat est-il bloquant indépendamment de l'allocateur, ou seulement en cascade ?
6. Arbitrage final : voie recommandée, périmètre chiffré, risques, critères de qualification première frame, ce qui reste inconnu et comment le prouver au moindre coût.

## Livrable
Rapport d'analyse sourcé, recommandation nette, arrêt avant implémentation. GO distinct de Rom requis pour tout code.
