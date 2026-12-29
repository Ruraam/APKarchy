# Mandat T1 pont DMA-BUF (GO Rom 2026-12-29 21:40)

Étude : docs/audits-muse@4e58902. T0 Xclipse clos, main fc9ba5e CI verte.
Diagnostic : commit llvmpipe 243-356 ms, readback 76-119 ms, ~1 fps.

## Objectif T1
Buffers DMA-BUF invité + fences, sans readback CPU, prouvés par mesure.
Pas encore rendu GPU hôte (T3), pas présentation AHardwareBuffer (T2)
sauf preuve d'import bornée si elle conditionne T1.

## Tranches internes, rapport par tranche
T1a. Noyau candidat : CONFIG_SYNC_FILE, heap DMA-BUF ou driver
     debai-wl exposant buffers DMA-BUF + fences. Même signature APK,
     installation par-dessus, K5 stable conservé en repli, rootfs
     19 793 969 152 octets jamais remplacé ni retéléchargé.
T1b. Aquamarine/Hyprland forks : allocateur DMA-BUF, protocole
     zwp_linux_dmabuf_v1 côté capture, fin screencopy/readback
     sur ce chemin, repli SHM logiciel conservé et prouvé.
T1c. Agent/streamer : passage fd DMA-BUF + fence, zéro copie CPU
     mesurée, comptabilité drops/releases inchangée.
Critères : mesure même protocole Run plafond 30, PERF/PERF2,
readpixels absent ou ~0 sur chemin DMA-BUF, drops 0, slots 0/2,
repos 0 fps. Compatibilité tout matériel, repli logiciel propre.
Interdits : memfd rendu, fusion main, release, PR amont,
remplacement rootfs, désinstallation APK.
