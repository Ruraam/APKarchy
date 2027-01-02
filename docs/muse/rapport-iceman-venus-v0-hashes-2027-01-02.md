# Rapport Iceman — APKarchy Venus/hostlink V0, identification APK

Relayé par Rom le 2027-01-02, lecture seule, aucun rebuild/CI/install/push/merge/tag/release.

## APK candidat V0

- Run `53237613705` success, tête `67a5371d2c6b633a5b7064f5b7417b72e530d60a`, branche `exp/venus-hostlink-spike`.
- Artefact `apkarchy-venus-hostlink-v0` id `18442045316`, non expiré, 15 269 240 octets, digest `sha256:5010802a47e3f7171f7dd325a9fb7865ff42b38f730846cd1a961fcdaeb21b6c`.
- APK `app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `52dd92aacbe6dab88d4dfc3927a137aff5d36f48b2c7d496744166c313ca0dba`, 15 142 234 octets.
- Package `dev.ruraam.apkarchy`, versionCode 26, versionName 0.1.11.
- Certificat SHA-256 `c5bddb73ae95f702fedf1be3f6779a3f8d32d4ed45532d206313e0d4ef1ec18f`, v2 vérifié.

## APK rollback

- Run `53211669535` success, tête `ae02bd89120570c6bc237d625afcb4e1fd4a092f`.
- Artefact `apkarchy-m1-physmem-prototype-b` id `18430891722`, non expiré avant `2027-01-31T22:59:15Z`, 104 945 736 octets, digest `sha256:46ca33e36c7f256bcaf32c524f63f241e22bda1d706b94cc6f6d8fbe79d2236a`.
- APK SHA-256 `60d2358bb8de874d3ce2660e5d9c8bb5cb689251ca02efe0d2a04292cf627570`, 105 059 493 octets.
- Package `dev.ruraam.apkarchy`, versionCode 25, versionName 0.1.11, même certificat que le candidat.
- Rollback par-dessus le candidat : downgrade 26 vers 25, `adb install -r -d` requis, jamais désinstallation ni effacement des données.

## Confirmations

K5 et M1 immuables réutilisés, rootfs 19 793 969 152 octets intact, aucun X11, mode V0 désactivé par défaut, aucune installation, arrêt avant V1.

## Audit Muse

Les deux hashes manquants sont fournis, signature identique vérifiée. Réserve procédure : le rollback manuel depuis le téléphone peut être refusé par Android en downgrade ; la voie sûre est `adb install -r -d` ou un APK rollback reconstruit en versionCode supérieur sur GO distinct si le retour devient nécessaire. Installation candidat seulement sur GO distinct de Rom, une action par message.
