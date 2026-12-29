# APKarchy — mesure FPS sous charge, 2026-12-29

APK versionCode 20 corrigé par Muse (second roundtrip wl_shm, commits cf782e4 + dd15914, CI #352 verte run 52516198039), installé par Rom par-dessus, guest PID 11923, Hyprland lancé par l'UI.

## Run 1 — plafond streamer 30
- Générateur : surface xdg fullscreen 960x540, damage plein cadre, cible 60, 60,017 s, attempted 3551 (59,17/s), committed 913 (15,21/s), missed 2687.
- Streamer : capture/present ~1,32–1,59 fps soutenus (present_total 19 → 103 pendant la mesure), drops 0, releases = present, slots 0/2.
- CPU : Hyprland ~299–311 % (environ 3 cœurs), streamer ~2–3 %.
- Agent : latences ~10–17 ms, hash MATCH, aucune perte.

## Run 2 — plafond streamer 60
- Générateur : 60,001 s, attempted 3576 (59,60/s), committed 734 (12,23/s), missed 2866.
- Streamer : capture/present ~0,92–1,40 fps, drops 0, slots 0/2.
- CPU : Hyprland ~284–293 %, streamer ~2–3 %.

## Verdict
Le plafond streamer n'est pas le goulot : passer de 30 à 60 ne change rien, légèrement pire. Le streamer attend (2–3 % CPU, 0 drop, slots libres), l'agent suit (12–16 ms). Le mur est côté Hyprland : rendu logiciel + readback SHM saturent environ 3 cœurs et ne produisent qu'environ 1,4 damage/capture par seconde sous damage plein écran. Le générateur commit 12–15/s, Hyprland n'en présente qu'environ 1,4.

Réserves : surface générateur 960x540 (moitié de l'output 1920x1080, upscale logiciel probable) ; pas d'instrumentation par étage dans Hyprland (rendu vs readback vs screencopy) ; bureau réel avec damage partiel non mesuré.
