# APKarchy — Mandat Iceman : déploiement agent lot 1 et qualification S24+ (2026-12-27)

GO de Rom le 2026-12-27 : « GO déploiement sur le S24+, puis qualification Iceman ».
Iceman exécute uniquement les tests et actions ADB sur le téléphone.
ChatGPT : code. Muse : architecture, vérification, mandats.

## Faits établis

- Branche CI `fix/apk-rootfs-patch-button` à `72bcfde`, CI #277 verte,
  run `52120939670`, artefact `apkarchy-android-uml-debug` ID `17979759639`,
  5 729 719 octets, digest
  `sha256:8ce10e4b26b92cc3cb1c2c3dac84b5f38ae8be0e266effc7b5552617caf96fb3`.
- L'APK contient l'agent corrigé lot 1 (source DebAI-Launcher `68a85ad`),
  le manifeste généré par le workflow et les boutons manuels
  « Déployer l'agent corrigé (maintenance) » / « Restaurer la sauvegarde de l'agent ».
- Rootfs existant 19 793 969 152 octets : aucun téléchargement, remplacement,
  rebuild, `pm clear`, désinstallation. Installation APK par-dessus l'existant uniquement.
- P4 : A/B/C conformes. D (detach/attach) et E (arrêt UML sous charge) en pause,
  mandat `mandat-opencode-p4-cde-adb-2026-12-27.md` amendé sur la même branche docs.
- Bug corrigé : fermeture erronée de nouveaux clients Wayland (Broken pipe après idle).
  Bug CPU au repos (~50 %) non corrigé, lot 2 ultérieur : ne pas le présenter comme résolu.

## Séquence demandée, dans l'ordre, arrêt au premier échec bloquant

1. **Préflight** : un seul appareil ADB `device`, package `dev.ruraam.apkarchy`,
   lecture du log par `run-as` sur `files/logs/uml.log`, taille du rootfs relevée
   avant toute action et égale à 19 793 969 152 octets. Sinon arrêter et rapporter.
2. **Installation** : télécharger l'artefact CI #277, vérifier son digest,
   installer l'APK par-dessus l'existant (`adb install -r`, jamais désinstaller,
   jamais `pm clear`). Vérifier après installation que le rootfs est toujours là,
   même taille.
3. **Déploiement** : instance UML arrêtée proprement, puis action explicite
   « Déployer l'agent corrigé (maintenance) » via UI cartographiée par
   `uiautomator dump`. Attendre le résultat dans le log : marqueurs
   `APKARCHY_AGENT_MAINTENANCE_RESULT` et `APKARCHY_AGENT_MAINTENANCE_VERIFIED=1`,
   ou `result=already-current`. Tout `result=error`, timeout inconnu ou échec :
   arrêter, rapporter le brut, ne pas relancer le déploiement, ne pas restaurer
   sans décision de Rom transmise par Muse.
4. **Vérification post-déploiement** : taille rootfs inchangée, sauvegarde de
   l'ancien agent conservée (identifiant de backup dans le log), démarrage UML
   normal, quatre témoins agent, écoute `/run/apkarchy/wayland-0`.
5. **Qualification idle** : probe 8 frames immédiat PASS ; 60 s sans client puis
   probe 8 PASS ; 10 min sans client puis probe 8 PASS. Aucun Broken pipe toléré :
   un seul échec arrête la qualification et remonte avec le log brut.
   Plus aucune connexion sacrificielle : si le correctif tient, chaque connexion passe.
6. **P4 D puis E** seulement si la qualification idle passe intégralement,
   selon le mandat C/D/E amendé, sans la procédure sacrificielle devenue inutile :
   D detach/attach sous charge 1000 frames, E arrêt UML sous charge puis
   redémarrage et témoins. Critères bloquants inchangés : comptabilité exhaustive,
   `terminal_missing=0`, `terminal_duplicates=0`, unresolved à 0, slots équilibrés,
   staging peak ≤ 3, aucun post commencé après invalidation ni après arrêt guest,
   aucun abandon silencieux. Ligne campaign-end intégrale rapportée pour chaque test.
7. **État final** : rotation restaurée, session et rootfs rapportés, sauvegarde
   agent conservée, débogage sans fil à désactiver par Rom après le rapport.

## Interdits

- Aucun `pm clear`, désinstallation, effacement, téléchargement ou remplacement du rootfs.
- Aucune restauration de sauvegarde sans décision explicite de Rom.
- Aucun push, CI, fusion, modification de code : l'appareil seulement.
- Ne pas présenter un test non concluant comme réussi ; ne pas enchaîner D/E
  si la qualification idle échoue.

## Rapport attendu

Par étape : verdict, preuves brutes (marqueurs, lignes de log, tailles, SHA),
écarts au protocole, état final. Lignes campaign-end D et E intégrales si exécutés.

## Clarification digest du 2026-12-27 après arrêt Iceman

Iceman a correctement arrêté : l'APK extrait fait 5 836 435 octets, SHA-256
`7edc91c2f3b9a8329d47cb236b7a3fca98d69feb7973f0e5cac4e2b7e351707e`, conforme au
`apkarchy-debug.apk.sha256` interne à l'artefact. Le digest `8ce10e4b…` et la taille
5 729 719 du mandat sont ceux de l'archive zip de l'artefact GitHub, pas de l'APK
extrait : ambiguïté du mandat, pas une non-conformité. Reprise autorisée :
vérifier le digest de l'archive téléchargée si disponible, sinon le SHA interne
`7edc91c2…` de l'APK, puis poursuivre la séquence à l'étape installation.
