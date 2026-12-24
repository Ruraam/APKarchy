# APKARCHY-RUNTIME-BOOT-02 — Validation matérielle finale

Date : 2026-12-24  
Branche : `feat/android-uml-bootstrap`  
Dépôt : `Ruraam/APKarchy`  
App : `dev.ruraam.apkarchy` v`0.1.0`  
Appareil : Samsung Galaxy S24+ `SM-S926B`, Android 16, ABI `arm64-v8a`

## 1. Décision

**LOT VALIDÉ — démarrage Arch ARM64 sous UML natif Android et arrêt ordonné démontrés sur appareil réel.**

La validation porte sur le chemin d'exécution demandé : processus natif de l'application Android → UML ARM64 → guest Arch Linux ARM64. Aucun PRoot, accès root Android ou flash n'intervient dans ce chemin.

## 2. Configuration effectivement testée

- UML : noyau `7.2.0-rc4-g32e5e10b81d8-dirty`, construit depuis la source épinglée `zalexdev/linux-um-arm64@32e5e10b81d8882bdaf77b71e4106a941840c750`.
- Stub natif : `libumlstub.so`, alignement Android 16K.
- Guest : Arch Linux ARM64, systemd comme PID 1.
- Disque : image Btrfs, stockage privé de l'application.
- Mémoire UML demandée : 512 MiB.
- CPU : 4 vCPU.
- Backend UML demandé : seccomp.
- Chemin de l'image observé : `files/guest/rootfs.btrfs`.
- Taille décompressée observée : 4 132 438 016 octets.

## 3. Preuves de démarrage

Session matérielle : `2026-12-24T20:07:35Z`.

Le journal établit les points suivants :

| Contrôle | Résultat observé |
|---|---|
| Processus UML Android | PID 26283 |
| Architecture guest | arm64 |
| Virtualisation détectée par systemd | uml |
| SMP | 4 CPU démarrés |
| Mémoire guest | 511 216 KiB |
| Système racine | Btrfs |
| Montage racine | lecture-écriture |
| Init | systemd 261.2-1-arch, PID 1 |
| Réseau / cible Basic System | atteints |
| Getty tty1 | démarré |
| Témoin guest | créé |
| État Android | `guest-ready-systemd` |

Marqueurs déterminants :

```text
Checking that seccomp filters can be installed...OK
Userspace mode: SECCOMP
smp: Brought up 1 node, 4 CPUs
Btrfs loaded
VFS: Mounted root (btrfs filesystem) on device 0:15.
systemd 261.2-1-arch running in system mode
Detected virtualization uml
Detected architecture arm64
APKARCHY_ROOTFS_BTRFS_MOUNTED
APKARCHY_ROOTFS_RW_OK
APKARCHY_CPU_COUNT=4
APKARCHY_MEM_TOTAL_KB=511216
APKARCHY_SYSTEMD_PID1=systemd
APKARCHY_SYSTEMD_READY
APKARCHY_GUEST_READY
APKARCHY_STATE=guest-ready-systemd
```

Le backend seccomp est corroboré par le message noyau d'installation des filtres, l'indication `Userspace mode: SECCOMP` et l'absence de PTRACE dans le résumé de session (`APKARCHY_PTRACE_DETECTED=false`). Ce résultat ne doit pas être reformulé comme une preuve formelle de toutes les propriétés de confinement du noyau.

## 4. Persistance en arrière-plan

Après mise en arrière-plan de l'application, le guest est resté dans l'état `guest-ready-systemd` pendant au moins cinq minutes, sans arrêt observé. Ce test valide la persistance sur cette fenêtre et cet appareil ; il ne constitue pas un test de stress prolongé ni une garantie contre une terminaison Android ultérieure.

## 5. Preuves d'arrêt ordonné

Demande d'arrêt Android : `STOP_REQUESTED pid=26283 method=hostfs-systemd-poweroff`.

Le guest a ensuite exécuté sa séquence systemd d'extinction :
- arrêt des services ;
- démontage de `/mnt/apkarchy-hostfs` ;
- atteinte de la cible `System Power Off` ;
- démontage de tous les systèmes de fichiers ;
- détachement des périphériques ;
- extinction du noyau UML.

Résumé final fourni par l'application :

```text
APKARCHY_PROCESS_EXIT=0
APKARCHY_ELAPSED_MS=985717
APKARCHY_MODE_EFFECTIVE=seccomp-indicator
APKARCHY_PTRACE_DETECTED=false
APKARCHY_SECCOMP_INDICATOR=true
APKARCHY_GUEST_INIT_STARTED=true
APKARCHY_ROOTFS_BTRFS_MOUNTED=true
APKARCHY_ROOTFS_RW=true
APKARCHY_GUEST_READY=true
APKARCHY_WITNESS=created
APKARCHY_GUEST_CPU_COUNT=4
APKARCHY_GUEST_MEM_TOTAL_KB=511216
APKARCHY_STATE=stopped-by-user
```

**Conclusion : arrêt propre confirmé**, avec code de sortie UML 0 et état final `stopped-by-user`.

## 6. Chaîne de livraison CI

- Release guest Arch : [`arch-rootfs-51654181280`](https://github.com/Ruraam/APKarchy/releases/tag/arch-rootfs-51654181280).
- SHA-256 de l'archive compressée épinglé dans Gradle : `5d44877818af759de49d6c0b9a886abc132e623c98017da8d4a8fca9e545f0a7`.
- Release noyau UML : [`uml-kernel-k3-v1`](https://github.com/Ruraam/APKarchy/releases/tag/uml-kernel-k3-v1).
- CI noyau : run [51655835407](https://github.com/Ruraam/APKarchy/actions/runs/51655835407), succès.
- CI APK consommant les binaires UML précompilés : run [51657202827](https://github.com/Ruraam/APKarchy/actions/runs/51657202827), succès.
- Le workflow Android ne recompile pas le noyau UML et n'intègre pas l'image Arch ; il récupère les binaires UML versionnés. L'application est responsable du téléchargement du guest au premier démarrage.

## 7. Limites non couvertes

Les éléments suivants ne sont pas déclarés validés par ce lot :

1. Le scénario de téléchargement du rootfs depuis une installation totalement vierge n'a pas encore fait l'objet d'un test matériel dédié avec données d'application effacées.
2. L'accès interactif à un shell guest depuis l'interface Android n'est pas encore implémenté/qualifié. Le démarrage de getty sur `tty1` ne prouve pas qu'un terminal hôte lui est connecté.
3. Aucun environnement graphique Wayland/Hyprland/Omarchy n'est inclus dans cette validation.
4. Les avertissements UML non bloquants observés (notamment epollctl/tmpfs et générateur systemd GPT auto) restent à traiter séparément si leur impact est établi.

## 8. Suite technique

Le prochain lot porte sur un **terminal interactif réellement attaché au guest Arch**. Il devra fournir un canal bidirectionnel hôte Android ↔ TTY guest, avec entrée clavier, sortie continue, UTF-8, Ctrl-C et gestion correcte de la fermeture/reconnexion. Afficher le journal UML ou exécuter des commandes dans le shell Android ne satisferait pas cet objectif.

Avant toute implémentation, le contrat console actuel (`con0=fd:0,fd:1`), le cycle de vie du processus UML et les possibilités de PTY/mconsole doivent être examinés. Le terminal devra rester fonctionnel pendant que le service UML conserve la propriété du processus guest.
