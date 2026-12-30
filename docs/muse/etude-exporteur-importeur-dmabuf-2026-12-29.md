# Étude exporteur/importeur DMA-BUF — verdict d’architecture (2026-12-29)

## Verdict exécutif

**A est réfutée dans l’état actuel. B est désormais validée comme primitive Android hôte sur le SM-S926B : import AHB Vulkan, export DMA-BUF et transfert SCM_RIGHTS vérifiés 3/3. Son raccordement au guest UML reste non démontré. C demeure le contrat de transport à prototyper, avec allocation AHardwareBuffer côté hôte (hybride C+B). D reste une alternative si le coût d’un périphérique virtuel complet devient prohibitif.**

Aucun document public consulté ne prouve que le pilote Vulkan Android du SM-S926B importe une allocation produite par le guest UML. La prise en charge réelle de VK_ANDROID_external_memory_android_hardware_buffer, des formats/usages AHB choisis et des fences doit être interrogée sur l’appareil.

**Recommandation : prototype jetable C+B, sans code produit.** Le backend Android alloue l’AHardwareBuffer; le périphérique virtio-gpu expose une ressource hôte mappable au guest; le guest rend dans cette ressource; le backend importe/présente le même AHardwareBuffer avec fences. Le point non résolu est la possibilité de rendre les mêmes pages AHB visibles au guest UML sans copie cachée. Le prototype doit échouer explicitement si cette identité de backing ne peut être prouvée.

Ne pas reprendre T1a/T1b/T1c comme si le pont était acquis. Pas de modification K5, APK, rootfs ou signature.

## Propriété mémoire : qui alloue et où réside le dma_buf ?

Le modèle Linux DMA-BUF impose une propriété claire : l’exporteur gère l’allocation et le stockage sous-jacent, encapsule son objet privé dans struct dma_buf, puis expose un fd via dma_buf_fd(). L’importeur récupère ce même objet via dma_buf_get(), s’y attache et obtient les SG mappings via dma_buf_map_attachment(). Un simple fd, GPA ou pointeur ne crée pas cette relation.

Dans le scénario Android recommandé, le propriétaire naturel de la mémoire GPU est l’allocateur Android/Gralloc via AHardwareBuffer. Le dma-buf éventuel est un détail d’implémentation du mapper/driver Android, pas un objet que l’application doit fabriquer à partir d’une adresse UML. Le guest ne doit donc pas prétendre exporter ses pages en DMA-BUF Android sans un exporteur hôte explicite qui possède réellement ces pages et sait les attacher au pilote GPU.

## Preuve matérielle B — import AHB et export DMA-BUF (2026-12-30)

**Statut : PASS 3/3 sur SM-S926B / Xclipse 940, limité au domaine Android hôte.** Cette campagne ferme le risque précédent de bind AHB lorsque l’export DMA-BUF est demandé. Elle ne prouve toujours pas le mapping dans UML.

### Provenance reproductible

