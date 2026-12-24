# Notes licence / réutilisation — Andromarchy (documentation)

> **Avertissement :** document d'aide à décision technique. **Aucune conclusion juridique définitive. Aucun choix de licence APKarchy. Q9 reste ouverte (Rom).**

## 1. Contexte
- Source analysée : https://github.com/lotfibennour/andromarchy
- Commit de référence vérifié : `d970bc2ad23d0384bd02da82379a51a12455e8d3` (`d970bc2`).
- Cette mission a effectué une **consultation** du code/documentation. Elle n'a copié aucun code Andromarchy dans APKarchy.

## 2. Licences observées (à vérifier avant toute réutilisation de code)

| Composant observé | Indice de licence | Référence | Statut |
|---|---|---|---|
| Dépôt Andromarchy (racine) | GPL-3.0 (texte complet) | `LICENSE` | [Code/Doc] observé |
| Base app Android anland-termux | GPL-3.0 | [`apk/LICENSE-anland-termux`](https://github.com/lotfibennour/andromarchy/blob/d970bc2ad23d0384bd02da82379a51a12455e8d3/apk/LICENSE-anland-termux), [`apk/UPSTREAM-anland-termux.txt`](https://github.com/lotfibennour/andromarchy/blob/d970bc2ad23d0384bd02da82379a51a12455e8d3/apk/UPSTREAM-anland-termux.txt) | [Code/Doc] observé |
| termux-va (third_party) | Licence GPL présente (texte dans fichier) | [`third_party/termux-va/LICENSE`](https://github.com/lotfibennour/andromarchy/blob/d970bc2ad23d0384bd02da82379a51a12455e8d3/third_party/termux-va/LICENSE) | [Code] observé, version/portée à vérifier précisément |
| Patches aquamarine/hyprland/xwayland/squeekboard/wtype/fakechroot/fakeroot | Licences des projets amont respectifs ; patches dans arbre Andromarchy | [`patches/`](https://github.com/lotfibennour/andromarchy/tree/d970bc2ad23d0384bd02da82379a51a12455e8d3/patches) | [À vérifier] individuellement (amont ≠ patch) |
| bwrap-flatpak.py | Commentaire mentionnant inspiration `selkies-project/proot-bwrap` mode fakechroot, MPL-2.0 | [`native/bwrap-flatpak.py`](https://github.com/lotfibennour/andromarchy/blob/d970bc2ad23d0384bd02da82379a51a12455e8d3/native/bwrap-flatpak.py) (en-tête) | [À vérifier] nature (inspiration vs dérivé) |
| Rootfs/build (Arch packages, Omarchy, Mesa binaire lfdevs, etc.) | Multiples licences par paquet/composant | [`build/build-rootfs.sh`](https://github.com/lotfibennour/andromarchy/blob/d970bc2ad23d0384bd02da82379a51a12455e8d3/build/build-rootfs.sh), [`build/build-inside.sh`](https://github.com/lotfibennour/andromarchy/blob/d970bc2ad23d0384bd02da82379a51a12455e8d3/build/build-inside.sh) | [À vérifier] inventaire SBOM/licences |

> La présence d'une licence à la racine ne dispense pas d'inventorier les composants tiers embarqués/patchés.

## 3. Distinction obligatoire des usages

| Mode | Définition | Ce qui a été fait dans cette étude | Statut avant Q9 |
|---|---|---|---|
| **Consultation** | Lire le code/documentation pour comprendre un comportement ou une architecture. | Réalisé : lecture du repo cloné localement, notes de chemins/symboles. | Autorisé pour étude. N'implique pas copie de code dans APKarchy. |
| **Expérimentation privée** | Tester/expérimenter localement sans distribution à des tiers (notion dépendante du contexte juridique). | Non réalisée ici (aucun build/exécution). | Ne pas supposer « sans risque ». **Ne pas affirmer** qu'une copie/expérimentation privée déclenche automatiquement les obligations de redistribution GPLv3 ; mais toute diffusion/distribution peut déclencher des obligations. À valider juridiquement si cas concret. |
| **Copie de code** | Réutiliser du code source (fichier, fonction, extrait substantiel) dans un autre projet. | Non réalisée. Aucun code Andromarchy copié dans APKarchy. | **Interdit par défaut de prudence** avant décision Rom Q9 + revue. |
| **Modification** | Adapter un code copié ou un fichier dérivé. | Non réalisée. | **Interdit par défaut de prudence** avant Q9 + revue. |
| **Redistribution** | Fournir à des tiers le code source/binaire/image/APK contenant du code couvert ou une œuvre dérivée. | Non réalisée. | Déclencheur principal des obligations GPLv3 à analyser. **Ne pas faire** sans cadrage juridique/licence. |

## 4. Obligations potentielles (si distribution d'un code couvert / œuvre dérivée)

> Potentielles = à confirmer au cas concret ; ne pas lire comme avis juridique définitif.

Si du code couvert par GPLv3 (ou portion substantielle modifiée/copiée) est redistribué dans APKarchy (source, APK, image, rootfs, patchset distribué) :
- conserver les avis de copyright/licence pertinents ;
- fournir le texte de licence applicable ;
- fournir la source complète correspondante ("Corresponding Source") lors de la distribution du binaire/objet, selon les termes GPLv3 ;
- signaler les modifications apportées ;
- appliquer les conditions GPLv3 aux parties couvertes/œuvre dérivée selon la qualification juridique du cas ;
- respecter aussi les licences des composants amont (BSD/MIT/LGPL/MPL/etc. selon composant) lors de toute redistribution.

## 5. Ce que cette étude n'autorise pas
- Aucune copie de code Andromarchy dans APKarchy.
- Aucune réutilisation de patch Andromarchy par copier-coller.
- Aucune redistribution d'un artefact contenant du code Andromarchy.
- Aucun choix de licence pour APKarchy.
- Aucune déclaration « compatible GPL » / « safe » sans revue dédiée.

## 6. Conduite recommandée (processus)
1. **Avant toute copie :** identifier le fichier/composant, sa licence, sa provenance, et le mode d'usage.
2. **Préférer :** consultation + inspiration conceptuelle + réimplémentation indépendante propre.
3. **Si réutilisation code envisagée :** créer une fiche composant (origine, hash, licence, usage, obligations, décision Rom).
4. **Soumettre à Rom :** décision Q9 licence APKarchy et arbitrage réutilisation code tiers.
5. **En cas de doute :** ne pas copier.

## 7. Mention de décision ouverte
- **Q9 (Rom) — licence APKarchy : ouverte.**
- **Aucune décision de licence APKarchy prise ou recommandée ici.** 
