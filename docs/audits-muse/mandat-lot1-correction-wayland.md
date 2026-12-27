# APKarchy — Lot 1 correction Wayland (agent guest)

GO de Rom le 2026-12-27, branche isolée sans CI. Aucun push sur la branche CI, aucune CI, rootfs intouchable, aucun pm clear, K5 et protocole inchangés, lot 2 transport hors périmètre.

## Base
Audit du 2026-12-27 : agent source DebAI-Launcher guest/debai-wl/agent.c, pins 7dd6186 (APK) et dbde5f2 (rootfs), mêmes défauts aux deux. Corriger sur la base qui alimente réellement le binaire guest, et dire laquelle.

## Correctifs
1. Ne traiter que les entrées pollfd effectivement transmises à poll() ; ne pas consulter le nouveau client avant initialisation de son entrée (agent.c:1229-1254).
2. Traiter EAGAIN/EWOULDBLOCK de recvmsg non bloquant comme absence momentanée de données, pas comme déconnexion (agent.c:1150-1159).

## Tests déterministes exigés
Acceptation nouveau client ; connexion immédiate ; get_registry ; connexion après 60 s d'idle ; connexion après 10 min d'idle. Non-régression : campagnes/probes existants rejoués en local si possible.

## Livrable
Branche isolée, diff minimal, rapport avec fichiers:lignes, tests exécutés et résultats bruts, limitations. Arrêt avant intégration : GO distinct de Rom pour la branche CI, puis qualification S24+ par Iceman (tests ADB uniquement).
