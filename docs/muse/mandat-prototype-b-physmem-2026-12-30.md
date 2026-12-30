# Mandat prototype B physmem réservée M1 (GO Rom 2026-12-30 13:30)
Noyau expérimental distinct, jamais K5. Plage GPA réservée
avant allocateur, fd DMA-BUF M0 reçu SCM_RIGHTS identité
instrumentée, phys_mapping par plage, toutes vues même backing,
pilote guest accès plage, motifs croisés hôte/guest, copies
comptées, shadow dit, fences séparées. PASS seulement si pages
guest = fd reçu. Arrêt après mesure. K5/rootfs/signature/
DebAI-WL intacts, aucun merge/release/memfd substitut.
