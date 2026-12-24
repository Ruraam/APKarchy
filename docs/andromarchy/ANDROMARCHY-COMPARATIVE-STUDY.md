# Étude comparative Andromarchy → APKarchy

Source : Andromarchy `d970bc2ad23d0384bd02da82379a51a12455e8d3` (https://github.com/lotfibennour/andromarchy). Inspection code/docs en lecture seule (aucun test reproduit).

## Légende preuves
- **[Code]** : comportement observé dans le code/patch/script.
- **[Doc]** : information déclarée par README/PLAN/docs.
- **[Testé auteur]** : validation rapportée par l'auteur (journal PLAN/README), non reproduite indépendamment.
- **[À vérifier]** : non démontré ici, dépendant de l'environnement/cible.

> Règle : aucun élément [Code]/[Doc]/[Testé auteur] Andromarchy n'est une preuve de fonctionnement sur S24+ Xclipse 940.

## Tableau comparatif (imposé)

| Domaine | Solution Andromarchy | Situation APKarchy | Réutilisation possible |
|---|---|---|---|
| APK Android | [Code] App unique `andro.marchy` (target/app label Andromarchy), 1 process principal + process `:restart`, `SessionService` foreground, activités `MainActivity`/`SettingsActivity`/`InstallActivity`, `KeyInterceptor` (AccessibilityService), `UserActionReceiver`. JNI/CMake pour daemon+launcher+consumer. [Doc] « one app, no root, no proot ». | À concevoir. Contrainte : **app Android autonome, sans root ni flash**. | **Référence** (flux service/activités/onboarding/permissions). **Adapter** avec réimplémentation propre. **Pas de copie de code** sans décision licence Q9. |
| Cycle de vie | [Code] `MainActivity` gate sur `SessionService.rootfsReady()` puis `SessionService.start()` ; service crée notif low-importance, `PARTIAL_WAKE_LOCK`, enregistre battery/network/location callbacks, démarre session une fois (`started` volatile), `START_STICKY`. Watchdog/reconnexion côté display. [Testé auteur] stabilité après cycles veille/réveil visée (PLAN 4.4). | À qualifier (vie session UML, reprise, signaux, crash/restart). | **Référence** sur foreground+wake-lock+reconnexion. À réadapter au modèle UML (processus/VM à surveiller), pas au modèle « enfants directs dans l'app ». |
| Affichage | [Code] Surface Android → JNI `native_consumer.c` → socket Unix `run/andromarchy/display_daemon.sock` → protocole `andromarchy_core/common/protocol.h` (`push_dmabufs/select_dmabuf`) → backend Aquamarine `CAndromarchyBackend` (import dmabuf, EGL/GLES surfaceless, fence+`trigger_refresh`). Hyprland patché pour surfaceless/no-DRM linux-dmabuf. [Testé auteur] rendu visible sur POCO Pad 2 Pro/Adreno 810. | **UML + debai-wl envisagé** (décision fixée). | **Référence conceptuelle** (passage buffers dmabuf, input evdev, clipboard, resize/rotation, reconnexion). **Rejeter** comme architecture d'affichage APKarchy ; ne pas substituer à debai-wl. |
| Hyprland | [Code/Doc] Hyprland 0.56.2 + Aquamarine patchés ; Omarchy installé par `omarchy/install-omarchy-android.sh` (config Lua, shims systemd absents, Squeekboard, binds clavier virtuel). [Testé auteur] session Omarchy utilisable sur cible auteur. | Bureau Omarchy, mais sous UML/Arch ARM64 APKarchy. | **Adapter/Référence** : inventaire patches Omarchy/shims/UX tactile/clavier. À réévaluer sous UML + cible Xclipse 940. |
| Stockage | [Code] Rootfs tar.gz téléchargée/localement importée puis extraite dans `getFilesDir()/rootfs` (`InstallActivity`, extraction atomique `.partial` → rename). Pas de Btrfs/snapshot. [Doc] ~1,9 Go archive, ~15 Go libre. | **Btrfs exclusivement, sans ext4 ni solution de repli**. | **Référence partielle** uniquement sur atomicité install/marqueur ready. **Rejeter** le modèle de stockage (pas Btrfs, pas snapshot/rollback). |
| Arch/Omarchy | [Code] Base Arch Linux ARM (ALARM tarball) construite par `build/build-rootfs.sh` + `build/build-inside.sh` ; Omarchy adapté (`install-omarchy-android.sh`, `omarchy-android-patches.sh`). Exécution sans proot via `lotfix-run.c` + glibc patchée + fakechroot/fakeroot TCP + `android-compat.so`. | **Omarchy adapté à Arch Linux ARM64** sous UML (Ruraam-UML hashé). | **Référence** pour adaptation Omarchy/paquets/shims. **Rejeter** le runtime fakechroot/fakeroot/no-VM comme base d'exécution. |
| Isolation | [Code/Doc] Aucun isolation kernel/VM : processus enfants Android, UID app, fakechroot/fakeroot, `--no-sandbox` Chromium auto, sandboxes WebKit/Electron désactivées, bwrap Flatpak en arbre de symlinks sans userns. [Doc] README : « Flatpak apps are not isolated from each other ». | **ULPM/LPK signés ; bwrap, namespaces, FUSE et isolation réelle à qualifier**. | **Rejeter** pour isolation. **Référence anti-pattern** (limites explicites) ; utile checklist risques. |
| GPU | [Code/Doc] Adreno/KGSL via Mesa Turnip/Freedreno (lfdevs), `FD_FORCE_KGSL`/`TURNIP_KMD=kgsl`/surfaceless, pas `/dev/dri`. Patches XWayland/Hyprland KGSL. [Testé auteur] Adreno 810 POCO Pad 2 Pro. | **Xclipse 940** (S24+). | **Aucune transposition**. **Référence méthode** seulement (probes formats/EGL/logs) à recréer pour Xclipse 940. |

## Détail par domaine (preuves)

### 2.1 APK Android
- [Code] `apk/src/main/AndroidManifest.xml` : permissions `RECORD_AUDIO`, `MODIFY_AUDIO_SETTINGS`, `CAMERA`, `ACCESS_COARSE/FINE_LOCATION`, `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE`, `WAKE_LOCK`, `INTERNET`, `ACCESS_NETWORK_STATE`, `WRITE_SECURE_SETTINGS` (protégée) ; activités/service/receiver déclarés ; `target`/process `:restart`.
- [Code] `apk/src/main/java/andro/marchy/SessionService.java` : `rootfs()`, `runDir()`, `daemonSocket()`, `rootfsReady()` (teste `rootfs/opt/lotfix/arch-glibc/ld-linux-aarch64.so.1`), `start()`, `onCreate()` (notif canal, wake-lock, localisation, network callback, `AndroidRequests`, `AndroidApps`), `startSession()` (lance `libandromarchy.so`, dbus, services stand-in, termux-va, pipewire, Hyprland, desktop-ready), `archEnv()` (ARCH_ROOTFS, XDG_RUNTIME_DIR, TZ, LANG, ANDROMARCHY_*, XDG_DATA_DIRS, DBUS_*, VA-API env).
- [Code] `apk/src/main/java/andro/marchy/InstallActivity.java` : `ROOTFS_URL` GitHub latest `lotfix-rootfs.tar.gz`, `LOCAL_NAME`, `NEEDED_BYTES = 12L<<30`, formulaire layouts/nom/email, download/extract atomique, écrit `setup.conf`.
- [Code] `apk/src/main/java/andro/marchy/MainActivity.java` : redirige vers `InstallActivity` si rootfs absente ; sinon `HardwareKeyboard.watch()`, `Backlight.start()`, `SessionService.start()`.
- [À vérifier] Comportement réel sur Android 14/15/16 non HyperOS, et sur S24+.

### 2.2 Affichage / graphique
- [Code] `apk/src/main/jni/native_consumer.c` : `cfg_socket_path` défaut `/data/data/andro.marchy/files/run/andromarchy/display_daemon.sock`, collecte dmabuf (`collect_dmabufs`), `push_dmabufs`, `select_dmabuf`, cleanup.
- [Code] `apk/src/main/jni/andromarchy_core/libdisplay_consumer/display_consumer.{c,h}` : `push_dmabufs()`, `select_dmabuf()`, synchronisation render/event threads.
- [Code] `apk/src/main/jni/andromarchy_core/common/protocol.h` + `socket_utils.c` : protocole/socket (détails à relire avant implémentation).
- [Code] `patches/aquamarine/0001-backend-add-Andromarchy-backend.patch` : ajoute `AQ_BACKEND_ANDROMARCHY`, `AQ_ALLOCATOR_TYPE_ANDROMARCHY`, classes `CAndromarchyBackend/Output/Allocator/Buffer/Keyboard/Pointer/Touch`, dépendance `libpipewire-0.3`, swapchain suit `selectedIndex()` côté consumer.
- [Code] `patches/hyprland/0001-render-surfaceless-EGL-for-Andromarchy.patch` : si `ANDROMARCHY`, `EGL_PLATFORM_SURFACELESS_MESA` + `EGL_EXT_image_dma_buf_import` forcé.
- [Code] `patches/hyprland/0003-linux-dmabuf-without-DRM-for-Andromarchy.patch` : linux-dmabuf annoncé sans DRM node (device 0) quand `ANDROMARCHY`.
- [Code] `patches/hyprland/0005-follow-Andromarchy-output-resize-on-rotation.patch` présent (rotation/resize). [Doc/Testé auteur] rotation corrigée après échec initial (PLAN).
- [Code] `native/android-clipboard.sh`, autostart `install-omarchy-android.sh`, patch `aquamarine/0003-andromarchy-clipboard-with-Android.patch`.
- [Doc/Testé auteur] PLAN : A.1 EGLImage KGSL validé, A.3 affichage Hyprland, A.4 clients GPU/vkcube/Firefox, A.6 reconnexion/rotation.
- [À vérifier] Toute transposition vers UML+debai-wl et vers Xclipse 940.

### 2.3 Environnement Linux
- [Code] `build/build-rootfs.sh` : ALARM aarch64, qemu-user binfmt, Mesa lfdevs tar, fakeroot source, `build-inside.sh` en chroot, repack tar.gz.
- [Code] `native/setup-rootfs.sh` : `DisableSandbox` pacman, `CheckSpace` commenté, `IgnorePkg` mesa/vulkan*, `NoExtract` ldconfig/sln, remplacements ldconfig/sln, relativisation symlinks, uid/gid Android dans `/etc/passwd`, machine-id, /tmp sticky, DNS fallback 8.8.8.8/1.1.1.1, compilation locale, collecte RUNPATH/RPATH.
- [Code] `native/first-boot.sh` : locale LANG, compte android, machine-id, /tmp, DNS via `omarchy-dns DHCP`, applique `setup.conf` (KB_LAYOUTS/FULL_NAME/EMAIL), marqueur `first-boot.done`.
- [Code] `native/launcher/lotfix-run.c` : efface `LD_PRELOAD`, construit env fakechroot/loader/libpath, GPU env (`ANDROMARCHY`, KGSL, Turnip, zink option), désactive sandboxes navigateur (`MOZ_DISABLE_*_SANDBOX`, `ELECTRON_DISABLE_SANDBOX`, `WEBKIT_DISABLE_SANDBOX_THIS_IS_DANGEROUS`), démarre `faked` TCP en mode root.
- [Code] `native/android-compat.c` : remap `/proc/self/exe` (`main_program`), strip rootfs des liens /proc, `shm_open/shm_unlink` → `/tmp/.shm`, émulation O_TMPFILE, réouverture memfd `/proc/self/fd`, fakes `/proc` (`uptime/stat/loadavg/version/bus/pci/devices` vide, etc.), fakes `/sys` DMI, auto-injection `--no-sandbox` pour binaires Chromium (`chromium_no_sandbox`), `PR_SET_NAME`, traces debug.
- [Code] `native/go-syscalls.c` : présent (trap seccomp pour binaires Go, appelé par `android_compat_init`) — [À vérifier] détails de traduction chemin par lecture approfondie avant tout portage.
- [Code] `native/bwrap-flatpak.py` : bwrap factice ; construit arbre de symlinks ; exécute commande via fakechroot ; chemin legacy pour appels non-Flatpak ; commentaire « No isolation either way ».
- [Doc/Testé auteur] PLAN : mesures proot vs sans-proot, lancement bash/pacman/Firefox/Hyprland sans proot.

### 2.4 Performances / matériel
- [Doc] README : Android 11+, Qualcomm Adreno/Snapdragon, ~15 Go, Wi-Fi 1.9 Go, testé POCO Pad 2 Pro (Adreno 810, HyperOS/Android 16).
- [Code] `InstallActivity.NEEDED_BYTES = 12L<<30`.
- [Doc/Testé auteur] PLAN : benchs (ls/pacman/python/lancements), fps/latence perçus, Firefox saccadé.
- [À vérifier] Toutes métriques sur S24+ Xclipse 940 ; consommation mémoire/CPU sous UML ; latence debai-wl.

### 2.5 Licences / réutilisation
- [Code/Doc] `LICENSE` GPL-3.0 ; `apk/LICENSE-anland-termux` GPL-3.0 ; `apk/UPSTREAM-anland-termux.txt` ; `third_party/termux-va/LICENSE` (GPL texte présent). Patches sous `patches/` ciblent projets amont (licences amont à vérifier individuellement).
- [Code] `native/bwrap-flatpak.py` mentionne inspiration `selkies-project/proot-bwrap` (MPL-2.0) en commentaire.
- [À vérifier] Licence exacte de chaque composant patché/amont et compatibilité avant toute copie/redistribution.

## Composants Andromarchy explicitement non transposables à APKarchy
- [Code/Doc] Runtime sans VM basé sur `fakechroot`+`fakeroot`+loader patché (`lotfix-run.c`, `android-compat.c`) → contredit UML/ULPM.
- [Code] `bwrap-flatpak.py` non isolant → contredit isolation réelle.
- [Code] Stockage tar.gz dans `filesDir` sans Btrfs/snapshot → contredit Btrfs exclusif.
- [Code/Doc] Chemin GPU Adreno/KGSL/Turnip (`FD_FORCE_KGSL`, Mesa KGSL) → non transposable Xclipse 940.
- [Doc/Testé auteur] Cible POCO Pad 2 Pro/HyperOS/Adreno 810 → non transférable S24+. 
