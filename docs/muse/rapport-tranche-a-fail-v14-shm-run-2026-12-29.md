# APKarchy — tranche A, FAIL v14 sur création du fichier SHM

Date : 2026-12-29, vers 06:01 CET, Galaxy S24+ de Rom.

## Séquence exécutée

1. CI #339 (run `52451986824`) annoncée verte par Rom ; APK `versionCode 14` installé par-dessus.
2. Guest arrêté proprement après installation (`stopped-by-user`, code de sortie 0, capture Rom).
3. Guest redémarré jusqu'à `guest-ready-systemd` (PID 17649, capture Rom).
4. Un tap « Lancer Hyprland ». Surface restée noire, toast « Hyprland: No Hyprland session is running », guest toujours prêt (capture Rom).
5. Journal complet copié par Rom et lu par Muse.

## Preuves du journal

- Session v14 : `APKARCHY_SESSION_START utc=2026-12-29T04:58:48Z`, `version=0.1.6 versionCode=14`, K5, RAM 2048 Mio, rootfs 19 793 969 152 octets.
- Agent prêt : `DEBAI_AGENT: transport: /dev/debai-wl open (event-release v3)`, écoute sur `/run/apkarchy/wayland-0`.
- Requête : `APKARCHY_HYPRLAND_LAUNCH_REQUESTED id=hyprland-1-96996446 requested_uid=1000`.
- Hyprland démarre : signature `c94ca9b5d596b00e1d30559a7ec8c8c069fc4b7f_1798520381_533843142`, socket IPC `.socket.sock` présent.
- Output sélectionné explicitement : `APKARCHY_FRAME_STREAM_OUTPUT_SELECTION=explicit output=APKARCHY-HEADLESS`.
- Protocole confirmé : `zwlr_screencopy_manager_v1 manager_version=3 damage_request=copy_with_damage`.
- Échec exact : `APKARCHY_FRAME_STREAM_FAIL reason=initial-screencopy-request errno=13`.

Le correctif v14 a donc fonctionné : `STREAMER` est transmis, le streamer démarre, négocie le protocole et sélectionne l'output. L'échec est plus loin.

## Diagnostic Muse, vérifié au code

Branche `work/shm-first-frame-integration-2026-12-28` à `535b6f34b4c79df11099f0de529f11ba91b68066`, fichier `scripts/wayland-frame-streamer.c` :

- `create_shared_file()` ligne 100 crée le fichier SHM par `mkstemp("/run/apkarchy-frame-shm-XXXXXX")`, directement à la racine de `/run`.
- Le streamer tourne en `alarm` uid 1000 ; `/run` appartient à root et n'est pas inscriptible par `alarm`. `mkstemp` échoue donc en `EACCES`, errno 13, exactement l'errno journalisé.
- `start_capture()` appelle `make_capture_buffer()` après la négociation screencopy ; son échec remonte en `initial-screencopy-request` avec l'errno de `mkstemp`. Le libellé est trompeur : la requête screencopy elle-même a réussi.
- L'ancien forwarder, lui, créait son fichier SHM sous `TMPDIR` ou `/tmp` (`scripts/wayland-image-forwarder.c`), inscriptible par `alarm` : c'est pourquoi la première frame passait.

## Correctif demandé à ChatGPT

Message livré à Rom le 2026-12-29, prêt à coller :

- Créer les fichiers SHM du streamer dans `XDG_RUNTIME_DIR` (déjà `/run/apkarchy/user-1000`, propriété `alarm`, mode 0700, tmpfs) avec validation du chemin absolu, repli `/tmp` seulement si la variable est absente ou invalide ; jamais la racine de `/run`. Même fonction pour le buffer de capture et les buffers agent.
- Instrumenter les sous-causes de `start_capture()` : distinguer roundtrip, buffer non vu, buffer incomplet, frame failed, échec d'allocation du buffer de capture, avec errno seulement quand il vient de l'appel qui a échoué.
- Assertion CI qui aurait attrapé ce défaut : le streamer ne contient plus de chemin SHM codé en dur sous `/run/` racine, et un test d'exécution de la création SHM sous un uid non root ou dans un répertoire runtime de test.
- `versionCode 15`, même signature, invariants inchangés : K5 non reconstruit, rootfs jamais remplacé ni retéléchargé, agent/transport inchangés, runtime r3 inchangé, pas de memfd/GPU/X11/shell, RAM 2 Gio.
- Un lot, un run ; aucun commit docs sur la branche CI ; arrêt après CI verte, Rom installe et teste lui-même, sans réinstaller le watcher (inchangé).

## État

Tranche A toujours non qualifiée sur appareil. Guest et agent vivants après l'échec. Aucune mesure FPS/CPU collectée, le streamer mourant avant la première frame.
