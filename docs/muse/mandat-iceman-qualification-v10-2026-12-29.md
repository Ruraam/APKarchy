# Mandat Iceman — qualification première frame v10 attente IPC (2026-12-29)

## Contexte

- v9 FAIL grim `no wl_output` : boucle cassée sur signature journal
  avant création `.socket.sock`, monitors sautés.
- v10 installé par Rom le 2026-12-29 ~03:41 CET après re-run CI
  (premier run #324 rouge sur hoquet SDK/NDK du runner, pas le code).
  Mandat Muse `docs/audits-muse@027a3e9`.

## Séquence

1. Préflight ADB : versionCode attendu 10, rootfs 19 793 969 152.
2. Guest : si un guest tourne, arrêt propre UI puis démarrage frais
   bouton DÉMARRER, jamais maintenance. Guest-ready systemd Btrfs RW,
   agent `event-release v3`, horodatages.
3. `MemTotal` brut ~2075504 kB, sinon arrêt et rapport.
4. Fichiers stagés : taille lanceur rapportée (nouvelle, ≠ 12 515),
   forwarder 706 704, archive 94 347 474, manifeste 944 r3.
5. Workdir `/var/tmp/apkarchy-ff` nettoyé, copie, patch HOSTFS, droits
   `alarm`, `bash -n` rapporté.
6. Exécution `alarm` uid 1000 via watcher P4, probe sauvegardé/restauré.
7. Capture : `SIGNATURE=` source, `IPC_SOCKET=` chemin réel attendu
   (pas `not-found`), `HYPRCTL_ERROR` éventuels, `monitors.json`
   contenu, output créé, taille PPM, PASS/FAIL, FALLBACK si pris,
   listing `hypr/` si FAIL.
8. Journal hôte `files/logs/uml.log` : HOST_MEMORY, LMK.
9. Si PASS : Hyprland laissé actif, capture écran Android, état
   guest/agent, rootfs après, ne pas tuer sans le mot de Rom.

Garde-fous : rootfs intouchable, aucune désinstallation ni effacement,
pas de maintenance, pas de memfd, arrêt au premier échec, rapport brut,
verdict en première ligne.
