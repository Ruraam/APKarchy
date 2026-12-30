# Protocole de preuve — mapping du même AHardwareBuffer dans UML

**Date :** 2026-12-30  
**Périmètre :** définition du test B1/B2 de mapping uniquement.  
**Statut :** protocole préparé, non exécuté. Aucun résultat PASS guest n'est revendiqué.

## 1. Objectif falsifiable

À partir d'un AHardwareBuffer alloué côté Android et du FD DMA-BUF exporté depuis le \`VkDeviceMemory\` importé de cet AHB, prouver que le backend vhost-user et le guest UML accèdent au **même backing physique/logique**, sans buffer miroir ni copie de pixels introduite par notre backend.

Le test doit distinguer quatre identités différentes :

1. identité du FD DMA-BUF exporté;
2. identité de l'objet reçu par le backend via SCM_RIGHTS;
3. identité de la mémoire réellement mappée côté backend;
4. identité du backing auquel les écritures du guest sont directement appliquées.

La preuve 1→2 est déjà acquise sur S24+ (3/3). Les étapes 2→3→4 restent à démontrer.

## 2. Invariants et interdictions

- Prototype isolé, jetable, hors intégration produit.
- DebAI-WL/SHM reste le repli fonctionnel; aucune substitution ni suppression.
- K5, rootfs Btrfs, marqueur rootfs, APK et signature restent intacts.
- Aucun memfd comme backing rendu, aucun fichier anonyme ou staging substitué au DMA-BUF pour faire réussir artificiellement le test.
- Pas de shadow buffer silencieux : toute allocation intermédiaire est instrumentée et rapportée.
- Pas de changement de noyau, APKarchy produit, transport actuel, merge ou release.
- Pas de revendication « zéro-copie » sur la seule base de hashes, tailles, timings ou contenu identique.
- Le test de mapping n'essaie pas de valider les fences acquire/release complets; ceux-ci restent une tranche distincte.

## 3. Préconditions et artefact d'entrée

