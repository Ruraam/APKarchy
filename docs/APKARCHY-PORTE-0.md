# APKarchy — Porte 0

**Statut :** document de définition préparé à la demande de Rom le 2026-12-24.
**Base vérifiée :** `Ruraam/APKarchy`, branche `main` au commit
`1e7191cd071bd4094cbef145f53d538e7122274c`, README seul, aucun code, aucun
APK, aucune image.
**Portée de cette porte :** documentaire uniquement. Aucun code, aucun build,
aucune image, aucune installation, aucune fusion, aucun tag, aucune release,
aucun lot transmis à SubQ sans GO distinct de Rom.

## 1. Définition du produit

APKarchy est une application Android installable, sans root et sans flash,
qui héberge un environnement **Omarchy adapté à Arch Linux ARM64** dans un
noyau **User-Mode Linux (UML)**. Android reste le système hôte : keyguard,
appels, caméra, suspend, paiements et cycle de vie des processus lui
appartiennent. APKarchy possède son propre cycle de vie, son stockage et son
interface intégrée ; il ne dépend pas d'OmaLauncher.

Objectifs déclarés par le README :

- expérience de bureau Omarchy sur Android via un APK autonome ;
- userspace Arch Linux ARM64 adapté, exécuté sous UML ;
- disque invité Btrfs, sous-volumes et snapshots ;
- compatibilité ULPM et format d'applications LPK signé ;
- zram dans l'invité ;
- aucune fonctionnalité annoncée comme supportée avant un test dans
  l'environnement cible réel Android + UML.

### Ce qu'APKarchy n'est pas

- Pas un remplacement d'Android, pas une ROM, pas un flash, pas de root.
- Pas Omamobile-UML : ce projet-là vise le shell téléphone exact d'Omamobile
  dans DebAI-Launcher, en rôle launcher HOME. APKarchy vise le **bureau**
  Omarchy, en APK indépendant. Les deux partagent des preuves (Arch ARM,
  systemd, page invité), pas un périmètre.
- Pas DebAI : Debian reste le système de DebAI-Launcher/Direct ; APKarchy ne
  migre ni ne remplace les sessions PRoot/OpenCode quotidiennes de Rom, qui
  restent intactes et séparées.
