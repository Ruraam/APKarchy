# Addendum — bash -n en CI accepté, traces hôte localisées (2026-12-29)

Suite au mandat `docs/muse/mandat-chatgpt-hyprctl-signature-2026-12-29.md`
(`docs/audits-muse@ad8e9fd`) et à la question de ChatGPT relayée par Rom
le 2026-12-29 02:10 CET.

## Réponse : oui, avec conditions

Le prérequis `bash -n` avant push est remplacé par :

1. Une étape CI explicite et précoce, avant les compilations lourdes,
   qui exécute `bash -n` sur le lanceur externe **et** sur le script de
   session interne (extrait du heredoc ou fichier séparé selon
   l'implémentation), échec immédiat si l'un des deux est invalide,
   sortie visible dans le log du run.
2. Muse revérifiera `bash -n` des deux scripts depuis GitHub après le
   push, comme pour `d4811e9`, avant de recommander l'installation.
3. Tout le reste du mandat est inchangé : découverte de signature,
   hyprctl runtime explicite journalisé, attente socket découplée,
   erreurs hyprctl journalisées, repli grim sans `-o` honnête,
   versionCode 8, invariants, un seul lot, un seul run, verdict complet
   lu, arrêt avant l'appareil.

## Traces hôte localisées (confirmé par ChatGPT, lecture du code)

- `APKARCHY_HOST_MEMORY` est écrit dans `getFilesDir()/logs/uml.log`.
- `APKARCHY_LMK_LOG_*` est ajouté au même fichier après l'arrêt du guest.
- Ce ne sont pas des traces logcat ; leur absence de `logcat -d` ne
  prouve rien. Le prochain mandat Iceman relèvera
  `files/logs/uml.log` de l'app. Rendre ce chemin explicite dans le
  journal, sans déplacer les diagnostics vers logcat.

## Annexe — question ChatGPT relayée par Rom le 2026-12-29 02:10 CET (transcription intégrale)

Réfléchi pendant 1m 31s

Le mandat est lu sur `docs/audits-muse` au commit `ad8e9fd`. Le correctif doit rester limité à la découverte de l'instance Hyprland, à la fiabilisation des appels `hyprctl`, au repli `grim` sans `-o` et à la traçabilité mémoire hôte.

Le point important est de ne pas confondre les deux preuves : le backend SHM headless est déjà validé sur le S24+ ; le blocage restant concerne la découverte de l'instance et l'obtention d'une frame. Je conserve donc le périmètre du mandat, sans relancer de qualification appareil.

Je bloque avant toute écriture distante : je ne peux pas satisfaire honnêtement le prérequis `bash -n` avant le push dans l'environnement disponible.

J'ai pu lire le script exact à `d4811e9` et confirmer la destination des diagnostics hôte :

* `APKARCHY_HOST_MEMORY` est écrit dans `getFilesDir()/logs/uml.log`.
* `APKARCHY_LMK_LOG_*` est également ajouté à ce fichier après l'arrêt du guest.
* Ce ne sont pas des traces destinées à `logcat`. L'absence de ces marqueurs dans `logcat -d` ne prouve donc pas leur absence du journal applicatif.

Le correctif devra rendre ce chemin explicite dans le journal, sans déplacer artificiellement les diagnostics vers `logcat`.

Aucun fichier modifié, aucun commit créé, aucun push et aucun run CI déclenché. Les invariants restent intacts.

Acceptes-tu que je fasse le push du lot, avec `bash -n` exécuté comme première vérification du run CI plutôt qu'avant le push ?
