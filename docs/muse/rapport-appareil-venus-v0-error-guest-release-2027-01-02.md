# Rapport appareil — APKarchy Venus/hostlink V0, erreur guest release

Test S24+ de Rom le 2027-01-02, GO installation donné, procédure une action par message.

- APK candidat vc26 installé par-dessus, données conservées, bouton V0 présent, K5/M1 présents, état arrêté proprement avant test.
- Confirmation V0 correcte : noyau candidat distinct, même rootfs, aucun X11.
- Démarrage V0 : état `error` immédiat, aucun boot guest.
- Cause exacte dans le journal :

```text
APKARCHY_STATE=starting
===== APKARCHY SESSION =====
APKARCHY_START_FAILED=java.lang.IllegalStateException: A different Arch guest release is already installed; refusing destructive replacement
APKARCHY_STATE=error
```

Interprétation Muse : l'APK candidat V0 fait 15 142 234 octets contre 105 059 493 pour le rollback, car `build-guest` est exempté ; la garde de release guest compare la release embarquée/attendue à celle déjà installée et refuse, à raison, tout remplacement destructeur. Le mode V0 doit réutiliser le rootfs installé sans exiger la release guest embarquée, ou embarquer les mêmes métadonnées de release que l'APK rollback, sans jamais télécharger, remplacer ni muter le rootfs existant de 19 793 969 152 octets.

Correctif borné demandé à Iceman sur `exp/venus-hostlink-spike`, versionCode supérieur, CI 100 % verte, hashes candidat/rollback à jour, ré-audit Muse avant réinstallation. K5, M1, rootfs intacts, arrêt avant V1.
