# Mandat backend vhost-user virtio-gpu neuf (GO Rom 2026-12-30 00:21)

Blocage tranche 1 : aucun backend virtio-gpu existant, DebAI-WL
custom épinglé 3f5d8fa, pas de RESOURCE_CREATE_BLOB/MAP_BLOB.

## Périmètre, nouveau backend expérimental distinct
Backend vhost-user virtio-gpu neuf, séparé du DebAI-WL actuel qui
reste le repli SHM fonctionnel. Tranches rapportées, arrêt entre
chacune sur GO Rom :
B1. Squelette vhost-user, négociation features, virtqueues,
    RESOURCE_CREATE_BLOB/MAP_BLOB, ressource adossée AHB hôte
    format 37 explicite, région partagée négociée, shadow dit.
B2. Device invité mapping sans shadow pages, motifs croisés.
B3. Fences acquire/release sync fd, copies comptées, mesure.
Critères par tranche mesurés, échec localisé accepté.
Invariants : K5 repli, rootfs intouché, même signature, repli SHM
DebAI-WL préservé, tout matériel, Xclipse optionnel.
Interdits : fusion main, release, memfd rendu, remplacement du
transport actuel avant preuve, code produit final sans GO.
