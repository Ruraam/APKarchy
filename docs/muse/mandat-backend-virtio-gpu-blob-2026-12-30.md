# Mandat tranche backend virtio-gpu blob (GO Rom 2026-12-30 00:18)

Préflight C+B FAIL localisé mapping : transport DebAI-WL custom,
pas virtio-gpu, guest alloue ses pages alloc_pages_exact, aucun
mécanisme AHB. Étude 2426002, sonde AHB PASS 033bd2b.

## Tranche 1, backend expérimental jetable étiqueté
Backend virtio-gpu expérimental, ressources blob, mémoire hôte
AHardwareBuffer mappable, négociation explicite de région partagée.
Critère : ressource créée, backing AHB identifié, pas de shadow
buffer ou shadow mesuré et dit.
## Tranche 2, device invité
Mapping invité de la ressource sans allocation shadow pages,
motifs d'écriture croisés invité/hôte vérifiés sur même backing.
## Tranche 3, fences et mesure
Acquire/release sync fd poll sans busy-wait, copies CPU comptées,
temps mapping/présentation. Zéro-copie seulement si prouvé.
Rapport par tranche, arrêt entre tranches sur GO Rom.
Invariants : K5 repli, rootfs intouché, même signature, repli SHM,
tout matériel, Xclipse optionnel, format 37 sans conversion muette.
Interdits : fusion main, release, memfd rendu, code produit final.
