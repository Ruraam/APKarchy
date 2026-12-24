# APKARCHY-RUNTIME-BOOT-02 — Rapport de reproduction

Date : 2026-12-24
Branche : `feat/android-uml-bootstrap`
Dépôt : `Ruraam/APKarchy`
Package : `dev.ruraam.apkarchy`
Cible matérielle : Samsung Galaxy S24+ (SM_S926B, `e2s`), Exynos 2400 / Xclipse 940, Android 16

## 1. Objectif du lot

Obtenir un démarrage complet, fiable et reproductible du guest BusyBox ARM64/Btrfs
depuis l'APK Android native, avec UML en mode seccomp et 4 CPU lorsque la
plateforme le permet. Aucun spike Arch/systemd/Hyprland/Omarchy avant validation.

## 2. État de départ (confirmé avant changements)

- APK installée/exécutée sur Android 16 / S24+.
- Noyau UML 7.2.0-rc4 + stub natif chargés.
- Alignement 16K accepté.
- Contrôles `PROT_EXEC`, `close_range` et émulation syscall réussis.
- Cmdline avec `ubd0`, `root=/dev/ubda`, `rw`, `init=/init` transmise.
- Initialisation précoce UML exécutée.

Limites observées avant lot :
- UML retombait en `ptrace` et désactivait SMP (1 CPU au lieu de 4).
- Répertoire temporaire non tmpfs.
- Journal Android tronqué / non défilant.
- Mémoire invitée effective non vérifiée.
- Montage Btrfs, exécution `/init`, arrêt propre et persistance non prouvés.

## 3. Commits livrés (branche `feat/android-uml-bootstrap`)

| Commit | Description |
|---|---|
| `9dd43a7` | `apkarchy: implement runtime boot R1-R6` (code + CI + init) |
| `8ad4d73` | `fix: read UML process pid via reflection for Android compile stubs` |
| `3ae6661` | `fix: persist guest rootfs on shutdown and scope log parsing to last session` |

Commits de base déjà présents sur la branche :
- `2f91027 apkarchy: use extracted UML process launcher`
- `c4300bc apkarchy: extract Android UML launch contract`
- `dc4e89b ci: align UML stub_exe for 16K Android pages`

## 4. Fichiers modifiés

- `app/src/main/java/dev/ruraam/apkarchy/UmlKernelCommand.java`
- `app/src/main/java/dev/ruraam/apkarchy/UmlService.java`
- `app/src/main/java/dev/ruraam/apkarchy/MainActivity.java`
- `.github/workflows/android-uml-bootstrap.yml`
- `.gitignore` (ignore payloads/build locaux)

Payloads natifs non commités (générés par CI) :
- `app/src/main/jniLibs/arm64-v8a/libuml.so`
- `app/src/main/jniLibs/arm64-v8a/libumlstub.so`
- `app/src/main/assets/uml/rootfs.btrfs`

## 5. Implémentation par exigence

### R1 — Backend seccomp

Référence examinée (DebAI-Launcher, runtime UML expérimental) :
- `https://github.com/Ruraam/DebAI-Launcher/tree/feat/linux-runtime-experimental`
- Fichiers de référence : `app/src/main/kotlin/dev/omalauncher/linux/UmlKernel.kt`,
  `app/src/main/kotlin/dev/omalauncher/linux/UmlRuntime.kt`
- Mécanisme réel observé : argument noyau UML `seccomp=on` + `ncpus=N`.
  DebAI-Launcher force aussi `effectiveUmlCpus(cpus, seccomp) = seccomp ? cpus : 1`.

