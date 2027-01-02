# Rapport Iceman — APKarchy spike Venus/hostlink, V0 analyse

Transcription intégrale du rapport Iceman relayé par Rom le 2027-01-02. Mandat de référence : `docs/muse/mandat-iceman-venus-hostlink-spike-2027-01-02.md`, audit : `docs/muse/audit-droidx-2027-01-02.md`, commit `9f2075116bde93faf9d2a64463c4c616669fc82d`, branche `docs/audits-muse`.

---

V0 exécutée (analyse/préparation locale uniquement), **arrêt avant V1**. Aucun push, aucune CI, aucune installation (et aucun GO distinct reçu).

- Mandat/audit lus: `docs/muse/mandat-iceman-venus-hostlink-spike-2027-01-02.md` + `docs/muse/audit-droidx-2027-01-02.md` (commit `9f2075116bde93faf9d2a64463c4c616669fc82d`, `docs/audits-muse`).
- Branche locale créée (sans push): `exp/venus-hostlink-spike` @ base `ae02bd89120570c6bc237d625afcb4e1fd4a092f` (`origin/exp/m1-physmem-prototype-b`). Diff code: aucun.
- Acquis intacts: K5 figé, M1 gardé de côté, rootfs 19 793 969 152 o intouché, aucun changement APK/signature/install.

**Choix V0 (avant implémentation lourde): Voie 1 — Hostlink (noyau candidat séparé, base `32e5e10b`) retenue.**
- Preuve: patches DroidX `0001/0003/0004/0005` (GPLv2, `ecooxai/droidx@bc0e3cc`) fournissent sockets unix hôte + fd + mémoire hôte partagée (`/dev/hostlink`) — primitives requises par Venus. À porter avec attribution/source GPLv2, permissions durcies (pas 0666), dossier/socket spike dédié, noyau distinct K5/M1.
- Voie 2 (proxy agent existant) non retenue: code APKarchy montre SCM_RIGHTS/fd confinés au protocole debai-wl/slots M1 (`DebaiMemoryBridge`/`m1_physmem.c`/vhost control) — pas de canal socket+mémoire générique; l’étendre = hostlink déguisé + risque régression.

**Critères V0:** runtime (boot noyau candidat, échange msg/fd/mem partagée motif+copies=0, permissions) = **NON EXÉCUTÉS** (aucun GO CI/install). Analyse/choix = fait. Aucune mesure runtime.

**Limites:** pas de diff config candidat, pas d’implémentation, pas de preuve device/sécurité/retour K5-M1.

**Prochaine étape proposée (en attente GO Rom distinct):** implémenter V0 voie 1 sur `exp/venus-hostlink-spike` (noyau candidat séparé, patch GPLv2 attribué, mode expérimental off par défaut, aucun touch rootfs/K5/M1), puis CI 100% verte (build-guest exempté) et tests device — uniquement après GO Rom. Stop.
