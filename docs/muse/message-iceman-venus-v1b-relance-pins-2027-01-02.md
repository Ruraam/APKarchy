# Message à Iceman — APKarchy Venus V1b relance avec pins

```text
APKarchy Venus/hostlink V1b — relance exécution, pins fournis par Muse, arrêt avant V2/installation.

Ton STOP était propre mais le blocage pin est levé. Vérifié par git ls-remote amont le 2027-01-02 :
- Mesa tag mesa-25.3.6, commit 06f9e28304d5d3f109c33535c1c25b9df5769af2, https://gitlab.freedesktop.org/mesa/mesa.git
- virglrenderer tag virglrenderer-1.3.0, commit ca50e008863837e094747a69974dde3ae148aeaa, https://gitlab.freedesktop.org/virgl/virglrenderer.git
Licence MIT les deux, attribution dans patches/venus/PROVENANCE.md, archives sources SHA256 consignées en CI.

Exécute ton plan minimal concret en entier, branche exp/venus-hostlink-spike tête 87c7916 base ae02bd8 :
1. Patch Mesa minimal réécrit APKarchy, vn_renderer_vtest.c hostlink:NAME connect/send/receive fd, client hostlink réécrit depuis UAPI V0, aucun DBX/droidbox/camera/buffer Android, aucun code DroidX sans licence.
2. Build CI reproductible sans sysroot privé : virglrenderer Android NDK arm64 venus serveur jniLib nativeLibraryDir ; Mesa cross aarch64 vulkan-drivers=virtio platforms wayland/headless jamais x11, ICD asset stagé hostfs.
3. Wiring V1 action distincte confirmation, kernel hostlink V0, socket v1-venus dossier 0600, rootfs 19 793 969 152 octets intouchable, aucun /usr, arrêt propre.
4. Gardes CI serveur+ICD présents, aucun filesDir exécuté, aucun X11, pin rootfs, hashes K5/M1, garde UAPI, signature.
5. versionCode 31, même package/signature, push GitHub, itère CI jusqu'à 100 % verte build-guest skipped. Un rouge CI se corrige, il ne justifie pas un STOP. Arrêt seulement si impossibilité prouvée par logs, rapport précis.
6. Aucun merge/tag/release/installation. Rapport final diff, pins, licences, CI lien, hash/taille/versionCode/certificat, rollback vc25, commandes guest vulkaninfo/offscreen checksum, critères sans gonfler, arrêt avant réinstallation/V2, ré-audit Muse.
```
