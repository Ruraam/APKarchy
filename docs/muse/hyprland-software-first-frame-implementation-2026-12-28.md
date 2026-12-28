# APKarchy — première image Hyprland logiciel (2026-12-28)

## Cadre et prérequis

Ce travail applique le mandat `docs/muse/mandat-hyprland-logiciel-2026-12-28.md`.

Prérequis de qualification consultés avant l'implémentation :
- Rapport `Ruraam/Ruraam-UML`, branche `docs/audits-muse`, commit `0c524f6`, fichier `docs/muse/rapport-iceman-qualification-agent-lot2-t1-t4-2026-12-28.md`.
- Lot 2 : T1, T2, T3 et T4 PASS. Réserve T1 : fenêtre de repos propre de 67,192 s ; la mesure 10 min n'a pas été exécutée.
- P4 A à E : résultats communiqués par Rom : A/B/C conformes, D et E PASS dans T3/T4.
- Le rapport lot 2 confirme notamment : backend à 0,00 % d'un cœur pendant T1e, journal inchangé (93 077 octets), 0 `release_wait`; 10/10 détachements-rattachements Presenter et 10/10 probes ; T3 1000 frames, 353 acceptées et 647 drops agent explicites, 353/353 dispositions terminales, zéro perte silencieuse ; T4 arrêt propre en ~7,1 s, puis redémarrage normal, agent prêt et tty1 présent.

Aucun changement du transport lot 2, de K5, du protocole ou du rootfs n'est introduit ici.

## Branche et base

- Dépôt : `Ruraam/APKarchy`.
- Branche isolée : `feat/hyprland-software-first-frame`.
- Base : commit `6bed8a9367c53ae2cafa78d5fc710bb4f2ff955a` (`fix/backend-vhost-event-id`), correspondant à la source APK v4 / backend DebAI qualifiée.
- La branche a été créée directement depuis ce commit. Aucun commit n'a été poussé sur `main` ou sur la branche de base.
- La branche n'est pas ajoutée aux filtres `on.push.branches` du workflow Android : les pushes sur cette branche ne déclenchent pas de CI.
- Le workflow `workflow_dispatch` est préparé pour cette branche : le job de build rootfs est explicitement exclu ; le job APK réutilise le rootfs publié épinglé `arch-rootfs-51869548063` et son SHA-256 `349f4a4922186f76d9a43bdbbeba44c6bde0ec46e35be5ddb5a76c28617f4937`. Ce workflow n'a pas été lancé.

## État des lieux technique

### Invité Arch / Omarchy

Le chemin de construction existant :
- épingle Omarchy v4.6.3 ;
- installe le paquet `hyprland`, `grim`, `quickshell`, `uwsm`, `seatd` et les dépendances Wayland dans le paquetage Arch aarch64 ;
- garde `multi-user.target` comme cible par défaut ;
- démarre le service agent DebAI au démarrage invité.

Le démarrage qualifié documenté par Iceman est un démarrage texte normal : `guest-ready-systemd`, agent prêt sur `/run/apkarchy/wayland-0`, console tty1 avec invite `apkarchy login:`. Il n'existe pas, dans le chemin de boot APKarchy actuel, de session Hyprland démarrée automatiquement ni de profil graphique utilisateur garanti. La présence effective des commandes dans le rootfs installé n'a pas été relue sur l'appareil dans ce mandat.

### Présentation Android et transport

Le chemin Android déjà présent est conservé :
1. `MainActivity` possède le `SurfaceView`.
2. `UmlService` gère le cycle de vie du presenter.
3. Le backend vhost K5 transmet les frames de l'agent à la présentation Android existante.

Le serveur Wayland invité est `/run/apkarchy/wayland-0`. L'agent épinglé annonce notamment `wl_compositor`, `wl_shm`, `wl_seat`, `wl_output`, `xdg_wm_base`, `wl_subcompositor` et `wl_data_device_manager`. Le code annonce un global `wl_output`, mais ne lui envoie pas les événements geometry/mode attendus par un output Wayland complet ; il n'annonce pas non plus `zwp_linux_dmabuf_v1`. Une exécution Hyprland directement imbriquée sur ce serveur n'est donc pas retenue comme première voie : elle dépendrait d'un contrat output/dmabuf plus riche et risquerait de rouvrir le périmètre agent qualifié.

### Architecture de la première frame

La première étape utilise deux côtés Wayland distincts :

1. Hyprland démarre avec son backend headless logiciel dans l'invité.
2. `grim` se connecte au socket Wayland privé de Hyprland et capture son output headless au format PPM.
3. `wayland-image-forwarder` lit ce PPM, le convertit en XRGB8888, puis se connecte au serveur DebAI existant comme client Wayland minimal.
4. Le forwarder ne dépend que de `wl_compositor` et `wl_shm`, déjà exercés par le probe lot 2. Il attend `wl_buffer.release` et `wl_callback.done`, détruit buffer/pool/surface et ferme proprement la connexion.
5. Le serveur DebAI transmet cette frame à la présentation Android existante.

