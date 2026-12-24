# Questions ouvertes — Porte 0 APKarchy (issues de l'étude Andromarchy)

> Document de questions/risques uniquement. **Aucune décision d'architecture prise.** Les arbitrages marqués « Rom » restent ouverts.

## Légende
- **Bloquant Porte 0** : doit être arbitré/documenté avant de lancer un dev dépendant.
- **Non bloquant** : peut être étudié en parallèle, mais ne doit pas être présumé résolu.
- Preuves : [Code]/[Doc]/[Testé auteur] Andromarchy = contexte ; preuve APKarchy requise sur S24+ Xclipse 940.

## 1. Affichage / UML + debai-wl (Bloquant)
1. **[Bloquant]** Quel est le chemin d'affichage APKarchy retenu en exécution : UML + debai-wl (contrainte fixée) — quels composants exacts côté Android et côté guest UML ? (Andromarchy utilise Aquamarine/Hyprland in-app [Code], non transposable.)
2. **[Bloquant]** Comment les buffers/input/clipboard/rotation sont-ils transportés entre Android Surface et le compositor sous UML ? (Référence conceptuelle Andromarchy : dmabuf fd + socket + fence/refresh [Code], à réévaluer.)
3. **[Non bloquant]** Faut-il un mode fallback d'affichage debug, sans remettre en cause debai-wl comme cible ?
4. **[À vérifier]** Performance/latence du chemin UML+debai-wl sur S24+ Xclipse 940 (aucune métrique Andromarchy transférable).

## 2. Stockage Btrfs (Bloquant)
> Périmètre à distinguer : (1) **système de fichiers du guest UML** — visé par l'exigence Btrfs exclusivement (décision existante) ; (2) **disque virtuel APKarchy** — support bloc/image du guest, non arbitré ; (3) **stockage hôte Android** — contenant images/données, contraint par Android/OEM, non arbitré.

5. **[Bloquant]** Niveau guest UML : architecture Btrfs de la base (subvolumes, montages, options) compatible avec l'exigence « Btrfs exclusivement, sans ext4 ni solution de repli » pour le FS guest.
6. **[Bloquant]** Niveau disque virtuel APKarchy : forme du support (image fichier/loopback/autre) — point ouvert, à arbitrer sans contredire Btrfs guest.
7. **[Bloquant]** Niveau stockage hôte Android : emplacement/contraintes (sandbox app, performances, fs hôte Android) — point ouvert, dépendant Android/OEM.
8. **[Bloquant]** Stratégie de snapshots/rollback Btrfs de base guest (subvolumes, points de snapshot, rollback bootable) — conception à documenter, **D5 Rom**.
9. **[Non bloquant]** Taille/placement de l'image, croissance, quotas, récupération espace.

## 3. ULPM / LPK / isolation (Bloquant)
10. **[Bloquant] LPK-01** (format/signature LPK) : format LPK, chaîne de signature, clés, vérification offline/online, rotation/révocation. *(Identifiant réservé LPK-01 ; ne pas confondre avec Q9, réservé à la licence APKarchy.)*
11. **[Bloquant]** Définition « isolation réelle à qualifier » : quel niveau requis (bwrap/namespaces/FUSE, uid/gid mapping, réseau, fs) dans le contexte UML ?
12. **[Bloquant]** Frontière base pacman vs apps ULPM/LPK : qui installe quoi, qui met à jour quoi, qui rollback quoi ?
13. **[Non bloquant]** Distribution des apps (catalogue, index, delta, offline).

## 4. GPU / Xclipse 940 (Bloquant pour validation matérielle)
14. **[Bloquant]** Stack GPU Xclipse 940 sous UML : driver, exposition device, Mesa, Vulkan/OpenGL/EGL, compat Hyprland.
15. **[À vérifier]** Andromarchy prouve un chemin Adreno/KGSL (Turnip/Freedreno, `EGL_PLATFORM_SURFACELESS_MESA`, no DRM) [Code/Testé auteur] — **non transférable**. Quels équivalents Xclipse 940 ?
16. **[Non bloquant]** Nécessité d'un chemin software fallback pour bootstrap/debug.

