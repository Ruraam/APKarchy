# Relance CI lot 2 — rapport #281 (2026-12-27)

## Verdict

**FAILURE** — run GitHub Actions #281, ID `52181460215`.

- Run : https://github.com/Ruraam/APKarchy/actions/runs/52181460215
- Commit testé : `5ccf014a460caaf9dd7a9fbd52e2c4807c75a765`
- Branche : `fix/apk-rootfs-patch-button`
- `build-guest` : `skipped`, conforme au workflow.
- `build-uml-apk` : `failure`.
- Aucun artefact produit (`artifacts: []`).

## Fast-forward exécuté

La branche `fix/apk-rootfs-patch-button` a été avancée sans force depuis `a2e58d83b147889c70b0b7a05a02e495f75dc13a` jusqu'à `5ccf014a460caaf9dd7a9fbd52e2c4807c75a765`.

Le checkout DebAI utilisé par le workflow est bien épinglé sur `6d2cd8217e2789e10ff6a43969707ea2a25f2354`.

## Contrôles réussis avant l'échec

- Checkout APKarchy : PASS.
- SDK Android : PASS.
- Checkout DebAI épinglé : PASS.
- Vérification statique transport Lot 2 v3 : PASS.
- Compilation et exécution de `agent_b1b2_test.c` : PASS, sortie `agent_b1b2_test: ALL OK`.
- Compilation et exécution de `driver_release_model_test.c` : PASS, sortie `driver_release_model_test: ALL OK`.
- Diagnostics bornés RELEASE_WAIT : PASS.
- Restauration cache K5 : étape PASS ; le workflow a ensuite effectué le checkout de la source K5.
- Checkout du noyau K5 : PASS.

Les deux harnais C ont donc été compilés depuis le checkout DebAI épinglé et exécutés par cette CI.

## Cause exacte du nouvel échec K5

Le job échoue dans **Build K5 kernel with DebAI VirtIO driver**, avant la compilation du noyau.

Séquence observée dans les logs :
1. Le patch SIGIO est appliqué correctement aux fichiers UML.
2. `uml-kernel-variant.sh K5 .` s'exécute avec le nouveau mécanisme `git apply --check` puis `git apply`.
3. L'assertion du workflow sur `drivers/virtio/virtio_debai_wl.c` et son marqueur `DEBWL_VERSION_EVENT 3` passe.
4. Le workflow échoue au contrôle UAPI :
   ```
   grep: include/uapi/linux/debai_wl.h: No such file or directory
   Process completed with exit code 2.
   ```

Le remplacement de GNU `patch` par `git apply` a donc supprimé le précédent échec de traitement inversé et permet la création du driver C. Il ne suffit toutefois pas à rendre le patch K5 complet : le patch DebAI `patches/uml/debai-wl-g1.patch` contient les modifications Kconfig, Makefile et le nouveau `drivers/virtio/virtio_debai_wl.c`, mais aucune section qui crée `include/uapi/linux/debai_wl.h`. Le workflow attend pourtant ce fichier et ses définitions Lot 2 (GET_CAPS, DEQUEUE_RELEASE, EVENT_RELEASE, etc.).

**Conclusion technique :** le blocage restant n'est plus l'application inversée du patch driver. Il manque l'intégration de l'en-tête UAPI dans la recette K5 (source/patch et application explicite à déterminer). La compilation effective du noyau n'a pas commencé : le contrôle UAPI échoue avant les étapes de compilation `make`.

## Étapes non exécutées

Après l'échec K5, les étapes suivantes sont `skipped` :
- sauvegarde/vérification de l'artefact K5 ;
- setup Rust et build backend vhost/agent ;
- provenance Android ;
- setup Java/Gradle ;
- tests UML command contract ;
- build APK, vérification APK/payload et upload.

Aucun APK n'a été produit. Aucun SHA APK ni digest d'archive n'existe pour ce run.

## Retour Muse

Aucune review Muse n'est présente dans les reviews GitHub de la PR #3 (liste des reviews vide). Le seul commentaire automatisé observé est celui de CodeRabbit signalant que la PR est en draft et n'a pas été revue automatiquement. Il n'est donc pas possible d'attribuer un avis favorable ou défavorable à Muse sur ce run.

## État final et limites respectées

- Branche CI laissée à `5ccf014a460caaf9dd7a9fbd52e2c4807c75a765`.
- Aucun nouveau push, aucune relance de CI.
- Aucun accès S24+/ADB.
- Aucun déploiement ou changement du rootfs.
- Aucun changement de K5 runtime, aucune fusion `main`, aucun tag ni release.
- Arrêt après le verdict CI, conformément au mandat.

La suite nécessite un mandat distinct pour intégrer l'UAPI à la recette K5.