Le transfert utilise un fichier temporaire créé sous `TMPDIR` (placé dans `/run/apkarchy` par le lanceur), immédiatement unlinké après ouverture. Aucun `memfd_create` n'est utilisé par cette voie. Les captures, la configuration Lua temporaire et les logs restent sous `/run`.

Le lanceur :
- refuse de tourner en root ;
- exige `Hyprland`, `hyprctl`, `grim`, `dbus-run-session` et le socket agent prêt ;
- crée un runtime utilisateur privé sous `/run/apkarchy/user-<uid>` et redirige XDG config/cache/state/data vers des répertoires volatils sous `/run` ;
- active le rendu logiciel avec `LIBGL_ALWAYS_SOFTWARE=1` et `AQ_NO_KMS_REQUIREMENT=1` ;
- charge les modules Omarchy de look-and-feel et de rendu logiciel depuis `/usr/share/omarchy` ;
- n'exécute volontairement pas l'autostart Omarchy ni le provisioning first-run, afin d'éviter les écritures de profil et les effets de bord avant la première validation graphique ;
- capture et transmet une seule frame, puis laisse Hyprland actif jusqu'à Ctrl+C.

## Modifications poussées sur la branche

- `scripts/wayland-image-forwarder.c` : client Wayland minimal, lecture P6 PPM, conversion XRGB8888, shm temporaire non persistant, comptabilité de release/callback et destruction ordonnée.
- `app/src/main/assets/debai-wl/hyprland-first-frame.sh` : lanceur manuel headless logiciel, configuration Omarchy minimale sans autostart, capture `grim` et transfert de la première frame.
- `app/src/main/java/dev/ruraam/apkarchy/UmlService.java` : stage le binaire et le lanceur dans hostfs à côté du probe, sans écrire dans le rootfs.
- `.github/workflows/android-uml-bootstrap.yml` : compilation statique aarch64 du forwarder, compilation host, test d'intégration, vérification ELF/APK et hash ; branche exclue des push triggers, build rootfs désactivé sur cette branche, rootfs publié épinglé pour un futur dispatch manuel.
- `scripts/test-wayland-probe.sh` : étend le test existant à un PPM 2×2 ; compare les octets RGB capturés par l'agent à l'image source et vérifie la libération du buffer et la déconnexion propre.

## Preuves et limites

Vérifications effectuées dans cette session :
- mandat Hyprland lu sur GitHub ;
- rapport Iceman T1–T4 lu sur GitHub ;
- branche créée depuis le commit de base exact ;
- fichiers et modifications poussés sur GitHub ;
- revue statique des chemins de démarrage, des globals Wayland agent, du presenter et du workflow ;
- contrôle de syntaxe Bash (`bash -n`) du lanceur : PASS.

Vérifications non exécutées :
- aucune compilation C host/aarch64 ;
- aucun test d'intégration forwarder contre l'agent ;
- aucun build APK ;
- aucune CI ;
- aucun démarrage Hyprland ;
- aucun accès ou action sur le S24+.

Le conteneur de travail ne dispose pas de `aarch64-linux-gnu-gcc` ni d'ADB. Le test host prévu dans le workflow n'a pas été lancé localement. Les résultats d'exécution ne doivent donc pas être considérés comme PASS avant une CI autorisée.

Limites fonctionnelles de cette première étape :
- une seule frame capturée et présentée ; pas encore de boucle de frames ;
- pas de clavier, pointeur/tactile Android vers Hyprland, ni redimensionnement ;
- pas encore de shell Quickshell / session Omarchy complète, pas d'autostart ni de provisioning ;
- lancement manuel depuis une session tty1 d'un utilisateur non-root existant ;
- le rendu logiciel et le transfert visuel restent à valider sur appareil après une porte CI et un GO appareil distincts.

## État de sortie

- Rootfs : non téléchargé, non remplacé, non reconstruit, non monté ni modifié par ce travail.
- K5, configuration et transport lot 2 : inchangés.
- APK : non construit, non installé.
- CI : non déclenchée.
- Appareil : aucune action.
- Fusion / publication : aucune.
- Correctif ou déploiement rootfs : aucun.

## Porte suivante proposée

1. Revue Muse du diff et du contrat de première frame.
2. Audit indépendant du forwarder C, du protocole Wayland et du workflow.
3. GO explicite distinct pour dispatch CI sur cette branche (build APK seulement, rootfs épinglé).
4. Après CI verte et inspection de l'APK : GO appareil distinct pour installer/tester la première session. Le présent mandat s'arrête avant cette porte.
