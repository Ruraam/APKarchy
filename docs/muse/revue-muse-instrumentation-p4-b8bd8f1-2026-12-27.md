# APKarchy — Revue Muse instrumentation test P4, HEAD b8bd8f1 (2026-12-27)

Rapport ChatGPT relayé par Rom le 2026-12-27 à 17:25 CET. Branche isolée
`feat/g2-p4-test-instrumentation`, base `72bcfde`, HEAD
`b8bd8f1d9450a402461bade00de5c659a022457c`, 38 commits, diff net vérifié par Muse :
12 fichiers, +833/−41. Aucune CI, aucun accès appareil, tests non exécutés.

## Vérifié dans le code

- Watcher guest `p4-probe-watch.sh` : requête HostFS validée strictement
  (format, id, frames 8/1000/10000, timeout 100–30000 ms), socket figé
  `/run/apkarchy/wayland-0`, durée totale bornée 540 s, résultat atomique,
  une exécution à la fois. Service systemd durci (`ProtectSystem=full`,
  chemins d'écriture bornés), après agent debai-wl.
- Bouton debug Probe P4, refus si UML non prêt, watcher absent ou probe en cours.
- P4 FIN : cause racine identifiée dans le code — exception avant émission si
  campagne non drainée. Nouveau chemin : `CLOSE_REQUESTED`, drainage asynchrone,
  `END_ERROR` après 30 s, nouvelle tentative possible, erreur si session terminée
  campagne ouverte.
- ANR : lecture du journal complet sur thread UI toutes les 2 s identifiée comme
  défaut concret ; lecture déplacée hors UI, bornée à 64 Kio, copie bornée.
  Cause unique de l'ANR de 16:02 non prouvée sans trace, honnêtement rapporté.
- Workflow : branche hors déclencheurs push, `build-guest` exclu pour cette branche.
- Maintenance watcher install/rollback explicite avec sauvegarde, non actionnée.

## Réserves mineures

- Watcher en polling `sleep 0.1` côté guest : acceptable en debug, à retirer avec
  l'instrumentation ; ne pas en faire un mécanisme produit.
- Journal APK toujours non borné en écriture (8,16 Mo observés le 2026-12-27,
  spam `release_wait` du lot 2) : rotation/borne à traiter avant APK final,
  hors périmètre de ce lot.
- Compilation et 9 tests JVM restent à prouver par la CI.

## Verdict Muse

Conforme au mandat. Intégration CI sur GO de Rom, puis déploiement du watcher
et D/E par Iceman sur GO distinct.