- Dépôt de la sonde : \`Ruraam/Ruraam-Xclipse\`.
- Branche : \`test/ahb-ndk-r27c-release\`.
- Commit exécuté : \`5f49357e3f00e0c87ab43c9f258f448adcab86f7\`.
- CI #58 : [run 52739052970](https://github.com/Ruraam/Ruraam-Xclipse/actions/runs/52739052970), 5 jobs verts.
- Artefact : \`ahb-probe-arm64-ndk-r27c\`, ID \`18236192705\`.
- SHA-256 binaire : \`da08129ed07f5c08bfaff7beb4e2c26289418367a319469d0a30dc6e5aa2454f\`.
- Appareil : Samsung SM-S926B, \`device=e2s\`, Xclipse 940, Android API 36; ADB utilisé par l'opérateur sur \`127.0.0.1:45761\`.
- SHA-256 vérifié identique dans \`SHA256SUMS\`, sur le binaire local et sur le binaire poussé sur l'appareil.

### Résultats observés sur les trois exécutions

| Contrôle | Run 1 | Run 2 | Run 3 |
|---|---:|---:|---:|
| \`vkGetAndroidHardwareBufferPropertiesANDROID\` | 0 | 0 | 0 |
| Format concret retourné | 37 | 37 | 37 |
| \`vkBindImageMemory_AHB_import\` | 0 | 0 | 0 |
| \`vkGetMemoryFdKHR_AHB_import\` | 0 | 0 | 0 |
| FD exporté | 13 | 13 | 13 |
| \`SCM_RIGHTS same_object\` | 1 | 1 | 1 |
| Taille objet fstat | 8 294 400 | 8 294 400 | 8 294 400 |
| \`AHB_DMABUF_RESULT\` | PASS | PASS | PASS |
| Exit sonde / shell | 0 / 0 | 0 / 0 | 0 / 0 |

Le format effectivement retourné par Xclipse est \`VK_FORMAT_R8G8B8A8_UNORM (37)\`; la demande \`B8G8R8A8_UNORM\` ne correspond pas et la sonde continue avec le format concret retourné. L'image conserve \`handleTypes=AHB_ONLY\`; l'allocation mémoire importée demande l'export DMA-BUF.

Pour chaque run, \`vkGetMemoryFdKHR\` retourne \`VK_SUCCESS\`. Le FD est transmis par SCM_RIGHTS; les triplets \`st_dev/st_ino/st_size\` source et réception sont identiques :
- run 1 : \`9 / 20438 / 8294400\`;
- run 2 : \`9 / 20440 / 8294400\`;
- run 3 : \`9 / 20442 / 8294400\`.

La sonde journalise explicitement \`provenance=vkGetMemoryFdKHR(VkDeviceMemory_imported_AHB)\` et \`staging_fd=not_used\`. Ce résultat démontre que le FD exporté provient de la mémoire Vulkan importée depuis l'AHB testé, et que SCM_RIGHTS transmet le même objet noyau observé par fstat. Les numéros d'inode diffèrent normalement entre allocations indépendantes; l'égalité requise est intra-run entre FD source et FD reçu.

Les motifs CPU→GPU et GPU→CPU sont vérifiés. \`SYNC_FD_RELEASE\` est pollé avec succès (attentes observées ~1,13–1,61 ms). Limites conservées : \`CPU_UNLOCK_WRITE fence_fd=-1\`; le test ne démontre pas une paire complète de fences explicites acquire/release. Le chemin NDK lock n'expose pas de flush/invalidate AHB explicite. Le staging utilisé pour les contrôles de lecture GPU est distinct de la provenance du FD DMA-BUF exporté.

### Interprétation et frontière de preuve

**Validé :**
1. allocation AHB sur le matériel cible;
2. interrogation/import Vulkan de cet AHB;
3. bind de l'image AHB avec succès alors que l'allocation demande l'export DMA-BUF;
4. export DMA-BUF du \`VkDeviceMemory\` issu de l'import AHB;
5. transfert SCM_RIGHTS et identité fstat de l'objet reçu;
6. vérification des motifs CPU/GPU dans le test de sonde.

**Non validé par cette campagne :**
- import ou mapping de ce FD dans le processus backend vhost-user;
- exposition de ses pages comme région visible dans le noyau UML;
- identité du backing entre mapping hôte et adresse virtuelle/GPA invitée;
- absence de shadow buffer dans virtio-gpu;
- zéro copie CPU sur le trajet guest→hôte→GPU;
- synchronisation acquire/release complète entre guest et SurfaceControl.

La comparaison fstat prouve l'identité de l'objet FD à travers SCM_RIGHTS, pas l'identité d'un mapping guest. Un contenu identique ou un hash identique ne suffira pas non plus à prouver le même backing.

**Décision :** la brique B côté hôte passe. Le verrou B1/C+B devient le pont de mapping de ce même backing vers UML. Le protocole de preuve distinct est défini dans [protocole de mapping AHB dans UML](protocole-preuve-mapping-ahb-dans-uml-2026-12-30.md). Aucun statut PASS n'est attribué au backend vhost-user ni au mapping invité.

## Analyse des options

### A — Physmem UML partagée, export DMA-BUF côté hôte

**Verdict : réfutée pour le chemin GPU Android tel qu’il existe aujourd’hui.**

- **Allocation / résidence :** les slots DebAI-WL existants sont alloués dans la mémoire du guest (T1a relève alloc_pages_exact(), scatterlists et GPA). Ils ne sont pas des AHardwareBuffers Android. Le protocole observé ne crée ni dma_buf_export() ni dma_fence.
- **Traversée :** le transport DebAI-WL transmet des GPA/segments de slots au backend. Cela donne au backend une convention d’accès à la mémoire UML; cela ne lui remet pas un fd DMA-BUF installé dans le noyau Android.
- **Export hôte :** un exporteur DMA-BUF doit posséder et gérer le backing storage. Ré-envelopper arbitrairement une plage de mémoire d’un autre allocateur/processus n’est pas une opération DMA-BUF générique. Il faudrait un exporteur noyau Android dédié, capable de pinner les pages exactes du backing UML, construire le SG table, gérer cache/cohérence, migration, détachement et fences. Aucun tel exporteur n’est présent dans les preuves du dépôt.
- **Import GPU :** le pilote Xclipse doit accepter l’objet DMA-BUF issu de cet exporteur. La documentation Vulkan AHB ne prouve pas cette compatibilité; le pilote propriétaire du terminal doit être testé.
- **Fences :** il faudrait exporter une fence hôte liée à chaque slot, l’associer à la réservation du dma-buf, puis renvoyer la fence de libération au producteur. Les séquences GPA actuelles ne définissent pas ce cycle.
- **Preuve exigée pour rouvrir A :** prototype hôte jetable qui prend une page/slot réellement allouée par UML, l’exporte en DMA-BUF, fait réussir dma_buf_attach/map_attachment sur le pilote GPU Android, puis prouve par identifiant de backing et écritures croisées que le GPU lit les mêmes pages. Ajouter ensuite fence acquire/release et destruction sans fuite. Une simple mmap du fichier physmem n’est pas une preuve d’import GPU.

**Pièces nécessaires si A était réouverte :** exporteur noyau Android spécifique au backing UML; mécanisme de pin/unpin et SG; extension du protocole DebAI-WL pour identifiants de buffers et fences; backend hôte; tests de cohérence. C’est une voie intrusive, dépendante du noyau Android et difficilement compatible avec un APK non-root.

### B — AHardwareBuffer hôte d’abord, fd vers le guest

**Verdict : valide comme allocation hôte; non démontrée comme mapping direct dans UML.**

- **Allocation / résidence :** l’application hôte appelle AHardwareBuffer_allocate() avec des usages GPU et CPU compatibles. L’objet AHardwareBuffer est la référence de propriété. Android documente le partage inter-processus sans copie et les imports EGL/Vulkan.
- **Traversée hôte :** l’API NDK fournit AHardwareBuffer_sendHandleToUnixSocket() et AHardwareBuffer_recvHandleFromUnixSocket(). Cela prouve un transfert de handle entre processus Android compatibles via AF_UNIX, pas une installation automatique du fd dans la table des fichiers du noyau invité UML.
- **Mapping invité :** AHardwareBuffer_lock() retourne une adresse virtuelle CPU du processus qui verrouille le buffer; ce pointeur n’est pas une adresse que le guest peut déréférencer. L’API peut attendre une fence et effectuer des opérations de cohérence/cache; elle n’offre pas à elle seule une primitive de mapping dans les pages d’un autre noyau. Il faudrait un pont hôte→UML qui transforme le handle en mapping visible par le guest, avec durée de vie, pinning et cohérence. Ce pont n’existe pas dans les preuves actuelles.
- **Import GPU :** Vulkan définit VK_ANDROID_external_memory_android_hardware_buffer et VkImportAndroidHardwareBufferInfoANDROID. C’est le meilleur point d’entrée pour importer l’AHB dans Vulkan, mais la disponibilité et les formats supportés doivent être interrogés sur le VkPhysicalDevice réel. La spec ne promet pas que tous les AHB/format/usages soient importables.
- **Fences :** l’AHB peut être verrouillé avec un fd de fence; SurfaceControl accepte une acquire fence. Sur API 36, ASurfaceTransaction_setBufferWithRelease fournit un callback de réutilisation. Il faut relier ces primitives à une timeline/sequence du guest, pas simplement transmettre un numéro de slot.
- **Preuve exigée :** allocation AHB avec CPU_WRITE_OFTEN | GPU_SAMPLED_IMAGE (et format supporté), envoi du handle au backend, mapping du même backing dans l’espace guest sans copie, écriture guest visible par Vulkan, puis présentation SurfaceControl avec acquire fence et callback release. Comparer les identifiants AHB (AHardwareBuffer_getId) et les empreintes des pages/motifs d’écriture; démontrer que la chaîne n’a pas de buffer shadow ni copie de pixels.

**Conclusion B :** bonne direction de propriété mémoire, mais pas un transport guest. L’API NDK socket ne traverse pas par magie la frontière d’un noyau UML.

### C — Modèle virtio-gpu

**Verdict : meilleure architecture de transport à prototyper; backend Android à écrire.**

La spécification virtio-gpu définit déjà les primitives structurantes :
- VIRTIO_GPU_F_RESOURCE_BLOB et RESOURCE_CREATE_BLOB;
- BLOB_MEM_GUEST, BLOB_MEM_HOST3D, BLOB_MEM_HOST3D_GUEST;
- indicateurs USE_MAPPABLE, USE_SHAREABLE, USE_CROSS_DEVICE;
- région HOST_VISIBLE et commandes RESOURCE_MAP_BLOB/UNMAP_BLOB;
- VIRTIO_GPU_FLAG_FENCE, fence_id et, avec CONTEXT_INIT, timelines de synchronisation.

Attention : HOST3D_GUEST possède une mémoire hôte et des entrées mémoire invité décrites comme shadow buffer. Il ne faut donc pas choisir ce mode en supposant qu’il est zéro-copie. Le backend doit prouver si le mapping host-visible expose directement le backing AHB ou s’il crée une copie/ombre.

- **Allocation recommandée :** backend Android alloue AHB; le handle reste possédé par le processus hôte. Il crée une ressource blob et associe un identifiant opaque au buffer.
- **Résidence :** AHardwareBuffer côté Android; objet ressource virtio côté backend; mapping guest fourni par la région partagée ou par le mécanisme de map blob. Aucun struct dma_buf ne doit être fabriqué dans le guest à partir d’une GPA.
- **Traversée :** virtqueues transportent commandes, descripteurs et identifiants de ressources; la mémoire mappable doit être une région partagée explicitement établie entre backend et UML. La spécification ne définit pas le backend Android ni l’export AHB : c’est notre implémentation.
- **Import GPU :** backend importe l’AHB dans Vulkan via l’extension Android, puis compose/presente via SurfaceControl. Le guest n’a pas besoin de connaître les détails Gralloc.
- **Fences :** fence_id/timeline virtio assure l’ordre commande→complétion dans le périphérique. Le backend doit convertir cette complétion en acquire fence Android et convertir le callback/fence de release SurfaceControl en signal de timeline renvoyé au guest. Une réponse virtio de commande ne suffit que si elle est émise après achèvement réel de l’accès au buffer.
- **Compatibilité :** négocier les fonctionnalités au démarrage; si blob/mapping/fences/AHB/Vulkan manquent, ne pas annoncer l’accélération et conserver le chemin SHM logiciel. Le K5 actuel reste le repli indépendant.

**Coût d’ingénierie estimatif, non mesuré : 37–56 jours-personne**, hors délai de validation OEM et éventuel changement de noyau Android :
1. driver DRM/virtio-gpu UML, negotiation, ressources et lifecycle : 8–12 j;
2. région host-visible et mapping exact AHB↔guest, pinning/cohérence : 8–12 j;
3. service backend Android AHB + import Vulkan + présentation SurfaceControl : 8–12 j;
4. pont fence/timeline acquire-release, erreurs et destruction : 5–8 j;
5. tests de preuve, fallback, stress et mesure : 8–12 j.
Réserve technique distincte : +10–15 j si le mapping direct AHB→guest nécessite une primitive noyau Android ou une adaptation UML non disponible. Cette fourchette est un chiffrage de planification par sous-systèmes, pas un engagement ni une mesure de prototype.

**Prototype C+B à faire avant tout code produit :**
1. détecter API 36, extensions Vulkan AHB, formats/usages et fence supportés sur le SM-S926B;
2. allouer 2 AHB identiques en format CPU-write/GPU-sampled; importer chacun dans Vulkan;
3. établir une région mappable vers un processus de test UML et prouver l’identité du backing par écritures alternées et absence de shadow buffer;
4. tester fence guest→hôte avant lecture GPU, puis release hôte→guest avant réutilisation;
5. vérifier fermeture/révocation/recréation, absence de fuite et comportement si chaque capability est absente.
Critère d’arrêt immédiat : impossibilité de mapper les pages AHB exactes dans UML sans copie. Dans ce cas, C ne satisfait pas le zéro-copie demandé; ne pas maquiller un shadow-buffer en DMA-BUF.

### D — Pivot rendu hôte direct

**Verdict : architecture de repli crédible si C+B échoue, mais ce n’est plus un pont DMA-BUF du framebuffer guest.**

- **Allocation / résidence :** le processus Android hôte alloue AHB; Vulkan Android le rend/composite; SurfaceControl le présente. Le DMA-BUF éventuel reste entièrement dans le domaine Android/Gralloc.
- **Traversée :** aucune page framebuffer guest ne traverse vers le GPU. Il faut relayer les commandes/protocoles des clients Linux vers un compositor hôte, ou déplacer le compositor dans un processus Android. Transmettre des commandes de rendu n’est pas transmettre un buffer de pixels.
- **Import GPU :** le compositor hôte importe ses propres AHB dans Vulkan; il n’importe pas les pages du guest.
- **Fences :** synchronisation locale Vulkan/Android et acquire/release SurfaceControl. Le protocole client→hôte doit fournir un ACK de frame après consommation, mais pas exporter de dma-fence guest.
- **Coût / risques :** abandon du chemin Hyprland/Aquamarine actuel comme compositor de scanout; portage ou remplacement du compositor, adaptation des clients Wayland/Xwayland et intégration SurfaceControl. Estimation initiale 25–40 jours-personne pour un prototype de compositor hôte minimal, hors compatibilité complète des applications. Ce coût n’est pas directement comparable à C, qui conserve le compositor guest.
- **Preuve exigée :** client Linux simple rendu via protocole relayé, composition native Android Vulkan dans AHB, présentation SurfaceControl, mesure de latence et absence de capture/readback CPU. Tester plusieurs clients et destruction/recréation de surface.

D est potentiellement le meilleur plan si l’objectif prioritaire est une UI Linux fluide sur Android plutôt que la conservation stricte du compositor guest. Il ne valide pas l’architecture DMA-BUF invité→GPU.

## Arbitrage fences commun

Le contrat doit définir deux événements distincts par slot :

1. **ACQUIRE côté hôte :** le guest a terminé d’écrire; le backend ne lit/import GPU qu’après la fence guest correspondante. La fence doit être liée à l’identifiant de ressource et à une séquence monotone, pas uniquement à un index de slot.
2. **RELEASE côté guest :** le GPU/compositor Android a fini de lire; le backend signale la timeline virtio et le guest ne réutilise le slot qu’après réception de cette séquence.

La documentation DMA-BUF décrit dma_fence et dma_resv comme primitives de synchronisation asynchrone; Vulkan Android AHB fournit l’import mémoire; SurfaceControl fournit acquire fence et callback de release. Le pont doit relier ces trois domaines. Un fence fd n’est pas un entier transportable tel quel dans un autre noyau : il faut le transférer comme objet fd dans le même domaine ou le traduire en timeline virtio avec une règle de complétion documentée.

## Matrice des preuves

| Option | Allocateur/backing | Traversée guest | Import GPU Android | Fences | Verdict |
|---|---|---|---|---|---|
| A | pages UML | GPA/slots seulement | exporteur Android absent | absent | Réfutée en l’état |
| B | AHardwareBuffer hôte | SCM_RIGHTS hôte vérifié 3/3; mapping UML absent | import AHB + export DMA-BUF Vulkan vérifiés sur SM-S926B | release sync-fd pollé; paire acquire/release non prouvée | Primitive hôte PASS, pont guest non prouvé |
| C | AHB hôte via backend virtio | blob/region mappable à implémenter | import AHB Vulkan côté backend | fence_id/timeline virtio à relier | Prototype prioritaire C+B |
| D | AHB hôte | commandes clients relayées, pas de framebuffer guest | import local Android | fences locales SurfaceControl | Repli architectural, pas DMA-BUF guest |

## Conditions de validation avant toute intégration

- **Même backing :** preuve d’identité de l’allocation hôte/guest, pas seulement même taille, même hash ou même contenu après copie.
- **GPU :** import Vulkan réussi sur SM-S926B avec extension et format/usages interrogés; rendu/lecture par Xclipse vérifié.
- **Zéro copie :** instrumentation du backend et absence de shadow buffer/transfer-to-host/readpixels; les seules copies éventuelles de composition doivent être identifiées et exclues du chemin buffer partagé.
- **Synchronisation :** acquire et release prouvées sous charge, aucune réutilisation prématurée, aucun slot occupé à l’arrêt.
- **Fallback :** capability negotiation échoue proprement et revient au chemin SHM logiciel sans changer le rootfs ni le K5.
- **Compatibilité :** l’accélération est optionnelle; tout matériel sans AHB/Vulkan/virtio blob adapté conserve le fallback.
- **Produit :** aucune modification de l’APK ou de sa signature pendant les prototypes; aucun rootfs remplacé ou retéléchargé.

## Portée de cette étude

- Base dépôt : docs/audits-muse ; mandat lu dans docs/muse/etude-exporteur-importeur-dmabuf-2026-12-29.md, NO-GO T1a aa04de6, K5 fragment config/K5.config.
- Sources externes consultées :
  - Linux DMA-BUF: https://docs.kernel.org/driver-api/dma-buf.html
  - Android NDK AHardwareBuffer: https://developer.android.com/ndk/reference/group/a-hardware-buffer
  - Vulkan AHB import: https://docs.vulkan.org/refpages/latest/refpages/source/VK_ANDROID_external_memory_android_hardware_buffer.html
  - Vulkan import struct: https://docs.vulkan.org/refpages/latest/refpages/source/VkImportAndroidHardwareBufferInfoANDROID.html
  - Virtio-GPU specification: https://github.com/oasis-tcs/virtio-spec/blob/master/device-types/gpu/description.tex
  - UML execution model: https://www.kernel.org/doc/html/next/virt/uml/nommu-uml.html
  - Android SurfaceControl acquire/release: https://developer.android.com/ndk/reference/group/native-activity
- Sonde matérielle exécutée 3/3 sur SM-S926B pour import AHB, bind et export DMA-BUF; détails et limites dans « Preuve matérielle B ». Aucun prototype de mapping du backing dans UML n’a été exécuté. Les estimations d’ingénierie restent non mesurées.
- Aucun code produit, Kconfig, APK, noyau, rootfs ou signature modifié.
- Aucun build, CI, installation, Run 30, merge, release ou PR amont déclenché.

## Conclusion finale

**GO uniquement pour un prototype jetable C+B, après validation préalable des capacités AHB/Vulkan sur l’appareil.** Le propriétaire mémoire serait Android/Gralloc; le backend virtio serait l’unique pont entre cette allocation et le guest; le GPU importerait le même AHardwareBuffer côté hôte; les fences seraient traduites entre timeline virtio et acquire/release Android.

A est rejetée dans l’architecture actuelle car le transport GPA ne constitue pas un exporteur DMA-BUF Android. B seul ne résout toujours pas le mapping guest : l'export FD et SCM_RIGHTS sont désormais prouvés côté hôte, mais pas la visibilité des mêmes pages dans UML. C apporte le contrat de ressources, de mémoire mappable et de fences le plus structuré; le backend et l'identité de backing hôte↔guest restent à prouver. Si cette preuve échoue, arrêter le pont guest→GPU et arbitrer D, sans prétendre au zéro-copie DMA-BUF invité.