Utiliser le binaire validé :
- dépôt \`Ruraam/Ruraam-Xclipse\`, commit \`5f49357e3f00e0c87ab43c9f258f448adcab86f7\`;
- CI #58, run \`52739052970\`;
- binaire \`ahb-probe-arm64\`, SHA-256 \`da08129ed07f5c08bfaff7beb4e2c26289418367a319469d0a30dc6e5aa2454f\`.

Avant chaque campagne :
1. vérifier le SHA-256 du binaire installé sur le S24+;
2. recréer un AHB de test et consigner son identifiant AHardwareBuffer si disponible, format concret, dimensions, stride, usage et allocationSize;
3. importer l'AHB dans Vulkan, obtenir le FD avec \`vkGetMemoryFdKHR\` sur le \`VkDeviceMemory\` importé, puis vérifier le bind AHB;
4. transférer ce FD au backend avec SCM_RIGHTS; comparer \`fstat\` source/réception (\`st_dev\`, \`st_ino\`, \`st_size\`).

Le FD numérique n'est jamais sérialisé comme simple entier dans le protocole : SCM_RIGHTS transmet une référence FD dans le domaine de processus Android. Garder l'AHB et ses objets Vulkan vivants pendant toute la durée du test.

## 4. Phase M0 — réception et mapping hôte

Le backend doit :
- recevoir le FD DMA-BUF par SCM_RIGHTS;
- vérifier \`fstat\` et journaliser l'identité source/réception;
- tester explicitement les opérations de mapping réellement nécessaires (\`mmap\` ou mécanisme documenté du pilote), sans remplacer le backing si elles échouent;
- garder le FD et le mapping vivants jusqu'à la destruction de la ressource;
- vérifier, par écritures alternées, que le mapping hôte et les opérations Vulkan sur l'AHB observent les mêmes motifs, avec la synchronisation minimale sûre documentée.

Si le pilote refuse le mapping CPU du DMA-BUF, le résultat de M0 est \`UNKNOWN/UNSUPPORTED\` pour cette méthode. Ne pas allouer un buffer mémoire partagée de remplacement et ne pas continuer en l'étiquetant AHB.

**Sortie M0 :** FD reçu, identité fstat, résultat mmap/driver-map, durée de vie et résultat des motifs croisés. M0 PASS ne prouve pas encore le mapping guest.

## 5. Phase M1 — contrat d'exposition au guest

Avant de coder le mapping, le backend doit documenter le mécanisme exact par lequel la mémoire est rendue visible à UML :

- mécanisme vhost-user et feature(s) négociées;
- commande virtio-gpu utilisée (\`RESOURCE_CREATE_BLOB\`, \`RESOURCE_MAP_BLOB\` ou autre mécanisme explicitement justifié);
- type de blob et flags exacts;
- région partagée, FD qui la soutient, offsets, longueur, alignement et durée de vie;
- relation formelle entre cette région et le DMA-BUF reçu en M0;
- GPA invitée, plage physique exposée et VMA invitée;
- comportement de destruction/unmap et gestion des références.

Ne pas présumer que \`HOST3D_GUEST\`, \`USE_MAPPABLE\`, \`USE_SHAREABLE\`, \`HOST_VISIBLE\` ou \`GET_SHMEM_CONFIG\` signifient à eux seuls « mapping direct AHB ». Le backend doit montrer, par le code et les métadonnées du mapping, comment les pages du DMA-BUF deviennent visibles au guest.

**Gate M1 :** si le mécanisme choisi crée une allocation distincte, copie les pixels vers une région partagée, ou ne permet pas de relier la région exposée au FD AHB, arrêter. Résultat \`FAIL\` si une copie/shadow est établie; \`UNKNOWN\` si l'identité ne peut pas être établie.

## 6. Phase M2 — motifs croisés hôte↔guest↔GPU

Utiliser une allocation unique et des zones de test non chevauchantes, avec séquences et checksums par zone :

1. **Guest→hôte CPU :** le guest écrit un motif déterministe A à des offsets connus; après la complétion de commande, le backend lit ces mêmes offsets dans le mapping M0. Aucune commande de copie n'est permise entre les deux.
2. **Hôte CPU→guest :** le backend écrit le motif B dans le mapping du FD DMA-BUF; le guest relit B aux mêmes offsets.
3. **GPU→guest :** une opération GPU écrit le motif C dans l'AHB; après synchronisation sûre, le guest lit C.
4. **Guest→GPU :** le guest écrit le motif D; après synchronisation sûre, Vulkan lit D depuis l'AHB.

Chaque étape doit journaliser ressource, séquence, offsets, taille, hash de zone et résultat. Les hashes servent à vérifier le contenu, pas à prouver l'identité du backing. L'identité doit venir du mécanisme de mapping et de l'instrumentation des allocations/copies.

Pour éviter les races, le protocole M2 utilise des barrières/ACK synchrones simples. Il ne valide pas encore les fences asynchrones acquire/release de B3.

## 7. Instrumentation obligatoire — copies et shadow buffers

Compter et rapporter séparément :
- allocations de buffers de pixels côté guest, backend et renderer;
- allocations de staging, shadow ou bounce buffer;
- appels explicites \`memcpy\`, \`memmove\`, copie de lignes et conversions de format;
- commandes de copie GPU/blit/readback;
- octets lus/écrits par les chemins de copie instrumentés;
- nombre et taille des ressources virtio-gpu;
- adresses/offsets de mapping hôte et GPA/VMA invitée, sans exposer de secrets système.

Un buffer de contrôle utilisé uniquement pour les métadonnées/tests ne doit jamais être confondu avec le backing de pixels. Si une copie ou un shadow buffer de pixels existe, le rapport donne son volume et le verdict est **mapping avec copie**, pas zéro-copie.

La conclusion « aucune copie CPU explicite dans le backend/transport testé » exige tous les compteurs correspondants à zéro et un audit du chemin. Elle ne doit pas être reformulée en preuve absolue qu'aucune copie interne du pilote GPU n'existe.

## 8. Destruction et répétabilité

Après les motifs :
- détruire la ressource virtio, retirer le mapping invité et fermer les références FD dans l'ordre documenté;
- vérifier qu'aucun slot/ressource n'est encore occupé;
- recréer une allocation indépendante et répéter au moins 3 fois;
- tester échec d'une capability et vérifier que le prototype s'arrête sans toucher au fallback DebAI-WL/SHM.

## 9. Critères de verdict

| Verdict | Critère |
|---|---|
| **PASS mapping même backing** | M0 PASS; M1 établit le mapping direct du FD AHB; M2 motifs croisés réussis; aucune allocation shadow/copie de pixels du backend; destruction propre; 3/3 répétitions. |
| **PASS avec copie** | Contenu correct mais chemin intermédiaire/copieur/shadow identifié et mesuré. Ce n'est pas zéro-copie et ne satisfait pas le but C+B. |
| **FAIL** | Le backing exposé est distinct, une copie est nécessaire, le guest ne peut pas accéder à la ressource, ou destruction/lifecycle corrompt les accès. |
| **UNKNOWN** | Le pilote refuse une opération nécessaire, le mécanisme de mapping n'est pas établi, ou les éléments disponibles ne permettent pas de conclure sur l'identité. |

Le test s'arrête au premier gate échoué. Aucun contournement par memfd, SHM anonyme, staging ou copie ne transforme un échec en PASS.

## 10. Hors périmètre — tranche fences B3

Ce protocole n'accorde aucun PASS aux fences acquire/release. B3 devra séparément prouver :
- acquire guest→backend avant tout accès GPU;
- release SurfaceControl/GPU→timeline virtio avant réutilisation guest;
- absence de busy-wait et de réutilisation prématurée;
- propagation des erreurs, timeout, arrêt et destruction;
- fd de fence transmis comme objet FD dans le domaine approprié, jamais comme entier nu entre noyaux.

Le résultat actuel \`SYNC_FD_RELEASE poll=1\` de la sonde AHB est une preuve de disponibilité/poll d'un sync-fd dans le test hôte, pas une preuve de ce cycle complet.

## 11. État initial

- Preuve AHB/Vulkan/DMA-BUF hôte : **PASS 3/3** sur SM-S926B, documentée dans l'étude exporteur/importeur.
- SCM_RIGHTS et identité fstat du FD : **PASS 3/3**.
- Backend vhost-user virtio-gpu B1 : **non validé**.
- Mapping du même backing dans UML : **NOT RUN**.
- Fences acquire/release guest↔hôte : **NOT RUN**.
- Zéro copie guest→GPU : **NOT PROVEN**.

Aucune modification de code produit, APK, noyau, rootfs, signature ou transport existant; aucun build, CI, déploiement, ADB, merge ou release effectué par ce protocole documentaire.
