# Message à Iceman — APKarchy Venus/hostlink V0, asset wayland-probe manquant

```text
APKarchy Venus/hostlink V0 — correctif borné après test appareil vc27, arrêt avant V1.

Contexte : branche exp/venus-hostlink-spike tête c5fb5ba, base ae02bd8, CI run 53250340142 verte, APK vc27 SHA e368435ac87bee2fc61034da7e7bde056a06560e829d90b116c98826c6ca0ff7 installé par Rom par-dessus. Progrès : garde guest release passée, session V0 démarrée, backend debai-wl prêt, puis échec avant boot guest, journal exact de fin de session :

APKARCHY_STATE=starting
M1_BACKEND_STARTUP marker=m1-backend-protocol-features-v27p1 m1_enabled=false
debai-wl: listening on /data/user/0/dev.ruraam.apkarchy/files/uml-runtime/vhost.sock
APKARCHY_DEBAI_BACKEND_READY=1
APKARCHY_START_FAILED=java.io.FileNotFoundException: debai-wl/wayland-probe
APKARCHY_STATE=error

Diagnostic Muse : APK V0 sans build-guest, asset debai-wl/wayland-probe absent alors que le démarrage l'exige ; APK rollback complet vc25 le contient.

Correctif demandé, même branche, périmètre V0 uniquement :
1. Cause exacte au code fichier:ligne, inventaire complet des assets de démarrage requis par UmlService et présents/absents dans l'APK V0 comparé au rollback vc25, pas seulement wayland-probe, pour éviter un échec par asset.
2. Embarquer les assets manquants à l'identique du rollback, ou rendre optionnels en mode V0 seulement ceux qui ne servent pas au transport hostlink. Voie la plus petite et sûre, expliquée. K5/M1 inchangés dans leur comportement.
3. Garde CI : assertion de présence dans l'APK final de chaque asset de démarrage requis, échec franc si absent.
4. Rootfs 19 793 969 152 octets jamais téléchargé/remplacé/effacé/muté, garde guest release conservée, aucun X11, Wayland/Hyprland/Omarchy, V0 désactivé par défaut.
5. versionCode supérieur à 27, même package/signature, push GitHub, CI 100 % verte build-guest exempted skipped, aucun merge/tag/release/installation.
6. Rapport final : diff, run CI lien, hash/taille/versionCode/certificat nouvel APK, rollback vc25 inchangé SHA 60d2358bb8de874d3ce2660e5d9c8bb5cb689251ca02efe0d2a04292cf627570, critères sans gonfler, arrêt avant réinstallation et V1. Ré-audit Muse avant nouvel essai appareil.
```
