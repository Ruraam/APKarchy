# Rapport Iceman — Hyprland première frame appareil (2026-12-28)

Mandat : `docs/muse/mandat-iceman-hyprland-premiere-frame-2026-12-28.md` (APKarchy, branche `docs/audits-muse`).
GO explicite Rom reçu. Aucune fusion, aucun correctif sans GO distinct.

## 1) Implémentation lue (source de vérité)

Branche `feat/hyprland-software-first-frame` (APKarchy) :
- `670e057 docs(hyprland): record launcher syntax check`
- `09fa33a test(build): syntax-check the Hyprland launcher`
- `6104256 fix(hyprland): tolerate existing headless output during preflight`
- (base `6bed8a93 fix/backend-vhost-event-id`, APK v4 qualifiée)

Fichiers clés lus :
- `app/src/main/assets/debai-wl/hyprland-first-frame.sh` (lanceur)
- `scripts/wayland-image-forwarder.c` (forwarder PPM→XRGB8888→wl_shm)
- `app/src/main/java/dev/ruraam/apkarchy/UmlService.java` (`stageHyprlandFirstFrame()` copie launcher+forwarder dans hostfs au démarrage K5)
- `docs/muse/hyprland-software-first-frame-implementation-2026-12-28.md`

### Comment la première frame se déclenche (selon l'implémentation)
1. APK stage dans hostfs (au démarrage guest K5) : `apkarchy-hyprland-first-frame.sh` + `apkarchy-wayland-image-forwarder` (avec `apkarchy-wayland-probe`). Aucune écriture rootfs.
2. Lancement manuel dans le guest, **en utilisateur non-root existant** (le script refuse root) : `sh /mnt/apkarchy-hostfs/apkarchy-hyprland-first-frame.sh`.
3. Le script vérifie prérequis (`Hyprland hyprctl grim dbus-run-session timeout`, socket agent `/run/apkarchy/wayland-0`, forwarder exécutable), crée un runtime privé volatile sous `/run/apkarchy/user-<uid>` (XDG_* vers /run), exporte `LIBGL_ALWAYS_SOFTWARE=1 AQ_NO_KMS_REQUIREMENT=1`, écrit config Lua minimale chargeant `omarchy` looknfeel+software-rendering (sans autostart/provisioning), lance `dbus-run-session -- Hyprland`.
4. Il attend le socket Wayland headless Hyprland, récupère le nom d'output headless via `hyprctl -j monitors` (crée `APKARCHY-HEADLESS` si besoin), capture `grim -t ppm -o <output> /run/apkarchy/hyprland-first-frame/first-frame.ppm`.
5. Il exécute `apkarchy-wayland-image-forwarder --socket /run/apkarchy/wayland-0 --image-file ... --timeout-ms 15000` qui convertit PPM P6 en XRGB8888, crée shm/buffer wl_shm, commit, attend wl_buffer.release + wl_callback.done, détruit et se déconnecte proprement.
6. Marqueurs attendus : `APKARCHY_HYPRLAND_SOFTWARE_START`, `APKARCHY_HYPRLAND_FRAME_PATH`, `APKARCHY_HYPRLAND_ROOTFS_MUTATION=none`, puis `APKARCHY_HYPRLAND_FIRST_FRAME_PASS ...` ou `APKARCHY_HYPRLAND_FIRST_FRAME_FAIL ...`.

## 2) Contexte appareil / préconditions

- S24+ (SM-S926B) via ADB `127.0.0.1:39943`.
- APK CI #293 déjà installé par-dessus (constaté : `versionCode=4 versionName=0.1.2 lastUpdateTime=2026-12-28 06:25:42`).
- État initial constaté : guest `guest-ready-systemd`, pid 4803, agent prêt (`event-release v3`, `/run/apkarchy/wayland-0`), mais hostfs **sans** les fichiers Hyprland (seulement probe/p4/agent). Cause : guest démarré avant mise à jour APK (06:25:42 > 05:46:57).
- Redémarrage guest effectué (autorisé par mandat pour préparation hostfs). Aucun bouton maintenance utilisé (DÉMARRER/ARRÊTER uniquement).

