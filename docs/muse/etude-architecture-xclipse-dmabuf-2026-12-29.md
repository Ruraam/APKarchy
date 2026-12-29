# Étude architecture Xclipse + DMA-BUF (GO Rom 2026-12-29 19:13)

## Point de départ mesuré
Hyprland invité UML, Mesa llvmpipe : render 214-338 ms/frame,
readback glReadPixels 76-116 ms, capture ~1 fps, Hyprland ~300 % CPU.
Échelle 1, effets off, LP_NUM_THREADS=4 : aucun gain.
Transport innocent : agent 13-20 ms, streamer 2-4 %.
Diagnostic sous-étages en cours (runtime r5, Hyprland df8952b).

## Principe
Sortir le rendu du logiciel invité vers le GPU hôte Xclipse
(RADV/Zink prouvé sous PRoot, ~9x llvmpipe, Ruraam-Xclipse).
DMA-BUF = pont zéro-copie + fences entre invité et hôte.
Compatibilité tout matériel : Xclipse capacité négociée optionnelle,
repli logiciel propre. S24+ référence GPU, pas prérequis.

## Tranches proposées, GO distincts
T0. Ruraam-Xclipse P0 : socle reconstructible (audit 2026-12-27 NO-GO
    v0.3 : débordement xclipseprobe.c, générations, assets, staging,
    CI compilation native). Rien branché sous APKarchy avant.
T1. Pont DMA-BUF invité : CONFIG_SYNC_FILE, heap ou driver debai-wl
    exposant buffers DMA-BUF + fences, allocateur Aquamarine DMA-BUF,
    protocole zwp_linux_dmabuf_v1, fin screencopy/readback.
T2. Présentation hôte : import buffer, AHardwareBuffer/SurfaceControl
    si importable, sinon copie finale unique mesurée.
T3. Rendu GPU hôte : RADV/Zink présente ou compose, mesure fps
    même protocole Run plafond 30/60, comparaison r5 logiciel.
T4. Qualification : stabilité longue, resize, tactile/clavier,
    repli logiciel prouvé sur matériel sans Xclipse.

## Risques ouverts
- Import DMA-BUF invité UML vers AHardwareBuffer Android non prouvé.
- Fences UML/hôte, synchronisation sans busy-wait.
- Xclipse P0 peut révéler un socle à refaire.
- HZ=100/PREEMPT_VOLUNTARY K5 : attente threads possible,
  diagnostic sous-étages tranche avant tout noyau candidat.

## Non-objectifs
Pas de Turnip (Adreno, S24+ Exynos/Xclipse), pas de memfd rendu,
pas d'abandon du chemin logiciel, pas de fusion main sans GO.
