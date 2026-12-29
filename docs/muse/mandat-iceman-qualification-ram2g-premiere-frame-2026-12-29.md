# Mandat Iceman — qualification première frame Hyprland, RAM invitée 2 Gio (2026-12-29)

## Contexte prouvé

- APKarchy branche `work/shm-first-frame-integration-2026-12-28` :
  `1c7e9f9` (RAM `mem=2048M` démarrage normal, maintenance 512 Mio,
  diagnostics mémoire, `versionCode 7`/`0.1.4`) puis `d4811e9`
  « fix(shm): write Hyprland session via quoted heredoc ».
- CI verte selon Rom, APK installé par-dessus par Rom le 2026-12-29 ~01:44 CET,
  rootfs préservé. Muse a revérifié le lanceur à `d4811e9` :
  `bash -n` vert sur le lanceur externe (9 187 octets) et sur le script
  interne extrait du heredoc, marqueurs `APKARCHY_GUEST_*` présents.
- Runs précédents (APK versionCode 6, RAM 512 Mio) : Hyprland tué SIGKILL
  avant socket prêt, `MemTotal 511088 kB`, OOM guest retenu. Guest laissé
  dégradé, watcher P4 non réactif, `/var/tmp/apkarchy-ff` laissé sur le rootfs.
- Runtime SHM r3 `shm-runtime-aq-886f6322-hy-c94ca9b5-r3`, archive stagée
  94 347 474 octets, manifeste 944 octets, forwarder 706 704 octets.
- K5 réutilisé sans rebuild, agent `event-release v3`,
  socket `/run/apkarchy/wayland-0`, utilisateur `alarm` uid 1000.

## Garde-fous absolus

- Rootfs existant de 19 793 969 152 octets : jamais remplacé, retéléchargé
  ni reconstruit ; taille relevée avant et après, écart = arrêt et rapport.
- Aucune désinstallation, aucun effacement de données de l'app, aucun
  bouton maintenance, pas de memfd, pas de modification pacman.
- Arrêt au premier échec, pas de boucle de relances, rapport brut complet.

## Séquence

1. Préflight ADB : package `dev.ruraam.apkarchy`, `versionCode` et
   `versionName` réels (attendu 7 / 0.1.4), taille rootfs, processus
   UML/backend présents ou non.
2. La RAM 2 Gio ne s'applique qu'à un démarrage UML frais : si un guest
   d'avant l'installation tourne encore, arrêt propre par l'UI, vérification
   disparition des processus, puis démarrage normal par le bouton
   DÉMARRER (pas maintenance). Attendre guest-ready systemd Btrfs RW et
   agent prêt frais (`event-release v3`, écoute `/run/apkarchy/wayland-0`),
   avec horodatages.
3. Mémoire invitée avant lancement : `MemTotal` exact attendu autour de
   2 Gio (rapporter la valeur brute, pas un arrondi), `MemAvailable`,
   swap. Si `MemTotal` reste ~511088 kB, arrêt : le nouvel APK ou le
   redémarrage frais n'est pas prouvé.
4. Fichiers stagés HostFS : tailles et dates des 4 fichiers ; le lanceur
   doit être la nouvelle version (9 187 octets attendus). Manifeste r3
   vérifié.
5. Workdir `/var/tmp/apkarchy-ff` sur rootfs (jamais `/tmp` tmpfs) :
   nettoyage de l'ancien contenu, copie des 4 fichiers, patch
   `HOSTFS=/var/tmp/apkarchy-ff` dans la copie du lanceur, droits `alarm`,
   `bash -n` sur le lanceur copié avant exécution, sortie rapportée.
6. Exécution en `alarm` uid 1000 par la méthode watcher P4 qui a
   fonctionné, probe original sauvegardé/restauré. Si le watcher ne
   répond pas après le redémarrage frais, arrêt et rapport, pas
   d'improvisation maintenance.
7. Capture complète : journal du run, `guest-memory-pressure.log`
   (`APKARCHY_GUEST_MEMORY_SAMPLE/MEMINFO/PSI/VMSTAT/HYPRLAND_SAMPLE`),
   fin de `hyprland.log`, marqueur
   `APKARCHY_HYPRLAND_FIRST_FRAME_PASS` ou `FAIL reason=...`, output et
   socket, taille du PPM grim, journal hôte `APKARCHY_HOST_MEMORY` et
   lignes `APKARCHY_LMK_LOG_*`.
8. Si PASS : Hyprland reste actif par conception, ne pas le tuer sans le
   mot de Rom ; capture d'écran Android ADB pour prouver la frame
   affichée, état guest/agent après, taille rootfs après.
9. Rapport : verdict PASS/FAIL en première ligne, valeurs brutes,
   journaux complets, état final, ce qui n'a pas été fait.
