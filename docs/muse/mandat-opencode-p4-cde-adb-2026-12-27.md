# APKarchy — Mandat OpenCode : campagne P4-IV, tests C/D/E via ADB (2026-12-27)

Tu es l'agent d'exécution des tests matériels P4-IV d'APKarchy sur le Galaxy S24+ de Rom.
Tu tournes dans DebAI (PRoot) sur le téléphone et tu pilotes Android hôte via ADB (débogage sans fil, localhost).
Rom te donnera le port et le code d'appairage ADB. N'agis que dans ce mandat.

## Contexte déjà prouvé (ne pas refaire)

- APK du run CI #275 installé, session UML en cours, agent DebAI Wayland écoute sur `/run/apkarchy/wayland-0`.
- P4-A nominal réussi à 100/500/1000 frames : comptabilité exhaustive, une issue terminale par frame,
  slots équilibrés, staging peak = 3. P4-B saturation couvert matériellement par ces runs (probe non cadencé,
  abandons `staging-pool-exhausted` journalisés).
- Motif connu et reproductible : après un gros run (≥100 frames), la première reconnexion client échoue en
  `get_registry: Broken pipe`, la suivante passe. C'est un constat P4, pas une raison d'arrêter.
- La dernière frame postée reste affichée sur la Surface tant qu'Android ne redessine pas : ne pas conclure
  qu'un run est en cours ou terminé à partir de l'image.
- FD en hausse régulière observée : 175 (fin A-100), 179 (A-500), 183 (A-1000). Rapporter le `fd_count`
  de chaque campagne C/D/E.

## Interdits absolus

- Aucun `pm clear`, aucune désinstallation, aucune installation d'APK, aucun effacement de données.
- Le rootfs invité de 19 793 969 152 octets est intouchable : aucun téléchargement, remplacement, rebuild.
- Aucun réglage Android modifié, sauf la rotation forcée du test C, restaurée à la fin du test.
- Aucune autre application ouverte ou manipulée. Aucun push GitHub, aucune CI, aucune fusion.
- Si un critère bloquant échoue : arrêter la campagne, ne pas enchaîner le test suivant, rapporter le brut.

## Étape 0 — Préparation et preuve des moyens

1. `adb devices` : un seul appareil, état `device`. Sinon, arrêter et rapporter.
2. Identifier le package APKarchy sans le deviner (`pm list packages`, `dumpsys window windows`).
3. Récupération du log : tester dans cet ordre et retenir la première voie qui fonctionne, la rapporter :
   a. `adb logcat` filtré sur `APKARCHY_P4` ;
   b. `run-as <package>` si l'APK est debuggable, chercher les fichiers de log ;
   c. bouton « COPIER LOG » de l'app puis lecture du presse-papiers via ADB.
   Sans voie de lecture du log prouvée, ne lancer aucun test.
4. Cartographier l'UI par `uiautomator dump` : boutons « P4 DÉBUT », « MARQUEUR P4 », « P4 FIN »,
   « TERMINAL INVITÉ », champ de saisie guest, bouton d'arrêt de session. Appuyer par coordonnées
   issues du dump, jamais par coordonnées devinées. Re-dumper après chaque changement d'écran.
5. Vérifier que la session UML tourne et que l'agent répond (étape 1 ci-dessous suffit).

## Procédure commune avant chaque test C, D, E

Depuis le terminal invité (login déjà fait, prompt root), lancer deux fois, hors campagne :

    /mnt/apkarchy-hostfs/apkarchy-wayland-probe --socket /run/apkarchy/wayland-0 --frames 8 --timeout-ms 5000

Attendu : premier run en `get_registry: Broken pipe` (motif connu), deuxième en
`APKARCHY_WL_PROBE_PASS frames=8`. Si le deuxième échoue aussi : arrêter, rapporter, ne rien lancer d'autre.

