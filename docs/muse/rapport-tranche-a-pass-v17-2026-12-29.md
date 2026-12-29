# APKarchy — session continue tranche A : PASS v17 (2026-12-29)

## Verdict

Tranche A qualifiée sur Galaxy S24+ (SM-S926B) le 2026-12-29 vers
07:58 CET, APK `version=0.1.6 versionCode=17`, session guest
`2026-12-29T06:57:30Z`, PID 4195.

## Séquence exécutée par Rom

1. APK v17 installé par-dessus (même signature), guest précédent arrêté
   proprement avant installation.
2. Démarrage normal : `guest-ready-systemd`, K5 seccomp, RAM 2048 Mio,
   rootfs 19 793 969 152 octets inchangé, agent `event-release v3`
   prêt sur `/run/apkarchy/wayland-0`.
3. Un tap « Lancer Hyprland » : bureau Hyprland affiché dans la surface
   Android (bandeau « started without start-hyprland » et curseur
   visibles sur capture).
4. Sortie de l'app puis retour : bureau repeint tout seul
   (`APKARCHY_HYPRLAND_REFRESH_REQUESTED reason=android-surface-ready`,
   frame seq=42 présentée sur le nouveau presenter génération 2),
   curseur toujours visible. Le défaut « écran noir au retour » de la
   frame statique v11 est clos.

## Preuves journal

- Objets agent dans l'ordre corrigé : surface id 6, callback roundtrip
  id 7 supprimé, pool id 3, buffers id 8 et 9. Le roundtrip après
  `create_surface` a isolé le `create_pool` en tête de lot : le fd est
  reçu par le bon message (cause v16, rapport `4f283fe`).
- `DEBAI_AGENT: frame surface=6 buffer=8 1920x1080 stride=7680`
  répété, transport slots 0/1/2, hash MATCH, latence ~11 ms par frame,
  `APKARCHY_DEBAI_FRAME_VALIDATED` + `APKARCHY_PRESENT_POSTED`
  (ANativeWindow_unlockAndPost) à chaque frame, seq jusqu'à 42.
- Métriques streamer : `capture_total=21 present_total=21
  releases_total=21 slots_occupied=0/2 drops_total=0`. Chaque frame
  présentée est libérée ; aucun drop.
- Au repos (bureau statique) : capture/present 0 fps (damage-driven,
  pas de boucle occupée), Hyprland ~0,2–1 % CPU, streamer ~1–3 % CPU.
- Refresh au retour surface : `APKARCHY_FRAME_STREAM_REFRESH_REQUESTED
  source=android-surface-ready`, une frame représentée.

## Réserves honnêtes

- Le bureau est statique : `capture_fps` ~1,2–1,4 pendant le démarrage
  reflète les damage events, pas un plafond de débit. Le débit sous
  charge (animation, fenêtre) n'est pas encore mesuré ; plafond
  configuré 30 fps.
- Streamer ~1–3 % CPU au repos : polling résiduel à regarder plus
  tard, pas bloquant.
- Tactile, clavier, resize : tranches B/C/D, non lancées.
- Défaut agent `client_read()` (association fd/message) toujours
  présent côté agent, contourné côté streamer ; correction agent en
  lot séparé sur GO distinct.
- Arrêt Hyprland depuis l'UI et relance sans ré-extraction du runtime
  r3 : non revérifiés dans cette session (arrêt guest propre vérifié
  sur la session v16 précédente, exit 0).

## Invariants tenus

K5 non reconstruit, rootfs jamais remplacé ni retéléchargé
(19 793 969 152 octets), agent/transport inchangés, runtime r3,
pas de memfd, pas de GPU, pas de X11, RAM 2 Gio.
