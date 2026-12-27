# APKarchy — Rapport Iceman : C conforme, FD, préflight D arrêté (2026-12-27)

## Rapport Iceman, intégral

## Vérification 1 (C, campagne `p4-1-150040126-9`) — conforme

Ordre extrait de `/tmp/c3_full_seg.txt` (offsets octets) :

- Gen 61 (`RETIRING` @54863, `DESTROYED` @55215)
  - `seq=620489 VALIDATED` @43571 (avant RETIRING)
  - `seq=620489 PRESENT_COPY_BEGIN` @43830 (avant RETIRING)
  - `seq=620489 PRESENT_COPIED` @44109 (avant RETIRING)
  - `seq=620489 BUFFER_RELEASED` @44307 (avant RETIRING)
  - `seq=620489 PRESENT_POSTED` @55113 (après RETIRING, avant DESTROYED)
- Gen 62 (`RETIRING` @256585, `DESTROYED` @258323)
  - `seq=621260 VALIDATED` @227846 (avant RETIRING)
  - `seq=621260 PRESENT_COPY_BEGIN` @248599 (avant RETIRING)
  - `seq=621260 PRESENT_COPIED` @248972 (avant RETIRING)
  - `seq=621260 BUFFER_RELEASED` @249454 (avant RETIRING)
  - `seq=621260 PRESENT_POSTED` @257897 (après RETIRING, avant DESTROYED)

Copie commencée/terminée avant `RETIRING` pour les 2 séquences ; post engagé avant `RETIRING` terminé avant `DESTROYED`. **Test C conforme** selon le mandat amendé (682fd0a).

## Vérification 2 — `fd_count` / FD processus

- `campaign-end` observés : C-7 `fd_count=190`, C-8 (probe broken pipe) `fd_count=188`, C-9 `fd_count=201` (tendance haussière sur les campagnes).
- Snapshot PID `10747` (`dev.ruraam.apkarchy`) via `run-as` (accessible) au moment du snapshot : **153 FD** total. Répartition par type :
  - 38 `apex-file`
  - 17 `dev:ashmem` (même nom `...2cb6b7d7aed7`)
  - 15 `system-file`
  - 13 `socket`
  - 11 `anon_inode:eventfd`
  - 10 `dev:null`
  - 8 `anon_inode:eventpoll`
  - 7 `pipe`
  - 4 `sysfs`
  - 2 `dev:renderD128` (GPU)
  - 1 `anon_inode:userfaultfd`, 1 `anon_inode:10747`, 1 `dev:hwbinder`, 1 `dev:binder`, 1 `dev:urandom`, 1 `dev:pmsg0`, 1 fichier UML tmp (`/data/data/dev.ruraam.apkarchy/files/uml-runtime/tmp/#272415`), 1 APK app, le reste overlays/resource-cache/framework.
- Pas de `dmabuf` visible dans `/proc/10747/fd` au snapshot. Écart 201 (métrique campagne-end) vs 153 (snapshot post-campagne) : mesure à des instants différents / périmètre de comptage potentiellement différent.

## Préflight D — arrêt (critère de séquence)

Après reconnexion ADB (`192.0.0.4:33651`), depuis `TerminalActivity` (portrait forcé temporairement pour UI, puis restauré) :

1. Probe 8 : `APKARCHY_WL_PROBE_CONNECT ... frames=8` → `get_registry: Broken pipe` (échec).
2. (Envoi non effectif, champ resté vide — non compté comme probe.)
3. Probe 8 : `APKARCHY_WL_PROBE_CONNECT ... frames=8` → `get_registry: Broken pipe` (échec).
4. (Envoi non effectif — non compté.)
5. Probe 8 : `APKARCHY_WL_PROBE_CONNECT ... frames=8` → `get_registry: Broken pipe` (échec).

Séquence obtenue sur les probes réellement exécutés : **Broken pipe, Broken pipe, Broken pipe** (3/4 max). Un Broken pipe n'a pas été suivi d'un PASS → **arrêt, aucun gros run D lancé, E non lancé** (mandat amendé).

## État final

- UML : actif, `guest-ready-systemd`, PID 10955, code sortie `(aucun)`.
- Rootfs guest : `19793969152` octets (inchangé).
- Rotation : `accelerometer_rotation=1`, `user_rotation=0` (restauré).
- Focus courant : `TerminalActivity` APKarchy (dernier état après tentatives de préflight).
- Aucune modification hors lecture/log/UI/rotation temporaire restaurée ; aucun `pm clear`, aucune install/désinstall, aucun push/CI/fusion.

## Lecture Muse (2026-12-27, après rapport)

- **Test C conforme, prouvé** : copies des seq 620489 et 621260 commencées et terminées
  avant `RETIRING`, posts terminés avant `DESTROYED`. Rotation sous charge qualifiée.
- FD : snapshot post-campagne 153 contre 201 en fin de campagne. L'écart peut venir de
  l'instant de mesure, mais la tendance campaign-end (175 → 179 → 183 → 190 → 188 → 201)
  reste inexpliquée. Types à surveiller : 17 ashmem, 11 eventfd, 8 eventpoll, 13 sockets.
  Il faudra une référence à froid (processus app fraîchement démarré) et un snapshot
  immédiatement en fin de campagne pour trancher fuite ou transitoire.
- **Préflight D : 3 Broken pipe consécutifs**, motif dégradé par rapport aux séquences
  précédentes (un échec puis un PASS). L'agent accepte la connexion puis la ferme avant
  `get_registry`. Hypothèses à tester, non établies : table clients/objets de l'agent
  saturée après de nombreux runs, FD guest non fermés côté agent, agent bloqué dans
  l'attente transport. Diagnostic lecture seule côté guest avant tout redémarrage de
  l'agent ou de la session : état du service, journal, nombre de FD du processus agent,
  sockets Wayland ouvertes.
- D et E toujours non exécutés. Iceman a respecté la règle d'arrêt.