Amendement du 2026-12-27 après observation Iceman (premier probe 8 PASS, deuxième Broken pipe,
après ~30 min d'inactivité depuis le dernier gros run) : le motif n'est pas strictement
« échec puis succès ». La séquence qui a fonctionné avant chaque gros run réussi est
**Broken pipe, puis PASS, puis immédiatement le gros run**. Donc : répéter le probe 8 jusqu'à
obtenir cette séquence exacte, au maximum 4 probes 8. Si un Broken pipe n'est pas suivi d'un PASS,
arrêter et rapporter. Ne jamais lancer le gros run juste après un PASS isolé sans Broken pipe
précédent dans la même séquence.

## Test C — Resize sous charge (rotation)

1. Procédure commune (2 × probe 8).
2. Écran principal : « P4 DÉBUT ».
3. Terminal invité, lancer :
   `sleep 15; /mnt/apkarchy-hostfs/apkarchy-wayland-probe --socket /run/apkarchy/wayland-0 --frames 1000 --timeout-ms 5000`
4. Revenir immédiatement à l'écran principal (la Surface doit être attachée pendant les frames).
5. Dès que les frames arrivent (motif visible ou marqueurs dans le log), forcer la rotation :
   `settings put system accelerometer_rotation 0`, `settings put system user_rotation 1`,
   attendre ~2 s, puis `settings put system user_rotation 0`.
   Si les frames sont déjà terminées avant la rotation, le dire dans le rapport : test C non concluant,
   ne pas le présenter comme réussi.
6. Restaurer : `settings put system accelerometer_rotation 1`.
7. Vérifier dans le terminal `APKARCHY_WL_PROBE_PASS frames=1000`, revenir écran principal, « P4 FIN ».
8. Extraire la ligne `APKARCHY_P4_METRICS reason=campaign-end` intégrale.

## Test D — Detach/attach sous charge

1. Procédure commune (2 × probe 8).
2. Écran principal : « P4 DÉBUT ».
3. Terminal invité, même commande `sleep 15; ... --frames 1000 ...`, retour immédiat écran principal.
4. Pendant les frames : aller au terminal invité (détache la Surface), attendre ~3 s,
   revenir à l'écran principal (rattache). Si les frames étaient déjà finies, le dire : non concluant.
5. Vérifier le PASS 1000 dans le terminal, écran principal, « P4 FIN », extraire la ligne campaign-end.
   Attendu possible : `released_without_surface > 0` et/ou abandons `surface-detached` /
   `presenter-invalidated`, tous journalisés, équation bridge équilibrée.

## Test E — Arrêt UML sous charge, puis redémarrage (en dernier)

1. Procédure commune (2 × probe 8).
2. Écran principal : « P4 DÉBUT ».
3. Terminal invité, même commande `sleep 15; ... --frames 1000 ...`, retour immédiat écran principal.
4. Pendant les frames : arrêter la session UML par le bouton d'arrêt de l'app. Attendre l'arrêt complet
   (marqueurs `APKARCHY_PROCESS_EXIT=0` / état arrêté dans le log).
5. « P4 FIN » si le bouton est disponible après l'arrêt ; sinon le rapporter tel quel.
   Extraire la ligne campaign-end si elle existe.
   Attendu possible : abandons `uml-guest-stopped` journalisés, aucun post après l'arrêt du guest.
6. Redémarrer une session UML depuis l'app, attendre les quatre témoins agent
   (`APKARCHY_DEBAI_AGENT_UNIT_STARTED`, `APKARCHY_DEBAI_DEVICE_READY`,
   `APKARCHY_DEBAI_AGENT_LAUNCH_ATTEMPTED`, `APKARCHY_DEBAI_AGENT_READY`).
7. Procédure commune (2 × probe 8) sur la nouvelle session : le deuxième doit PASS.
   Vérifier la taille du rootfs rapportée dans le log : 19 793 969 152 octets, inchangée.

## Critères bloquants, chaque campagne

- `terminal_missing=0`, `terminal_duplicates=0`
- `bridge_validation_unresolved=0`, `validated_disposition_unresolved=0`
- `guest_slots_acquired = guest_slots_released`, `guest_slots_in_flight=0`
- `staging_buffers_allocated_peak ≤ 3`
- Une issue terminale par frame, aucun abandon silencieux, raisons réelles conservées
- Aucun post de génération invalidée (C/D), aucun post après arrêt du guest (E).
  Précision du 2026-12-27 après le rapport C d'Iceman : un post déjà engagé avant
  `APKARCHY_PRESENTER_RETIRING` et terminé avant `APKARCHY_PRESENTER_DESTROYED` est
  conforme (design P3, retrait asynchrone). Échec seulement si un post commence après
  l'invalidation — le prouver par l'ordre de `PRESENT_COPY_BEGIN`/`PRESENT_COPIED` de
  la seq par rapport à `RETIRING` — ou après `DESTROYED`.

## Rapport attendu

Pour chaque test C, D, E : verdict (conforme / non concluant / échec), la ligne campaign-end intégrale,
le `fd_count`, les abandons ventilés par raison, et tout écart au protocole (rotation trop tardive,
frames finies avant la transition, bouton introuvable). Ne jamais présenter un test non concluant
comme réussi. Terminer par l'état final : session UML en cours ou arrêtée, rootfs inchangé,
rotation restaurée.
