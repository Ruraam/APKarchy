# Diagnostic Hyprland r4, 2026-12-29 17:13 CET

APK run #355 (0ee0a94), watcher r4 installé par UI, guest PID 6973.
Signature 91efa824a02a2c14436b661642be8ad6e1613811 : le runtime r4 instrumenté a bien tourné.
Aucune ligne APKARCHY_HYPR_PERF dans le journal HostFS : l'instrumentation ne journalise pas là où on lit, ou elle est conditionnée. À vérifier au code du fork 91efa82.
Mesure Run 1 plafond 30 : capture/present 0,78-1,00 fps, Hyprland 291-313 % CPU, streamer 2-4 %, drops 0, slots 0/2. Générateur 960x540, 60,001 s, attempted 3574, committed 574 (9,57/s), missed 3026. Agent latences 12-27 ms, hash MATCH.
Verdict : mur Hyprland confirmé, étage rendu contre glReadPixels toujours non séparé faute de lignes PERF.
