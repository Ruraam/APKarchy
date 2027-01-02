# Message à Iceman — APKarchy Venus V1b GO

```text
APKarchy Venus/hostlink — GO V1b adaptation transport Venus sur hostlink, arrêt avant V2.

Contexte : V0 PASS appareil vc30, branche exp/venus-hostlink-spike tête 87c7916 base ae02bd8. Ton STOP V1 était juste pour Venus stock virtgpu. Audit Muse docs/audits-muse, patch Mesa DroidX bc0e3cc : Venus vtest socket adapté hostlink:NAME dans vn_renderer_vtest.c, fd via hostlink_send/receive, mémoire dédiée AHB, cache sync explicite. Aucun virtio-gpu kernel requis.

Objectif : Vulkan guest Xclipse 940 via Mesa Venus patché transport hostlink + virglrenderer Venus hôte Android.

Périmètre :
1. Même branche, diff additif, mode V1 expérimental désactivé par défaut, action explicite distincte V0, confirmation.
2. Sources Mesa et virglrenderer amont épinglées version+commit, patches transport portés avec attribution MIT. Client hostlink réécrit APKarchy depuis UAPI V0, aucun code DroidX sans licence copié.
3. Build reproductible CI sans sysroot privé : ICD guest ARM64 platforms wayland ou headless, jamais x11 ; serveur hôte Android NDK épinglé, exécuté nativeLibraryDir, jamais filesDir.
4. ICD stagé hostfs, variables environnement, aucun pacman, aucune écriture /usr, rootfs 19 793 969 152 octets intouchable.
5. Socket GPU dédiée app-private permissions durcies, arrêt propre session.
6. Tests guest exacts : vulkaninfo device Xclipse via Venus pas llvmpipe, rendu offscreen checksum, mesures fps CPU copies fences observables.
7. Gardes CI : serveur+ICD présents APK, aucun filesDir exécuté, aucun X11, assets, pin rootfs, hashes K5/M1, garde UAPI, signature.
8. versionCode supérieur à 30, même package/signature, push GitHub audit Muse, CI 100 % verte build-guest skipped, aucun merge/tag/release/installation.
9. Rapport final diff, versions, licences, CI, hash/taille/versionCode/certificat, rollback vc25, commandes guest, critères sans gonfler, limites, arrêt avant réinstallation/V2. Ré-audit Muse avant appareil.
10. Si build reproductible impossible ou voie Wayland fermée : arrêt + rapport précis, pas de contournement, pas de binaire opaque.
```
