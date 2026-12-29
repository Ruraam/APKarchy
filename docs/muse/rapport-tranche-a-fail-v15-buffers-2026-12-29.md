# APKarchy — tranche A, test v15 : streamer vivant, présentation bloquée à 2 frames

Date : 2026-12-29, matin (Europe/Paris). Appareil : Galaxy S24+ (SM-S926B).
APK : `versionCode 15`, CI #341 (run 52454437311) verte, branche
`work/shm-first-frame-integration-2026-12-28` à `897dda6`.
Journal transmis par Rom (capture + log complet), relu par Muse.

## Ce qui est prouvé

- Le correctif v15 fonctionne : les deux SHM sont créés sous
  `APKARCHY_FRAME_STREAM_SHM_STORAGE directory=/run/apkarchy/user-1000
  source=xdg-runtime-dir`. L'`errno=13` de la v14 a disparu.
- Hyprland démarre, signature et socket IPC OK, output `APKARCHY-HEADLESS`
  sélectionné explicitement, protocole `zwlr_screencopy_manager_v1`
  manager_version=3, `copy_with_damage`.
- `APKARCHY_FRAME_STREAM_STARTED` : 1920x1080 XRGB8888, 2 buffers de sortie,
  plafond 30 fps.
- La capture tourne : `capture_total` 8 → 17 → 24, `damage_events` 7 → 16 → 23.
- Rootfs inchangé : 19 793 969 152 octets. Guest et agent vivants.

## Le défaut

- `present_total` reste bloqué à **2**, exactement le nombre de buffers de
  sortie. `present_fps=0.00` dès le deuxième intervalle.
- Les captures suivantes sont droppées : `drops_total` 5 → 14 → 21.
- Surface Android noire sur la capture de Rom : aucune frame présentée
  visiblement (ni bandeau Hyprland, ni curseur).
- Aucune ligne hôte de validation/présentation de frame dans le journal
  transmis (pas de `FRAME_VALIDATED`, pas de `PRESENT_POSTED`).

Conclusion bornée : les deux buffers de sortie du streamer sont partis en
`wl_surface_attach` + `commit` et ne reviennent jamais en
`wl_buffer.release`. Le streamer attend un slot libre qui ne vient pas ;
latest-frame-wins droppe le reste. La capture, elle, est saine.

## Hypothèse principale, vérifiée au code du streamer

`present_latest()` dans `scripts/wayland-frame-streamer.c` fait
attach + damage + commit **sans demander de `wl_surface_frame` callback**.
Or les deux clients qui fonctionnent contre l'agent DebAI demandent ce
callback à chaque commit :

- `scripts/wayland-probe.c` : attach, damage, frame callback (opcode 3),
  commit — 1000 frames qualifiées en P4.
- `scripts/wayland-image-forwarder.c` : attach, damage, frame callback,
  commit — première frame Hyprland affichée en v10/v11.

Autre écart : le streamer lie `wl_compositor` en version 4, le probe et le
forwarder en version 1. À vérifier dans le code de l'agent épinglé
(DebAI-Launcher `3f5d8fa`) quel écart bloque réellement le chemin
commit → transport → release, avant de corriger au hasard.

## Mesures relevées (à ne pas surinterpréter)

- `capture_fps` ~1,5 pendant le démarrage Hyprland, puis 0 au repos
  (damage-driven, attendu).
- `hyprland_cpu_pct` 295 % puis 187 % pendant le démarrage, 1,55 % ensuite :
  pic de démarrage logiciel, pas un régime établi.
- `forwarder_cpu_pct` ~1,8 %.

## Suite demandée à ChatGPT (lot unique)

1. Lire le chemin commit de l'agent épinglé et nommer la cause exacte du
   non-retour des buffers, preuves au code.
2. Corriger côté streamer en priorité : `wl_surface_frame` callback par
   présentation (détruit sur done), alignement éventuel de la version
   `wl_compositor` sur celle prouvée, métriques `releases_total` et slots
   occupés pour rendre le blocage visible.
3. Ne toucher ni K5, ni rootfs, ni agent/transport, ni runtime r3, sauf
   preuve contraire rapportée avant tout changement.
4. `versionCode 16`, même signature, un lot un run, aucun commit docs sur
   la branche CI, arrêt après CI verte sans installation.
5. Critère appareil : `present_total` croissant au-delà de 2, bureau visible,
   repeint au retour dans l'app, arrêt Hyprland guest vivant, relance sans
   ré-extraction.

Tranche A toujours non qualifiée sur appareil.
