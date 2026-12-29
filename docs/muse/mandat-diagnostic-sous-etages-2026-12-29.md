# Mandat ChatGPT — diagnostic sous-étages rendu Hyprland (GO Rom 2026-12-29 18:48)

Base : Ruraam/Hyprland prototype/shm-renderer-phase2 @ 91efa824 (runtime r4).
Mesures : render 214-338 ms/frame, readpixels 76-116 ms, ~1 fps capture,
lot échelle1/effets off/threads sans gain (rapport docs/audits-muse@ce179b7).

## Travail
1. Instrumenter renderMonitor en sous-étages chronométrés, fenêtre 5 s,
   une ligne APKARCHY_HYPR_PERF2 : préparation/damage, rendu fenêtres,
   rendu layers/curseur, commit/présentation, attente éventuelle.
   Identifier précisément où partent les ~300 ms.
2. Journaliser au démarrage : GL_RENDERER, GL_VERSION, threads llvmpipe
   effectifs si lisibles, une ligne APKARCHY_HYPR_RENDERER.
3. Aucune optimisation, aucun changement de comportement.
4. Push branche prototype, rapport hash. Runtime r5 ensuite sur GO Rom
   (épinglage APKarchy + workflow), arrêt avant.
