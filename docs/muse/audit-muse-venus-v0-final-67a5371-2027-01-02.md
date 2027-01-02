# Audit Muse final — APKarchy Venus/hostlink V0 @ 67a5371

Rapport final Iceman relayé par Rom le 2027-01-02, branche `exp/venus-hostlink-spike` tête `67a5371d2c6b633a5b7064f5b7417b72e530d60a`, base `ae02bd8`, CI run `53237613705` success, `build-guest (exempted)` skipped. Tête et diff vérifiés par clone Muse : 15 fichiers, +2233/−12.

## Vérifié

- Config K5/V0 : `RESULT=PASS`, 1233 options K5, 1232 V0, seule différence fonctionnelle `CONFIG_UML_HOSTLINK=y`, 3 clés PAHOLE d'environnement explicites dont `CONFIG_PAHOLE_VERSION 125 -> 0`, zéro différence inattendue.
- Patch 0005 : fallback manuel borné au hunk `process.c`, log CI `process.c hunk applied manually (line-based)`, autres hunks propres, rejects restants fatals.
- K5 et M1 immuables stagés par hash, incohérence `libdebaivhost.so` documentée, rootfs épinglé asserté, build-guest skipped.
- Runtime câblé, tests packagés, chemin guest `/mnt/hostfs/hostlink_v0_guest_test`, aucun X11.
- Critères V0 honnêtement distingués : conçu/implémenté/compilé/CI vert, rien validé sur appareil.

## Manquant avant installation

- Hash SHA-256 de l'APK candidat du run `53237613705` non rapporté.
- APK de rollback identifié par hash non rapporté : l'APK actuellement installé chez Rom (base `ae02bd8`, versionCode 25) doit être identifié et disponible pour réinstallation par-dessus, jamais désinstallation.
- Procédure appareil une action par message à préparer : arrêt session, installation candidat par-dessus, vérification rootfs 19 793 969 152 octets, démarrage V0 explicite, commande guest, lecture motif hôte, arrêt propre, retour K5.

## Verdict

GO technique pour proposer l'installation à Rom, sous réserve des deux hashes ci-dessus. Installation seulement sur GO distinct de Rom, arrêt avant V1.
