# Message à Iceman — APKarchy Venus/hostlink V0, serveur hôte non exécutable

```text
APKarchy Venus/hostlink V0 — correctif borné après test appareil vc28, arrêt avant V1.

Contexte : branche exp/venus-hostlink-spike tête 5d1f4ba, base ae02bd8, CI run 53253410432 verte, APK vc28 SHA fb5fd8f216d9d31aeabef7ce5859bf1b490d0c3fa3fd1906b8d348fc54273cbe installé par Rom par-dessus, session V0 2027-01-02T05:47:28Z.

Acquis appareil prouvés : garde guest release passée, assets stagés 5/5, noyau candidat V0-HOSTLINK booté avec hostlink=, rootfs 19 793 969 152 octets, guest-ready-systemd, agent debai-wl prêt, login Omarchy tty1.

Échec exact, avant test transport :
APKARCHY_V0_HOSTLINK_STAGED=1
APKARCHY_V0_HOST_TEST_START_FAILED err=java.io.IOException: Cannot run program "/data/user/0/dev.ruraam.apkarchy/files/uml-runtime/v0-hostlink/hostlink_v0_host_test": error=13, Permission denied

Diagnostic Muse : exécution depuis filesDir refusée W^X/SELinux Android, risque signalé à l'audit. Pas de serveur socket, critères message/fd/mémoire non prouvés.

Correctif demandé, même branche, périmètre V0 uniquement :
1. Cause exacte fichier:ligne et inventaire de tout binaire exécuté depuis filesDir dans le chemin V0.
2. Serveur hôte exécutable légalement : jniLib dans le répertoire natif APK, ou serveur implémenté en Java/Kotlin dans l'app. Voie la plus petite et sûre, expliquée, protocole test inchangé, socket dédié app-private, permissions durcies, arrêt propre du serveur avec la session.
3. Garde CI : assertion présence du serveur dans l'APK final sous sa forme exécutable, aucun chemin filesDir exécuté en V0.
4. Rootfs jamais téléchargé/remplacé/effacé/muté, K5/M1 inchangés, aucun X11, Wayland/Hyprland/Omarchy, V0 désactivé par défaut.
5. versionCode supérieur à 28, même package/signature, push GitHub, CI 100 % verte build-guest exempted skipped, aucun merge/tag/release/installation.
6. Rapport final : diff, run CI lien, hash/taille/versionCode/certificat, rollback vc25 inchangé, commande guest exacte du test, critères sans gonfler, arrêt avant réinstallation et V1. Ré-audit Muse avant nouvel essai.
```
