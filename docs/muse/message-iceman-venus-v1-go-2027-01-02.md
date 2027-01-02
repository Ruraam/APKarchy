# Message à Iceman — APKarchy Venus V1 GO

```text
APKarchy Venus/hostlink — GO V1 preuve Vulkan Venus, arrêt avant V2.

Contexte établi, ne pas rouvrir : branche exp/venus-hostlink-spike tête 87c7916, base ae02bd8, V0 PASS appareil S24+ vc30 (boot candidat hostlink, mode 600, refus non autorisé, connexion, memfd, message+fd aller-retour), rapport docs/audits-muse@b6ec89f. Réserve V0 : compteur copies hôte non capturé dans uml.log.
M1 gardé de côté intact. K5 stable figé. Rootfs 19 793 969 152 octets intouchable. Même APK, même package, même signature permanente, installation par-dessus, rollback vc25 SHA 60d2358bb8de874d3ce2660e5d9c8bb5cb689251ca02efe0d2a04292cf627570.
Destination Wayland/Hyprland/Omarchy uniquement. Aucun X11, Xorg, Aurora, dummy, DAMAGE, WSI X11. V1 ne branche pas Hyprland.

Objectif V1 : prouver Vulkan guest via Mesa Venus + serveur virglrenderer Venus côté hôte Android, sur le GPU Xclipse 940 du S24+, transport hostlink V0.

Périmètre :
1. Même branche exp/venus-hostlink-spike, diff additif, mode expérimental séparé désactivé par défaut, bouton ou action explicite V1 distincte de V0, confirmation.
2. Serveur virglrenderer Venus côté hôte packagé dans l'APK, exécuté depuis nativeLibraryDir, jamais filesDir. Socket dans dossier app-private dédié, permissions durcies, arrêt propre avec la session.
3. ICD Mesa Venus guest stagé depuis l'APK vers hostfs ou temporaire guest, variables d'environnement, aucun pacman, aucune écriture /usr, aucune mutation rootfs.
4. Licences : patches noyau GPLv2, Mesa/virglrenderer MIT avec attribution et sources épinglées. Aucun code DroidX sans licence. Versions et commits amont épinglés, aucun téléchargement flottant.
5. Allocations AHB BLOB et synchronisation cache seulement si nécessaires à la preuve, documentées. Pas de présentation écran en V1.
6. Tests guest exacts à fournir : vulkaninfo résumé device, rendu offscreen déterministe avec checksum, vkcube ou équivalent headless si possible, mesures fps, CPU hôte/guest, copies, fences si observables.
7. Critères PASS V1 : device Vulkan guest = Xclipse via Venus, pas llvmpipe ; rendu offscreen checksum conforme ; aucun crash ; arrêt propre ; K5/M1/rootfs intacts. Si Venus retombe en llvmpipe, c'est FAIL explicite, pas PASS déguisé.
8. Gardes CI : présence serveur et ICD dans APK final, aucun chemin filesDir exécuté, aucun X11, inventaire assets, pin rootfs, hashes K5/M1, garde UAPI hostlink conservée, signature.
9. versionCode supérieur à 30, push GitHub pour audit Muse, CI 100 % verte build-guest skipped, aucun merge/tag/release/installation.
10. Rapport final : diff, versions épinglées, licences, run CI et lien, hash/taille/versionCode/certificat APK, rollback, commandes guest exactes, critères conçu/implémenté/compilé/testé CI/validé appareil sans gonfler, limites, arrêt avant réinstallation et avant V2 Zink/Hyprland. Ré-audit Muse avant essai appareil.
11. Si un choix V1 ferme la voie Wayland ou impose X11 : arrêt + rapport, ne pas contourner.
```
