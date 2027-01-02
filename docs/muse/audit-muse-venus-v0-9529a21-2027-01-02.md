# Audit Muse — APKarchy Venus/hostlink V0 @ 9529a21

Audit du diff réel `ae02bd8..9529a21fe0a31d08324dd4760b498a3f206cd4e1`, branche `exp/venus-hostlink-spike`, pendant le run CI `53225784011`. 15 fichiers, +1924/−7.

## Acquis conformes

- Base exacte `ae02bd8`, un commit squashed, M1 et K5 non modifiés dans le diff.
- Patches hostlink DroidX `0001/0003/0004/0005` importés avec provenance GPLv2, patch local `0006` mode 0666 → 0600.
- Noyau candidat séparé, base `32e5e10b`, NDK 27, `aarch64-linux-android30`, alignement 16 K vérifié dans le script.
- Même package, versionCode 25 → 26, signature permanente dans Gradle, bouton V0 explicite avec confirmation, démarrage normal toujours K5.
- Workflow dédié sur la seule branche spike ; les autres workflows ne se déclenchent pas sur cette branche, donc pas de vrai `build-guest` caché. Le job `build-guest` factice est en `if: false`.
- Aucun X11 dans le diff.

## Défauts bloquants trouvés à l'audit

1. **Constante Java absente** : `UmlKernelCommand.KERNEL_V0_HOSTLINK` est utilisée dans `MainActivity`, `UmlService` et `UmlKernelCommand`, mais jamais déclarée (seules `KERNEL_K5` et `KERNEL_M1` existent, lignes 21–22). La compilation Java échouera.
2. **Secrets de signature absents du workflow** : `app/build.gradle.kts` exige `APKARCHY_KEYSTORE_PATH`, `APKARCHY_KEYSTORE_PASSWORD`, `APKARCHY_KEY_ALIAS`, `APKARCHY_KEY_PASSWORD` ; le workflow V0 ne les fournit pas. Gradle échouera avant les tests, sauf injection externe non visible dans le diff.
3. **Comparateur de config faux** : dans `scripts/compare-k5-v0-config.py`, `return result` est indenté dans la boucle `for` de `parse()` ; seule la première option CONFIG est lue. Le `RESULT=PASS` ne prouve donc pas la conformité option par option à K5. Corriger l'indentation et ajouter un test du comparateur avec un diff volontaire qui doit échouer.
4. **Canal hostlink non câblé au runtime** : aucun argument `hostlink=` passé au noyau candidat, aucun dossier de sockets dédié créé par l'app, aucun serveur hôte lancé. Le bouton V0 démarrerait un noyau avec `/dev/hostlink` sans répertoire hôte désigné.
5. **Tests V0 non livrés dans l'APK** : les binaires guest et hôte sont compilés et uploadés en artefacts CI, mais ni packagés dans l'APK ni stagés hors rootfs, ni lancés par l'app. Le critère runtime V0 ne serait pas exécutable après installation.
6. **Vérification M1 partielle** : seul le hash de `libuml-m1-physmem.so` est comparé ; stub et backend `libdebaivhost.so` sont stagés sans vérification de hash.

## Verdict

NO-GO installation en l'état, CI attendue rouge sur les points 1 et 2. Corrections bornées au périmètre V0, nouveau push sur la même branche, CI 100 % verte, puis ré-audit Muse du diff avant tout GO d'installation de Rom. K5, M1 et rootfs restent intacts ; aucune installation, arrêt avant V1.
