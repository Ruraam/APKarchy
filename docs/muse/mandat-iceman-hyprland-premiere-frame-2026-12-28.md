# APKarchy — Mandat Iceman Hyprland première frame appareil (2026-12-28)

GO explicite de Rom : test Hyprland sur le S24+. APK CI #293 installé par-dessus,
guest démarré PID 4803, aucun bouton Hyprland dans l'UI, déclenchement guest attendu.

## Travail demandé, appareil réel

1. Lire l'implémentation `feat/hyprland-software-first-frame@670e057` et le correctif
   `0cf7d397` : comment la première frame se déclenche exactement.
2. Exécuter ce déclenchement sur le S24+ par ADB, redémarrage guest autorisé si la
   préparation hostfs l'exige. Rootfs intouchable : aucun téléchargement, remplacement,
   réparation, déploiement agent ni bouton maintenance. Aucun memfd.
3. Prouver la frame Hyprland affichée : journal, marqueurs forwarder et agent,
   capture d'écran Android si possible. Verdict honnête, échec exact si échec.
4. État final guest prêt, rootfs 19 793 969 152 octets et marqueur vérifiés.
5. Rapport poussé sur GitHub APKarchy `docs/audits-muse`, rien en local seulement.
   Aucune fusion, aucun correctif sans GO distinct.
