# Rapport appareil — APKarchy Venus/hostlink V0 vc28, boot PASS, serveur hôte refusé

Test S24+ de Rom le 2027-01-02, candidat vc28 installé par-dessus, session V0 démarrée 05:47:28Z.

Acquis prouvés : garde guest release passée, assets debai-wl stagés 5/5 missing=0, noyau candidat `V0-HOSTLINK` booté, argument `hostlink=` présent, rootfs 19 793 969 152 octets, guest systemd prêt, agent debai-wl prêt sur `/run/apkarchy/wayland-0`, login Omarchy tty1.

Échec restant, avant tout test transport :

```text
APKARCHY_V0_HOSTLINK_STAGED=1
APKARCHY_V0_HOST_TEST_START_FAILED err=java.io.IOException: Cannot run program "/data/user/0/dev.ruraam.apkarchy/files/uml-runtime/v0-hostlink/hostlink_v0_host_test": error=13, Permission denied
```

Cause : exécution d'un binaire depuis filesDir refusée par Android W^X/SELinux, risque signalé dès l'audit. Le guest n'a donc pas de serveur socket à joindre, critères message/fd/mémoire non encore prouvés.

Correctif borné demandé : serveur hôte exécuté depuis le répertoire natif de l'APK en jniLib, ou implémenté en Java/Kotlin dans l'app, voie la plus petite et sûre, garde CI, versionCode supérieur, CI verte, hashes, ré-audit avant réinstallation. Arrêt avant V1.
