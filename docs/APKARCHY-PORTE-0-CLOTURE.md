# APKarchy — Clôture de la Porte 0

**Date :** 24 décembre 2026  
**Dépôt :** `Ruraam/APKarchy`  
**Branche :** `docs/apkarchy-porte-0`  
**Nature :** clôture des décisions de cadrage ; aucune qualification graphique implicite.

## 1. Objet et verdict

La Porte 0 fixe le produit, ses invariants et l'architecture cible d'APKarchy.

APKarchy est une application Android autonome qui exécute Arch Linux ARM64 sous User-Mode Linux (UML), sans root, sans flash et sans PRoot.

**La cible produit est Omarchy tel quel.** Il ne s'agit pas de créer un bureau Android inspiré d'Omarchy ni de remplacer Omarchy par un environnement simplifié. Les contraintes propres à l'hôte Android et au matériel virtuel doivent être traitées dans les couches d'intégration d'APKarchy, sans dénaturer l'environnement Omarchy.

**Verdict : Porte 0 clôturée sur le cadrage et les décisions d'architecture.** Cette clôture ne valide pas les portes techniques qui restent à franchir.

## 2. Décisions acquises

### D1 — Runtime indépendant

- Arch Linux ARM64 s'exécute dans UML natif Android.
- APKarchy conserve son propre cycle de vie, son stockage et son interface.
- Aucun root, flash ou PRoot dans le produit.
- APKarchy ne dépend pas du runtime de DebAI-Direct.
- Le noyau UML est consommé depuis une release épinglée et qualifiée ; APKarchy n'entretient pas un fork noyau implicite.

### D2 — Btrfs exclusivement

- Le disque invité est Btrfs.
- Aucun fallback ext4.
- Aucun démarrage de référence en ext4 suivi d'une migration obligatoire.
- Une incompatibilité ou une corruption Btrfs entraîne un arrêt explicite et un diagnostic ; elle ne déclenche pas de conversion silencieuse vers un autre système de fichiers.

### D3 — Omarchy tel quel

L'objectif est de retrouver l'environnement Omarchy complet dans le guest Arch ARM64 : Hyprland, Waybar, outils, raccourcis, thèmes, configuration et expérience de bureau.

Les éventuelles adaptations nécessaires au contexte UML/Android doivent être limitées à l'intégration hôte-invité et documentées. Elles ne doivent pas servir de prétexte à substituer un autre bureau ou à réduire arbitrairement Omarchy.

### D4 — DebAI-WL comme base graphique candidate

DebAI-WL est un composant existant de l'écosystème Ruraam à examiner pour l'affichage Wayland côté Android.

Son réemploi dans APKarchy doit être vérifié à partir de son implémentation réelle. Il n'est pas déclaré compatible avec UML tant qu'un test d'intégration ne l'a pas démontré.

### D5 — Ruraam-Xclipse comme piste GPU

Ruraam-Xclipse est la pile de référence à étudier pour exploiter le GPU Xclipse 940 du Samsung S24+.

La présence de Mesa, Zink ou RADV côté Android ne prouve pas que les applications du guest UML peuvent utiliser l'accélération matérielle. Le transport des commandes graphiques, des surfaces et la synchronisation doivent être qualifiés de bout en bout.

### D6 — Projets indépendants

- **APKarchy :** Arch Linux ARM64 sous UML et environnement Omarchy.
- **DebAI-WL :** infrastructure Wayland Android candidate à la réutilisation.
- **Ruraam-Xclipse :** pile graphique matérielle côté hôte.
- **DebAI-Direct :** projet distinct, actuellement en pause.

APKarchy peut réutiliser des composants après audit de leur portabilité, mais ne doit pas dépendre de la reprise de DebAI-Direct ni fusionner les runtimes.

### D7 — Le terminal n'est pas le produit

Le terminal interactif Android expérimenté dans le prototype APKarchy n'est pas un objectif produit central. Son prototype PTY peut être conservé comme outil de diagnostic ou être mis en pause.

Le défaut d'accès Android à `/dev/pts/4` (`EACCES`) concerne ce mécanisme de console ; il ne remet pas en cause le démarrage du guest Arch sous UML. Aucun travail supplémentaire sur un terminal autonome ne doit retarder la trajectoire graphique Omarchy.

## 3. État des preuves techniques

### Démontré sur Samsung S24+ (SM-S926B)

- L'APK APKarchy démarre le runtime UML natif ARM64.
- Le guest Arch Linux ARM64 démarre.
- Le système racine Btrfs est monté en lecture-écriture.
- systemd fonctionne comme PID 1.
- Quatre CPU invités sont démarrés.
- La mémoire invitée configurée à 512 Mio est visible par le guest.
- Le mode seccomp UML est actif.
- Le guest reste actif lorsque l'application passe en arrière-plan pendant le test rapporté.
- Un arrêt ordonné a déjà abouti : systemd a arrêté le guest, démonté les systèmes de fichiers et UML a quitté avec le code 0.

Ces preuves qualifient le socle de démarrage et le cycle de vie élémentaire. Elles ne qualifient pas Omarchy ni le graphique.

### Non démontré à la clôture de P0

- Omarchy complet installé et utilisable dans le guest APKarchy.
- Hyprland opérationnel sous UML.
- Première fenêtre Wayland présentée par DebAI-WL depuis APKarchy.
- Accélération GPU Xclipse accessible depuis le guest.
- Entrées tactiles/clavier, rotation et redimensionnement dans le bureau.
- Audio et autres intégrations hôte-invité.
- Cycle de vie complet d'une session graphique (arrière-plan, suspension, reprise).
- Qualification complète des snapshots, rollback et récupération Btrfs.
- ULPM/LPK de bout en bout dans le guest APKarchy.

