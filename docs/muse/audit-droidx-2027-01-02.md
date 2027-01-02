# Audit DroidX — ce qu'APKarchy peut en apprendre

Date : 2027-01-02. Auteur : Muse, à la demande de Rom.
Objet audité : `ecooxai/droidx@bc0e3cc`, 109 fichiers, lecture du code et du README, aucun test matériel, aucune installation.
État APKarchy de référence : M1 PASS le 2027-01-01, automatisation FD et frames guest soumises, stall après environ 19–20 frames à environ 1,5 fps, bug de câblage watcher Hyprland/P4 identifié. Décision Rom du 2027-01-02 : « On garde m1 de coté », ne rien perdre de l'existant, tester si possible dans le même APK, dans une branche à part.

## Verdict

DroidX n'est pas un clone d'APKarchy. C'est un concurrent réel : en avance sur le produit téléchargeable et sur les performances du noyau UML, en retard sur Wayland/Hyprland/Omarchy, sur le zéro-copie de présentation, sur la reproductibilité et sur la sécurité. Trois choses à lui prendre : le transport hostlink comme concept, Venus comme voie GPU, les patches noyau de performance comme candidats sélectifs. Trois choses à ne pas prendre : X11 comme destination, les défauts de sécurité, le code sans licence.

## Ce que fait DroidX, vérifié au code

- Arch Linux complet dans un APK sans root ni bootloader déverrouillé, noyau Linux 7.2 en User-Mode Linux, mode seccomp, systemd, pacman, bureau X11 avec pilote dummy et gestionnaire Aurora, dashboard bdash.
- Base noyau `zalexdev/linux-um-arm64@32e5e10b`, la même base épinglée que le K5 d'APKarchy, page 4 K, jusqu'à 8 CPU et 8 Gio de RAM invitée (`app/src/com/ldroid/app/Guest.java`).
- Disque Btrfs compressé zstd embarqué dans l'APK, environ 3 Go d'espace libre requis, premier démarrage annoncé à environ 12 s, démarrage bureau annoncé à 6,2–6,6 s sur Motorola Snapdragon 7s Gen 2 / Adreno 710 / Android 16.
- Docker et LXC annoncés fonctionnels, namespaces, cgroups, overlayfs, loop devices, images sparse, Btrfs/ext4/exFAT/NTFS/ISO/UDF/FUSE, zram 1 Gio plus swap file 256 Mio, réseau par gvproxy sur transport vector, TUN/TAP.
- GPU : Mesa Venus côté guest, serveur virglrenderer côté hôte, Vulkan du téléphone, OpenGL par Zink quand le pilote hôte fournit ce que Zink exige. Chiffres annoncés : WebGL aquarium 20 000 poissons à 21,0 fps contre 29,9 en Chrome natif, WebGPU 8 192 corps à 31,4 fps contre 49,5, soit 63 à 70 % du natif. Non vérifiés par nous.
- Caméra en `/dev/videoN` par v4l2loopback, audio, tactile, clavier. Caméra non vérifiée sur téléphone selon le README.

## Architecture : /dev/hostlink

L'idée centrale est le patch noyau `0001` : un périphérique guest `/dev/hostlink` qui donne aux programmes invités des sockets Unix de l'hôte, des descripteurs de fichiers et de la mémoire hôte partagée, par trois ioctls (`HOSTLINK_CONNECT`, `HOSTLINK_SEND`, `HOSTLINK_RECEIVE`, plus `HOSTLINK_MEMORY`). Tout passe par là : affichage, entrée, audio, caméra, transport Vulkan. Pas de vhost-user, pas de virtio-gpu, pas de protocole maison par service comme debai-wl.

Côté guest, `guest/src/hostlink_client.h` expose `hostlink_connect`, `hostlink_memory`, `hostlink_send`, `hostlink_receive`. Le patch Mesa branche le transport Venus dessus. Les allocations Vulkan deviennent des `AHardwareBuffer` BLOB dont le fd est extrait et partagé (`app/native/droidbox_mapfd.h`), avec synchronisation de cache explicite dans `guest/mesa.patch`.

Présentation : les frames GPU sont des AHB présentés par `ASurfaceTransaction` avec fences de libération, sans copie (`app/native/window.c`). Seules les zones endommagées du bureau X11 CPU sont copiées, via l'extension DAMAGE (`guest/src/screen.c`). Piège documenté : un AHB au format BGRA fait aborter SurfaceFlinger, donc les buffers CPU X sont refusés en AHB et copiés.

## Patches noyau de performance

Seize patches dans `kernel/patches/`, dont plusieurs attaquent directement les murs mesurés d'APKarchy (noyau UML à 42,77 % d'un cœur au repos, goulot fork+exec, commit Hyprland à 243–356 ms sous llvmpipe) :

