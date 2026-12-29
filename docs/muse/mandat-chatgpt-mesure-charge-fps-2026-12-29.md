# Mandat ChatGPT — mesure de débit sous charge (avant tranche B tactile)

Date : 2026-12-29. Décision Rom : mesurer le débit réel sous charge
avant d'engager la tranche B (transport input), pour savoir si le
plafond 30 fps est tenu en flux continu et où est le goulot.

Base : branche `work/shm-first-frame-integration-2026-12-28` à
`d34d0ce` (v17, tranche A qualifiée PASS S24+, rapport Muse
`docs/audits-muse@e3b76cb`).

## Constat chiffré

Frame 1920×1080 XRGB8888 = 8 294 400 octets. À 30 fps :
249 Mo/s par copie pleine image. La chaîne copie plusieurs fois
(screencopy → buffer streamer → pool agent → slot transport →
surface Android). Latence ~11 ms mesurée sur bureau quasi statique,
débit soutenu inconnu.

## Objectif du lot

Produire une mesure reproductible du débit soutenu, pas une
optimisation. Aucun changement de comportement produit par défaut.

1. **Source de damage synthétique plein écran, côté guest** :
   un petit client Wayland `wl_shm` stagé en HostFS comme le streamer
   (même canal, propriétaire `alarm`), qui commit en continu un
   contenu qui change à chaque frame sur toute la surface
   (ex. couleur pleine alternée + compteur), à cadence tentée
   ≥ 60/s, pendant une durée bornée (60 s par défaut), arrêt propre.
   Prouver dans le rapport que la source produit bien du damage
   plein output (pas un curseur, pas une petite fenêtre) : taille de
   surface, cadence de commit tentée vs réalisée côté générateur.
   Si un outil déjà présent dans le runtime/rootfs fait l'affaire,
   le prouver et le réutiliser plutôt qu'ajouter du code.
2. **Déclenchement depuis l'UI** : bouton ou mécanisme explicite
   « Mesure FPS » utilisable par Rom sans ADB, une action, arrêt
   automatique en fin de durée, guest et session Hyprland laissés
   en marche. Pas de déclenchement au démarrage.
3. **Plafond configurable pour la mesure uniquement** : le streamer
   plafonne aujourd'hui à `DEFAULT_FPS_CAP 30` et refuse
   `fps_cap > 30` (ligne ~795). Autoriser un plafond de mesure
   explicite jusqu'à 60, passé par le lanceur uniquement pour la
   session de mesure ; défaut produit inchangé à 30, aucune session
   normale au-delà de 30.
4. **Protocole de mesure** (à exécuter par Rom sur S24+, guidé par
   Muse, une action à la fois) :
   - run 1 : plafond 30, damage plein écran 60 s ;
   - run 2 : plafond 60, même damage 60 s, pour trouver le plateau
     réel au-dessus du plafond produit ;
   - relever par intervalle : `capture_fps`, `present_fps`,
     `drops_total`, `releases_total`, `slots_occupied`,
     `forwarder_cpu_pct`, `hyprland_cpu_pct`, latences agent
     (`latency=` des lignes transport), mémoire hôte
     (`APKARCHY_HOST_MEMORY`).
5. **Critères de lecture** (rapport après mesure, pas avant) :
   - 30 fps soutenus au run 1 = plafond produit tenu, drops bornés
     et comptés ;
   - plateau du run 2 = débit max réel de la chaîne ;
   - si plateau < 30 : identifier l'étage goulot par les chiffres
     (capture, copie streamer, transport, présentation Android),
     sans corriger dans ce lot. La question du damage partiel
     (copie du seul rectangle modifié) sera arbitrée par Rom avec
     ces chiffres, avant la tranche B.

## Invariants

- K5 non reconstruit, rootfs jamais remplacé ni retéléchargé
  (19 793 969 152 octets), agent/transport inchangés, runtime r3
  inchangé, pas de memfd, pas de GPU, pas de X11, RAM 2 Gio.
- Même signature, `versionCode` incrémenté (18), installation
  par-dessus, watcher inchangé (pas de réinstallation).
- Aucune optimisation dans ce lot : si un goulot évident apparaît
  au code, le rapporter, ne pas le corriger.
- Corrections CI par lots : verdict complet lu, causes regroupées,
  un lot un run, aucun commit docs sur la branche CI.
- Arrêt après CI verte, sans installation : Rom installe et teste
  lui-même, guidé par Muse.

## Rapport attendu

Commit(s), diff résumé fichier par fichier, verdict CI complet,
artefacts, invariants vérifiés (signature, K5 réutilisé, rootfs
absent de l'APK), procédure exacte du test appareil en une action
par étape, et ce qui reste non prouvé avant le test.
