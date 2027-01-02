# Message à Iceman — APKarchy Venus V1c virglrenderer réel

```text
APKarchy Venus/hostlink V1c — GO serveur virglrenderer Venus réel, arrêt avant installation/V2.

État : branche exp/venus-hostlink-spike tête 96bce68 base ae02bd8, CI 53274653258 verte vc31, Mesa Venus guest ICD buildée source pinnée patch hostlink réécrit, wiring V1 fait. Mais serveur hôte stub V1_VIRGL_SERVER=STUB_NOT_VENUS, preuve V1 non atteinte. Ne pas installer vc31.

Objectif V1c : remplacer le stub par virglrenderer Venus réel Android, même branche, diff additif.
1. Voie prioritaire : patcher virglrenderer 1.3.0 pinné ca50e008 pour build serveur Venus-only sans vrend/GL/epoxy sur Android NDK arm64. Patch minimal, documenté, MIT, provenance. Si impossible prouvé par logs, voie epoxy minimale source pinnée MIT, jamais binaire opaque.
2. Serveur jniLib nativeLibraryDir, socket v1-venus, arrêt propre. Aucun stub, garde CI rejetant STUB_NOT_VENUS et vérifiant symboles/chaînes Venus serveur.
3. Mesa guest inchangée sauf correctif prouvé nécessaire. Rootfs intouchable, K5/M1/V0 intacts, aucun X11, V1 désactivé par défaut.
4. versionCode supérieur à 31, même package/signature, push GitHub, itère CI jusqu'à 100 % verte build-guest skipped. Rouge se corrige.
5. Aucun merge/tag/release/installation. Rapport final diff, patch virglrenderer détaillé, CI, hash/taille/versionCode/certificat, rollback vc25, commandes guest, critères sans gonfler, arrêt avant réinstallation/V2, ré-audit Muse.
```
