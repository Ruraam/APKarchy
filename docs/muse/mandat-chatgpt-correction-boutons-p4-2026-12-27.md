# APKarchy — Correction boutons P4 hors écran (2026-12-27)

GO de Rom le 2026-12-27 : correction boutons, CI, puis reprise Iceman.

Défaut prouvé sur l'appareil et au code (`MainActivity.java`, rangée P4 lignes 154-253,
HEAD CI `b8bd8f1`) : six boutons dans une rangée horizontale non défilante,
« Installer watcher P4 » et « Retirer watcher P4 » hors écran à droite, inatteignables.
Capture de Rom et rapport Iceman concordants ; blocage archivé dans
`mandat-iceman-watcher-p4-de-2026-12-27.md` sur cette branche.

Travail demandé à ChatGPT :

1. Rendre tous les boutons P4 atteignables sur l'écran du S24+ : rangée en deux
   lignes ou équivalent, libellés lisibles, aucun bouton coupé. Vérifier aussi que
   les boutons maintenance/terminal restent atteignables par défilement vertical.
2. Correction minimale, aucun autre changement fonctionnel. Push direct sur la
   branche CI `fix/apk-rootfs-patch-button` autorisé par ce GO, CI automatique
   autorisée. Une seule relance si échec d'infrastructure documenté ; échec de
   compilation ou test = arrêt avec erreur exacte.
3. Rapport : nouveau HEAD, run et verdict CI, tests exécutés, artefact et digests
   archive/APK distincts, `build-guest` sauté.
4. Arrêt après la CI : aucun accès appareil, la reprise watcher/D/E revient à
   Iceman par mandat Muse. Aucune fusion sur `main`.
