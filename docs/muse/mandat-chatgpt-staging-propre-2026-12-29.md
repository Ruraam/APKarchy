# Mandat ChatGPT — lot staging propre APKarchy (2026-12-29)

GO de Rom le 2026-12-29 ~04:20 CET, après première frame PASS
(`docs/audits-muse@9425a30`, APK versionCode 10).

## Problème

Le lanceur première frame exige `alarm` uid 1000, mais `alarm` ne lit
pas les fichiers stagés HostFS (`/mnt/apkarchy-hostfs/`). Iceman a
contourné à chaque qualification : copie vers `/var/tmp/apkarchy-ff`
sur le rootfs, patch `HOSTFS=`, droits `alarm`, déclenchement via
watcher P4. Objectif : Rom lance la session Hyprland depuis l'APK,
sans ADB ni contournement.

## Périmètre

- Branche d'intégration existante
  `work/shm-first-frame-integration-2026-12-28`, relire sa tête réelle
  avant de commencer, la rapporter.
- Staging : les fichiers stagés (lanceur, forwarder, archive runtime
  r3, manifeste) doivent être lisibles/exécutables par `alarm` dans le
  guest, par le mécanisme le plus simple et borné : permissions du
  montage HostFS, ou copie guest-side par un service root borné vers
  un répertoire `alarm` sur le rootfs (jamais `/tmp`, tmpfs 250 Mio
  insuffisant ; `/var/tmp` ou équivalent). Choisir, justifier, ne pas
  élargir les droits au-delà du nécessaire.
- Déclenchement : un bouton visible et atteignable dans l'UI APK
  « Lancer Hyprland » qui stage puis déclenche le lanceur en `alarm`
  via le canal existant (watcher/agent), sans ADB. Vérifier
  l'atteignabilité réelle du bouton dans la mise en page, pas
  seulement son existence dans le code.
- Extraction runtime : sur le rootfs, idempotente, vérifiée par le
  manifeste/SHA épinglé r3, pas de ré-extraction si déjà présent et
  conforme.
- Aucun changement : K5, rootfs (jamais remplacé/retéléchargé,
  19 793 969 152 octets), agent/transport, runtime r3 épinglé,
  RAM 2 Gio, memfd interdit. Même signature APK, versionCode incrémenté.
- Corrections CI groupées : verdict complet, un lot, un run.

## Vérifications et rapport

- `bash -n` lanceur, tests existants verts, CI verte citée.
- Rapport : tête de départ, mécanisme choisi et justification,
  fichiers touchés, bouton et son chemin UI, run CI, limites.
- Arrêt avant installation : Rom installe par-dessus et teste
  lui-même le bouton. Qualification attendue ensuite : un tap,
  frame affichée, aucun ADB.
