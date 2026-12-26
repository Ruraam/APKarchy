# APKarchy — CI #257 : diagnostic d'application du patch remove-aware

Date : 2026-12-26

## Résultat observé

Le run GitHub Actions #257 (`51938037089`), sur le commit `b3d03ee1690da925fed5a9f692ccead647a94fe1`, échoue dans l'étape **Build K5 kernel with DebAI VirtIO driver** :

```text
error: patch failed: drivers/virtio/virtio_debai_wl.c:190
error: drivers/virtio/virtio_debai_wl.c: patch does not apply
```

Les étapes de cache K5, de vérification du noyau, de compilation du backend/agent et de construction APK sont ignorées. Aucun noyau ni APK n'a été produit par ce run.

## Cause

Le workflow génère le driver depuis la référence DebAI-Launcher épinglée à `7dd61861b7503072c75d73bda4a21e370285d424`, via `scripts/uml-kernel-variant.sh K5`, puis exécute `git apply --check` sur le patch local.

Le patch présent dans `b3d03ee` contenait deux hunks initiaux qui se chevauchaient : le premier modifiait la condition autour de la ligne 179, tandis que le second reprenait des lignes de contexte antérieures en incluant cette condition déjà modifiée. Le contexte du second hunk ne correspondait donc pas au fichier généré. Plusieurs offsets des hunks suivants étaient également décalés.

L'échec se produit au contrôle d'application, avant la compilation du driver. Rien dans ce résultat ne met en cause la configuration K5 ou le cache : le patch n'est pas appliqué.

## Correction

Le patch `patches/uml/debai-wl-remove-aware-instrumentation.patch` est remplacé par une version à cinq hunks recalculés sur le driver reconstruit depuis la référence épinglée :

- `@@ -175,8 +175,12 @@` : déclarations locales et garde `READ_ONCE(d->removed)` réunies dans un seul hunk ;
- `@@ -207,9 +211,28 @@` : réveil sur complétion ou retrait, capture des valeurs et retour `-ENODEV` au retrait ;
- `@@ -220,4 +243,11 @@` : diagnostic de complétion borné par `dev_warn_ratelimited` ;
- `@@ -283,2 +313,2 @@` : lecture `READ_ONCE` de l'état de retrait dans l'ioctl ;
- `@@ -543,5 +573,8 @@` : publication de `removed` sous spinlock et `wake_up_all(&d->wait)`.

Le chemin `-EPROTO` pour une incohérence réelle est conservé. Le retrait du périphérique pendant l'attente doit désormais réveiller le waiter et produire `-ENODEV`.

## Vérification et limites

La vérification statique confronte les lignes de contexte et les lignes supprimées au texte du driver reconstruit depuis le patch de référence épinglé ; les comptes des hunks et leurs offsets sont recalculés et les hunks ne se chevauchent plus.

Cette vérification statique ne remplace pas `git apply --check` dans le checkout noyau réel, ni la compilation K5. Ces deux preuves sont attendues de la prochaine CI. Aucun résultat de compilation ou de test matériel n'est revendiqué ici.

## Périmètre

- Référence DebAI-Launcher inchangée : `7dd61861b7503072c75d73bda4a21e370285d424`.
- Aucun changement dans le dépôt DebAI-Launcher.
- Cache K5 `r2` conservé ; le hash du patch local est déjà inclus dans sa clé.
- Rootfs APKarchy de 19 793 969 152 octets non modifié.
- Aucun test matériel S24+ effectué par ce correctif.
