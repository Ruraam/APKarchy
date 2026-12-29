# Tranche A — capture continue et boucle de frames

Date : 2026-12-29  
Base de travail : `work/shm-first-frame-integration-2026-12-28` à `478b54b` (APK v11).  
Cible : APK v12 / `versionCode=12`.  
Commit de l'implémentation : `a96a326b6a5f357f672a891542c492ff3d258e7a`.
Correctif HostFS final : `ef8c077506d5cce2d6c2f040dae43980299f65cc`.

## Protocole retenu et preuve

Le streamer utilise exclusivement `zwlr_screencopy_manager_v1` v3, avec `copy_with_damage` (depuis v2) et l'événement `buffer_done` (v3). Il n'utilise pas `grim` ni de capture PPM.

Références vérifiables dans Hyprland épinglé à `c94ca9b5d596b00e1d30559a7ec8c8c069fc4b7f` :

- [ProtocolManager.cpp:231](https://github.com/Ruraam/Hyprland/blob/c94ca9b5d596b00e1d30559a7ec8c8c069fc4b7f/src/managers/ProtocolManager.cpp#L231) instancie `CScreencopyProtocol` en version 3.
- [Compositor.cpp:269-274](https://github.com/Ruraam/Hyprland/blob/c94ca9b5d596b00e1d30559a7ec8c8c069fc4b7f/src/Compositor.cpp#L269-L274) montre que le filtre masque les globals privilégiés aux clients sandboxés ; un client normal lancé sous `alarm` par `runuser`, sans security context, n'est pas sandboxé.
- [ProtocolManager.cpp:351-387](https://github.com/Ruraam/Hyprland/blob/c94ca9b5d596b00e1d30559a7ec8c8c069fc4b7f/src/managers/ProtocolManager.cpp#L351-L387) montre la whitelist des globals non privilégiés : screencopy n'y figure pas, mais reste visible au client non sandboxé.
- [Screencopy.cpp:64-65, 103-145](https://github.com/Ruraam/Hyprland/blob/c94ca9b5d596b00e1d30559a7ec8c8c069fc4b7f/src/protocols/Screencopy.cpp#L64-L145) relie `copy` et `copy_with_damage` à `shareFrame` ; seule la variante `copy` appelle `damageMonitor`.
- [ScreenshareManager.cpp:17-49](https://github.com/Ruraam/Hyprland/blob/c94ca9b5d596b00e1d30559a7ec8c8c069fc4b7f/src/managers/screenshare/ScreenshareManager.cpp#L17-L49) traite les frames en attente sur les commits de sortie.
- [ScreenshareFrame.cpp:137-145](https://github.com/Ruraam/Hyprland/blob/c94ca9b5d596b00e1d30559a7ec8c8c069fc4b7f/src/managers/screenshare/ScreenshareFrame.cpp#L137-L145) confirme la programmation du premier repaint et documente que le damage ring incrémental reste à implémenter.
- Le XML embarqué est celui de ce commit ; il définit `copy_with_damage` depuis v2 et `buffer_done` depuis v3.

Le flux normal réarme `copy_with_damage` après chaque frame : il attend le prochain commit de sortie, sans imposer de repaint périodique. Au retour dans l'application, le callback `onPresentationReady` publie atomiquement `apkarchy-hyprland.refresh`. Le streamer détruit la capture en attente, puis émet une capture `copy` unique ; dans cette version de Hyprland, cette voie appelle `damageMonitor` et force le repaint nécessaire au nouveau Presenter.

## Boucle et bornes

- Un buffer SHM de capture réutilisé côté Hyprland.
- Deux buffers SHM réutilisés côté agent, avec écoute de `wl_buffer.release`.
- Un seul snapshot « latest » en mémoire ; aucune file non bornée.
- Si un snapshot attend déjà et qu'un nouveau arrive, le dernier remplace l'ancien et `drops_total` augmente.
- Cadence de présentation vers l'agent plafonnée à 30 fps, soit 33,333 ms minimum entre deux commits. Le plafond porte sur le travail de copie/présentation côté hôte. La capture reste événementielle et peut suivre un compositor animé au-delà de 30 fps ; ces frames intermédiaires sont coalescées et comptées comme drops. Cette séparation évite de manquer un damage isolé en retardant l'abonnement `copy_with_damage`.
- Dimensions maximales : 8192 × 8192 ; taille maximale d'un buffer image : 64 MiB. Le backing SHM est borné à un buffer capture, deux buffers de sortie et un snapshot latest, soit au plus environ 256 MiB hors objets Wayland et bibliothèques.
- Pas d'allocation de bitmap ou de backing SHM par frame en régime établi. Le protocole screencopy étant one-shot, un petit proxy `zwlr_screencopy_frame_v1` est créé puis détruit à chaque capture.
- Attente bloquante sur les deux sockets Wayland et inotify. Le réveil périodique de 5 secondes ne sert qu'à publier les métriques ; pas de boucle occupée en repos.

## Arrêt, reprise et relance

- Le bouton « Arrêter Hyprland » publie `apkarchy-hyprland.stop` par renommage atomique.
- inotify peut réveiller le streamer immédiatement ; le contrôle HostFS à 250 ms couvre aussi les modifications Android non propagées. Le script de session termine Hyprland proprement via son trap. Le guest UML reste actif.
- À la prochaine demande de lancement, l'UI efface les demandes stop/refresh périmées.
- Le watcher vérifie le marqueur SHA-256 du runtime r3 dans `/var/tmp/apkarchy-hyprland` et réutilise le runtime si le manifeste et le hash correspondent ; aucune ré-extraction en cas de relance valide.

## Mesures instrumentées et limites

Toutes les 5 secondes, le journal HostFS `apkarchy-hyprland.output` reçoit : `capture_fps`, `present_fps`, CPU du streamer, CPU de Hyprland, nombre de drops, compteurs capture/présentation, événements damage, taille d'une frame et plafond FPS. Un résumé final fournit les FPS moyens et les compteurs.

**Mesures réelles sur S24+ : non collectées dans cette tranche**, conformément à l'arrêt demandé avant installation et test appareil. Aucun chiffre de performance n'est revendiqué. Rom pourra copier le journal depuis l'UI après son test.

Limite connue de la version Hyprland épinglée : le code de screenshare signale encore l'absence de damage ring et construit une région de frame complète. Le protocole reste événementiel, mais la copie source peut donc porter sur l'image entière à chaque commit de sortie. Le plafond 30 fps borne la cadence envoyée à l'agent, pas nécessairement le nombre de captures source sous animation rapide.

## Invariants conservés

K5 non reconstruit ; rootfs non remplacé, non retéléchargé et non installé ; agent et transport G2 existants inchangés (assets repris de l'APK v11 du run CI #52441536102 et SHA-256 comparés à son `g2-transport.sha256`, sans recompilation Cargo ni de l'agent). Le `libdebaivhost.so` du v11 est extrait depuis l'APK après stripping AGP : son SHA APK est conservé tel quel ; les autres assets sont comparés à leurs SHA source antérieurs) ; runtime r3 et son manifeste inchangés ; pas de memfd, GPU ou X11 ; RAM UML inchangée à 2 Gio ; configuration de signature inchangée ; aucun shell interactif, aucune injection tactile/clavier et aucun resize. Seul le `versionCode` passe de 11 à 12.

CI v12 : le payload G2 de l'APK qualifiée v11 (run `52441536102`) est réutilisé après comparaison SHA-256 ; les étapes Rust/Cargo et reconstruction de l'agent sont explicitement ignorées sur cette branche. Le transport n'est donc pas recompilé pour cette tranche.

Les scripts et l'unité du watcher HostFS sont copiés depuis `scripts/` vers les assets APK par une étape CI dédiée, indépendante du payload G2 réutilisé.
