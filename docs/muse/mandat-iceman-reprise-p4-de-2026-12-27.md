# APKarchy — Mandat Iceman : reprise P4 D/E, charge longue (2026-12-27)

GO de Rom le 2026-12-27 : « GO reprise D/E avec charge plus longue ».
Iceman : tests ADB uniquement. ChatGPT : code. Muse : vérification et mandats.

## Contexte

Lot 1 agent qualifié le 2026-12-27 (déploiement en place, idle 3/3 PASS,
rapport `rapport-iceman-deploiement-qualification-lot1-2026-12-27.md` sur cette branche).
D et E non concluants sur la méthode : probe 1000 terminé avant l'effet de l'action UI.
Cette reprise utilise une charge longue pour que détachement et arrêt tombent
pendant les frames. Aucune réinstallation, aucun redéploiement : l'APK CI #277 et
l'agent corrigé sont déjà en place, sauvegarde `agent-1798381359290-206215` conservée.
Rootfs 19 793 969 152 octets, aucun `pm clear`, désinstallation ou remplacement.

## Méthode commune

- Probe `--frames 10000` (au lieu de 1000), lancé depuis le terminal invité avec
  délai (`sleep 15;`) puis retour immédiat à l'écran principal, Surface attachée,
  comme pour les runs A valides. `P4 DÉBUT` avant le lancement, `P4 FIN` après la fin.
- Déclenchement concurrent scripté : surveiller le log (`run-as`, `files/logs/uml.log`)
  et agir dès les premiers posts observés de la campagne en cours, pas à l'aveugle.
- Si le dialogue ANR « APKarchy ne répond pas » apparaît : taper « Attendre »
  via ADB, jamais « Fermer », et rapporter l'heure exacte plus l'extrait
  `logcat -d` filtré sur l'ANR du package.
- Critères bloquants inchangés : comptabilité exhaustive, `terminal_missing=0`,
  `terminal_duplicates=0`, unresolved à 0, slots équilibrés, staging peak ≤ 3,
  aucun post commencé après invalidation ni après arrêt guest, aucun abandon silencieux.
  Ligne campaign-end intégrale pour chaque test. Un test non concluant se rapporte
  comme tel, jamais comme réussi.

## D — Detach/attach sous charge

1. Session UML active, quatre témoins, `P4 DÉBUT`, probe 10000 lancé, retour écran principal.
2. Dès les premiers posts de la campagne dans le log : basculer sur l'écran terminal
   environ 3 secondes (détachement Surface), puis revenir à l'écran principal
   (rattachement), le tout pendant que les frames continuent.
3. Attendre la fin du probe, `P4 FIN`, relever la ligne campaign-end intégrale.
4. Condition D exercée seulement si le log prouve le détachement pendant les frames :
   abandons `surface-detached` ou `released_without_surface` supérieur à 0, ou
   `RETIRING`/`DESTROYED` entre première et dernière validation de la campagne.
   Sinon non concluant, le dire.

## E — Arrêt UML sous charge, puis redémarrage

1. `P4 DÉBUT`, probe 10000 lancé, retour écran principal.
2. Dès les premiers posts : déclencher l'arrêt UML depuis l'UI, pendant les frames.
3. Vérifier : aucun post commencé après l'arrêt guest, abandons journalisés avec
   raison (`uml-guest-stopped` ou équivalent), arrêt propre, `P4 FIN` et ligne
   campaign-end intégrale. Si `P4 FIN` n'émet rien, rapporter l'état UI et le log brut
   autour, ne pas taper en boucle.
4. Redémarrage UML, quatre témoins agent, puis probe 8 post-redémarrage.
   Login console : `root` / `root` (défaut Arch ARM, aucun mot de passe défini),
   une tentative propre après stabilisation du prompt ; si le getty boucle,
   rapporter sans insister.
5. Rootfs vérifié inchangé en fin de séquence, rotation restaurée,
   session laissée dans l'état rapporté, débogage sans fil à désactiver par Rom.

## Interdits

Aucune réinstallation APK, aucun redéploiement agent, aucune restauration,
aucun `pm clear`, désinstallation, téléchargement ou remplacement du rootfs,
aucun push/CI/fusion/modification de code. Arrêt au premier échec bloquant,
sauf ANR traité par « Attendre » comme ci-dessus.

## Rapport attendu

Par test : verdict, chronologie prouvée par le log (première validation,
détachement ou arrêt, dernière validation, fin probe), ligne campaign-end intégrale,
`fd_count`, écarts, état final.

## Blocage login console rapporté par Iceman (2026-12-27 16:41 CET)

Reprise D/E non exécutée : console invitée bloquée sur login tty1 en boucle getty,
`root`/`root` refusé (mot de passe expiré/non accepté, Login incorrect).
Aucune campagne créée, rootfs inchangé, session UML active laissée en l'état.
Le compte guest a vraisemblablement été défini lors de l'installation Omarchy :
Rom se connecte lui-même une fois dans le terminal invité et laisse le shell ouvert,
puis Iceman reprend D/E dans cette session. Ne pas transmettre de mot de passe en chat.

## Deuxième reprise D non concluante (rapport Iceman 2026-12-27 17:07 CET)

Campagne `p4-2-170739586-1` ouverte sans campaign-end, probe 10000 jamais connecté,
E non lancé. Causes relevées par Muse : la commande tapée par Iceman omettait
`--socket /run/apkarchy/wayland-0` (présent dans toutes les commandes qui ont marché),
et l'ANR cité date de 16:02, donc l'incident déjà connu, pas un nouvel ANR.
`P4 FIN` sans campaign-end se répète : fiabilité des taps UI ADB insuffisante.
Décision proposée à Rom : arrêter les reprises manuelles D/E et ouvrir un petit lot
ChatGPT d'instrumentation de test — bouton debug lançant le probe côté guest via
déclencheur HostFS, P4 FIN fiable — puis Iceman exécute D/E proprement.