- Pas un fork du noyau : APKarchy est un **consommateur** de Ruraam-UML, qui
  épingle un hash de release du noyau, conformément à la doctrine Ruraam-UML
  (pas d'arbre noyau vendoré, pas de dépendance inverse).
- Pas de PRoot dans le produit : UML uniquement, comme arrêté pour
  Omamobile-UML. Aucun raccourci façon Omdroid.

## 2. État des preuves au 2026-12-24

| Affirmation | État | Provenance |
| --- | --- | --- |
| Bubblewrap fonctionne sous UML | Prouvé hors APKarchy | Debian UML (README) |
| Namespaces Linux fonctionnent sous UML | Prouvé hors APKarchy | Debian UML (README) |
| FUSE fonctionne sous UML | Prouvé hors APKarchy | Debian UML (README) |
| Arch ARM + systemd démarrent dans le noyau UML K3-4 | **Non prouvé** | Qualification Omamobile-UML S1 arrêtée avant démarrage le 2026-12-24 (divergence d'identité du disque, enquête en cours) |
| Binaires Arch ARM (userspace 4 K) sur page invité 16 K | **Inconnu (risque R5)** | Premier critère d'arrêt S1, non évalué |
| Hyprland/Omarchy affichés depuis l'invité UML | Non prouvé | Chemin graphique non nommé dans le README ; debai-wl G2 câblé en code, première fenêtre réelle sur S24+ non encore prouvée |
| Btrfs, cgroup v2, SquashFS/squashfuse, zram dans l'invité | À valider | Listés comme exigences ULPM dans le README |
| ULPM de bout en bout (install, exécution isolée, update, retrait) | À valider | Aucun test dans l'environnement cible |
| APK, image Omarchy, cycle de vie Android | Inexistants | Dépôt = README seul |

Règle de lecture : une preuve Debian UML est une preuve voisine, jamais une
qualification APKarchy. Chaque ligne « à valider » exige un test runtime dans
l'environnement Android + UML + Arch réel, pas une option noyau cochée.

## 3. Architecture cible proposée

Les choix ci-dessous sont des **propositions de Muse** : les valider tels
quels vaut décision de Rom. Ils sont repris en section 8.

```text
Android 16 (hôte, Galaxy S24+ de référence)
└── APK APKarchy (aucun root, aucun HOME imposé au départ)
    ├── cycle de vie, stockage, UI intégrée, entrées tactiles/clavier
    ├── compositeur/transport d'affichage hôte
    └── processus noyau UML (Ruraam-UML épinglé par hash)
        └── Arch Linux ARM64 adapté Omarchy
            ├── systemd PID 1 (profil invité, unités adaptées)
            ├── Hyprland imbriqué (backend Wayland) + composants Omarchy
            ├── ULPM + LPK (bwrap, namespaces, SquashFS/squashfuse)
            └── disque invité (ext4 de référence, puis Btrfs mesuré)
```

Points d'architecture proposés :

1. **Affichage : debai-wl d'abord.** Hyprland en backend Wayland imbriqué,
   client plein écran de l'agent debai-wl, une fois la première fenêtre G2
   prouvée sur matériel dans DebAI Direct. Waypipe reste un témoin de
   comparaison, jamais une fondation ni un repli silencieux. X11/Termux:X11
   restent exclus sauf réouverture explicite par Rom. wayvnc n'est admissible
   qu'en spike jetable de visualisation, jamais dans le produit.
2. **ext4 d'abord, Btrfs ensuite.** La première image Arch de référence reste
   en ext4 (méthode déjà qualifiée côté Omamobile-UML : recette v2, caps
   newuidmap/newgidmap, gid, e2fsck) pour isoler les variables. Btrfs arrive
   en A/B mesuré contre cette base, pas comme point de départ.
3. **Noyau consommé, pas forké.** Toute exigence noyau nouvelle (Btrfs,
   zram, cgroup v2, SquashFS) se formule en demande à Ruraam-UML avec test
   runtime, et APKarchy épingle le hash qualifié.
4. **Un seul propriétaire du rollback.** Snapshots Btrfs et transactions
   ULPM (snapshot/journal) ne doivent pas se marcher dessus : le propriétaire
   et la frontière de responsabilité (système, `@home`, applications LPK) sont
   définis avant A4 ; leur implémentation détaillée peut attendre les
   résultats de A4/A5.

## 4. Questions bloquantes

Chaque question nomme la preuve qui la ferme. Aucune ne se ferme par
analogie avec Debian, PRoot ou un PC.

- **Q1 — Page invité 16 K (R5).** Les binaires Arch ARM critiques (systemd,
  pacman, glibc, bash, Hyprland, quickshell) se chargent-ils et tournent-ils
  sur la page invité 16 K du noyau K3-4 ? Preuve : le verdict matériel
  Omamobile-UML S1, réutilisé tel quel. Si un binaire critique échoue, la
  décision variante noyau 4 K / userspace reconstruit appartient à Rom,
  avant tout autre travail APKarchy.
- **Q2 — Graphique et entrées.** Hyprland imbriqué via debai-wl tient-il
  1080×2340 en rendu logiciel, avec tactile, clavier, rotation et
  redimensionnement, sans polling quand l'image est immobile ? Preuve :
  première fenêtre G2 d'abord, puis spike A3 mesuré (latence entrée→affichage,
  copies comptées sur tout le pipeline, acquittement des slots sous charge).
  Aucun FPS extrapolé depuis un débit brut.
- **Q3 — systemd sans DRM/seat.** Quelles unités Omarchy/Arch doivent être
  masquées ou adaptées (sddm, logind/seat, un seul gestionnaire réseau,
  resolved, oomd, unités dépendant des écarts noyau connus : PSI, FANOTIFY,
  AUDIT, CFS_BANDWIDTH, CGROUP_BPF) ? Preuve : boot jusqu'à la cible choisie,
  `systemctl --failed` et journal publiés, arrêt propre chronométré.
- **Q4 — Btrfs sous UML.** Le noyau épinglé expose-t-il Btrfs fonctionnel
  (création, sous-volumes `@`/`@home`/`@var`/`@ulpm`/`@snapshots`, snapshot,
  rollback, scrub, récupération après arrêt brutal) sur une image fichier
  hébergée par le stockage Android ? Quel est le coût réel du double COW
  (Btrfs sur f2fs/ext4 hôte) en écritures et en latence fsync, mesuré en A/B
  contre la base ext4, même charge, même appareil ? La mesure doit séparer
  quatre plans : (1) cohérence Btrfs dans l'invité UML ; (2) cohérence et
  persistance de l'image sur le stockage hôte Android ; (3) comportement
  après interruption du processus Android ; (4) intégrité après arrêt brutal
  puis redémarrage. Cela évite de confondre la récupération Btrfs avec celle
  du conteneur de stockage hôte. Preuve : spike A4 avec chiffres bruts ; un
  Btrfs plus lent sans bénéfice démontré ne passe pas.
- **Q5 — zram invité.** Le zram de l'invité apporte-t-il un gain mesurable
  alors que la mémoire invitée est déjà un processus Android soumis au LMK et
  au plafond RAM du runtime (4 Gio) ? Preuve : A/B avec/sans zram sous charge
  mémoire définie, RSS hôte et invité, événements LMK comptés. Sans gain
  démontré, zram sort du périmètre au lieu d'être promis.
- **Q6 — ULPM de bout en bout.** bwrap non privilégié, namespaces (user,
  mount, PID, net, IPC, UTS, cgroup), cgroup v2 et contrôleurs requis,
  SquashFS/squashfuse, FUSE, caps et setuid dans l'image : chaque opération
  passe-t-elle en runtime dans l'invité Arch, y compris installation,
  exécution isolée, mise à jour et retrait d'un LPK réel ? Preuve : matrice
  A5, une ligne par opération, résultat brut par ligne.
- **Q7 — Cycle de vie Android.** Comportement avec les réglages d'origine :
  phantom process killer, arrière-plan, suspend/reprise, drain écran éteint,
  service de premier plan, stockage applicatif, sauvegarde/restauration de
  l'APK, mise à jour de l'APK sans perdre le disque invité. Aucun réglage de
  l'appareil modifié sans accord de Rom ; toute dépendance à un réglage est
  documentée, pas cachée. Preuve : spike A7 mesuré sur le S24+.
- **Q8 — Ponts hôte-invité.** Périmètre v0 à nommer explicitement : réseau,
  audio/micro, presse-papiers, fichiers partagés, batterie, notifications.
  Ce qui n'est pas dans le périmètre est désactivé honnêtement dans
  l'interface, pas laissé en panne silencieuse.
- **Q9 — Licences et redistribution.** Licence d'Omarchy et de ses
  composants, marques Omarchy/Arch (le README dit déjà : projet indépendant,
  non affilié), source des paquets Arch ARM (miroirs, signatures pacman),
  droit de redistribuer une image préconstruite, licences des composants
  embarqués dans l'APK. Preuve : inventaire licence par composant avant toute
  publication d'image ou d'APK.
- **Q10 — Reproductibilité et mises à jour.** Construction d'image
  reproductible à provenance épinglée (miroir, date, liste de paquets,
  hashes, méthode d'extraction hors fake-root, caps/gid vérifiés), SHA-256
  de chaque artefact, canal de mise à jour de l'invité (pacman dans l'invité
  contre image remplacée), rollback en cas d'échec. Ne jamais mélanger des
  artefacts de recettes différentes ni présenter une reproductibilité
  ancienne comme preuve pour une nouvelle image.

## 5. Spikes séquencés

Un spike à la fois, Go/No-Go de Rom à chaque porte, aucun spike suivant
démarré sur la seule base d'un rapport non relu. L'ordre isole les variables :
d'abord ce qui peut tuer le projet, ensuite ce qui le rend désirable.

| Spike | Contenu | Entrée | Sortie / arrêt |
| --- | --- | --- | --- |
| **P0** | Cette porte 0 documentaire | README `1e7191c` | Décisions section 8 tranchées ou explicitement reportées |
| **A1** | Verdict R5 réutilisé | Qualification Omamobile-UML S1 relancée et close | Binaires Arch critiques OK sur 16 K, ou arrêt et décision 4 K de Rom. Verdict R5 positif limité aux binaires et opérations effectivement testés : il autorise A2, mais ne constitue pas une preuve de démarrage Arch + systemd. |
| **A2** | Arch + systemd minimal, ext4 | A1 vert | Boot mesuré sur S24+, unités en échec listées, arrêt propre, persistance après redémarrage |
| **A3** | Hyprland imbriqué via debai-wl | A2 vert **et** première fenêtre G2 prouvée dans DebAI Direct | Bureau affiché et utilisable au tactile/clavier, latence et copies mesurées |
| **A4** | Btrfs en A/B contre ext4 | A2 vert (A3 non requis) | Chiffres comparables ; Btrfs adopté, adapté ou abandonné sur preuve |
| **A5** | Matrice ULPM/LPK runtime | A2 vert, disque retenu en A4 | Chaque opération Q6 prouvée ou écart nommé avec correctif |
| **A6** | zram en A/B | A2 vert | Gain démontré ou retrait du périmètre |
| **A7** | APK et cycle de vie Android | A3 vert | Installation, arrière-plan, suspend, drain et mise à jour mesurés, réglages d'origine |

Dépendances externes assumées : A1 dépend d'Omamobile-UML, A3 dépend de
DebAI Direct G2. APKarchy ne crée pas de troisième front Arch/UML en
parallèle ; il consomme les verdicts des deux fronts existants. SubQ n'est
pas dispersé : aucun lot APKarchy tant que Rom n'a pas donné un GO nommant
le spike, ses artefacts et ses critères.

## 6. Critères Go/No-Go et seuils

- **GO P0 → A1** : décisions D1 à D4 (section 8) tranchées par Rom.
- **NO-GO immédiat** : binaire Arch critique incompatible 16 K sans décision
  4 K ; chemin graphique exigeant X11 ou un repli silencieux ; Btrfs ou zram
  imposés sans A/B ; exigence de root, de flash ou de PRoot dans le produit.
- **Seuils à fixer par Rom avant A3/A7** (proposés par SubQ/Muse, jamais
  fixés par eux) : temps de boot à froid et à chaud, latence
  entrée→affichage acceptable, fluidité minimale du bureau, drain écran
  éteint et en usage, RAM invitée, taille d'image et d'APK. Aucun seuil
  n'est inventé dans ce document.

## 7. Gardes permanentes

- Sessions PRoot/OpenCode quotidiennes, disque Debian du launcher et DebAI
  Direct/G2 intacts ; aucun réglage Android modifié sans accord de Rom.
- Aucune fusion, PR, tag, release, publication ou installation sans
  validation explicite de Rom nommant les artefacts (SHA-256) concernés.
- Tout document du projet est commité et poussé sur GitHub, dans la branche
  du lot en cours, dès sa production — jamais uniquement en local.
- Rapports honnêtes : tests réels, chiffres bruts, méthode écrite,
  limitations nommées ; déclaré, démontré, contrôlé à l'exécution et testé
  restent distingués, avec provenance (commit, image, noyau, appareil).
- Les idées hors périmètre (GPU Xclipse côté hôte, audio, caméra, rôle
  launcher HOME) vont en réserve documentée, pas dans le spike en cours.

## 8. Décisions demandées à Rom

Coller ou valider ce document tel quel vaut validation de D1 à D7.

- **D1** — Affichage : debai-wl comme seule fondation produit, Waypipe témoin,
  X11 exclu, wayvnc spike jetable seulement.
- **D2** — Disque : ext4 de référence d'abord, Btrfs adopté uniquement sur
  A/B mesuré (A4), malgré sa place dans le README.
- **D3** — Noyau : APKarchy consommateur de Ruraam-UML épinglé par hash,
  aucune exigence noyau traitée en fork local.
- **D4** — Séquence : aucun lot APKarchy avant les verdicts R5 (A1) et
  première fenêtre G2 (entrée A3) ; P0 reste documentaire.
- **D5** — Rollback : le propriétaire du rollback et la frontière de
  responsabilité entre Btrfs et ULPM sont définis avant A4 (snapshots Btrfs
  pour le système, transactions ULPM pour les LPK, ou l'inverse — à trancher
  explicitement). Leur implémentation détaillée peut attendre les résultats
  de A4/A5.
- **D6** — zram : exigence conditionnelle, retirée si l'A/B A6 ne démontre
  aucun gain.
- **D7** — Rôle Android : APK autonome sans rôle HOME au départ ; le rôle
  launcher, s'il vient, est une porte séparée après A7.
