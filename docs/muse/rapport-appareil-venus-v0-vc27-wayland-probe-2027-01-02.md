# Rapport appareil — APKarchy Venus/hostlink V0 vc27, wayland-probe manquant

Test S24+ de Rom le 2027-01-02, candidat vc27 installé par-dessus.

Progrès : la garde guest release passe désormais, session V0 démarrée, backend debai-wl prêt :

```text
APKARCHY_STATE=starting
M1_BACKEND_STARTUP marker=m1-backend-protocol-features-v27p1 m1_enabled=false
debai-wl: listening on /data/user/0/dev.ruraam.apkarchy/files/uml-runtime/vhost.sock
APKARCHY_DEBAI_BACKEND_READY=1
APKARCHY_START_FAILED=java.io.FileNotFoundException: debai-wl/wayland-probe
APKARCHY_STATE=error
```

Cause probable : l'APK V0 sans build-guest ne contient pas l'asset `debai-wl/wayland-probe` attendu au démarrage, alors que l'APK rollback complet le contient. Aucun boot guest, rootfs intact.

Correctif borné demandé : embarquer l'asset manquant à l'identique du rollback, ou rendre la probe optionnelle en mode V0 seulement, sans affaiblir K5/M1, versionCode supérieur, CI 100 % verte, garde CI vérifiant la présence des assets de démarrage requis, hashes à jour, ré-audit Muse avant réinstallation. Arrêt avant V1.
