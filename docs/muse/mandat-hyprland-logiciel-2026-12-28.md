# APKarchy — Mandat Hyprland logiciel, première session (2026-12-28)

GO explicite de Rom le 2026-12-28 : continuer vers Hyprland après qualification
complète P4 A à E et lot 2 qualifié S24+.

## Objectif

Première session Hyprland/Omarchy affichée sur l'écran Android, rendu logiciel
d'abord, dans le rootfs Arch existant. Xclipse côté hôte ensuite, hors périmètre.

## Cadre

- Branche isolée sans CI d'abord, arrêt avant l'appareil, tout poussé sur GitHub,
  rien en local seulement. Rootfs existant conservé intégralement : aucun
  téléchargement, remplacement ni rebuild ; déploiement en place avec sauvegarde
  et retour arrière seulement sur GO distinct.
- K5 seul runtime, config inchangée. Transport lot 2 qualifié : ne pas le rouvrir.
- Memfd seulement après la partie graphique terminée, décision Rom 2026-12-28.
- Entrées clavier et tactile, redimensionnement : périmètre à concevoir par étapes
  mesurées, première frame Hyprland d'abord, bureau utilisable ensuite.

## Travail demandé

1. État des lieux au code et au rootfs de référence : ce qui existe déjà pour
   lancer Hyprland/Omarchy dans l'invité, ce qui manque, risques.
2. Conception de la première étape minimale : lancement session, sortie Wayland
   vers l'agent debai-wl, présentation Android existante, critères de preuve.
3. Implémentation de cette première étape sur branche isolée, tests réels,
   limitations honnêtes. Arrêt avant CI et avant appareil.

## Rapport attendu

Conception, implémentation, branches et HEAD exacts, preuves exécutées,
limites, prochaine porte proposée. Retour Muse puis audit avant CI.
