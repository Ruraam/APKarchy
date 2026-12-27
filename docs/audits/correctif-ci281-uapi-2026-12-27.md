# Correctif UAPI K5 — rapport CI #284 (2026-12-27)

## Verdict

**FAILURE** — GitHub Actions run #284, ID `52182523179`.

- Run : https://github.com/Ruraam/APKarchy/actions/runs/52182523179
- Commit testé : `227a94d5796df9193e0a5b4a125a4f5555a6bb2f`
- Branche : `fix/apk-rootfs-patch-button`
- `build-guest` : `skipped`.
- `build-uml-apk` : `failure`.
- Aucun artefact produit ; aucun APK ni SHA APK n'existe pour ce run.

Les runs intermédiaires #282 et #283 ont été remplacés/annulés par les pushes plus récents dans le même groupe de concurrence. #282/#283 ont exposé le mauvais chemin initial du contrôle `cmp`; le run final #284 utilise le chemin corrigé.

## Correctif UAPI publié

DebAI branch `fix/ci281-uapi-k5` :
- HEAD : `b9ca2d250584459288cbfb13892dcfd24106c90e`.
- `patches/uml/debai-wl-g1.patch` crée désormais `include/uapi/linux/debai_wl.h`.
- L'en-tête ajouté fait 73 lignes et a été comparé au fichier canonique `guest/debai-wl/debai_wl.h` : contenu identique octet pour octet.
- Aucun code driver B1-B6, aucun harnais C et aucune configuration K5 n'ont été modifiés.

APKarchy branch isolée `fix/ci281-uapi-k5-v2` :
- HEAD : `227a94d5796df9193e0a5b4a125a4f5555a6bb2f`.
- Workflow réaligné sur le pin DebAI `b9ca2d250584459288cbfb13892dcfd24106c90e`.
- Cache K5 incrémenté à `k5-r4`.
- Contrôle d'identité UAPI corrigé pour tenir compte du `working-directory: kernel` : `cmp ../reference/debai/guest/debai-wl/debai_wl.h include/uapi/linux/debai_wl.h`.
- Contrôles de présence des macros UAPI et des cinq structures ajoutés.

La branche CI `fix/apk-rootfs-patch-button` a été avancée sans force jusqu'au même HEAD `227a94d5796df9193e0a5b4a125a4f5555a6bb2f`.

## Résultat de la CI finale

Run #284 :
- Checkout APKarchy, SDK, checkout DebAI épinglé, vérifications statiques transport Lot 2, deux harnais C, diagnostics RELEASE_WAIT, restauration cache K5 et checkout K5 : PASS.
- Le job a exécuté la recette K5 et s'est arrêté pendant les assertions post-application du patch, avec exit code 1.
- La compilation effective du noyau n'a pas commencé.
- Les étapes K5 suivantes, backend Rust/agent, provenance Android, tests Gradle, build APK et upload n'ont pas été exécutées.

### Assertion restante

Le premier motif workflow non satisfait, après les assertions UAPI et les contrôles driver précédents qui correspondent au patch, est :

```bash
grep -Fq 'READ_ONCE(d->removed)' drivers/virtio/virtio_debai_wl.c
```

Le patch driver épinglé contient `if (d->removed || d->failed)` dans `debwl_poll` et `d->removed = true;` dans `debwl_remove`, mais ne contient pas `READ_ONCE(d->removed)`.

Le journal #284 se termine par `Process completed with exit code 1` juste après les contrôles post-application ; il ne nomme pas le `grep` fautif. L'assertion ci-dessus est identifiée comme le premier contrôle statique incompatible par comparaison ordonnée du workflow avec le contenu du patch. L'UAPI ajoutée et son identité exacte sont établies par le patch et les contrôles préparés ; le job ne fournit toutefois pas de trace de succès par assertion.

Je n'ai ni affaibli cette assertion ni modifié le driver : le mandat UAPI interdisait de changer le code driver B1-B6. Il faut un mandat séparé pour décider si le contrat exige réellement `READ_ONCE` et, le cas échéant, faire auditer le correctif driver correspondant.

## Limites respectées

- Aucun accès S24+/ADB.
- Aucun déploiement ni changement du rootfs.
- Aucun changement du noyau K5 runtime.
- Aucun merge `main`, tag ou release.
- Aucun nouveau push ni nouvelle CI après le verdict #284.
- Aucun APK ni artefact de build produit.

## Conclusion

Le fichier UAPI v3 est désormais intégré au patch K5 et la recette est réalignée sur le pin DebAI. La CI #284 reste rouge à cause d'une assertion driver distincte de l'absence UAPI. Lot 2 n'est donc pas validé ; arrêt demandé après la CI respecté.
