# APKarchy — mandat diagnostic Hyprland par étage, 2026-12-29

Base : mesure FPS du 2026-12-29 (rapport-mesure-fps-2026-12-29.md) : ~1,4 fps capture sous damage plein écran, Hyprland ~300 % CPU, streamer/agent hors de cause.

Objectif : localiser où partent les ~3 cœurs, sans optimiser dans ce lot.

Instrumentation fork Hyprland (branche prototype, runtime r4 épinglé, r3 conservé) :
1. Temps par frame rendue (début/fin render output), moyenne et max sur 5 s, compteur frames.
2. Temps readPixels screencopy (CGLFramebuffer::readPixels, glReadPixels), moyenne/max, compteur, taille lue.
3. Temps commit client → damage présenté si accessible.
4. Journaliser toutes les 5 s en une ligne APKARCHY_HYPR_PERF, aucun log par frame.
5. Relever l'environnement Mesa/llvmpipe effectif (renderer string, LP_NUM_THREADS, threads llvmpipe) au démarrage.
6. Générateur : surface à la taille de l'output 1920x1080 en plus du 960x540, pour séparer le coût d'upscale.
7. Même protocole : Run plafond 30, 60 s, journal complet.

Invariants : K5 non reconstruit, rootfs jamais remplacé, agent/transport inchangés, pas de memfd/GPU/X11, même signature, installation par-dessus, un lot/un run CI, arrêt après CI verte sans installation.