- `0001` hostlink, sockets/fd/mémoire hôte pour programmes guest.
- `0003` mémoire guest en memfd, SIGIO hostlink par thread helper.
- `0011` lanes SMP : exécuter les threads d'un même processus en parallèle, un thread hôte par thread guest runnable, jusqu'au nombre de CPU.
- `0012` fonctions de temps en vDSO sans appel noyau, horloge suivant celle de l'hôte.
- `0013` lanes sur ARM64, réveil de qui attend une lane morte.
- `0014` fautes de page et interruptions à la vitesse de l'hôte : plages de 64 Kio mappées en un appel, fork paresseux, write-protect parent par plages, IPI différées par flag.
- `0015` réveil d'un CPU idle par mémoire et futex, signal seulement pour un CPU qui tourne, aller-retour pipe annoncé à 18 µs contre 230.
- `0016` v4l2loopback pour les caméras du téléphone.

Ces patches sont sous GPLv2, sur la même base que K5 : réutilisables légalement avec les obligations de source. Correctness et sécurité restent à auditer avant tout import. Aucun import en bloc dans K5, qui reste le noyau stable figé d'APKarchy.

## Faiblesses vérifiées

- Construction non reproductible depuis le dépôt seul : les scripts exigent les sysroots et sources du projet frère droidbox, absents du dépôt. La CI GitHub complète d'APKarchy est en avance.
- Pas de licence choisie pour le reste du code hors noyau GPLv2 et patches Mesa/virglrenderer MIT : lecture et idées oui, copie de l'app ou du guest non, sans permission de l'auteur.
- Sécurité faible : `/dev/hostlink` en mode 0666, tout processus guest peut joindre les sockets caméra, micro, affichage et GPU ; utilisateur `droidx`, mot de passe `droidx`, sudo sans mot de passe. Incompatible avec l'isolation ULPM visée par APKarchy.
- Bureau X11 dummy comme destination, rootfs embarqué dans l'APK, 8 CPU et 8 Gio par défaut sans égard pour la batterie, un seul téléphone Adreno testé plus l'émulateur, CPU et disque non mesurés proprement, Android peut tuer l'app en arrière-plan, redimensionnement déjà cassé selon les issues ouvertes.

## Comparaison avec APKarchy

- Bureau : DroidX X11/Aurora livré ; APKarchy Hyprland/Wayland/Omarchy, première frame SHM et session continue qualifiées sur S24+, shell Omarchy complet non qualifié.
- GPU : DroidX Venus/Zink sur Adreno annoncé à 63–70 % du natif ; APKarchy llvmpipe mesuré à environ 1,4 fps sous charge, M1 zéro-copie DMA-BUF prouvé, import RADV guest non prouvé, Xclipse côté hôte.
- Noyau : même base épinglée ; DroidX patches performance invasifs, page 4 K, 8 CPU ; APKarchy K5 stable figé, page 16 K, 4 CPU, M1 physmem séparé.
- Rootfs : DroidX embarqué dans l'APK ; APKarchy téléchargé au premier lancement, tag et SHA épinglés, rootfs existant de 19 793 969 152 octets à conserver impérativement.
- Reproductibilité : DroidX non reconstructible seul ; APKarchy CI GitHub, APK même signature, mise à jour en place, règle CI 100 % verte ou rien.
- Sécurité : DroidX hostlink 0666 et sudo sans mot de passe ; APKarchy capacités et isolation ULPM visées, maintenance désactivée par défaut.

## Leçons pour APKarchy, par priorité

1. Spike Venus borné sur Galaxy S24+ Exynos/Xclipse, dans le même APK, branche séparée, M1 et K5 intacts. C'est l'expérience décisive : si Venus tient sur Xclipse, le chantier GPU change de nature.
2. Audit sélectif des patches noyau de performance, candidat séparé, jamais K5 : lanes SMP, réveil idle par futex, fautes de page par plages, vDSO. Benchmarks avant/après sur CPU au repos, fork+exec, aller-retour pipe, temps de commit Hyprland.
3. Concept hostlink en version capable : sockets, fd et mémoire hôte par un seul canal, permissions par service, pas 0666. À comparer honnêtement avec M1 physmem.
4. Produit : bureau prioritaire au boot, services différés après première image, arrêt propre par mconsole, dashboard, zram, images sparse Btrfs.

## Décision et suite

M1 est gardé de côté, intact, sans nouveau lot ni fusion. Le mandat du spike Venus dans le même APK, branche à part, est préparé dans `docs/muse/mandat-iceman-venus-hostlink-spike-2027-01-02.md`. Aucune exécution, aucun push de code, aucune CI, aucune installation sans GO distinct de Rom.
