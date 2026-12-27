# Correctif CI #280 — application du patch K5 (2026-12-27)

## Périmètre

Correctif préparé sur branches isolées, sans CI, build, fusion, tag, accès appareil ni modification du rootfs. K5 reste le seul runtime de référence.

## Diagnostic statique — cause immédiate établie, reproduction locale manquante

La CI #280 échoue dans `uml-kernel-variant.sh K5 .`, au moment où le script applique `patches/uml/debai-wl-g1.patch` avec GNU `patch -p1`. Le message observé est une demande de traitement inversé (« would delete ... which does not exist »), suivie d'un hunk ignoré.

Le commit K5 épinglé par le workflow (`zalexdev/linux-um-arm64@32e5e10b81d8882bdaf77b71e4106a941840c750`) ne contient pas `drivers/virtio/virtio_debai_wl.c` ni `include/uapi/linux/debai_wl.h`. Le patch DebAI est un diff Git qui ajoute ces fichiers (en-tête `new file mode`, ancien chemin `/dev/null`). La cause immédiate est donc l'appel GNU `patch -p1` sur ce diff de création Git : son heuristique a classé le changement comme une suppression inversée alors que le chemin cible est absent. Ce n'est pas une collision avec un driver déjà présent dans l'arbre K5. La reproduction de cette heuristique n'a pas été possible dans cet atelier ; le remplacement par `git apply` est le correctif ciblé, pas encore une preuve d'application réussie.

## Correction poussée

- Dans DebAI, `scripts/uml-kernel-variant.sh` remplace l'appel GNU `patch -p1` par une paire atomique de prévalidation/application :
  - `git apply --check .../debai-wl-g1.patch`
  - `git apply .../debai-wl-g1.patch`
- Le workflow APKarchy vérifie explicitement la présence de ces deux commandes et l'absence de l'ancien appel.
- Le pin DebAI du checkout, de la provenance/cache et de la clé de cache est réaligné sur le nouveau commit.
- La clé K5 passe de `k5-r2` à `k5-r3` pour invalider le cache associé à l'ancienne recette.
- Aucun contenu du driver, de l'UAPI, des harnais C, de la configuration K5 ou du patch driver n'a été modifié.

## Branches et commits

- DebAI : `fix/ci280-k5-patch-application`
  - base : `6795a69f559c186b289019642dd8447eb650c19d`
  - HEAD : `6d2cd8217e2789e10ff6a43969707ea2a25f2354`
- APKarchy : `fix/ci280-k5-patch-application`
  - base : `a2e58d83b147889c70b0b7a05a02e495f75dc13a`
  - commit workflow : `3bd2c837325e200069e4998435cc62b1f74d296f`
  - commit du rapport : `0a63ce80a8efd446e1306e35fc1cad900206343e`

## Limite de validation — atelier local requis

Le checkout complet du noyau K5 et l'environnement de build ne sont pas disponibles dans cet atelier distant. Les sources GitHub ont permis de vérifier l'arbre épinglé, le contenu et l'ordre du script, mais pas d'exécuter réellement `git apply --check`, `git apply`, puis la suite des patches jusqu'aux assertions K5. Il serait incorrect de déclarer la chaîne réparée ou de prétendre que le patch s'applique.

Avant tout GO CI, un atelier local doit :
1. checkout exact de `zalexdev/linux-um-arm64@32e5e10b81d8882bdaf77b71e4106a941840c750`;
2. rejouer exactement le préambule K5 du workflow (dont le patch SIGIO), puis `uml-kernel-variant.sh K5 .`;
3. confirmer que les fichiers driver/UAPI sont créés et que toutes les assertions K5 passent;
4. vérifier le diff final : uniquement les changements attendus par le patch driver, sans écart B1-B6;
5. compiler les deux harnais C inchangés et les exécuter, puis conserver les sorties.

Aucune CI n'a été lancée. La branche CI reste à `a2e58d83b147889c70b0b7a05a02e495f75dc13a`. Aucun appareil n'a été consulté.
