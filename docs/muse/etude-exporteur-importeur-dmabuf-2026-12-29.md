# Étude exporteur/importeur DMA-BUF (GO Rom 2026-12-29 21:44)

Suite NO-GO T1a (rapport docs/audits-muse@aa04de6) : framework DMA-BUF
noyau UML insuffisant, pas d'exporteur/importeur concret.

## Question unique
Qui alloue la mémoire, où réside le dma_buf, comment son fd traverse
la frontière UML/backend, comment le GPU Android importe les mêmes
pages, comment les fences acquire/release traversent le pont.

## Options à cartographier, preuves exigées
A. Physmem UML partagée : slots debai-wl existants, pages invité
   visibles hôte, export DMA-BUF côté hôte depuis la physmem,
   import AHardwareBuffer/Vulkan RADV. Preuve : import réel mesuré.
B. AHardwareBuffer hôte d'abord : allocation Android, fd passé à
   l'invité, mapping UML, Hyprland rend dedans. Preuve : mapping
   invité + rendu + présentation sans copie.
C. virtio-gpu modèle : device virtio, ressources, fences, backend
   hôte RADV. Coût d'implémentation chiffré, pas d'estimation floue.
D. Pivot rendu hôte direct : composition RADV/Xclipse côté hôte
   depuis buffers clients, contournement du pont invité.
Chaque option : faisabilité prouvée ou réfutée, pièces à écrire
(noyau/forks/agent/hôte), risques, repli logiciel, mesure attendue.
Livrable : architecture recommandée sur preuves, ou réfutation
documentée du pont invité vers GPU. Aucun code produit dans l'étude,
prototypes de preuve bornés autorisés, jetables et étiquetés.
Invariants : K5 repli, rootfs intouché, même signature, tout matériel.
