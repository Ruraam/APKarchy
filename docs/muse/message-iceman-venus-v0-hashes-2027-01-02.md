# Message à Iceman — APKarchy Venus/hostlink V0, hashes candidat et rollback

GO Rom du 2027-01-02 : demander les hashes. Aucune installation, aucun nouveau build, aucune CI, aucun push de code, arrêt avant V1.

```text
APKarchy Venus/hostlink V0 — identification des APK avant installation, lecture seule.

Contexte : branche exp/venus-hostlink-spike tête 67a5371d2c6b633a5b7064f5b7417b72e530d60a, base ae02bd8, CI run 53237613705 success, build-guest exempted skipped. Audit Muse final docs/audits-muse@b4d2351 : GO technique sous réserve des deux hashes ci-dessous.

À fournir, sans rebuild, sans nouvelle CI, sans installation, sans push de code, sans merge/tag/release, arrêt avant V1 :

1. APK candidat V0 du run 53237613705, artefact apkarchy-venus-hostlink-v0 :
   - nom exact du fichier APK dans l'artefact ;
   - SHA-256 exact de l'APK ;
   - taille en octets ;
   - package, versionCode, versionName ;
   - SHA-256 du certificat de signature ;
   - digest de l'artefact GitHub si disponible ;
   - lien direct du run et de l'artefact.

2. APK de rollback, celui correspondant à l'état actuellement installé chez Rom avant candidat, base ae02bd8, versionCode 25 :
   - run CI d'origine exact et lien ;
   - nom exact du fichier APK ;
   - SHA-256 exact ;
   - taille en octets ;
   - package, versionCode, versionName ;
   - SHA-256 du certificat de signature, identique au candidat ;
   - confirmation qu'il reste téléchargeable et réinstallable par-dessus le candidat en mise à jour, jamais désinstallation ;
   - si l'artefact d'origine a expiré, le dire explicitement et proposer la plus petite voie de reconstruction identique, sans l'exécuter sans GO distinct.

3. Confirmation courte : K5, M1 et rootfs 19 793 969 152 octets intacts, aucun X11, mode V0 désactivé par défaut.

Rapport uniquement. Ne pas installer, ne pas lancer V1.
```
