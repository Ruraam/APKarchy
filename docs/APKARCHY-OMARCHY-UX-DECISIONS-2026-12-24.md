# APKarchy — décisions produit et suivi d’intégration Omarchy

Date : 2026-12-24  
Dépôt : [Ruraam/APKarchy](https://github.com/Ruraam/APKarchy)  
Branche de travail : `feat/omarchy-463-arm64-rootfs`  
PR de suivi : [#1 — Integrate official Omarchy 4.6.3 ARM64 into APKarchy rootfs](https://github.com/Ruraam/APKarchy/pull/1)

Ce document consigne les décisions exprimées dans la conversation et l’état technique connu à cette date. Il sert de référence de continuité ; il ne signifie pas que les fonctionnalités décrites sont déjà implémentées.

## 1. Cible produit

APKarchy est une application Android autonome qui exécute un système Arch Linux ARM64 sous UML natif Android, sans root, sans PRoot et sans flash.

La cible logicielle est **Omarchy tel quel**, et non un bureau Android qui en reprendrait seulement l’apparence. L’intégration vise les composants et l’expérience Omarchy officiels compatibles ARM64, dont Hyprland et les outils de session fournis par la version retenue.

Contraintes établies :

- L’image invitée est une image Arch Linux ARM64 au format Btrfs.
- L’image est téléchargée au premier lancement et conservée dans le stockage privé de l’application ; elle n’est pas embarquée dans l’APK.
- Le kernel UML et le rootfs sont distribués séparément via les Releases.
- APKarchy conserve son init UML, son cycle de vie Android et son mécanisme Btrfs.
- Le terminal invité reste un outil de diagnostic secondaire, pas l’écran principal du produit.
- Ne pas réintroduire les anciens artefacts documentaires ou techniques déclarés obsolètes.

## 2. Intégration Omarchy ARM64

La branche `feat/omarchy-463-arm64-rootfs` porte l’intégration de la version officielle Omarchy 4.6.3 ARM64 dans le rootfs généré par CI.

Références épinglées :

- Omarchy : tag `v4.6.3`, commit `470ba00c2fc246eaa5903863d9a81c48225687e1`.
- Dépôt `omarchy-pkgs` pour le trousseau : commit `20495e57bd9b6cbd6a5121cb0d2dea2bc9a49271`.
- Dépôt de paquets stable ARM64 : `https://pkgs.omarchy.org/stable/aarch64`.
- La liste de paquets doit provenir de l’outil officiel `omarchy-pkg-defaults aarch64`, et non d’une liste locale figée.
- Les modèles pacman utilisés sont ceux de la distribution Omarchy officielle pour `aarch64`.

Le script `scripts/install-omarchy-guest.sh` est appelé par `scripts/build-arch-guest.sh` après extraction du rootfs et avant la génération de l’image finale. Il vérifie les sources épinglées, prépare le trousseau, configure pacman ARM64, installe Omarchy et les paquets par défaut officiels, vérifie des paquets essentiels et inscrit la provenance dans le rootfs.

Le script ne doit pas créer de compte utilisateur, démarrer une session graphique ou modifier la cible systemd par défaut à ce stade. Ces opérations relèvent des étapes ultérieures de provisionnement et de qualification graphique.

Le workflow `.github/workflows/build-arch-guest.yml` utilise un runner ARM64 natif `ubuntu-24.04-arm`.

### 2.1 État CI connu

Le workflow de build lancé sur le commit `13eb74a0ab80a9a9ef49d1b208f11bb272c469d4` (run GitHub Actions `51672821148`) a échoué pendant la transaction pacman.

Cause précise dans les logs :

```
error: failed to commit transaction (conflicting files)
omarchy-keyring: /usr/share/pacman/keyrings/omarchy-revoked exists in filesystem
omarchy-keyring: /usr/share/pacman/keyrings/omarchy-trusted exists in filesystem
omarchy-keyring: /usr/share/pacman/keyrings/omarchy.gpg exists in filesystem
```

Le script a préinstallé manuellement les fichiers du trousseau Omarchy, puis le paquet `omarchy-keyring` a tenté de fournir les mêmes chemins. Il faut corriger cette collision en choisissant une seule source de propriété des fichiers (le paquet officiel ou une installation manuelle compatible avec pacman), puis relancer le build ARM64.

**État : image Omarchy non validée et non publiée.** Ne pas mettre à jour les références de Release / SHA-256 de l’APK avant un build réussi et la publication de la nouvelle image.

## 3. Parcours utilisateur — premier lancement

Quand APKarchy ne trouve aucune image invitée installée et validée, il affiche un écran d’accueil orienté installation.

Le parcours attendu :

1. Afficher l’écran d’installation et un bouton de téléchargement.
2. Au clic, télécharger l’image depuis la Release configurée.
3. Afficher des étapes distinctes et un état de progression intelligible :
   - téléchargement : quantité reçue, taille totale si connue et débit ;
   - vérification SHA-256 ;
   - décompression GZIP ;
   - validation du superbloc / format Btrfs ;
   - installation atomique dans le stockage privé APKarchy ;
   - préparation / prévol UML.
4. N’afficher le bouton **« Démarrer Omarchy »** qu’après validation complète et installation de l’image.
5. Afficher des notifications Android pendant les opérations longues.
6. Si l’opération est interrompue, reprendre proprement ou repartir d’un état propre : aucun fichier partiel ne doit être considéré comme une image installée valide.

Les phases doivent être exposées à l’interface et à la notification à partir d’un état persistant fiable. Une progression ne doit pas annoncer une précision qui n’est pas mesurée ; les phases courtes ou dont le dénominateur est inconnu peuvent être indiquées comme étapes ou progression indéterminée.

## 4. Parcours utilisateur — lancements suivants

Quand une image existe déjà, que son SHA-256 correspond à la version attendue et que sa structure Btrfs est valide :

- le lancement de l’application depuis son raccourci Android doit démarrer directement UML et Omarchy ;
- l’utilisateur ne doit pas repasser par l’écran d’installation ;
- l’interface principale ne doit pas être un terminal ;
- si le système est déjà actif, APKarchy doit éviter de lancer une seconde instance UML.

Le contrôle de validité de l’image doit rester distinct du contrôle de disponibilité du système invité et de la disponibilité de la session graphique.

## 5. Notification Android et arrêt

### 5.1 Pendant l’exécution

Une notification Android persistante accompagne le service UML pendant que le système invité est actif. Elle doit refléter l’état réel du processus, et non simplement le fait que l’utilisateur a appuyé sur Démarrer.

La notification doit proposer une petite action directe :

**« Arrêter »**

Cette action est accessible depuis la notification, sans devoir rouvrir l’interface APKarchy.

### 5.2 Action Arrêter

Lorsque l’utilisateur appuie sur **« Arrêter »** :

1. transmettre une demande d’arrêt au service UML ;
2. arrêter proprement le système invité et le processus UML selon le mécanisme de terminaison APKarchy ;
3. mettre à jour l’état persistant Android ;
4. retirer la notification persistante une fois l’arrêt confirmé ;
5. éviter de laisser un état « en cours » ou un processus orphelin.

### 5.3 Arrêt externe ou crash

Si le processus UML se termine ou plante, le service doit constater la fin réelle, mettre à jour l’état et retirer la notification persistante. La notification ne doit pas rester affichée après la fin du système.

La notification et son action doivent être gérées par le service Android, avec un identifiant stable et une mise à jour cohérente de son cycle de vie.

## 6. Sémantique des états — ne pas confondre système et session graphique

Le marqueur actuel `APKARCHY_GUEST_READY` indique que le système invité a atteint son état de disponibilité défini (init / Btrfs / systemd selon le protocole actuel). Il **ne prouve pas** que la session graphique Omarchy ou Hyprland est lancée.

Un marqueur distinct doit être introduit :

`APKARCHY_OMARCHY_SESSION_READY`

Il ne peut être émis qu’après le démarrage effectif et la vérification de la session Omarchy.

Conséquences :

- Ne jamais afficher **« Omarchy démarré »** au seul motif que `APKARCHY_GUEST_READY` est présent.
- La notification exacte **« Omarchy démarré »** est réservée à l’état de session Omarchy réellement prête.
- Avant la disponibilité graphique, employer un libellé honnête tel que **« Système invité prêt »** ou **« Omarchy démarre »**, selon l’état effectivement observé.
- L’arrêt ou le crash doit invalider l’état de session et supprimer la notification persistante.

## 7. Gates techniques et périmètre actuel

Le parcours d’installation, le démarrage UML et le cycle de vie de notification peuvent être préparés indépendamment de l’ouverture d’une session graphique.

En revanche, **aucun lancement graphique réel ne doit être activé avant la qualification du transport Android/Wayland (G2)**.

Séquence de validation conservée :

1. R5/A1 : compatibilité réelle Arch ARM64 / UML et pages mémoire 16 KiB.
2. A2 : robustesse Arch et systemd sur Btrfs.
3. G2 : première fenêtre graphique réelle sur le S24+ et qualification du transport Android/Wayland.
4. A3 : intégration et lancement effectif Omarchy / Hyprland.
5. Qualification GPU via Ruraam-Xclipse.
6. A4 : robustesse Btrfs.
7. A5 : ULPM / LPK.

DebAI-WL est un candidat de transport Wayland Android, pas encore qualifié dans UML. Ruraam-Xclipse est un candidat pour l’accélération GPU Xclipse 940, pas encore qualifié depuis le guest UML. DebAI-Direct reste un chantier distinct en pause.

Le marqueur `APKARCHY_OMARCHY_SESSION_READY` peut être prévu dans le protocole, mais ne doit pas être simulé ni déclenché tant que la session graphique réelle n’est pas possible et vérifiée.

## 8. État de l’application Android existante

À la date de rédaction, l’application dispose d’une activité Java minimale avec les actions Démarrer / Arrêter / Rafraîchir / Copier log / Terminal invité.

Le service `UmlService` est un service Android foreground qui démarre UML et appelle actuellement `ensureGuestImage()` depuis le chemin de démarrage. Cette méthode télécharge, vérifie le SHA-256, décompresse GZIP, valide Btrfs et installe l’image si elle n’existe pas.

Le travail UX demandé implique de séparer clairement :

- installation / téléchargement de l’image ;
- démarrage et supervision du système invité ;
- état de disponibilité de la session graphique.

L’implémentation actuelle n’expose pas encore les phases d’installation à l’interface, ne propose pas encore le parcours premier lancement décrit ici et n’implémente pas encore l’action d’arrêt depuis la notification telle que spécifiée dans ce document.

Les références de Release actuellement inscrites dans `app/build.gradle.kts` correspondent à l’image antérieure sans Omarchy ; elles ne doivent pas être considérées comme la Release Omarchy finale.

## 9. Ordre de travail retenu

1. Corriger le conflit de fichiers `omarchy-keyring` dans le script d’intégration.
2. Relancer le workflow ARM64 et obtenir un build complet réussi.
3. Publier la nouvelle image Btrfs Omarchy dans une Release immuable, avec SHA-256 vérifié.
4. Mettre à jour les références Release et SHA-256 côté APK uniquement après publication validée.
5. Concevoir puis implémenter le parcours premier lancement et la fenêtre tactile Quickshell/Qt 6 de sélection des applications optionnelles, avec installation en tâche de fond, progression et journal ; conserver la gestion ultérieure des paquets dans les outils natifs Omarchy.
6. Implémenter le démarrage direct aux lancements suivants, sans double instance.
7. Implémenter la notification persistante et son action **« Arrêter »**, avec retrait à l’arrêt confirmé ou au crash.
8. Respecter les gates G2/A3 avant de lancer réellement la session graphique ; n’annoncer **« Omarchy démarré »** qu’après `APKARCHY_OMARCHY_SESSION_READY`.

## 10. Règle de traçabilité

Ce document est un relevé des décisions et de l’état connu, pas un rapport de tests réussi. Toute étape technique terminée doit être vérifiée, puis sauvegardée par un commit Git sur la branche concernée et poussée vers GitHub, sauf consigne contraire explicite. Les validations matérielles sur le S24+ doivent être distinguées des validations CI et des validations réalisées uniquement par inspection de code.

## 11. Sélection des applications volumineuses

### 11.1 Objectif produit

Le poids de certaines applications Omarchy ne doit pas conduire à les supprimer arbitrairement ni à imposer leur installation à tous les utilisateurs. APKarchy doit proposer un choix explicite pour les applications volumineuses qui ne sont pas nécessaires au fonctionnement du bureau.

L’objectif est de réduire la taille de l’image de base et le téléchargement initial, tout en préservant l’expérience Omarchy et en laissant chaque utilisateur installer les logiciels dont il a besoin.

### 11.2 Catégories

Le catalogue de sélection est organisé en trois catégories :

- **Essentiel** : composants requis par le système, Omarchy, le fonctionnement UML ou la session graphique. Ils sont toujours présents et ne sont jamais désélectionnables.
- **Optionnel** : applications utilisateur volumineuses. Elles sont absentes de l’image de base et proposées à l’installation selon le choix de l’utilisateur.
- **Avancé** : outils spécialisés (développement, conteneurs ou autres usages experts), installables à la demande et clairement identifiés.

`mise` est explicitement classé **Essentiel** pour APKarchy : il doit rester installé, notamment parce qu’il sert aux environnements de développement, aux outils et aux agents IA. Il ne doit jamais apparaître comme option désinstallable dans ce menu.

### 11.3 Interface graphique tactile et parcours

La sélection des applications optionnelles est présentée au tout premier démarrage graphique réel d’Omarchy, dans une fenêtre centrale intégrée au thème Omarchy. Elle ne doit pas être affichée pendant une phase où le transport graphique Android/Wayland ou la session Omarchy ne sont pas encore opérationnels.

**Technologie privilégiée : Quickshell / Qt 6.** La fenêtre doit être légère, cohérente avec le thème Omarchy et utilisable au tactile. Rofi ou Wofi restent des solutions de repli possibles, mais sont moins adaptées à ce parcours mobile.

La fenêtre présente les applications optionnelles sous forme de lignes ou cartes tactiles avec cases à cocher. Pour chaque entrée, elle indique :

- le nom et la fonction de l’application ;
- sa catégorie ;
- une estimation de l’espace ou du téléchargement supplémentaire requis, lorsque cette donnée est disponible ;
- son état sélectionné ou non.

Le bouton principal est **« Installer la sélection »**. Les composants essentiels restent installés et ne peuvent pas être décochés. `mise` reste obligatoire et ne figure jamais parmi les options désinstallables.

Après validation, un script lance l’installation en tâche de fond sans bloquer l’interface. Il utilise pacman pour les paquets des dépôts officiels et yay pour les paquets AUR, lorsque ces derniers sont proposés et que le mécanisme AUR est disponible dans l’environnement Omarchy.

L’interface expose une progression lisible, l’étape en cours, les résultats et les erreurs, avec accès au journal détaillé. La progression doit provenir de l’état réel du processus et des opérations observées ; elle ne doit pas afficher un pourcentage artificiellement précis lorsque pacman/yay ne fournit pas de dénominateur fiable.

La fermeture de la fenêtre ne doit pas interrompre l’installation. L’opération continue en arrière-plan et son état doit pouvoir être retrouvé en rouvrant l’interface ou en consultant les notifications / le journal prévus à cet effet.

Les sélections initiales peuvent être conservées comme préférences APKarchy, mais **APKarchy ne doit pas créer un gestionnaire permanent de paquets concurrent** : Omarchy fournit déjà ses propres menus et mécanismes de gestion des applications, des paquets et des applications web. Après le premier choix, l’utilisateur gère ses installations et suppressions avec les outils natifs Omarchy/Arch, notamment pacman et yay.

Les tailles affichées sont des estimations issues des métadonnées des dépôts, pas des garanties de taille finale.

### 11.4 Architecture et intégrité des paquets

Pour que ce choix réduise réellement le téléchargement initial, les applications optionnelles ne doivent pas être préinstallées dans l’image de base. Elles sont installées après le déploiement du rootfs, depuis les dépôts officiels Omarchy/Arch ARM64 avec pacman, ou depuis AUR avec yay lorsque cela est explicitement prévu au catalogue et disponible dans l’environnement.

Le catalogue doit être défini par une liste explicite et versionnée de groupes de paquets. Il ne doit pas être construit à partir d’une suppression automatique des plus gros fichiers ou d’une simple règle de taille.

Garde-fous obligatoires :

- ne jamais retirer un composant essentiel ou une dépendance requise par Omarchy ;
- ne jamais supprimer manuellement des fichiers appartenant à des paquets ;
- utiliser les outils natifs Omarchy/Arch : pacman pour les dépôts officiels et yay pour les paquets AUR ;
- vérifier les dépendances partagées avant toute désinstallation et ne retirer que les dépendances devenues réellement inutiles ;
- ne pas modifier la liste officielle des paquets essentiels sans justification et validation ;
- conserver les choix de l’utilisateur lors des mises à jour, sans réinstaller silencieusement les applications refusées.

### 11.5 Candidats issus de l’audit

Les applications suivantes sont des candidates à examiner pour le catalogue optionnel, sous réserve de confirmer leur statut dans la liste officielle Omarchy ARM64 et leurs dépendances :

- Google Chrome ;
- Obsidian ;
- Docker et ses composants associés, si leur usage n’est pas requis par le profil de base.

Cette liste est indicative et ne constitue pas encore une autorisation de retirer ces paquets du build. Chaque candidat doit faire l’objet d’une vérification de dépendances, de fonction et de cohérence avec l’expérience Omarchy avant d’être classé.

La présence de fichiers volumineux (bibliothèques Qt/WebEngine, LLVM, WebKit, Node.js, firmware, polices, etc.) ne suffit pas à en faire des options : ils peuvent être des dépendances partagées ou des composants nécessaires.

### 11.6 État

**Décision produit validée ; implémentation non commencée.** Le catalogue de paquets et la fenêtre tactile Quickshell/Qt 6 avec son exécuteur en arrière-plan devront être réalisés dans un lot technique ultérieur. La gestion quotidienne des paquets reste celle d’Omarchy. Cette décision documentaire n’autorise pas à supprimer immédiatement des paquets du rootfs actuel, à démarrer une session graphique avant les gates, ni à modifier les gates G2/A3.