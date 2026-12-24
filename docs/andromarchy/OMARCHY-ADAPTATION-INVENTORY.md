# Inventaire d'adaptation Omarchy/Arch — séparation des responsabilités

Source : Andromarchy `d970bc2ad23d0384bd02da82379a51a12455e8d3`. Analyse documentaire/code uniquement.

> **Contrainte APKarchy :** ne pas confondre base pacman, apps ULPM/LPK, et snapshots Btrfs. Aucune décision d'architecture APKarchy n'est prise ici ; D5 (arbitrage rollback) reste ouverte et relève de Rom.

## A. Gestion de la base Arch/Omarchy par pacman (Andromarchy)

**Nature [Code] :** la rootfs Arch/Omarchy est mutable et gérée par `pacman` réel dans l'environnement Andromarchy (userspace Android, pas UML).

### Mécanismes observés (protection de base mutable)

| Mécanisme | Fichiers/symboles | Rôle observé [Code] | Classification |
|---|---|---|---|
| Save pré-transaction | [`native/00-andromarchy-protect-save.hook`](https://github.com/lotfibennour/andromarchy/blob/d970bc2ad23d0384bd02da82379a51a12455e8d3/native/00-andromarchy-protect-save.hook) → `Exec = /usr/local/bin/andromarchy-protect save -q` | Enregistre l'état courant des fichiers protégés avant Install/Upgrade/Remove (`*`). | Protection base (pré) |
| Check/restore post-transaction | [`native/zz-andromarchy-protect.hook`](https://github.com/lotfibennour/andromarchy/blob/d970bc2ad23d0384bd02da82379a51a12455e8d3/native/zz-andromarchy-protect.hook) → `andromarchy-protect check` | Après transaction, restaure les fichiers protégés remplacés/supprimés ; vérifie dépendances ELF (`readelf -d`) ; avertit via `notify-send` ; n'échoue pas la transaction. | Protection base (post) |
| Logique protect | [`native/andromarchy-protect.py`](https://github.com/lotfibennour/andromarchy/blob/d970bc2ad23d0384bd02da82379a51a12455e8d3/native/andromarchy-protect.py) (`save`, `check`, `restore`, `keep_llvm`, `protected_paths`) | Protège PATHS (Mesa KGSL, EGL/GLX/GBM/gallium/Turnip/VA bridge, Hyprland/aquamarine, fakechroot) + listes `/opt/lotfix/protect/*.list` ; store `/opt/lotfix/protect/store`, manifest `/opt/lotfix/protect/manifest`. | Protection base (chirurgicale, fichiers) |
| Keep LLVM pré-upgrade | [`native/00-andromarchy-keep-llvm.hook`](https://github.com/lotfibennour/andromarchy/blob/d970bc2ad23d0384bd02da82379a51a12455e8d3/native/00-andromarchy-keep-llvm.hook) + [`native/andromarchy-keep-llvm.sh`](https://github.com/lotfibennour/andromarchy/blob/d970bc2ad23d0384bd02da82379a51a12455e8d3/native/andromarchy-keep-llvm.sh) | Avant upgrade/remove `llvm-libs`, copie la libLLVM requise par gallium dans `/opt/lotfix/lib` et écrit marqueur `.restore`. | Protection base (dépendance binaire) |
| Relink LLVM post-transaction | `andromarchy-protect.py:keep_llvm()` | Si libLLVM supprimée, recrée lien vers copie conservée. | Protection base (post) |
| Pin/ignore paquets | [`native/setup-rootfs.sh`](https://github.com/lotfibennour/andromarchy/blob/d970bc2ad23d0384bd02da82379a51a12455e8d3/native/setup-rootfs.sh) | `IgnorePkg = mesa vulkan-freedreno vulkan-mesa-layers vulkan-mesa-implicit-layers`; `NoExtract = usr/bin/ldconfig usr/bin/sln`. | Protection base (pacman config) |
| Ajustements pacman Android | [`native/setup-rootfs.sh`](https://github.com/lotfibennour/andromarchy/blob/d970bc2ad23d0384bd02da82379a51a12455e8d3/native/setup-rootfs.sh) | `DisableSandbox`; `CheckSpace` commenté (setmntent bypass fakechroot). | Adaptation environnement base |
| Repatch glibc | [`native/lotfix-glibc.hook`](https://github.com/lotfibennour/andromarchy/blob/d970bc2ad23d0384bd02da82379a51a12455e8d3/native/lotfix-glibc.hook) (présent, [À vérifier] détail complet), [`native/lotfix-abs-needed.hook`](https://github.com/lotfibennour/andromarchy/blob/d970bc2ad23d0384bd02da82379a51a12455e8d3/native/lotfix-abs-needed.hook) | Maintien de la glibc/ELF patchés compatibles Android. | Protection base (runtime) |
| Adaptation Omarchy | [`omarchy/install-omarchy-android.sh`](https://github.com/lotfibennour/andromarchy/blob/d970bc2ad23d0384bd02da82379a51a12455e8d3/omarchy/install-omarchy-android.sh), [`omarchy/omarchy-android-patches.sh`](https://github.com/lotfibennour/andromarchy/blob/d970bc2ad23d0384bd02da82379a51a12455e8d3/omarchy/omarchy-android-patches.sh) | Shims `systemd-cat/uwsm-app/systemd-run`, config Hyprland, clavier/squeekboard, locale/machine-id/DNS, post-update hook `omarchy-android-patches`. | Adaptation base utilisateur/espace système |

### Ce que ces mécanismes sont (et ne sont pas)
- [Code] Ce sont des **mécanismes de protection de la base mutable** face à des transactions pacman.
- [Code] Ils **ne** créent pas d'instantané filesystem cohérent ; ils restaurent des fichiers ciblés.
- [Code] Ils **ne** fournissent pas d'isolation d'application, ni de signature de paquet applicatif ULPM.
- **À ne pas transposer automatiquement à ULPM.**

## B. Gestion des applications isolées par ULPM/LPK (APKarchy — exigence)

**État Andromarchy [Code/Doc] :** aucun ULPM/LPK. Flatpak existe mais sans isolation réelle.
- [Code] [`native/bwrap-flatpak.py`](https://github.com/lotfibennour/andromarchy/blob/d970bc2ad23d0384bd02da82379a51a12455e8d3/native/bwrap-flatpak.py) : bwrap factice, arbre de symlinks, exécution via fakechroot ; « No isolation either way ».
- [Doc] README : « Flatpak apps are not isolated from each other ».
- [Code] [`native/android-compat.c`](https://github.com/lotfibennour/andromarchy/blob/d970bc2ad23d0384bd02da82379a51a12455e8d3/native/android-compat.c) : sandboxes navigateur désactivées (`--no-sandbox`, `MOZ_DISABLE_*_SANDBOX`, `ELECTRON_DISABLE_SANDBOX`, `WEBKIT_DISABLE_SANDBOX_THIS_IS_DANGEROUS`).

**Exigence APKarchy (fixée) :** ULPM et LPK signés ; bwrap, namespaces, FUSE et isolation réelle à qualifier.

**Règle documentaire :**
- ULPM/LPK = plan **applications isolées** (distribution, signature, vérification, installation, montage/exécution, confinement).
- Les hooks pacman Andromarchy (`andromarchy-protect*`, keep-llvm) relèvent du plan **base** et ne doivent pas être utilisés comme mécanisme d'intégrité/isolation ULPM.
- Toute analogie doit être formulée comme « inspiration possible sur la détection de dérive de base », sous réserve de compatibilité Btrfs/UML/LPK.

## C. Snapshots et rollback Btrfs (APKarchy — exigence)

**État Andromarchy [Code] :** aucun mécanisme Btrfs/snapper/snapshot observé (`rg` sur `native build omarchy apk` : aucune occurrence btrfs/snapshot ; seule mention `snapper` dans une liste de paquets exclus `install-omarchy-android.sh`).

**Exigence APKarchy (fixée, portée à préciser) :** Btrfs exclusivement, sans ext4 ni solution de repli.

**Périmètre à distinguer explicitement (non arbitré au-delà de l'existant) :**
- **Système de fichiers du guest UML** : FS Linux dans la VM UML. C'est le niveau visé par l'exigence Btrfs exclusivement (décision existante).
- **Disque virtuel APKarchy** : image/conteneur bloc supportant le guest (format, provisionnement, emplacement). Niveau non arbitré ici.
- **Stockage hôte Android** : espace applicatif Android qui contient les images/données (contraintes FS Android/sandbox OEM). Niveau non arbitré ici.

Les snapshots/rollback sont une capacité attendue de la stratégie Btrfs du **guest/base**, mais leur design précis (subvolumes, points, rollback, interaction disque virtuel/hôte) reste à arbitrer par Rom — **D5 ouverte**.

**Règle documentaire :**
- Les hooks protect Andromarchy ne sont **pas** des snapshots.
- Un futur design APKarchy peut documenter des snapshots Btrfs de base ; ce n'est pas une décision prise par cette étude.
- Ne pas déduire du choix Btrfs guest une contrainte déjà décidée sur le format du disque virtuel ou sur le FS hôte Android.

## Responsabilités possibles et risques de double rollback

> Documentation de risques uniquement. Pas de décision d'architecture.

| Domaine | Responsabilité possible (à arbitrer) | Risque de double/mauvais rollback | Impact potentiel |
|---|---|---|---|
| Snapshot Btrfs (base) | Restaurer un état cohérent de sous-volume base (OS/paquets/config système). | Rollback Btrfs après restore chirurgical pacman-hook : l'état restauré fichier par fichier peut être écrasé ou contredire le snapshot. | Base incohérente (binaires/libs/config non alignés). |
| Hook protect pacman (base) | Détecter/remettre des artefacts critiques de base après transaction pacman. | Manifest/store protect sauvegardé sur un état A, rollback Btrfs vers état B : le protect peut réinjecter des fichiers d'A dans B. | Mélange de versions (ex. Mesa/Hyprland/libLLVM) ; démarrage cassé. |
| Keep-LLVM (base) | Conserver temporairement une ABI LLVM pour Mesa gallium. | Rollback Btrfs restaure libLLVM mais laisse/omet lien `.restore`/copie `/opt/lotfix/lib` selon sous-volume. | Lien cassé ou mauvaise libLLVM chargée. |
| ULPM/LPK (apps) | Gérer apps signées isolées, métadonnées, clés, montages. | Rollback base Btrfs sans rollback d'état ULPM (ou inverse) : versions base/apps/métadonnées désynchronisées. | App non lançable, confiance/signature incohérente, dépendances manquantes. |
| État runtime (services/VM) | Gérer l'état vivant UML/services. | Restauration FS sans coordination avec état VM/processus. | Processus tournant sur ancien binaire, caches invalides. |

## Questions d'arbitrage (Rom / Porte 0, D5 ouverte)
1. Quelle est la source de vérité pour un rollback base : snapshot Btrfs uniquement, ou snapshot + garde-fou pacman ciblé ?
2. Un hook protect est-il autorisé en phase transitoire post-install pacman, et sous quelles conditions d'idempotence ?
3. ULPM/LPK a-t-il son propre mécanisme de rollback/versionnage, indépendant de Btrfs base ?
4. Ordre de récupération après échec : Btrfs base ? puis ULPM ? puis état utilisateur ?
5. Comment le store/manifest de protection (si conservé) est-il versionné par rapport aux sous-volumes Btrfs ?
6. Quels artefacts (noyau/UML/Ruraam-UML hashé, Mesa/display stack, clés LPK) sont protégés par mécanisme immuable vs transactionnel ?

## Conclusion d'inventaire
- Andromarchy fournit un **exemple concret de protection de base pacman** en environnement mutable contraint [Code].
- APKarchy doit conserver la séparation : **pacman/base ≠ ULPM/LPK ≠ Btrfs snapshots**.
- Les mécanismes Andromarchy sont au mieux des références à réévaluer, jamais des décisions APKarchy. 
