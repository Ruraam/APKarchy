# Andromarchy — dossier de référence (APKarchy Porte 0)

## Objet
- **Mission :** `APKARCHY-DOC-ANDROMARCHY-001` (documentation uniquement).
- **Date :** 2026-12-24.
- **But :** capitaliser l'étude d'Andromarchy pour éviter de refaire le travail, sans importer son architecture dans APKarchy.

## Source analysée
- **URL :** https://github.com/lotfibennour/andromarchy
- **Référence effective (vérifiée sur clone local) :** `d970bc2ad23d0384bd02da82379a51a12455e8d3` (court : `d970bc2`), sujet : « First session: Flathub set up before the keyboard icon step, which can stop the script (empty app store on a new install) ».
- **Divergence de référence signalée :** une consigne précédente mentionnait `d970bc2` ; un rapport intermédiaire a cité par erreur `4f1aebd`. La référence retenue est **`d970bc2ad23d0384bd02da82379a51a12455e8d3`**, vérifiée par `git rev-parse HEAD` sur le clone analysé (`/tmp/opencode/andromarchy`, shallow clone). Toute citation ci-dessous se rapporte à ce hash sauf mention contraire.
- **Méthode :** inspection du code/docs du dépôt cloné en lecture seule. Aucun build, aucune exécution, aucun test sur appareil.

## Périmètre
- Ces documents sont une **référence de conception**. Ils ne constituent ni une preuve de fonctionnement sur APKarchy/S24+ Xclipse 940, ni une décision d'architecture, ni une autorisation de copie de code.
- Seuls les 6 fichiers de `docs/andromarchy/` sont produits par cette mission.

## Avertissements (garde-fous APKarchy)
- **Non-transfert d'architecture :** Andromarchy (processus Linux dans l'app Android, sans VM) ne remplace pas l'architecture APKarchy.
- **Non-transfert de tests/perf :** les validations rapportées par l'auteur Andromarchy (POCO Pad 2 Pro, Adreno 810, HyperOS/Android 16) ne sont **pas** transférables à APKarchy/S24+ Xclipse 940.
- **Présence de code/patch ≠ fonctionnement cible :** un patch ou un chemin de code observé [Code] n'est pas une preuve de fonctionnement sur la cible APKarchy.

## Contraintes APKarchy (non négociables, à recopier dans toute analyse)
1. Application Android autonome, sans root ni flash.
2. Omarchy adapté à Arch Linux ARM64.
3. Exécution sous UML avec Ruraam-UML épinglé par hash.
4. Btrfs exclusivement, sans ext4 ni solution de repli.
5. ULPM et LPK signés.
6. bwrap, namespaces, FUSE et isolation réelle à qualifier.
7. Aucune dépendance d'exécution à DebAI Direct ou OmaLauncher.
8. Cible matérielle de référence : Samsung Galaxy S24+ Xclipse 940.

### Périmètre Btrfs (clarification, sans arbitrage)
Distinguer explicitement trois niveaux :
- **Système de fichiers du guest UML** : FS vu par Linux dans la VM UML.
- **Disque virtuel APKarchy** : image/disque virtuel contenant le guest.
- **Stockage hôte Android** : stockage applicatif Android contenant les images/données APKarchy.

L'exigence « Btrfs exclusivement, sans ext4 ni solution de repli » s'applique au niveau **système de fichiers du guest UML** (décision existante). Le format/support du disque virtuel et les contraintes du stockage hôte Android sont des points dépendants de l'environnement Android/UML et restent **explicitement ouverts** tant qu'ils ne sont pas arbitrés par Rom. Aucune déduction d'architecture n'est prise ici.

## Contenu du dossier
| Fichier | Rôle |
|---|---|
| `README.md` | Index, portée, avertissements, contraintes. |
| `ANDROMARCHY-COMPARATIVE-STUDY.md` | Étude comparative domaine par domaine. |
| `OMARCHY-ADAPTATION-INVENTORY.md` | Inventaire séparant base pacman / ULPM-LPK / Btrfs snapshots. |
| `REUSE-MATRIX.md` | Matrice réutiliser/adapter/référence/rejeter. |
| `LICENSE-REUSE-NOTES.md` | Notes licence/réutilisation (sans choix de licence APKarchy). |
| `OPEN-QUESTIONS-PORTE0.md` | Questions ouvertes et arbitrages restant à Rom. |
