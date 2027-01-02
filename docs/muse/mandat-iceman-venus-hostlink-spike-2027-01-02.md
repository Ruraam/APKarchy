# Mandat Iceman — APKarchy spike Venus/hostlink, même APK, branche à part

Date : 2027-01-02. Préparé par Muse à la demande de Rom. Exécutant : Iceman/OpenCode.
Ce mandat est une préparation. Il ne vaut GO d'exécution que lorsque Rom le transmet à Iceman. Push, CI, installation sur le téléphone, fusion, tag et release restent chacun soumis à un GO distinct de Rom, sauf mention explicite contraire dans le message de transmission de Rom.

## Contexte, à ne pas rouvrir

APKarchy est un APK Android autonome, sans root ni flash, qui héberge Arch Linux ARM64 adapté Omarchy dans un noyau User-Mode Linux. Cible matérielle : Galaxy S24+ SM-S926B, Android 16, Exynos 2400, GPU Xclipse 940.

Acquis à conserver intégralement, sans exception :

- K5 est le noyau stable de référence, figé et épinglé. Ne pas le modifier, ne pas le recompiler pour ce spike, ne pas le présenter comme expérimental.
- M1 physmem est gardé de côté par décision de Rom du 2027-01-02. M1 PASS le 2027-01-01, automatisation FD in-app et frames guest soumises sont des acquis. Ne pas modifier le code M1, ne pas fusionner M1, ne pas rouvrir le stall watcher/Hyprland dans ce lot.
- Le rootfs existant de Rom fait 19 793 969 152 octets. Il ne doit jamais être téléchargé à nouveau, remplacé, reconstruit, effacé ou muté par ce spike. Aucune écriture dans le rootfs pour les assets Venus : staging depuis l'APK vers les fichiers privés de l'app, hostfs ou répertoire temporaire guest uniquement, avec variables d'environnement.
- APK candidat : même package, même signature permanente que l'APK actuel, versionCode supérieur, installation par-dessus en mise à jour, jamais désinstallation. Avant toute installation candidate, un APK de rollback installable par-dessus doit exister et être identifié par hash.
- Règle d'installation de Rom : CI 100 % verte ou rien, quelle que soit la raison du rouge. Aucune installation sur CI rouge, même artefact vérifié à la main.
- La branche candidate doit être exemptée de `build-guest` dans le workflow, faute de quoi la CI reconstruirait et publierait un rootfs, ce qui est interdit.
- Aucune copie de code DroidX sans licence. Le noyau et ses patches sont GPLv2, les patches Mesa et virglrenderer sont MIT : réutilisation possible avec attribution et obligations de source, à documenter fichier par fichier. Le reste du code DroidX n'a pas de licence choisie : lecture et idées uniquement, aucune copie de l'app, du guest ou des scripts.
- Référence d'audit : `docs/muse/audit-droidx-2027-01-02.md` sur la branche `docs/audits-muse` de Ruraam/APKarchy. DroidX audité : `ecooxai/droidx@bc0e3cc`, base noyau `zalexdev/linux-um-arm64@32e5e10b`, la même base épinglée que K5.

## Objectif du spike

Répondre à une seule question, par la mesure, sur le S24+ de Rom : le chemin Mesa Venus côté guest vers un serveur virglrenderer côté hôte, utilisant directement le pilote Vulkan Xclipse du téléphone, fonctionne-t-il dans APKarchy, et à quel coût en copies, CPU et latence ?

Ce spike ne vise ni Hyprland en production, ni le remplacement de debai-wl, ni la fusion de quoi que ce soit. C'est une expérience bornée, dans le même APK, sur une branche séparée, mode expérimental désactivé par défaut, à côté de K5 et de M1.

## Branche et forme du travail

- Branche de travail : `exp/venus-hostlink-spike`, créée depuis la tête courante de `exp/m1-physmem-prototype-b` au moment du GO, afin de conserver tout l'acquis M1 sans le modifier. Rapporter le commit de base exact dans le premier rapport.
- Diff strictement additif autant que possible : nouveau mode expérimental, nouveaux assets, nouveau code hôte et guest du spike. Toute modification d'un fichier K5, M1, debai-wl ou du chemin de démarrage normal doit être listée, justifiée et arrêtée avant exécution si elle touche le comportement par défaut.
- Mode expérimental désactivé par défaut, activable seulement par une action explicite dans l'interface ou un paramètre de lancement documenté. Le démarrage normal K5 et le mode M1 doivent rester inchangés, prouvés par les tests existants.
- Travail par tranches V0, V1, V2 ci-dessous, arrêt et rapport entre chaque tranche. Ne pas enchaîner V1 si V0 n'a pas passé ses critères, ni V2 si V1 n'a pas passé les siens.
- Aucune fusion, aucun tag, aucune release, aucune publication. Push de la branche et déclenchement CI seulement sur GO distinct de Rom nommant la branche.

## Tranche V0 — transport guest vers hôte

But : donner au guest un canal vers l'hôte capable de porter le protocole Venus : sockets, descripteurs de fichiers et mémoire partagée.

Deux voies, à évaluer dans cet ordre, avec rapport de choix avant implémentation lourde :

