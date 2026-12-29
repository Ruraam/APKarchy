# Rapport T1a — candidat noyau DMA-BUF + fences (2026-12-29)

## Verdict

**T1a : NO-GO pour produire ou sélectionner un noyau candidat installable.**
Le socle UML peut exposer le framework DMA-BUF et Sync File, mais les éléments vérifiés ne démontrent pas un export/import de la même allocation entre le guest UML et le GPU Android. Ajouter seulement des options Kconfig donnerait une capacité apparente, pas un pont DMA-BUF exploitable ni une preuve zéro-copie.

Arrêt ici conformément au mandat : T1b et T1c non commencées.

## Base et preuves examinées

- Mandat : `docs/muse/mandat-t1-pont-dmabuf-2026-12-29.md`.
- Étude : `docs/muse/etude-architecture-xclipse-dmabuf-2026-12-29.md`, commit `4e58902641c0a4cdc21b3bcd7d7ec347dd5b6c50`.
- K5 fragment présent sur APKarchy/main : `config/K5.config`, blob `d2458c66f2f784a0b8863dbc36c27463e56451e8`. Il n'active ni `CONFIG_DMA_SHARED_BUFFER`, ni `CONFIG_SYNC_FILE`, ni `CONFIG_DMABUF_HEAPS`.
- Source UML épinglée par la recette de construction : `zalexdev/linux-um-arm64@32e5e10b81d8882bdaf77b71e4106a941840c750`.
- Dans `arch/um/Kconfig`, UML sélectionne `NO_DMA` tant que `UML_DMA_EMULATION` n'est pas activé. La description de `UML_DMA_EMULATION` précise qu'il n'existe aucun bus ni périphérique effectuant de vrais transferts DMA : c'est une couche de bookkeeping au-dessus de la mémoire ordinaire.
- Dans `drivers/dma-buf/Kconfig`, `CONFIG_SYNC_FILE` sélectionne `DMA_SHARED_BUFFER`. `CONFIG_DMABUF_HEAPS` sélectionne également `DMA_SHARED_BUFFER`; le heap système repose sur les pages du buddy allocator.
- Le patch DebAI-WL actuellement épinglé dans APKarchy (`patches/uml/debai-wl-g1.patch`, branche de travail v17) alloue les slots via `alloc_pages_exact()`, construit des scatterlists et transmet des GPA via virtqueue. Le code inspecté ne fait pas `dma_buf_export()`, ne crée pas de `dma_fence` et ne remet pas de fd DMA-BUF au backend.
- `CONFIG_VIRTIO_DMA_SHARED_BUFFER` existe dans le Kconfig amont, mais son activation seule n'ajoute pas le support DMA-BUF au protocole privé `VIRTIO_DEBAI_WL` : il faut un contrat d'export/import correspondant côté transport et backend.

## Arbitrage technique

1. Activer `SYNC_FILE` dans le guest serait techniquement possible si la configuration UML conserve les dépendances requises. Cela fournit des sync_file/fences Linux, pas un mécanisme de partage des pages guest avec le GPU Android.
2. Activer le heap système dans le guest allouerait des pages dans la mémoire gérée par le noyau UML. Cela ne prouve pas que le pilote GPU Android puisse importer ces pages comme un DMA-BUF Android natif.
3. `UML_DMA_EMULATION` ne résout pas ce problème : la source UML dit explicitement qu'il n'y a pas de transfert DMA réel.
4. Le transport actuel envoie des adresses GPA/segments de slots ; il ne transfère pas un fd DMA-BUF Android via SCM_RIGHTS et ne fournit pas de primitive d'import équivalente.
5. Les fences ne sont utiles au pont que si leur propriété et leur cycle de vie traversent effectivement les deux domaines. Un sync_file créé dans le guest ne devient pas automatiquement un fence exploitable par le GPU hôte.

Donc, **ne pas ajouter simplement** `CONFIG_SYNC_FILE=y`, `CONFIG_DMABUF_HEAPS=y` ou `CONFIG_UML_DMA_EMULATION=y` au K5 de repli. Aucun de ces réglages, isolément ou combiné, ne prouve le partage zéro-copie guest↔Android.

## Candidat requis avant reprise T1a

Un candidat sérieux doit être spécifié autour d'un exporteur/importeur concret, avec preuve de bout en bout :

- qui alloue la mémoire : heap DMA-BUF Android hôte ou exporteur guest ;
- dans quel domaine noyau réside le `struct dma_buf` et quel processus possède le fd ;
- comment le fd traverse le processus UML/backend (SCM_RIGHTS ou mécanisme documenté équivalent) ;
- comment les pages sont réellement mappées/importées par le GPU hôte, sans readback CPU ;
- comment les fences acquire/release traversent le même pont et comment les erreurs/revocations sont gérées ;
- démonstrateur indépendant : allocation, export fd, import, mmap/attachement, fence signalée, fermeture et absence de fuite.

Le candidat devra être construit séparément de K5, sans remplacer le noyau de repli. L'installation APK par-dessus, la signature, le rootfs et les mesures de performance ne sont pas testés dans T1a et restent inchangés.

## Invariants et portée

- Aucun changement du K5 stable, de l'APK, de sa signature ou du rootfs.
- Aucun remplacement ou retéléchargement du rootfs.
- Aucun memfd rendu.
- Aucun changement de main, aucune release, aucune PR amont.
- Aucun T1b/T1c engagé.
- Aucun Run 30 : le chemin DMA-BUF n'existe pas encore, donc les critères readpixels≈0, drops=0, slots=0/2 et repos=0 fps ne peuvent pas être revendiqués.
- Le repli SHM/logiciel demeure la voie active ; ce rapport ne prétend pas l'avoir requalifié.

## Conclusion

T1a est arrêté avant toute modification Kconfig ou construction d'un APK/noyau candidat. Le blocage n'est pas l'absence des symboles DMA-BUF/Sync File dans Linux ; c'est l'absence d'un mécanisme démontré pour faire importer au GPU Android la même allocation détenue par le guest UML et pour transporter les fences entre les deux domaines. Reprendre T1a exige de choisir et prototyper cet exporteur/importeur concret.