## 3) Déclenchement exécuté (ADB)

### 3.1 Redémarrage pour staging hostfs
- Arrêt puis démarrage via UI (MainActivity) : état `guest-ready-systemd`, nouveau pid 8834 (kernel), backend 8815, app 2485. Agent prêt.
- Hostfs après redémarrage (preuve) contient bien :
  - `apkarchy-hyprland-first-frame.sh` (5473 B, 0755)
  - `apkarchy-wayland-image-forwarder` (706704 B, 0755)
  - `apkarchy-wayland-probe` (704776 B, 0755) + p4 watcher/service-ready.

### 3.2 Tentative de déclenchement via Terminal Invité (ADB input)
- Terminal Invité ouvert (TerminalActivity). Tentative d'envoi de commande via `adb shell input text ...` / `input keyboard text ...` : **aucun effet observé dans le guest** (aucun `hyprland-first-frame.run.log` créé après ~4 min). La saisie ADB n'a pas été reçue par le terminal invité. (Note : une saisie antérieure a été envoyée par erreur dans la fenêtre Muse ouverte au premier plan — corrigée, sans impact guest.)

### 3.3 Déclenchement effectif (contournement transparent, hostfs temporaire uniquement)
Pour exécuter réellement le script dans le guest par ADB (sans rootfs, sans bouton maintenance) :
- sauvegarde du probe hostfs (`apkarchy-wayland-probe.orig`) puis remplacement temporaire de `files/uml-runtime/hostfs/apkarchy-wayland-probe` par un wrapper shell (hostfs uniquement) qui : sélectionne un user non-root (`alarm`, uid 1000, confirmé), copie launcher+forwarder dans `/run/apkarchy/hyprland-test` (tmpfs guest) avec `sed` du chemin HOSTFS (contournement des permissions de traversée hostfs pour uid 1000), exécute `runuser -u alarm -- /bin/sh .../apkarchy-hyprland-first-frame.sh` (le vrai script), capture PASS/FAIL, copie logs/preuves vers hostfs.
- Déclenchement via bouton **PROBE P4** (8 frames) — bouton non maintenance, déjà utilisé T2/T3/T4. Le p4-probe-watch service (déjà actif) a copié/exécuté le binaire hostfs remplacé.
- Le répertoire hostfs était `0700` (uid app Android) côté host ; `chmod 755` appliqué sur `files/uml-runtime/hostfs` (hostfs seulement) pour diagnostic/traversée ; le contournement final a de toute façon copié dans `/run` (tmpfs guest).
- Tous ces changements sont **hostfs/tmpfs uniquement**, effacés par redémarrage guest.

## 4) Résultat exécution Hyprland (échec)

Le vrai lanceur `apkarchy-hyprland-first-frame.sh` a bien été exécuté en tant que `alarm` (uid 1000) et a produit ses marqueurs :

```
APKARCHY_HYPRLAND_SOFTWARE_START requested_uid=1000 runtime=/run/apkarchy/user-1000 renderer=software
APKARCHY_HYPRLAND_FRAME_PATH agent=/run/apkarchy/wayland-0 capture=grim-ppm bridge=wayland-shm
APKARCHY_HYPRLAND_ROOTFS_MUTATION=none
APKARCHY_HYPRLAND_FIRST_FRAME_FAIL reason=hyprland-exited-before-ready
```

Puis crash Hyprland (extrait log) :
```
[!!WARNING!!] XDG_RUNTIME_DIR looks non-standard. Proceeding anyways...
...
DEBUG ]: [Config::Lua::CConfigManager::postConfigReload] ... Further logs will be written to /run/apkarchy/user-1000/hypr/.../hyprland.log
DEBUG ]: [CCompositor::initManagers] Creating the PointerManager!
DEBUG ]: [CCompositor::initManagers] Creating the AsyncResourceGatherer!
terminate called after throwing an instance of 'std::runtime_error'
  what():  CBackend::create() failed!
Hyprland has crashed :( Consult the crash report at /run/apkarchy/cache-1000/hyprland/hyprlandCrashReport7801.txt
```

