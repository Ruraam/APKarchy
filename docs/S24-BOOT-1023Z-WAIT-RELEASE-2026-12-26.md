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

**Correction de Rom le 2026-12-26 à 11:29 CET** : « Je n'avais pas mis
à jour effectivement ». L'APK du run CI vert 51931288937 n'était donc
**pas** installé pour ce boot ; c'est le même APK qu'au boot de
04:01:10Z, comme le chemin d'installation identique le suggérait.
L'absence de ligne `wait release` à 10:23:23Z, contre sa présence à
04:01:10Z sur le même binaire, établit l'**intermittence** du défaut
d'origine — cohérent avec l'hypothèse 1 du diagnostic (complétion
parasite/périmée consommée au premier poll, pas à chaque boot). Elle
ne dit rien du correctif filtré par séquence, pas encore testé sur
matériel.

## Vrai dernier log transmis par Rom (11:30 CET)

Le log complet suivant corrige et complète la lecture ci-dessus :

- Session 10:23:23Z terminée : la ligne
  `DEBAI_AGENT: transport: wait release: Protocol error` est bien
  apparue, après le prompt, avant l'arrêt ; arrêt propre ensuite
  (`APKARCHY_PROCESS_EXIT=0`, `APKARCHY_ELAPSED_MS=242090`,
  `stopped-by-user`). L'erreur n'était donc pas absente de la session,
  seulement absente de l'extrait transmis à 11:25. Sur l'ancien APK :
  erreur présente à 04:01Z et à 10:23Z, une fois par session observée,
  sans répétition visible dans les logs transmis.
- **Nouvelle session 10:27:53Z (11:27 Paris)** : chemin d'installation
  différent (`~~aX5oAdbG4NiUV2WDuKcFDw==/...K9kUjrfx48s6U0y3j2hhwQ==`),
  donc APK mis à jour installé entre les deux sessions. Boot normal
  K5/seccomp, rootfs existant conservé, `guest-ready-systemd`, quatre
  témoins agent, `/dev/debai-wl` ouvert, écoute
  `/run/apkarchy/wayland-0`, `APKARCHY_DEBAI_AGENT_READY=1`, prompt
  `apkarchy login:` atteint, **aucune ligne `wait release`** dans
  l'extrait transmis. Le log s'arrête au prompt : idle de 60 s et
  arrêt propre pas encore rapportés pour cette session.

## Fin de la session 10:27:53Z (log transmis à 11:31 CET)

- Session terminée proprement : `APKARCHY_PROCESS_EXIT=0`,
  `APKARCHY_ELAPSED_MS=213645`, `stopped-by-user`. Durée totale 213 s,
  donc idle au prompt largement supérieur à 60 s après l'agent prêt.
- **Mais** la ligne `DEBAI_AGENT: transport: wait release: Protocol
  error` est présente, une fois, **après** `APKARCHY_STATE=stopping` /
  `STOP_REQUESTED pid=16104 method=hostfs-systemd-poweroff`, avant la
  sortie du processus.
- Motif commun aux trois sessions avec agent (04:01Z, 10:23Z, 10:27Z,
  ancien et nouvel APK) : une seule ligne, toujours en fin de session,
  au voisinage immédiat de l'arrêt demandé ; jamais de répétition en
  idle dans les logs transmis. Le filtrage par séquence n'a donc pas
  supprimé cette occurrence d'arrêt, ou l'APK installé ne contient pas
  le driver filtré — les deux restent à distinguer par le code/les
  artefacts, pas par ce log seul.
- Hypothèse à diagnostiquer avant tout nouveau correctif : course
  d'arrêt (backend vhost fermé ou complétion d'arrêt consommée par un
  `WAIT_RELEASE` en vol pendant le poweroff), plutôt que défaut d'idle.
  Le critère de clôture « aucune ligne wait release » n'est pas rempli
  en l'état ; en revanche l'idle long sans erreur est prouvé.

## Preuve encore requise (ordre de Rom)

1. ~~Installer l'APK du run vert~~ — fait entre 10:23Z et 10:27Z
   (nouveau chemin d'installation).
2. ~~Boot normal, quatre témoins agent~~ — prouvé à 10:27:53Z.
3. ~~Idle ≥ 60 s~~ — prouvé (213 s de session) ; ligne `wait release`
   présente une fois à l'arrêt, critère strict non rempli.
4. ~~Arrêt propre exit 0~~ — prouvé à 10:27Z.
5. Diagnostic de l'occurrence d'arrêt, correctif borné, retest S24+.
6. Vrai client Wayland : connexion, surface, frame présentée,
   release/ACK sans erreur transport.
7. Seulement ensuite : APK final, maintenance désactivée par défaut.
