# APKarchy — diagnostic PERF Hyprland par étage (2026-12-29 18:33 CET)

Runtime r4 instrumenté `91efa824`, APK CI #357 (`1d604d5`, logs Hyprland activés),
mesure Run 1 plafond 30, générateur 960x540 cible 60, 60,001 s.

## Lignes APKARCHY_HYPR_PERF sous charge (fenêtres 5 s)
render_frames 11-30 par fenêtre, render_avg_ms 167-318 (régime établi 214-318),
render_max_ms 357-506. readpixels_calls 3-7, readpixels_avg_ms 76-115,
readpixels_max_ms 85-126, frame 1920x1080 = 8 294 400 octets par appel.

## Mesure associée
capture/present 0,76-1,18 fps, Hyprland 296-309 % CPU, streamer 2-4 %,
drops 0, slots 0/2. Générateur attempted 3566 (59,43/s), committed 641
(10,68/s), missed 2959. Agent latences ~13-20 ms, hash MATCH.

## Verdict
Les deux étages sont énormes : rendu logiciel ~250 ms par frame output
(~3,4 renders/s), readback glReadPixels ~100 ms par capture (~1/s).
Le rendu domine le temps CPU total, le readback domine par frame capturée.
Ni streamer, ni agent, ni transport ne sont le mur.

## Lot optimisation rendu 1 (CI #359, 4bc918d, 18:47 CET)
Echelle 1 (generateur passe 1920x1080, preuve d'application), animations/
blur/ombres coupes, LP_NUM_THREADS=4. Resultat : render_avg_ms 258-338
(pire, surface generateur doublee), readpixels_avg_ms 89-116, capture
0,91-0,99 fps, Hyprland 280-293 % CPU. Aucun gain : ni l'echelle, ni les
effets, ni les threads llvmpipe ne sont la cause. Le cout est fondamental
au rendu logiciel sous UML a cette resolution, ou dans une attente incluse
dans la fenetre mesuree renderMonitor.
