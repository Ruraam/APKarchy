# APKarchy — boot S24+ 10:23:23Z, lecture WAIT_RELEASE (2026-12-26)

Log complet transmis par Rom le 2026-12-26 (historique de sessions depuis
00:51:30Z). Seul le dernier boot est analysé ici.

## Dernier boot : session 2026-12-26T10:23:23Z (11:23 Paris)

- APK 0.1.2 / versionCode 3, K5, 512 Mio, 4 CPU, seccomp, backend
  debai-wl prêt sur `vhost.sock`, rootfs existant conservé
  (19 793 969 152 octets).
- `guest-ready-systemd` + témoin hostfs.
- Quatre témoins agent dans l'ordre :
  `APKARCHY_DEBAI_AGENT_UNIT_STARTED=1`,
  `APKARCHY_DEBAI_DEVICE_READY=1 node=/dev/debai-wl`,
  `APKARCHY_DEBAI_AGENT_LAUNCH_ATTEMPTED=1`,
  `DEBAI_AGENT: transport: /dev/debai-wl open`,
  `DEBAI_AGENT: agent listening on /run/apkarchy/wayland-0`,
  `APKARCHY_DEBAI_AGENT_READY=1 endpoint=/run/apkarchy/wayland-0`.
- Prompt `apkarchy login:` atteint.
- **Aucune ligne `wait release: Protocol error`** dans ce boot, alors
  qu'elle était présente au boot de 04:01:10Z.
- Le log s'arrête au prompt : durée d'idle non mesurée, aucun arrêt
  propre montré, aucun client Wayland, aucune frame.

## Réserve de provenance (importante)

Le chemin d'installation de l'APK dans `APKARCHY_CMD`
(`/data/app/~~H0nB9IbMTKPAMcJA5zuCfw==/dev.ruraam.apkarchy-xo66XCFYtg9MqIqWfFZAIQ==/`)
est **identique** à celui des sessions de maintenance et du boot de
04:01:10Z. Rien dans le log ne prouve que l'APK du run CI vert
51931288937 (commit `b48c970`, noyau K5 reconstruit avec le driver
filtré par séquence épinglé depuis DebAI-Launcher `7dd6186`) a été
installé avant ce boot. L'absence d'erreur peut donc aussi bien être
l'intermittence du défaut d'origine (complétion parasite consommée au
premier poll, hypothèse 1 du diagnostic) qu'un effet du correctif.

**Provenance confirmée par Rom le 2026-12-26 à 11:26 CET** : l'APK du
run CI vert 51931288937 était bien installé avant ce boot (le chemin
d'installation inchangé s'explique par la mise à jour en place, même
versionCode 3). L'absence de ligne `wait release` vaut donc pour le
noyau K5 reconstruit avec le driver filtré par séquence.

Ce boot établit : agent démarré, transport ouvert, écoute Wayland,
aucune erreur WAIT_RELEASE visible sur cette session avec le correctif.
Il ne clôt pas encore la qualification : durée d'idle non mesurée et
arrêt propre non montré dans le log transmis.

## Preuve encore requise (ordre de Rom)

1. ~~Installer l'APK du run vert~~ — fait, confirmé par Rom.
2. ~~Boot normal, quatre témoins agent~~ — prouvé à 10:23:23Z.
3. Idle explicite d'au moins 60 s sans ligne `wait release`
   (session en cours au prompt, ou nouveau boot chronométré).
4. Arrêt propre `APKARCHY_PROCESS_EXIT=0` rapporté.
5. Vrai client Wayland : connexion, surface, frame présentée,
   release/ACK sans erreur transport.
6. Seulement ensuite : APK final, maintenance désactivée par défaut.