Aucune de ces fonctions ne doit être annoncée comme disponible avant une preuve runtime sur l'appareil cible.

## 4. Architecture cible

```text
Android (hôte)
└── APKarchy
    ├── UI Android, cycle de vie et stockage privé
    ├── UML natif ARM64
    │   └── Arch Linux ARM64 / Btrfs
    │       └── Omarchy tel quel
    │           ├── Hyprland
    │           ├── Waybar et composants Omarchy
    │           └── Applications Linux
    │
    ├── Intégration d'affichage à qualifier
    │   └── DebAI-WL (réutilisation candidate)
    │
    └── Intégration GPU à qualifier
        └── Ruraam-Xclipse / Xclipse 940
```

Ce schéma décrit la cible. Les liaisons entre UML, DebAI-WL et Ruraam-Xclipse restent des travaux d'intégration à prouver ; il ne présume pas d'un accès direct du guest aux périphériques GPU Android.

## 5. Portes et travaux restants

L'ordre de travail doit préserver les portes de validation et leurs dépendances.

| Porte / lot | Objet | Critère de sortie |
|---|---|---|
| R5 / A1 | Compatibilité des binaires Arch avec la page mémoire invitée 16 K | Verdict matériel documenté ; toute incompatibilité critique déclenche une décision explicite avant la suite |
| A2 | Robustesse Arch + systemd sur Btrfs | Boot, persistance, arrêt ordonné et redémarrage vérifiés |
| G2 | Première fenêtre graphique avec la base Wayland retenue | Première fenêtre réelle sur S24+ et traces de fonctionnement |
| A3 | Omarchy / Hyprland | Bureau Omarchy utilisable, entrées vérifiées et mesures de latence/copies |
| GPU | Accélération Ruraam-Xclipse | Preuve que le rendu des applications du guest atteint effectivement le GPU matériel |
| A4 | Robustesse Btrfs | Sous-volumes, snapshots, rollback et récupération testés |
| A5 | ULPM / LPK | Installation, exécution isolée, mise à jour et retrait qualifiés dans le guest |

A3 reste conditionné à A2 et au prérequis G2. La pause de DebAI-Direct ne doit pas être transformée en dépendance bloquante implicite : il faut qualifier directement la portabilité de DebAI-WL ou définir une autre solution compatible avec les décisions de P0, soumise à validation avant adoption.

Aucun lot ne démarre automatiquement du seul fait de la clôture de P0. Chaque porte conserve ses critères, ses preuves et son GO distinct.

## 6. Risques à suivre

1. **Transport graphique UML → Android :** UML ne fournit pas automatiquement un périphérique virtio-gpu exploitable. Le transport doit être choisi et testé pour ce runtime.
2. **Compatibilité DebAI-WL :** son fonctionnement dans un autre runtime ne suffit pas à prouver son intégration avec le guest UML.
3. **Accélération Xclipse :** les bibliothèques Android et les bibliothèques Linux du guest ne sont pas interchangeables ; une frontière hôte-invité explicite est nécessaire.
4. **Omarchy :** les services et périphériques attendus par une installation standard doivent être confrontés à ceux disponibles dans UML. Toute adaptation doit être minimale, traçable et ne pas changer la cible produit.
5. **Ressources :** RAM, CPU, consommation, latence, copies graphiques et stockage doivent être mesurés sur le S24+ en usage réel.
6. **Btrfs :** les arrêts brutaux et la récupération doivent être testés sans jamais masquer une défaillance par un fallback de format.

## 7. Gardes permanentes

- Btrfs exclusivement ; aucun fallback ext4.
- Arch Linux ARM64 sous UML natif ; aucun PRoot, root ou flash.
- Omarchy tel quel comme environnement cible.
- APKarchy reste indépendant de DebAI-Direct.
- DebAI-WL et Ruraam-Xclipse sont des composants à intégrer et qualifier, pas des capacités présumées.
- Le terminal Android n'est pas une finalité produit.
- Ne pas réintroduire de travaux documentaires redondants après la clôture de P0 ; passer aux preuves techniques dans l'ordre autorisé.
- Ne jamais confondre compilé, démarré, affiché, accéléré matériellement et validé sur appareil.
- Chaque lot terminé et vérifié doit être sauvegardé par commit et push sur sa branche, sous réserve des autorisations de périmètre applicables.
- Aucun changement de code, build, release ou modification d'un autre dépôt sans GO explicite lorsque la porte concernée l'exige.

## 8. Verdict final

**P0 — CLÔTURÉE : décisions de produit et d'architecture établies.**

La cible est fixée : APKarchy autonome, Arch Linux ARM64 sous UML, Btrfs exclusivement, Omarchy tel quel, intégration Wayland à partir de l'étude de DebAI-WL et accélération matérielle à partir de Ruraam-Xclipse.

Le socle UML/Arch/Btrfs/systemd est déjà démontré sur le Samsung S24+. Le bureau Omarchy, la présentation Wayland et l'accélération Xclipse restent à qualifier.

**La clôture de P0 ne vaut pas GO global pour A1, A2, G2, A3 ou GPU.** La suite doit reprendre au prochain prérequis autorisé, sans élargir le périmètre ni fusionner les projets.
