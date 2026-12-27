# APKarchy — Mandat ChatGPT : intégration lot 1 Wayland sur branche CI (2026-12-27)

GO de Rom le 2026-12-27 : « GO intégration branche CI, puis qualification Iceman ».
ChatGPT exécute le code et l'intégration ; Iceman uniquement les tests ADB sur le S24+ ;
Muse architecture, vérification et mandats.

## Faits établis

- Lot 1 : branche isolée `fix/g2-wayland-agent-client-accept-eagain` dans
  `Ruraam/DebAI-Launcher`, HEAD `166a6a85c2ac1d9e051fd9486b1fe63a620fb5a5`,
  base `dbde5f2197716c35aaef3b2b83bd1284fe17c20b`, commits `e816407` + `166a6a8`.
- Test `scripts/test-debai-wl-client-idle.py 600` exécuté par Muse en local :
  PASS complet (immédiat, second client, 60 s idle, 600 s idle, injection EAGAIN),
  11 min 02, exit 0. Agent compilé en mode capture, pas le binaire guest du S24+.
- Provenance auditée : l'APK CI #275 embarque un agent source `7dd6186`
  (`experimental-packaged-not-started`, non démarré) ; l'agent réellement lancé par
  systemd dans le rootfs existant vient du source `dbde5f2`. Les deux défauts corrigés
  sont présents dans les deux versions.
- Branche CI APKarchy : `fix/apk-rootfs-patch-button` à `cb446e6`, CI #275 verte.
  Le workflow épingle DebAI-Launcher `7dd6186` et saute le build guest.
- Rootfs existant : 19 793 969 152 octets, à conserver intégralement.
  Aucun téléchargement, remplacement ou rebuild du rootfs. Aucun `pm clear`.
- P4 : A/B/C conformes, D/E en pause jusqu'à qualification du lot 1 sur matériel.
  Bug CPU au repos (~50 %, polling transport) = lot 2, hors périmètre ici.

## Travail demandé

1. **Ancestralité d'abord** : établir le rapport exact entre `dbde5f2` et `7dd6186`
   dans DebAI-Launcher. Choisir le chemin minimal (cherry-pick des deux commits du
   lot 1 sur la lignée du pin, ou fusion si elle est propre) pour obtenir un commit
   DebAI-Launcher contenant à la fois le filtre de complétion épinglé et le lot 1.
   Rapporter le SHA obtenu et le diff net par rapport à `7dd6186` : il doit se limiter
   au lot 1 (agent.c + test), rien d'autre.
2. **Pin APKarchy** : sur `fix/apk-rootfs-patch-button`, mettre à jour le pin
   DebAI-Launcher du workflow vers ce nouveau SHA, et uniquement ce qui en découle
   mécaniquement (clé de cache si elle inclut le pin). Aucun autre changement.
   Pousser sur la branche CI : la CI automatique est autorisée par le GO de Rom.
   Une seule relance en cas d'échec d'infrastructure documenté ; tout échec de code
   ou de test arrête et remonte, pas de correction en douce hors périmètre.
3. **CI verte exigée** : rapporter numéro de run, tête exacte, jobs, artefact et digest.
   Vérifier dans l'artefact que l'agent embarqué correspond au nouveau source
   (SHA-256 du binaire et provenance).
4. **Plan de déploiement sur le rootfs existant — proposition seulement, arrêt avant
   exécution** : l'agent corrigé doit atteindre le guest sans remplacer ni rebuild le
   rootfs. Proposer le chemin minimal et réversible (par exemple binaire corrigé livré
   via l'APK/hostfs puis installé en place dans le guest avec sauvegarde de l'original,
   redémarrage du seul service agent, vérification de provenance et de taille du
   rootfs inchangée, retour arrière documenté). Ne rien exécuter sur l'appareil :
   le déploiement dans le rootfs de Rom exige son GO distinct sur le plan présenté.
5. **Qualification Iceman ensuite seulement**, sur GO de Rom après déploiement :
   probes après 60 s et 10 min d'idle, puis reprise P4 D et E.

## Interdits

- Aucune fusion sur `main` (ni APKarchy, ni DebAI-Launcher) sans GO distinct.
- Aucun changement K5, protocole, transport, lot 2 CPU, Hyprland.
- Aucune modification du rootfs, aucun `pm clear`, aucune installation sur le S24+
  dans ce mandat : l'appareil est le domaine d'Iceman, après GO déploiement de Rom.
- Ne pas présenter la CI verte comme une qualification matérielle.

## Rapport attendu

Ancestralité et chemin choisi, SHA DebAI-Launcher obtenu, diff net, commit APKarchy
de mise à jour du pin, run CI et verdict, artefact et digest, SHA-256 de l'agent
embarqué, plan de déploiement rootfs en place avec sauvegarde et retour arrière,
limitations. Arrêt avant déploiement.