Portage APKarchy :
- `UmlKernelCommand.Config` porte `cpus` (défaut 4) et `seccomp` (défaut true).
- Cmdline ajoutée explicitement : `ncpus=4` et `seccomp=on` (pas de `seccomp=on`
  arbitraire sans référence ; c'est le mécanisme du même noyau K3/zalexdev).
- Le service journalise : `APKARCHY_CPUS_REQUESTED`, `APKARCHY_SECCOMP_REQUESTED`,
  `APKARCHY_MODE_REQUESTED`, `APKARCHY_CMD` complet.
- Détection mode effectif (sur la dernière session uniquement, lignes non
  `APKARCHY_*`) : présence `ptrace` => ptrace détecté ; présence `seccomp` sans
  ptrace => indicateur seccomp. Si seccomp demandé et ptrace détecté =>
  état `seccomp-fallback-ptrace` (échec explicite, pas de fallback silencieux).
  Si seccomp demandé mais non confirmé => état `*-mode-unconfirmed`.
- Le guest exporte `APKARCHY_CPU_COUNT` (comptage `processor` dans `/proc/cpuinfo`).

### R2 — Mémoire

- Mémoire demandée journalisée : `APKARCHY_MEMORY_REQUESTED_MIB=256`.
- Cmdline réelle journalisée (`APKARCHY_CMD=... mem=256M ...`).
- Mémoire guest observée : `APKARCHY_GUEST_MEM_TOTAL_KB` (parsée depuis
  `/proc/meminfo` côté guest) + log.
- RSS hôte observé via ADB (`ps -A -o PID,RSS,VSZ,ARGS`) pendant boot.
- Aucune augmentation mémoire appliquée (pas d'anomalie justifiant un changement ;
  risque LMK).

### R3 — Répertoire temporaire

- `TMPDIR` positionné sur `<files>/uml-runtime/tmp` (app-private), créé explicitement.
- Détection tmpfs via `/proc/self/mountinfo` (`APKARCHY_TMPDIR_IS_TMPFS`).
- Si non tmpfs : `APKARCHY_TMPDIR_NOTE=app-private dir is not tmpfs; no rootless Android tmpfs available, UML warning is documented`.
- Aucun montage privilégié ajouté. Fonctionnement conservé.

### R4 — Journal

- Log persistant : `<files>/logs/uml.log` (append, `FileOutputStream` + `sync` pour
  les marqueurs service ; sortie UML via `ProcessBuilder.redirectOutput(appendTo)`).
- En-tête de session : UTC, package/version, Android/ABI/device, mémoire/CPU/mode
  demandés, TMPDIR/hostfs/rootfs, commande complète.
- Résumé fin de session : exit code, elapsed ms, mode effectif, ptrace/seccomp,
  marqueurs guest, witness, CPU/MemTotal guest, état final.
- UI (`MainActivity`) : `ScrollView` + `TextView` monospace sélectionnable,
  rafraîchissement périodique (2 s), suivi auto du bas (désactivé si l'utilisateur
  remonte), bouton Rafraîchir, bouton Copier log (clipboard), affichage état/PID/
  exit/taille/chemin du journal.
- Le log n'est pas tronqué côté service ; l'UI affiche les derniers 256 KiB.

### R5 — Cycle de vie

- États : `starting`, `uml-process-running`, `stopping`, `stopped-by-user`,
  `guest-ready`, `guest-ready-mode-unconfirmed`, `guest-ready-cpu-mismatch`,
  `guest-boot-incomplete`, `guest-boot-failed`, `guest-boot-failed-mode-unconfirmed`,
  `seccomp-fallback-ptrace`, `error`.
- PID stocké (`SharedPreferences`) et journalisé ; exit code stocké.
- Arrêt demandé : `destroy()` sur process vivant ; distinction `stopped-by-user`.
- Process stale avant démarrage : détruit + wait 3 s + `destroyForcibly()` si encore vivant.
- `onDestroy()` : détruit le process vivant, `shutdownNow()` du worker.
- Service foreground (`FOREGROUND_SERVICE_SPECIAL_USE`).

### R6 — Preuve boot invité

Marqueurs guest (console/log) :
- `APKARCHY_GUEST_INIT_STARTED`
- `APKARCHY_ROOT_FSTYPE=...` / `APKARCHY_ROOT_OPTS=...`
- `APKARCHY_ROOTFS_RW_OK` (ou `RW_FAILED`)
- `APKARCHY_ROOTFS_BTRFS_MOUNTED` (ou `BTRFS_FAILED`)
- `APKARCHY_CPU_COUNT=...`
- `APKARCHY_MEM_TOTAL_KB=...`
- `APKARCHY_CMDLINE=...`
- `APKARCHY_WITNESS_CREATED` / `APKARCHY_WITNESS_PRESENT` (+ contenu)
- `APKARCHY_HOSTFS_READY_WRITTEN` / `APKARCHY_HOSTFS_READY_SKIPPED`
- `APKARCHY_GUEST_READY` (uniquement si Btrfs + RW)

Persistance :
- témoin `/root/apkarchy-witness.txt` créé au premier boot, conservé ensuite.
- `sync` + `mount -o remount,ro /` + `sync` avant `poweroff -f` (corrige la perte
  de persistance observée avec `poweroff -f` seul).

Mécanisme de confirmation côté app :
- marqueurs console parsés dans le journal.
- fichier hostfs `guest-ready.txt` écrit par le guest dans
  `<files>/uml-runtime/hostfs/` (best-effort, mount hostfs).

## 6. Configs de reproduction

### 6.1 Android / Gradle

`app/build.gradle.kts` :
- `compileSdk = 36`
- `minSdk = 29`
- `targetSdk = 35`
- `applicationId = "dev.ruraam.apkarchy"`
- `versionCode = 1`, `versionName = "0.1.0"`
- `ndk { abiFilters += "arm64-v8a" }`
- `packaging { jniLibs { useLegacyPackaging = true } }`
- `buildFeatures { buildConfig = true }`

`build.gradle.kts` (root) :
- plugin `com.android.application` `8.13.2` (apply false)

`settings.gradle.kts` :
- repos Google/MavenCentral/GradlePluginPortal, dependencyResolution `FAIL_ON_PROJECT_REPOS`
- `rootProject.name = "APKarchy"`, `include(":app")`

`gradle.properties` :
- `org.gradle.jvmargs=-Xmx2g -Dfile.encoding=UTF-8`
- `org.gradle.caching=true`
- `org.gradle.parallel=true`
- `android.useAndroidX=true`

### 6.2 Manifest Android

`app/src/main/AndroidManifest.xml` :
- permissions : `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `POST_NOTIFICATIONS`
- `application android:extractNativeLibs="true"` (requis pour exécution binaire natif)
- `MainActivity` exportée launcher
- `UmlService` non exporté, `foregroundServiceType="specialUse"` avec propriété
  `android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE`

### 6.3 Commande UML (contrat runtime)

Commande construite par `UmlKernelCommand.create(...)` :
```text
<data-app>/lib/arm64/libuml.so
mem=256M
stub_exe=<data-app>/lib/arm64/libumlstub.so
ubd0=<files>/guest/rootfs.btrfs
root=/dev/ubda
rw
init=/init
con=null
con0=fd:0,fd:1
hostfs=<files>/uml-runtime/hostfs
ncpus=4
seccomp=on
```

Environnement process :
- `PATH=/system/bin`
- `TMPDIR=<files>/uml-runtime/tmp`
- `HOME=<files>/uml-runtime`
- env nettoyé (`clear()`), puis variables ci-dessus.
- `redirectErrorStream(true)`, sortie redirigée vers `uml.log` (append).

Préconditions runtime :
- `libuml.so` et `libumlstub.so` exécutables dans `nativeLibraryDir`.
- image guest Btrfs valide (magic `_BHRfS_M` au superblock 0x10040).
- `hostfs` vide.

### 6.4 Init guest (/init dans rootfs Btrfs)

Script exécuté par le guest (BusyBox) :
```sh
#!/bin/sh
echo APKARCHY_GUEST_INIT_STARTED
mount -t proc proc /proc 2>/dev/null || true
mount -t sysfs sysfs /sys 2>/dev/null || true
mount -t devtmpfs devtmpfs /dev 2>/dev/null || true
mkdir -p /dev/shm /run /tmp /root 2>/dev/null || true

ROOT_FSTYPE=""
ROOT_OPTS=""
if [ -r /proc/mounts ]; then
  ROOT_FSTYPE=$(awk '$2 == "/" {print $3; exit}' /proc/mounts)
  ROOT_OPTS=$(awk '$2 == "/" {print $4; exit}' /proc/mounts)
fi
echo "APKARCHY_ROOT_FSTYPE=${ROOT_FSTYPE:-unknown}"
echo "APKARCHY_ROOT_OPTS=${ROOT_OPTS:-unknown}"
case ",${ROOT_OPTS}," in
  *,rw,*) echo APKARCHY_ROOTFS_RW_OK ;;
  *) echo APKARCHY_ROOTFS_RW_FAILED ;;