1. Hostlink : noyau candidat séparé, distinct de K5 et du noyau M1, base épinglée `32e5e10b`, config comparée option par option contre K5 avec diff archivé et rejet de toute régression non justifiée. Le patch hostlink DroidX est GPLv2 ; toute reprise doit conserver attribution et source. Corriger le défaut de sécurité DroidX : pas de mode 0666, permissions par service, seuls les sockets du spike accessibles au processus guest concerné.
2. Proxy par l'agent existant : seulement si tu démontres, code à l'appui, que le passage de fd et la mémoire partagée requis par Venus y sont possibles sans réécrire un hostlink déguisé.

Critères V0, tous requis :

- Le noyau candidat démarre le guest existant sans muter le rootfs, arrêt propre, retour au mode normal prouvé.
- Un programme guest de test ouvre le canal, échange un message, reçoit un fd, mappe une mémoire hôte partagée, écrit un motif, l'hôte le relit et confirme l'identité des pages par motif et compteurs de copie à zéro sur ce chemin.
- Permissions vérifiées : un processus guest non autorisé ne peut pas joindre le socket du spike.
- Rapport V0 : choix de voie, diff de config noyau si applicable, fichiers touchés, provenance et licence de chaque reprise, mesures, limites, ce qui n'a pas été prouvé.

## Tranche V1 — preuve Vulkan Venus sur Xclipse

But : prouver ou réfuter Venus sur le matériel de Rom, sans Hyprland.

- Serveur virglrenderer en mode Venus côté hôte, embarqué dans l'APK comme bibliothèque native ou exécutable privé de l'app, provenance et licence documentées, construction reproductible en CI ou artefact épinglé par hash avec justification.
- ICD Mesa Venus côté guest, stagé depuis l'APK hors rootfs, sélectionné par variables d'environnement, sans pacman, sans écriture dans `/usr`, sans modification des bibliothèques du rootfs.
- Allocations Vulkan adossées à des `AHardwareBuffer` BLOB si le chemin l'exige, fd extrait et partagé par le canal V0, synchronisation de cache et fences explicites, copies comptées et rapportées, jamais supposées nulles.
- Tests, dans cet ordre : `vulkaninfo` ou équivalent montrant le périphérique Xclipse et la version Vulkan ; rendu offscreen déterministe avec checksum comparé à une référence CPU ; `vkcube` ou équivalent en boucle mesurée ; test de readback avec motif connu.
- Mesures obligatoires : fps ou temps par frame, CPU guest et hôte, mémoire, nombre et taille des copies, latence de soumission, comportement à l'arrêt et au redémarrage du serveur.
- Critères V1 : périphérique Xclipse vu par le guest, rendu correct au checksum, boucle stable au moins 60 secondes sans crash guest ni hôte, mesures complètes. Un échec propre, localisé et mesuré est un résultat acceptable ; un succès non mesuré ne l'est pas.
- Rapport V1 : versions Mesa et virglrenderer, patches repris et licences, commandes exactes, sorties, mesures, copies, limites, verdict PASS ou FAIL localisé.

## Tranche V2 — Zink, puis Hyprland seulement si V1 passe

- D'abord OpenGL par Zink sur Venus : `glxinfo` ou équivalent, rendu simple mesuré, comparaison au llvmpipe actuel mesuré à environ 1,4 fps sous charge plein écran.
- Ensuite seulement, Hyprland sur ce chemin, en session expérimentale séparée, sans toucher à la session SHM qualifiée ni au watcher existant. Mesures : fps au repos et sous charge, temps de commit, CPU guest et hôte, drops, stabilité au moins 5 minutes de flux continu.
- Critères V2 : chiffres comparables à la référence SHM/llvmpipe, stabilité démontrée, aucun impact sur les modes K5 et M1. Sinon, rapport d'échec localisé et arrêt.
- Rapport V2 : mesures comparatives, captures ou logs à l'appui, limites, recommandation argumentée : poursuivre, garer ou abandonner Venus pour APKarchy. La décision appartient à Rom.

## Interdits

- Modifier K5, le code M1, debai-wl ou le démarrage normal sans arrêt et justification préalable.
- Télécharger, remplacer, reconstruire, effacer ou muter le rootfs existant. Écrire dans le rootfs pour stager Venus.
- Désinstaller l'APK, changer de package ou de signature, installer un candidat sans APK de rollback identifié, installer sur CI rouge.
- Copier du code DroidX sans licence, ou reprendre un patch GPL/MIT sans attribution et provenance.
- Fusionner, taguer, publier, ouvrir une release, étendre le périmètre à la caméra, à l'audio, à Docker, au bureau X11 ou aux patches noyau de performance. Ceux-ci feront l'objet de lots séparés si Rom le décide.
- Présenter une intention, un log partiel ou un succès local comme une preuve matériel. Distinguer conçu, implémenté, compilé, testé et validé sur le S24+, avec provenance de chaque chiffre.

## Rapport attendu à chaque tranche

Un rapport unique par tranche, en français, contenant : commit de base et tête, branche, fichiers touchés, provenance et licence des reprises, commandes et tests exacts, sorties pertinentes, mesures chiffrées, critères passés ou échoués un par un, limites honnêtes, état de K5, M1 et du rootfs après le test, et la prochaine étape proposée sans l'exécuter. Aucun rapport ne doit annoncer un PASS global si un critère de la tranche n'est pas rempli.

## Arrêt

Arrête-toi après le rapport de chaque tranche et attends le GO de Rom pour la suivante. Si un interdit devrait être franchi pour avancer, arrête-toi avant, explique le blocage et propose la plus petite alternative qui respecte les acquis.
