# Mandat Iceman — qualification première frame, APK versionCode 8 signature (2026-12-29)

## Contexte prouvé

- Run précédent versionCode 7 : OOM clos (`MemTotal 2075504 kB`,
  `oom_kill 0`), backend headless SHM prouvé sur S24+ (swapchain
  1920x1080 XR24, Hyprland vivant RSS ~227 Mio), FAIL borné
  `no-headless-output` car `hyprctl` ne voyait pas l'instance.
- Correctif ChatGPT `26b39a6` + `28d69aa` sur
  `work/shm-first-frame-integration-2026-12-28` : découverte de signature
  `.hyprland.sock` sous `$runtime/hypr/*/` et `/tmp/hypr/*/`, export
  `HYPRLAND_INSTANCE_SIGNATURE`, `hyprctl -i <signature>` du runtime SHM
  en priorité, erreurs journalisées, repli grim sans `-o`, étape CI
  `bash -n` précoce, `versionCode 8`. Muse a revérifié `bash -n` vert
  sur les deux scripts depuis GitHub (lanceur 11 436 octets).
- APK versionCode 8 installé par-dessus par Rom le 2026-12-29 ~02:44 CET.
- Traces hôte `APKARCHY_HOST_MEMORY`/`APKARCHY_LMK_LOG_*` dans
  `files/logs/uml.log` de l'app, pas logcat.

## Garde-fous absolus

- Rootfs 19 793 969 152 octets intouchable, taille avant/après.
- Aucune désinstallation, aucun effacement de données, pas de bouton
  maintenance, pas de memfd, pas de modification pacman.
- Arrêt au premier échec, pas de boucle de relances, rapport brut complet,
  verdict PASS/FAIL en première ligne.

## Séquence

1. Préflight ADB (port à confirmer, dernier connu 32805) : package
   `dev.ruraam.apkarchy` versionCode attendu 8, taille rootfs, processus
   UML/backend présents ou non.
2. Redémarrage guest frais obligatoire pour stager le nouveau lanceur :
   arrêt propre par l'UI si un guest tourne, disparition des processus
   vérifiée, bouton DÉMARRER (pas maintenance), guest-ready systemd
   Btrfs RW et agent `event-release v3` frais avec horodatages.
3. `MemTotal` brut attendu ~2075504 kB, sinon arrêt et rapport.
4. Fichiers stagés HostFS : lanceur nouvelle version 11 436 octets
   attendu, forwarder 706 704, archive runtime 94 347 474, manifeste
   944 r3. Toute taille différente = arrêt et rapport.
5. Workdir `/var/tmp/apkarchy-ff` nettoyé, copie des 4 fichiers, patch
   `HOSTFS=/var/tmp/apkarchy-ff`, droits `alarm`, `bash -n` lanceur
   copié rapporté.
6. Exécution `alarm` uid 1000 via watcher P4, probe sauvegardé/restauré.
7. Capture complète : journal du run avec marqueurs
   `APKARCHY_HYPRLAND_SIGNATURE=`, `APKARCHY_HYPRLAND_IPC_SOCKET=`,
   `APKARCHY_HYPRCTL_ERROR` éventuels, `hyprctl.stderr`,
   `monitors.json`, `guest-memory-pressure.log`, fin `hyprland.log`,
   marqueur PASS/FAIL, output, taille PPM grim, repli
   `FALLBACK=grim-default-output` si pris.
8. Journal hôte : relever `files/logs/uml.log` de l'app (run-as ou
   chemin ADB équivalent), lignes `APKARCHY_HOST_MEMORY` et, après arrêt
   éventuel seulement, `APKARCHY_LMK_LOG_*`. Pas logcat comme preuve.
9. Si PASS : Hyprland laissé actif, capture d'écran Android ADB,
   état guest/agent, taille rootfs après. Ne pas tuer Hyprland sans le
   mot de Rom.
