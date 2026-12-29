# Mandat ChatGPT — correctif signature `.socket.sock`, versionCode 9 (2026-12-29)

## Diagnostic clos par le rapport Iceman (relayed par Rom 03:02 CET)

Le guest était arrêté (`stopped-by-user`) au moment du diagnostic, donc
pas d'inspection live, mais le journal Hyprland conservé contient la
réponse :

```
Further logs will be written to /run/apkarchy/user-1000/hypr/c94ca9b5d596b00e1d30559a7ec8c8c069fc4b7f_1798508897_1406525364/hyprland.log
```

Le répertoire d'instance existe donc bien sous
`$XDG_RUNTIME_DIR/hypr/<signature>/`, signature =
`c94ca9b5..._1798508897_1406525364` pour ce run. Le lanceur v8 cherchait
`.hyprland.sock` : mauvais nom. Le socket IPC Hyprland s'appelle
`.socket.sock` (événements : `.socket2.sock`). Erreur de nom dans le
mandat Muse d'origine, pas un défaut Hyprland ni du guest.

## Correctif borné, un seul lot, un seul run

Branche `work/shm-first-frame-integration-2026-12-28`, tête `28d69aa`.
Deux fichiers maximum :

1. `hyprland-first-frame.sh` :
   - découverte signature sur `"$runtime"/hypr/*/.socket.sock` puis
     `/tmp/hypr/*/.socket.sock`, signature = nom du répertoire parent ;
   - repli de découverte : si aucun socket, extraire la signature du
     chemin `.../hypr/<signature>/hyprland.log` dans le journal Hyprland
     du log dir, et journaliser la source ;
   - en cas d'échec final, journaliser le listing de `"$runtime"/hypr/`
     avant le FAIL, pour ne plus jamais échouer sans preuve ;
   - le repli grim sans `-o` doit aussi s'appliquer si la signature reste
     introuvable mais que le socket Wayland existe : ne plus échouer
     avant grim dans ce cas, marqueur explicite conservé ;
   - `hyprctl --version` n'existe pas (aide journalisée ligne par ligne) :
     provenance = chemin du binaire seulement, ou `hyprctl version`
     si tu vérifies qu'elle existe dans ce build, sinon rien.
2. `app/build.gradle.kts` : `versionCode = 9`, assertion workflow mise à
   jour si elle nomme 8.

Invariants inchangés : K5 réutilisé, runtime r3 épinglé, agent,
transport, rootfs, mem=2048M, signature permanente, aucun memfd.
Étape CI `bash -n` précoce conservée. Arrêt après CI verte, pas
d'appareil, rapport avec commit, run, taille et SHA APK, certificat.