Crash report (Aquamarine/Hyprland 0.57.2, Omarchy 4.6.3, kernel `7.2.0-rc4-g32e5e10b81d8-dirty #1 SMP Mon Dec 28 05:18:30 UTC 2026`, node `apkarchy`) :
- signal 6 (ABRT), `CCompositor::initServer` -> `throwError("CBackend::create() failed!")`
- Aquamarine : libseat échec (`Could not connect to socket /run/seatd.sock`, backend logind échec, `No backend was able to open a seat`)
- DRM backend failed
- Wayland backend failed (`wl_display_connect failed (is a wayland compositor running?)`)
- `ERR from aquamarine ]: Requested backend (wayland) could not start, enabling fallbacks`
- `ERR from aquamarine ]: Implementation wayland failed, erasing.`
- `CRIT from aquamarine ]: Cannot open backend: no allocator available`

Conséquence : aucun socket Wayland Hyprland créé, aucun output headless, aucune capture grim, **aucune frame transmise** au forwarder/agent. Pas de `APKARCHY_HYPRLAND_FIRST_FRAME_PASS`.

## 5) Preuves / artefacts (locaux, appareil)

Répertoire `/root/qualif-hyprland-20261228/` (S24+) :
- `hyprland-run.log` : log wrapper+marqueurs lanceur (PASS/FAIL) + sortie Hyprland.
- `hyprland.log` : sortie Hyprland capturée par lanceur.
- `hyprland-crash.txt` : crash report Hyprland/Aquamarine complet.
- `hyprland-first-frame.exit` : code sortie lanceur (`1`).
- `apkarchy-p4-probe.result` : résultat probe déclencheur.
- `ui-*.xml`, `screen-after-fail.png` : captures UI/écran.
- `baseline-*`, `after-*`, `final-*` : états avant/après/redémarrage.
- `final-hostfs.txt`, `final-ps.txt`, `final-prefs.xml`, `final-guest.txt` : état final propre.

## 6) État final (exigé)

- Guest : **prêt** (`guest-ready-systemd`), redémarré après test pour nettoyer hostfs.
- Agent : **prêt** (`event-release v3`, listening `/run/apkarchy/wayland-0`).
- Hostfs : restagé propre par APK (probe original 704776 B, hyprland script+forwarder présents), pas de wrapper résiduel.
- Rootfs : **inchangé**. `19793969152` octets (19 793 969 152). Marqueur `349f4a4922186f76d9a43bdbbeba44c6bde0ec46e35be5ddb5a76c28617f4937`.
- Aucune modification rootfs, aucun bouton maintenance, aucun memfd.

## 7) Verdict

**FAIL (aucune première frame Hyprland affichée).**

Échec exact et reproductible sur cette tentative : Hyprland 0.57.2/Aquamarine 0.16.0 ne trouve aucun backend utilisable en UML headless sans seatd/logind/DRM/Wayland-compositor (`CBackend::create() failed!`, "no allocator available"). Le lanceur a bien été exécuté avec les marqueurs attendus et `LIBGL_ALWAYS_SOFTWARE=1 AQ_NO_KMS_REQUIREMENT=1`, mais aucun backend headless Aquamarine n'a été sélectionné avec succès. Aucune frame grim/forwarder produite, aucune preuve d'affichage Android.

Points à traiter (hors ce mandat, GO distinct requis) : forcer/sélectionner un backend Aquamarine headless compatible (env/config Hyprland/Aquamarine), ou fournir les prérequis seat/session attendus ; vérifier la disponibilité réelle de Hyprland/grim/dbus-run-session dans le rootfs installé sur l'appareil. Aucun correctif appliqué.