esac
if [ "$ROOT_FSTYPE" = "btrfs" ]; then
  echo APKARCHY_ROOTFS_BTRFS_MOUNTED
else
  echo APKARCHY_ROOTFS_BTRFS_FAILED
fi

CPU_COUNT=$(grep -c '^processor' /proc/cpuinfo 2>/dev/null || echo 0)
MEM_TOTAL_KB=$(awk '/^MemTotal:/ {print $2; exit}' /proc/meminfo 2>/dev/null || echo 0)
echo "APKARCHY_CPU_COUNT=${CPU_COUNT}"
echo "APKARCHY_MEM_TOTAL_KB=${MEM_TOTAL_KB}"
echo "APKARCHY_CMDLINE=$(cat /proc/cmdline 2>/dev/null || true)"
uname -a

WITNESS=/root/apkarchy-witness.txt
if [ -f "$WITNESS" ]; then
  echo APKARCHY_WITNESS_PRESENT
  echo "APKARCHY_WITNESS_CONTENT=$(head -n 1 "$WITNESS" 2>/dev/null)"
else
  echo "created=$(date -u +%Y-%m-%dT%H:%M:%SZ 2>/dev/null || echo unknown)" > "$WITNESS"
  sync
  echo APKARCHY_WITNESS_CREATED