## 5. Packaging APK / cycle de vie (Non bloquant à court terme, bloquant release)
17. **[Non bloquant]** Comment l'APK embarque/livre le noyau UML Ruraam-UML (hash épinglé), l'image Btrfs, debai-wl, et les métadonnées de vérification ?
18. **[Non bloquant]** Cycle de vie service/VM : démarrage, veille, reprise, OOM, ANR, batterie, rotation.
19. **[À vérifier]** Contraintes Android 14+ (foreground service types, restrictions background, OEM) sur S24+.

## 6. Licence / gouvernance (Bloquant avant copie de code)
20. **[Bloquant]** **Q9 Rom :** licence APKarchy (ouverte). Aucune copie de code Andromarchy avant décision.
21. **[Bloquant]** Politique de réutilisation composants tiers (SBOM, licences, provenance, patches).
22. **[Non bloquant]** Faut-il un registre « inspiration conceptuelle » (source citée, réimplémentation indépendante) pour traçabilité ?

## 7. Arbitrage rollback / cohérence d'état (Bloquant — D5 Rom)

> D5 reste ouverte et relève de Rom. Les points ci-dessous sont des questions, pas des décisions.

23. **[Bloquant]** Source de vérité rollback base : snapshot Btrfs uniquement ? snapshot + garde-fou pacman ciblé ? autre ?
24. **[Bloquant]** Ordre d'arbitrage en cas d'échec mise à jour : état Btrfs base / état paquets pacman / état ULPM-LPK / état VM runtime.
25. **[Bloquant]** Les hooks protect-style Andromarchy (save/restore fichiers) sont-ils admissibles comme garde-fou temporaire de base ? Si oui, comment éviter le double rollback avec Btrfs ?
26. **[Bloquant]** Un rollback Btrfs de base peut-il désynchroniser ULPM/LPK (métadonnées, clés, apps installées) ? Qui réconcilie ?
27. **[Non bloquant]** Journalisation/audit des transactions (pacman, LPK, snapshot) pour diagnostic.

## 8. Preuves à produire sur S24+ Xclipse 940 (non héritées d'Andromarchy)

| Preuve requise | Pourquoi non héritée | Type attendu |
|---|---|---|
| Boot/exécution UML + Ruraam-UML hashé sur S24+ | Andromarchy n'utilise pas UML [Code] | [À vérifier] test APKarchy |
| Accélération graphique Xclipse 940 dans le chemin APKarchy | Andromarchy = Adreno/KGSL [Code/Testé auteur] | [À vérifier] probe GPU Xclipse |
| Affichage via UML+debai-wl | Andromarchy = Aquamarine backend Andromarchy in-app [Code] | [À vérifier] prototype/trace |
| Stockage Btrfs fonctionnel/performant sur Android cible | Andromarchy = tar.gz dans filesDir [Code] | [À vérifier] test FS |
| Isolation ULPM/LPK réelle | Andromarchy = non isolé [Code/Doc] | [À vérifier] audit isolation |
| Cycle vie/batterie/OEM S24+ | Andromarchy testé POCO/HyperOS [Doc/Testé auteur] | [À vérifier] test appareil |
| Flux install/update/rollback cohérent | Andromarchy = pacman+hooks, pas Btrfs/LPK [Code] | [À vérifier] test intégration |

## 9. Arbitrages restant explicitement à Rom
- **Q9** : licence APKarchy.
- **D5** : arbitrage rollback/cohérence Btrfs vs pacman protect vs ULPM/LPK.
- Toute acceptation de copie de code tiers (si jamais envisagée).
- Validation du périmètre doc `docs/andromarchy/`.
- Go/no-Go pour tout développement ultérieur (hors cette mission). 
