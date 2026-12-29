# Mandat ChatGPT — hyprctl ne voit pas l'instance Hyprland (2026-12-29)

## Verdict Muse : énorme progrès, blocage borné

Qualification S24+ APK versionCode 7, RAM 2 Gio (rapport Iceman en annexe) :

- **OOM guest clos** : `MemTotal 2075504 kB`, `oom_kill 0`, swap intact,
  Hyprland vivant stable, RSS ~227 Mio, 16 threads.
- **Backend headless SHM prouvé sur matériel** : Aquamarine headless actif,
  `Acquired SHM buffer` x3, swapchain 1920x1080 XR24 longueur 3.
  Le patch SHMAllocator fonctionne sur le S24+, ce n'est plus un prototype CI.
- Échec restant : `no-headless-output output=` parce que `hyprctl` ne voit
  pas l'instance : `HYPRLAND_INSTANCE_SIGNATURE not set!` /
  `A connection to the bus can't be made`. Pas de grim, pas de PPM, pas de frame.
- Rootfs inchangé, guest/agent vivants, aucun garde-fou franchi.
- Secondaire : aucun `APKARCHY_HOST_MEMORY`/`APKARCHY_LMK_LOG_*` dans
  `logcat -d` ; vérifier où ces traces sont écrites (fichier journal app
  ou logcat) et corriger/documenter dans le même lot.

## Diagnostic Muse (script à `d4811e9`)

- Le lanceur exporte `XDG_RUNTIME_DIR=/run/apkarchy/user-1000`, démarre
  Hyprland en arrière-plan depuis le script de session, puis appelle
  `hyprctl -j monitors` depuis le shell parent. Or
  `HYPRLAND_INSTANCE_SIGNATURE` n'est défini par Hyprland que pour ses
  processus enfants, pas pour le shell parent. Sans signature, `hyprctl`
  doit retrouver l'instance sous `$XDG_RUNTIME_DIR/hypr/<signature>/` ;
  ici il ne la trouve pas (répertoire d'instance ailleurs, par exemple
  `/tmp/hypr/`, XDG_RUNTIME_DIR non standard déjà signalé par Hyprland,
  ou hyprctl système différent du runtime).
- La boucle d'attente conditionne la sortie à `hyprctl -j monitors`
  réussi : elle brûle ~50 s et écrase `monitors.json` à vide, puis
  `hyprctl output create headless` échoue pareil, `output` reste vide.
- `hyprctl` est exigé ligne 19 depuis le PATH système, avant le préfixe
  runtime ; provenance réelle du binaire utilisé non journalisée.

## Correctif demandé (un seul lot, un seul run)

1. Découverte explicite de la signature dans le script de session, après
   détection du socket Wayland : chercher `.hyprland.sock` sous
   `$XDG_RUNTIME_DIR/hypr/*/` et `/tmp/hypr/*/`, exporter
   `HYPRLAND_INSTANCE_SIGNATURE=<nom du répertoire>`, journaliser
   `APKARCHY_HYPRLAND_SIGNATURE=<sig> socket=<chemin>`.
2. Diagnostics journalisés avant les appels hyprctl : `command -v hyprctl`,
   version, `ls` du répertoire runtime et de `hypr/`, valeurs
   `XDG_RUNTIME_DIR` et `DBUS_SESSION_BUS_ADDRESS` (présence, pas de secret).
   Utiliser explicitement le hyprctl du runtime SHM s'il existe, sinon
   celui du système, et journaliser lequel.
3. Découpler l'attente du socket de hyprctl : attendre le socket Wayland,
   puis signature, puis `hyprctl -j monitors`. Ne plus écraser
   `monitors.json` avec une sortie vide sans journaliser l'erreur hyprctl
   (stderr capturé dans le journal, pas `/dev/null`).
4. Repli capture honnête si l'output reste inconnu malgré un socket
   Wayland vivant : `grim -t ppm` sans `-o` (tous les outputs), PPM
   non vide exigé, marqueur PASS avec `output=grim-all-outputs` explicite
   si ce chemin est pris. Aucun PASS sans PPM réel ni frame forwarder.
5. Traces hôte : prouver où `APKARCHY_HOST_MEMORY` est écrit ; si logcat
   était visé et absent, corriger ; sinon documenter le fichier exact à
   relever par Iceman.
