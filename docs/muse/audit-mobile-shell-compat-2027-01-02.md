# Audit compatibilité `mobile.shell` (omarchy-mobile) ↔ APKarchy — 2027-01-02

Statut : **réserve documentée, aucun lot lancé.** Décision de Rom le 2027-01-02 :
rester sur Hyprland (pas la voie Sway), et **finir d'abord l'intégration des
patchs DroidX / spike Venus-hostlink** avant de vraiment faire `mobile.shell`.

## Provenance lue

- `SimonSchubert/omarchy-mobile@01a99366` (2026-12-29), Omarchy v4.0.3 épinglé
  (`05349870`), Hyprland 0.56.2, VM QEMU aarch64, llvmpipe.
- `SimonSchubert/moarchy@b955c55` (2026-11-04) : a migré vers Hyprland
  (`exec Hyprland`, plugins `Quickshell.Hyprland`) malgré un README encore Sway.
- Omarchy amont `v4.0.3` et `v4.6.3` (`470ba00c`, épinglé dans le rootfs
  APKarchy par `scripts/install-omarchy-guest.sh`).
- APKarchy : rootfs Arch ARM64 Omarchy 4.6.3 (paquets `hyprland`, `quickshell`,
  `uwsm` vérifiés à l'installation), forks Aquamarine v0.16.0 / Hyprland
  v0.57.2 SHM headless, output `APKARCHY-HEADLESS` 1920×1080 scale 1,
  session continue tranche A, M1 DMA-BUF zéro copie gardé de côté,
  spike Venus/hostlink V0 en cours (patchs DroidX).

## Ce qu'est `mobile.shell`

Un seul plugin Quickshell ordinaire, 22 fichiers, ~11 800 lignes QML/JS,
536 Ko, manifest `kinds: ["menu", "bar"]`, `keepLoaded`, entrées
`Shell.qml` (menu) et `Bar.qml` (bar). Activation par `bar.id = "mobile.shell"`
dans `shell.json`, sans modifier l'amont. Licence **MIT** (vérifiée au code ;
GitHub affiche NOASSERTION à cause du second bloc de licence Omarchy).

Dépendances relevées au code :

- API shell Omarchy : `qs.Commons`, `qs.Ui`, symboles utilisés limités
  (`Color.*`, `Style.bar/font/space/cornerRadius`, `Util.alpha/execArgv/fileUrl`,
  `Ui.OpticalGlyph`, `Ui.TextField`).
- Quickshell : `Hyprland`, `Wayland`, `Io`, `Bluetooth`, `Networking`,
  `Services.Pipewire`, `Services.UPower`.
- Commandes `omarchy-*` amont (thème, agent, navigateur, terminal…) et
  helpers propres `omarchy-mobile-*` (audio, reminders, timezone, themes,
  plugins, agent, app-remove) à reprendre avec le plugin.
- `hypr/mobile.lua` : une app par workspace (`workspace = "empty"`),
  gaps à 0, `no_anim` sur les layer surfaces du shell, opacité forcée des
  fenêtres Quickshell. Pensé pour 360 px logiques de large.
- 6 patchs amont, tous petits (3 à 26 lignes ajoutées) : largeur max
  notifications/lock, panneau météo, et 3 opt-outs (toasts, OSD de lancement,
  manifest `kinds`). Les 3 premiers sont proposés en amont.
- Clavier à l'écran : `moarchy-keyboard`, paquet externe épinglé, pas dans
  le plugin.
- Gestes : `MouseArea` (10 fichiers), pas de multitouch — le tactile de sa
  VM est une souris usb-tablet. À re-porter en vrai tactile.

## Compatibilité avec APKarchy

### Favorable

1. **Même pile** : Arch ARM64 + Hyprland + Quickshell + Omarchy. Le rootfs
   APKarchy installe déjà `hyprland` et `quickshell` officiels aarch64.
2. **Écart Omarchy 4.0.3 → 4.6.3 moins grave que craint** : le shell amont
   passe de 183 à 322 fichiers, mais `shell/Ui` et `shell/Commons` de 4.6.3
   sont un sur-ensemble de 4.0.3 (seul `Ui/ScreenMoveRemap.qml` disparaît,
   non utilisé par le plugin), et tous les symboles utilisés existent
   toujours en 4.6.3 (`Color.*`, `Util.*`, `Style.cornerRadius`,
   `Style.bar`, `Style.font`, `Style.space`). Le contrat plugin tiers est
   documenté en 4.6.3 (`shell/plugins/README.md` : même `manifest.json`,
   plugins utilisateur sous `~/.config/omarchy/plugins/`, `omarchy.bar`
   inactif dès qu'un autre plugin `kind: "bar"` est sélectionné), et
   `shell/services/PluginRegistry.qml` existe. Reste la preuve à
   l'exécution, pas à la lecture.
3. **Licence MIT** : reprise du code possible avec attribution.
4. **DroidX/Venus change l'équation performance** : le plugin suppose blur,
   ombres et animations (c'est son argument contre Sway). Sous llvmpipe
   APKarchy (~1,4 fps sous charge, commit/présentation 99 % du rendu),
   ce serait inutilisable ; avec Venus/Zink vers le Vulkan Xclipse, ça
   devient plausible. C'est une raison de plus de finir DroidX d'abord.
5. **hostlink comme pont services** : UPower (batterie), Networking,
   Bluetooth, Pipewire n'existent pas dans le guest UML. Le canal hostlink
   en cours de portage est le candidat naturel pour nourrir ces tuiles
   depuis Android, au lieu de stubs morts.

### Bloquant ou à prouver

1. **Entrée tactile absente côté APKarchy** : l'app Android ne capture pas
   encore le tactile, Hyprland headless n'a pas de backend d'entrée,
   l'injection `virtual-pointer` reste la tranche B. Sans elle, le plugin
   s'afficherait sans pouvoir être touché. Et ses gestes souris devront
   devenir de vrais gestes tactiles (le code moarchy Sway en
   `MultiPointTouchArea` est la référence).
2. **Géométrie** : plugin pensé 360 px logiques ; output APKarchy actuel
   1920×1080 scale 1 (paysage bureau). Il faudra un output portrait
   1080×2340 avec scale ~3, ou un mode paysage assumé — décision produit,
   recoupe le mode horizontal Pavé/APKarchy.
3. **Session shell non démarrée dans le guest** : APKarchy prouve Hyprland
   headless et les frames, pas encore une session Quickshell complète
   (uwsm, D-Bus user, Pipewire, notifications) sous UML. Le plugin suppose
   cette session.
4. **Patchs amont à rebaser sur 4.6.3** : les fichiers visés ont bougé
   (notifications restructurées entre 4.0.3 et 4.6.3). Vérifier d'abord si
   les opt-outs existent déjà en 4.6.3 avant de porter quoi que ce soit.
5. **Hyprland fork 0.57.2 contre 0.56.2** : règles Lua `hl.window_rule` /
   `hl.layer_rule` de `mobile.lua` à confronter à la syntaxe du fork
   épinglé ; aucun écart connu, non prouvé.

## Séquence retenue

1. Finir l'intégration DroidX (patchs noyau candidats, Venus/hostlink
   V0 → V1 → V2 selon GO distincts), K5 et M1 intacts.
2. Tranche entrée tactile APKarchy (virtual-pointer) — prérequis dur.
3. Seulement ensuite, lot `mobile.shell` borné : plugin + helpers +
   `mobile.lua` dans le guest, session Quickshell prouvée, gestes tactiles,
   services pontés ou stubbés honnêtement, arrêt avant toute fusion.

Aucune de ces étapes n'est autorisée par cet audit.
