# Mandat Iceman — qualification première frame v9 `.socket.sock` (2026-12-29)

## Contexte

- v8 FAIL `hyprland-instance-signature-not-found` : le lanceur cherchait
  `.hyprland.sock`, le socket IPC Hyprland s'appelle `.socket.sock`.
  Répertoire d'instance prouvé par le journal :
  `/run/apkarchy/user-1000/hypr/<signature>/`.
- Correctif v9 installé par Rom le 2026-12-29 ~03:19 CET
  (mandat Muse `docs/audits-muse@ffe6fdd`).
- Guest arrêté au dernier relevé, démarrage frais de toute façon.

## Séquence

1. Préflight ADB : `dev.ruraam.apkarchy` versionCode attendu 9, rootfs
   19 793 969 152 octets, aucun processus UML attendu.
2. Démarrage frais bouton DÉMARRER, jamais maintenance : guest-ready
   systemd Btrfs RW, agent `event-release v3`, horodatages.
3. `MemTotal` brut attendu ~2075504 kB, sinon arrêt et rapport.
4. Fichiers stagés HostFS : taille du lanceur rapportée (nouvelle
   version, différente de 11 436), `grep -c 'socket.sock'` sur le lanceur
   stagé rapporté et > 0 sinon arrêt ; forwarder 706 704, archive
   94 347 474, manifeste 944 r3.
5. Workdir `/var/tmp/apkarchy-ff` nettoyé, copie, patch
   `HOSTFS=/var/tmp/apkarchy-ff`, droits `alarm`, `bash -n` rapporté.
6. Exécution `alarm` uid 1000 via watcher P4, probe sauvegardé/restauré.
7. Capture complète : `APKARCHY_HYPRLAND_SIGNATURE=` avec source,
   `IPC_SOCKET=`, `HYPRCTL_ERROR` éventuels, `hyprctl.stderr`,
   `monitors.json`, output créé, taille PPM grim, marqueur PASS/FAIL,
   repli `FALLBACK=grim-default-output` si pris, listing `hypr/` si FAIL.
8. Journal hôte `files/logs/uml.log` : `APKARCHY_HOST_MEMORY`, LMK.
9. Si PASS : Hyprland laissé actif, capture d'écran Android, état
   guest/agent, rootfs après. Ne pas tuer sans le mot de Rom.

Garde-fous : rootfs intouchable, aucune désinstallation ni effacement,
pas de maintenance, pas de memfd, arrêt au premier échec, rapport brut,
verdict en première ligne.