6. Invariants inchangés : `mem=2048M` démarrage normal, maintenance
   512 Mio, K5 et runtime r3 réutilisés sans rebuild, même signature
   permanente, `versionCode 8`, pas de memfd, rootfs intouchable,
   aucun effacement de données ni désinstallation.
7. Preuves locales : `bash -n` lanceur + script interne, shellcheck si
   disponible. Pousser sur `work/shm-first-frame-integration-2026-12-28`,
   verdict CI complet lu avant tout autre correctif, arrêt avant
   l'appareil : rapporter commit, run, verdict par job, taille et
   SHA-256 APK, versionCode, certificat, SHA K5.

## Annexe — rapport Iceman relayé par Rom le 2026-12-29 02:03 CET (transcription intégrale)

FAIL (reason=no-headless-output output=) — Hyprland a démarré (headless Aquamarine + swapchain 1920x1080 créé) mais `hyprctl` ne voyait pas l'instance (`HYPRLAND_INSTANCE_SIGNATURE not set!` / `A connection to the bus can't be made`) ; pas de frame/PPM.

## 1) Préflight (ADB 127.0.0.1:32805, SM-S926B)
- Package : `dev.ruraam.apkarchy` versionCode=7 versionName=0.1.4 (attendu OK)
- Rootfs : `19793969152` octets (attendu 19793969152) + `rootfs.btrfs.gz.part` 4276166187 + `rootfs.release.sha256` 65
- Processus UML/backend avant : aucun (propre)

## 2) Démarrage UML frais (RAM 2 Gio)
- Ancien guest dégradé (9495/9516) non présent. Aucun arrêt UI nécessaire.
- TAP DÉMARRER : 2026-12-29T01:52:01+01:00 (bouton DÉMARRER, pas maintenance)
- Guest ready frais : 2026-12-29T01:52:20+01:00
  - `ready=1 init=systemd root_fstype=btrfs root_options=rw,relatime,ssd,discard=async,noacl,space_cache=v2,subvolid=5,subvol=/`
  - agent : `transport: /dev/debai-wl open (event-release v3)` / `agent listening on /run/apkarchy/wayland-0 keymap=/usr/share/apkarchy/g2-keymap.xkb capture=off`
  - mtimes hostfs : guest-ready.txt / debai-agent.log = 2026-12-29 01:52
- PS : `libdebaivhost.so` PID 11546, `libuml-k5.so` PID 11556 (+ uml-userspace)

## 3) Mémoire invitée (preuve fraîche, avant lancement)
- `MemTotal:        2075504 kB` (~2 Gio) — **OK** (pas 511088 kB)
- `MemAvailable:    1864512 kB` (au check) / 1879664 kB (avant run)
- `SwapTotal:       1037296 kB` / `SwapFree: 1037296 kB`
- `free -m` : total 2026 used 206 free 1807 avail 1820 / swap 1012 used 0
- Date guest : 2026-12-29T00:52:43+00:00

## 4) Fichiers stagés HostFS (frais, 01:52)
- `apkarchy-hyprland-first-frame.sh` 9187 o (attendu 9187) ✅
- `apkarchy-wayland-image-forwarder` 706704 o
- `apkarchy-shm-runtime.tar.gz` 94347474 o
- `apkarchy-shm-runtime.manifest` 944 o (r3, `runtime_release_tag=shm-runtime-aq-886f6322-hy-c94ca9b5-r3`, `aquamarine_commit=886f6322...`, `hyprland_commit=c94ca9b5...`, `hyprland_required_library=libhyprgraphics.so.8`, `memfd_create=absent`, `archive_sha256=140d7527...`)

## 5) Workdir / exécution
- Workdir `/var/tmp/apkarchy-ff` (rootfs), ancien contenu nettoyé (`workdir_cleaned=1`). `/tmp` non utilisé.
- 4 fichiers copiés, HOSTFS patché vers `/var/tmp/apkarchy-ff`, droits `alarm`.
- `bash -n` sur lanceur copié : `bash_n_exit=0` (rapporté).
- Exécution : `runuser -u alarm -- /bin/bash /var/tmp/apkarchy-ff/apkarchy-hyprland-first-frame.patched.sh` (uid 1000) via watcher P4 (probe sauvegardé/restauré, watcher réactif après redémarrage frais).

## 6) Résultat run (brut)
- Marqueur : `APKARCHY_HYPRLAND_FIRST_FRAME_FAIL reason=no-headless-output output=`
- `APKARCHY_HYPRLAND_SOFTWARE_START requested_uid=1000 runtime=/run/apkarchy/user-1000 renderer=software` ✅
- `APKARCHY_HYPRLAND_FRAME_PATH agent=/run/apkarchy/wayland-0 capture=grim-ppm bridge=wayland-shm` ✅
- `APKARCHY_HYPRLAND_ROOTFS_MUTATION=none` ✅
- Hyprland a démarré (pas de crash allocator/lib manquante) ; Aquamarine headless créé : `Acquired SHM buffer` x3, `Swapchain: Reconfigured a swapchain to [Vector2D: x: 1920, y: 1080] XR24 of length 3`.
- Mais `hyprctl` échoue : `HYPRLAND_INSTANCE_SIGNATURE not set! (is hyprland running?)` / `A connection to the bus can't be made` -> script n'a pas obtenu d'output headless.
- PPM grim : absent (non produit). Frame transmise : non. Écran Android : non (pas de PASS).

