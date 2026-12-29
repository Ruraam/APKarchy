# Mandat Iceman — diagnostic signature Hyprland introuvable (2026-12-29)

## Constat v8 (rapport Iceman relayé par Rom 02:56 CET)

- APK versionCode 8, guest frais, `MemTotal 2075504 kB`, lanceur stagé
  11 436 octets, `bash -n` vert, Hyprland vivant, swapchain 1920x1080.
- FAIL `hyprland-instance-signature-not-found` : aucun `.hyprland.sock`
  sous `/run/apkarchy/user-1000/hypr/*/` ni `/tmp/hypr/*/`, marqueurs
  signature/IPC non émis, repli grim non atteint (échec avant).
- Journal hôte enfin relevé : `APKARCHY_HOST_MEMORY` présent dans
  `files/logs/uml.log`, LMK 0 match. Rootfs inchangé, guest/agent vivants.

## Question unique

Où Hyprland 0.57.2 crée-t-il son répertoire d'instance et son socket IPC
dans ce guest, avec `XDG_RUNTIME_DIR=/run/apkarchy/user-1000` non standard ?
Hypothèses à trancher par l'observation, pas par supposition :
`/run/user/1000/hypr/`, autre nom de socket, répertoire sous le HOME
d'`alarm`, ou pas de socket IPC créé du tout dans ce mode.

## Séquence diagnostic (guest actuel, pas de redémarrage)

1. Préflight : versionCode 8, rootfs, guest/agent vivants, runtime extrait
   présent sous `/var/tmp/apkarchy-ff/apkarchy-shm-runtime`.
2. Lancer Hyprland manuellement en `alarm` uid 1000, même environnement
   que le lanceur (XDG_RUNTIME_DIR=/run/apkarchy/user-1000, LD_LIBRARY_PATH
   runtime, LIBGL_ALWAYS_SOFTWARE=1, AQ_NO_KMS_REQUIREMENT=1, config
   existante du log dir), en arrière-plan, le garder vivant pendant tout
   le diagnostic. Méthode watcher P4 comme d'habitude.
3. Pendant qu'il vit, relever brut :
   - `ls -la` de `/run/apkarchy/user-1000`, `/run/user/1000` (s'il existe),
     `/tmp`, `/tmp/hypr` (s'il existe)
   - `find /run /tmp -name '*hypr*' 2>/dev/null` complet
   - `find /home /root -maxdepth 4 -name '*hypr*' 2>/dev/null` si HOME alarm existe
   - environnement du processus Hyprland : `/proc/<pid>/environ` filtré
     XDG, WAYLAND, HYPRLAND, DBUS, HOME
   - sockets ouverts du processus : `ls -l /proc/<pid>/fd`
   - `hyprctl instances` et `hyprctl instances -j` du runtime, sorties brutes
   - lignes du journal Hyprland contenant signature, instance, socket, IPC
4. Si un socket IPC est trouvé : tester `hyprctl -i <signature> -j monitors`
   et rapporter la sortie brute. Si aucun : le dire explicitement, avec
   les listings qui le prouvent.
5. Test grim direct si le socket Wayland existe :
   `WAYLAND_DISPLAY=<socket> grim -t ppm /var/tmp/apkarchy-ff/diag.ppm`,
   taille du PPM rapportée. C'est un diagnostic, pas une qualification.
6. Arrêter Hyprland proprement en fin de diagnostic, état guest/agent et
   taille rootfs après.

Garde-fous : rootfs intouchable, aucune désinstallation ni effacement,
pas de maintenance, pas de memfd, aucun correctif, rapport brut complet.
