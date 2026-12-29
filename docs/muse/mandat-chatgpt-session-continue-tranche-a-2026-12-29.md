# Mandat ChatGPT — APKarchy session continue, tranche A : boucle de frames

GO de Rom le 2026-12-29 ~04:43 CET : « GO session continue, prépare le
mandat ». Tranche A uniquement. Tactile, clavier et resize sont les
tranches B/C/D, sur GO distincts après qualification de A.

## État de départ prouvé

- Branche `work/shm-first-frame-integration-2026-12-28` à `478b54b`,
  APK `versionCode 11` / `0.1.5`, CI #326 verte.
- Staging propre qualifié S24+ le 2026-12-29 ~04:41 CET : watcher
  installé par l'UI, guest démarré, bouton « Lancer Hyprland », frame
  affichée, sans ADB (rapport `docs/audits-muse@dd3169c`).
- Défaut connu et attendu : frame unique. Quitter et revenir dans l'app
  détruit la Surface Android ; la nouvelle surface reste noire car plus
  aucune frame n'arrive. C'est le défaut que cette tranche corrige.

## Objectif tranche A

Remplacer la capture unique grim + PPM + forwarder one-shot par une
boucle de frames continue, bornée et mesurée :

1. Capture continue de l'output headless Hyprland par le protocole de
   capture que Hyprland expose réellement (vérifier dans le code/runtime
   lequel : `wlr-screencopy-unstable-v1` ou
   `ext-image-copy-capture-v1` ; nommer celui utilisé, ne pas supposer).
   Grim en boucle avec fichiers PPM est interdit comme chemin produit :
   trop de copies et d'E/S. Si aucun protocole de capture continue n'est
   utilisable, s'arrêter et rapporter la preuve, ne pas bricoler.
2. Forwarder continu : frames XRGB8888 `wl_shm` vers l'agent DebAI,
   réutilisation de buffers, aucune allocation par frame en régime
   établi, latest-frame-wins si l'aval est plus lent, drops comptés et
   journalisés, jamais de file non bornée.
3. Cadence bornée et honnête : plafond explicite (proposer 30 fps max
   pour cette tranche, justifier), pas de boucle occupée ; au repos
   (bureau statique), ne pas brûler un cœur : capture sur dommage si le
   protocole le permet, sinon cadence réduite documentée et mesurée.
4. Retour dans l'app : après destruction/recréation de la Surface, une
   frame fraîche repeint l'écran sans relancer Hyprland. Prouver par le
   scénario quitter/revenir, pas seulement par le code.
5. Arrêt propre : bouton ou chemin explicite d'arrêt de la session
   Hyprland depuis l'UI, sans tuer le guest ; relance possible ensuite.
   Un second lancement ne ré-extrait pas le runtime r3 (idempotence déjà
   en place, à reprouver).
6. Mesures rapportées, chiffres réels uniquement : fps atteint sur
   bureau statique et sous animation simple, CPU guest du forwarder et
   de Hyprland, taille/format des frames, drops. Aucun chiffre inventé.

## Invariants

- K5 non reconstruit, artefact épinglé réutilisé ; rootfs existant
  jamais remplacé ni retéléchargé (19 793 969 152 octets, marqueur de
  release inchangé) ; agent lot 2 et transport inchangés sauf preuve
  qu'un changement est indispensable, auquel cas s'arrêter et rapporter.
- Runtime SHM r3 inchangé, extraction idempotente conservée ; pas de
  memfd ; pas de GPU/Xclipse ; pas de X11 ; RAM invitée 2 Gio inchangée.
- Même signature, `versionCode` incrémenté, installation par-dessus.
- Pas de shell Omarchy/Quickshell, pas de tactile/clavier/resize dans
  cette tranche.
- Watcher : toute modification du watcher ou de son unité repasse par
  le canal maintenance existant avec sauvegarde/retour arrière, comme
  au lot staging ; Rom autorise au cas par cas si le périmètre change.

## Méthode

- Implémenter sur la branche d'intégration depuis `478b54b`.
- Corrections CI par lots : attendre le verdict complet, regrouper les
  causes, un lot de commits, un seul nouveau run.
- Arrêt après CI verte : aucune installation, aucun accès appareil.
  Rom installe et teste lui-même : lancer, quitter l'app, revenir,
  vérifier le repeint, arrêter la session, relancer.
- Rapport : hash, fichiers touchés, protocole de capture retenu et
  preuve, cadence et bornes, mesures CI disponibles, limites.