## 7) Journaux / diagnostics

### Fin `hyprland-user.log` (brut, fin)
```
DEBUG from aquamarine ]: Starting the Aquamarine backend!
DEBUG from aquamarine ]: Starting the Wayland backend!
ERR from aquamarine ]: Wayland backend cannot start: wl_display_connect failed (is a wayland compositor running?)
ERR from aquamarine ]: Requested backend (wayland) could not start, enabling fallbacks
ERR from aquamarine ]: Implementation wayland failed, erasing.
DEBUG from aquamarine ]: backend: poll fd 12 for implementation headless
DEBUG from aquamarine ]: backend: poll fd 13 for idle
DEBUG from aquamarine ]: Acquired SHM buffer
DEBUG from aquamarine ]: Acquired SHM buffer
DEBUG from aquamarine ]: Acquired SHM buffer
DEBUG from aquamarine ]: Swapchain: Reconfigured a swapchain to [Vector2D: x: 1920, y: 1080] XR24 of length 3
```

### guest-memory-pressure.log (résumé brut)
- `MemTotal: 2075504 kB` constant, `oom_kill 0` sur tout l'échantillonnage (uptime 141.07 -> 270.16+), `pgscan_direct 0`, `allocstall_* 0`.
- Hyprland (pid 1211) vivant/stable : `S(sleeping)`, `VmPeak 1504960kB VmSize 1464400kB VmRSS ~227536kB Threads 16` en fin de capture.
- MemAvailable ~1.68G en fin, SwapFree 1037296 kB (swap non utilisé). Pas d'OOM guest.

### dmesg / journalctl -k guest
- dmesg/journalctl-k capturés (17051 / 20180 o). Aucun OOM/kill pertinent (grep oom/kill vide côté runner pour cette cause). Notes: `epollctl add err fd 25, Operation not permitted` (x2), warning zram algo lzo-rle, `Failed to set ACL ... Operation not supported`.

### Journal hôte (Android)
- `APKARCHY_HOST_MEMORY` / `APKARCHY_LMK_LOG_*` : aucun trouvé dans `logcat -d` (0 ligne).

## 8) État final
- Guest/agent : vivants, `ready=1` systemd btrfs rw, agent `event-release v3` sur `/run/apkarchy/wayland-0`.
- Processus : `libdebaivhost.so` 11546, `libuml-k5.so` 11556 (+ uml-userspace). Hyprland non vu comme process Android (guest-side).
- Rootfs après : `19793969152` octets (inchangé). Aucun bouton maintenance, aucune désinstallation/effacement, pas de memfd.

## 9) Ce qui n'a pas été fait (conforme garde-fous)
- Pas de capture écran Android (conditionnée au PASS).
- Pas de kill Hyprland (mais run terminé en échec).
- Pas de relance / pas de correctif.

**Blocage actuel (factuel) :** échec `no-headless-output` malgré backend headless Aquamarine actif (swapchain 1920x1080) et Hyprland vivant sans OOM ; `hyprctl` ne trouve pas l'instance (`HYPRLAND_INSTANCE_SIGNATURE` non vu). Cause probable côté script/environnement hyprctl (signature/chemin runtime), pas OOM RAM 2G. Arrêt au premier échec, rapport brut.
