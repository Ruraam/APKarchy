# APKarchy — Mandat Iceman : watcher P4, D et E (2026-12-27)

GO de Rom le 2026-12-27 : intégration CI, puis watcher et D/E par Iceman.
Iceman : tests ADB uniquement. ChatGPT : code. Muse : vérification et mandats.

## Faits établis

- Branche CI `fix/apk-rootfs-patch-button` à `b8bd8f1`, CI #278 verte,
  run `52137782323`, 96 tests JVM exécutés, 0 échec, `build-guest` sauté.
- Artefact `apkarchy-android-uml-debug` ID `17987422321`, archive 5 741 843 octets,
  digest archive `sha256:ac546b95b8c28d08ce576423867b9dacb54f9edc76c154498d7056e45e637321`,
  APK extrait SHA-256 `300d81ffe7325d57caabf7aac705fbd730839faae778ae0721d8dfa233d9c326`.
  Attention : digest archive et SHA APK sont deux valeurs différentes, ne pas les confondre.
- Instrumentation nouvelle : bouton debug Probe P4 (8/1000/10000 frames, lancement
  guest sans console via watcher HostFS), `P4 FIN` asynchrone avec
  `CLOSE_REQUESTED` puis campaign-end ou `END_ERROR` après 30 s,
  lecture journal hors thread UI bornée.
- Agent lot 1 déjà déployé et qualifié, sauvegarde `agent-1798381359290-206215` conservée.
  Rootfs 19 793 969 152 octets : aucun téléchargement, remplacement, rebuild,
  `pm clear`, désinstallation. P4 A/B/C conformes ; D/E à exercer pendant les frames.

## Séquence, arrêt au premier échec bloquant

1. **Préflight** : un appareil ADB, package présent, log lisible par `run-as`,
   rootfs 19 793 969 152 octets avant toute action. Session UML arrêtée proprement.
2. **Installation** : artefact CI #278 téléchargé, digest archive et SHA APK vérifiés
   chacun contre sa valeur ci-dessus, `adb install -r` par-dessus l'existant,
   rootfs inchangé après installation.
3. **Watcher** : action explicite d'installation du support probe P4 en maintenance
   depuis l'UI, résultat vérifié dans le log, rootfs inchangé. Aucun retour arrière
   sans décision de Rom. Démarrage UML normal, quatre témoins agent, watcher prêt.
4. **Contrôle probe 8** par le bouton Probe P4 : résultat PASS dans le log,
   sans console ni login. Échec ici = arrêt, D/E non lancés.
5. **D detach/attach** : `P4 DÉBUT`, probe 10000 par bouton, dès les premiers posts
   de la campagne dans le log basculer écran terminal environ 3 s puis retour écran
   principal, pendant les frames. Fin du probe, `P4 FIN`, attendre campaign-end
   ou `END_ERROR` explicite. Condition exercée seulement si détachement prouvé
   pendant les frames (`surface-detached`, `released_without_surface` > 0, ou
   `RETIRING`/`DESTROYED` entre première et dernière validation).
6. **E arrêt sous charge** : `P4 DÉBUT`, probe 10000 par bouton, dès les premiers
   posts déclencher l'arrêt UML depuis l'UI pendant les frames. Aucun post commencé
   après l'arrêt guest, abandons journalisés, arrêt propre, `P4 FIN` et campaign-end
   ou `END_ERROR`. Redémarrage, quatre témoins, probe 8 par bouton PASS.
7. **État final** : rootfs inchangé, rotation restaurée, session rapportée,
   débogage sans fil à désactiver par Rom.

## Critères bloquants D/E

Comptabilité exhaustive, `terminal_missing=0`, `terminal_duplicates=0`,
unresolved à 0, slots équilibrés, staging peak ≤ 3, aucun post après invalidation
ni après arrêt guest, aucun abandon silencieux. Ligne campaign-end intégrale par test.
Dialogue ANR éventuel : « Attendre », jamais « Fermer », heure et extrait logcat rapportés.
Un test non concluant se rapporte comme tel.

## Interdits

Console invitée et login pour lancer les probes : le bouton suffit.
Aucun `pm clear`, désinstallation, redéploiement agent, restauration,
téléchargement ou remplacement du rootfs, aucun push/CI/fusion/code.

## Rapport attendu

Par étape : verdict, preuves brutes du log, chronologie D/E prouvée,
lignes campaign-end intégrales, `fd_count`, écarts, état final.

## Blocage bouton watcher hors écran (rapport Iceman 2026-12-27 17:47 CET)

Installation CI #278 PASS, rootfs inchangé. Étape watcher bloquée : boutons
« Installer watcher P4 » et « Retirer watcher P4 » ajoutés dans la même rangée
horizontale que P4 DÉBUT/MARQUEUR/FIN/PROBE, hors écran à droite, rangée non
défilante (vérifié MainActivity lignes 154-253). Défaut d'interface du lot
instrumentation, pas une erreur Iceman. Correction demandée : rangée P4 en deux
lignes ou défilement horizontal, tous boutons atteignables, puis CI et reprise Iceman.

## Reprise après correction boutons, CI #279 (2026-12-27)

Boutons P4 répartis sur deux lignes, zone principale défilable verticalement
(commit `1bdc821`, MainActivity seul). CI #279 verte, run `52140473564`,
`build-guest` sauté. Nouvel artefact à installer par-dessus l'existant :
`apkarchy-android-uml-debug` ID `17988219225`, archive 5 742 043 octets,
digest archive `sha256:75f868582ede3539fff050585e09e6966a280f10ea3d1a0cd0311a72b5bdbde2` ;
SHA APK extrait à vérifier contre le fichier sha256 interne de l'artefact.
Reprise à l'étape 2 (installation), puis watcher, probe 8, D, E, même mandat.
Vérifier visuellement que les six boutons P4 sont atteignables avant de continuer.

## Reprise CI #279 : watcher PASS, probe 8 PASS, D bloqué globals-timeout (2026-12-27 19:44 CET)

Six boutons atteignables, watcher installé en maintenance, rootfs inchangé,
quatre témoins, probe 8 par bouton PASS sans console. Probe 10000 ensuite :
`APKARCHY_WL_PROBE_FAIL globals-timeout`, aucune frame, D non exercé, E non lancé.
`P4 FIN` a émis CLOSE_REQUESTED puis campaign-end propre (campagne vide
`p4-1-180574068-1`, fd_count=176) : la correction P4 FIN fonctionne.
Diagnostic immédiat demandé à Iceman : relancer un probe 8 par bouton dans la même
session et rapporter résultat et lignes agent autour, pour distinguer agent bloqué
après première déconnexion et échec transitoire d'acceptation.

## Diagnostic relance probe 8 : agent/transport bloqué (2026-12-27 19:51 CET)

Probe 1-3 demandé, aucun résultat, journal figé à 100 672 lignes, flux
`release_wait` arrêté : agent ou transport bloqué après le `globals-timeout`
du probe 1-2, pas un échec transitoire. Session UML laissée en l'état,
rootfs inchangé. Audit code agent acceptation/déconnexion et boucle transport
à ouvrir côté ChatGPT sur GO de Rom ; D/E suspendus à ce correctif.