fi

HOSTFS=/mnt/apkarchy-hostfs
mkdir -p "$HOSTFS" 2>/dev/null || true
if mount -t hostfs hostfs "$HOSTFS" 2>/dev/null; then
  {
    echo "ready=1"
    echo "cpu_count=${CPU_COUNT}"
    echo "mem_total_kb=${MEM_TOTAL_KB}"
    echo "root_fstype=${ROOT_FSTYPE}"
    echo "root_opts=${ROOT_OPTS}"
  } > "$HOSTFS/guest-ready.txt"
  uname -a >> "$HOSTFS/guest-ready.txt" 2>/dev/null || true
  sync
  echo APKARCHY_HOSTFS_READY_WRITTEN
else
  echo APKARCHY_HOSTFS_READY_SKIPPED
fi

if [ "$ROOT_FSTYPE" = "btrfs" ] && echo ",${ROOT_OPTS}," | grep -q ',rw,'; then
  echo APKARCHY_GUEST_READY
else
  echo APKARCHY_GUEST_NOT_READY
fi

sync
mount -o remount,ro / 2>/dev/null || true
sync
poweroff -f 2>/dev/null || halt -f 2>/dev/null || reboot -f 2>/dev/null
```

### 6.5 CI / build noyau+rootfs+APK

Workflow : `.github/workflows/android-uml-bootstrap.yml` (`APKarchy Android UML bootstrap`).

Sources épinglées :
- Noyau UML : `zalexdev/linux-um-arm64@32e5e10b81d8882bdaf77b71e4106a941840c750`
- Recette/patch DebAI : `Ruraam/DebAI-Launcher@06b402588c49eb92d80a82d4ac3ca14d1dd8a5c0`
  (sparse: `scripts/uml-kernel-variant.sh`, `patches/uml/cpu-accounting-k1bis.patch`)

Config noyau (étapes CI) :
- `defconfig` ARCH=um SUBARCH=arm64 LLVM=1
- variante `K3` via `scripts/uml-kernel-variant.sh`
- options forcées : `STATIC_LINK`, `BTRFS_FS`, `BLK_DEV_UBD`, `DEVTMPFS`,
  `DEVTMPFS_MOUNT`, `PROC_FS`, `SYSFS`, `TMPFS`
- checks : `CONFIG_STATIC_LINK=y`, `CONFIG_LD_SCRIPT_STATIC=y`,
  `CONFIG_HAVE_PAGE_SIZE_16KB=y`, `CONFIG_BTRFS_FS=y`, `CONFIG_BLK_DEV_UBD=y`,
  `CONFIG_DEVTMPFS=y`, `CONFIG_PROC_FS=y`, `CONFIG_SYSFS=y`, `CONFIG_TMPFS=y`,
  `CONFIG_SMP=y`, `CONFIG_NR_CPUS=4`

Build noyau/stub :
- `stub_exe` link patché : `-Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384 -static`
  (alignement 16K).
- `make ARCH=um SUBARCH=arm64 ... KBUILD_LDFLAGS="-z norelro" -j$(nproc)`
- vérifications : ET_EXEC, pas de PT_INTERP, pas de NEEDED, alignement LOAD >= 16K.

Rootfs guest (CI) :
- BusyBox ARM64 (`busybox-static:arm64`) extrait via dpkg-deb.
- image `truncate -s 256M rootfs.btrfs` puis `mkfs.btrfs -f -r rootfs rootfs.btrfs`.
- contrôle `btrfs check --readonly rootfs.btrfs`.

APK :
- Java/Gradle : Temurin 17, Gradle 8.13, `:app:assembleDebug`.
- contrôle : `aapt dump badging` package, `apksigner verify`, présence
  `lib/arm64-v8a/libuml*.so` et `assets/uml/rootfs.btrfs`.

## 7. Procédure ADB sans fil (S24+)

Préconditions : Wireless Debugging Android activé.

Connexion (exemple utilisé) :
```bash
adb connect 192.0.0.4:38463
adb devices -l
```

Installation test :
```bash
adb -s 192.0.0.4:38463 shell pm grant dev.ruraam.apkarchy android.permission.POST_NOTIFICATIONS
adb -s 192.0.0.4:38463 install -r /tmp/opencode/apkbuild/app-debug.apk
adb -s 192.0.0.4:38463 shell am start -n dev.ruraam.apkarchy/.MainActivity
```

Démarrage service UML (depuis UI, tap bouton Démarrer) :
```bash
adb -s 192.0.0.4:38463 shell uiautomator dump /sdcard/window_dump.xml
# récupérer bounds du bouton "DÉMARRER" puis :
adb -s 192.0.0.4:38463 shell input tap 206 790
```

Collecte preuves :
```bash
adb -s 192.0.0.4:38463 logcat -d -s APKarchy-UML:V
adb -s 192.0.0.4:38463 shell "run-as dev.ruraam.apkarchy cat files/logs/uml.log"
adb -s 192.0.0.4:38463 shell "ps -A | grep -i uml || echo NO_UML_PROCESS"
adb -s 192.0.0.4:38463 shell dumpsys meminfo dev.ruraam.apkarchy
# pendant boot (fenêtre courte) :
adb -s 192.0.0.4:38463 shell "ps -A -o PID,RSS,VSZ,ARGS | grep -E 'uml|libuml' | grep -v grep"
```

Note : `adb shell am start-foreground-service` peut être refusé pour service non
exporté depuis shell ; le démarrage via UI est fiable.

## 8. Résultats matériels observés

APK locale testée (code équivalent 3ae6661) :
- SHA-256 : `5836fe48b3a0d3dc18072e371c49ba7cfc3a539508b63eacc348cdf2f6c32f4a`

Logcat (extrait significatif) :
```text
I APKarchy-UML: Starting UML: mode=seccomp cpus=4 mem=256M
I APKarchy-UML: Guest ready: exit=0 mode=seccomp-indicator cpus=4
```
(observé sur tous les boots du run de validation)

Marqueurs fin de session (extrait) :
```text
APKARCHY_CMD=.../libuml.so mem=256M stub_exe=.../libumlstub.so ubd0=.../rootfs.btrfs root=/dev/ubda rw init=/init con=null con0=fd:0,fd:1 hostfs=.../hostfs ncpus=4 seccomp=on
Checking that seccomp filters can be installed...OK
...
APKARCHY_ROOT_FSTYPE=btrfs
APKARCHY_ROOT_OPTS=rw,relatime,ssd,discard=async,noacl,space_cache=v2,subvolid=5,subvol=/
APKARCHY_ROOTFS_RW_OK
APKARCHY_ROOTFS_BTRFS_MOUNTED
APKARCHY_CPU_COUNT=4
APKARCHY_MEM_TOTAL_KB=250480
APKARCHY_HOSTFS_READY_WRITTEN
APKARCHY_GUEST_READY
APKARCHY_PROCESS_EXIT=0
APKARCHY_MODE_EFFECTIVE=seccomp-indicator
APKARCHY_PTRACE_DETECTED=false
APKARCHY_SECCOMP_INDICATOR=true
APKARCHY_WITNESS=present
APKARCHY_STATE=guest-ready
```

Mesures mémoire (échantillons pendant boot) :
- UML process RSS observé : ~4992 kB (début) puis ~17460 kB (boot en cours)
- UML VSZ observé : ~8.8 GiB (mapping virtuel UML, attendu)
- Guest MemTotal : 250480 kB (cohérent avec 256M demandés)
- App PSS (dumpsys, UI active) : ~102 MB (inclut graphics UI, pas le process UML)

Persistance :
- Boot N (image propre) : `WITNESS_CREATED`, contenu `created=2026-12-24T18:23:36Z`
- Boot N+1 : `WITNESS_PRESENT` + même contenu => persistance Btrfs confirmée.

Cycles :
- 6 cycles successifs observés sur image corrigée : tous `guest-ready`, `exit=0`,
  `witness=present` après création, aucun process UML orphelin.

## 9. Incidents rencontrés et corrections

1. **CI compile error `Process.pid()`** (API stubs Android) — corrigé par lecture
   PID via réflexion (`8ad4d73`).
2. **Persistance témoin KO** (témoin recréé à chaque boot) — cause : `poweroff -f`
   sans remontage RO ; correction `sync; mount -o remount,ro /; sync; poweroff -f`
   (`3ae6661`), validée sur device.
3. **Parsing témoin trompeur sur log cumulatif** — `contains("WITNESS_CREATED")`
   voyait les anciennes sessions ; correction : parsing borné à la dernière session
   (`APKARCHY_SESSION_START`) et choix du dernier marqueur (`3ae6661`).
4. **ADB start-foreground-service refusé depuis shell** (service non exporté) —
   contournement test : lancement UI + `input tap`.
5. **Signature APK différente sur device** — désinstallation/reinstall propre.

## 10. État CI

- Run `51641844847` (`8ad4d73`) : success.
- Run `51643479379` (`3ae6661`) : déclenché/poussé (vérifier statut final avant
  déclaration "CI verte" définitive).

## 11. Limites / hors périmètre respecté

- Pas de migration Arch/systemd/Hyprland/Omarchy.
- Pas de PRoot, pas d'ext4, pas de dépendance runtime DebAI-Launcher.
- Le mode seccomp est prouvé par commande demandée + indicateur noyau
  (`seccomp filters can be installed...OK`) + absence de `ptrace` + SMP 4 CPU actif.
  Le log complet reste la preuve primaire.
- Le test persistance a été fait sur image guest corrigée (remount RO). Le bug a
  été détecté puis corrigé pendant le lot.
- APK locale de test = repack debug (payload noyau/stub CI précédent + classes
  recompilées + rootfs reconstruit localement avec même recette).
