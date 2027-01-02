# Audit Muse — APKarchy Venus/hostlink V0, fallback patch 0005

Note d'audit, branche `exp/venus-hostlink-spike`, tête rapportée `228bb42`, run CI `53232083031` en cours ; au contrôle Muse la branche est déjà resquashée à `c32ff49`, même base `ae02bd8`.

Le build V0 reproduit maintenant la base K5 par le script variant DebAI épinglé (`4ee8eaf`), puis applique les patches hostlink `0001/0003/0004` en strict. Le patch `0005` est tenté en direct, puis `--3way`, puis `--reject` avec correction manuelle bornée au seul hunk `arch/um/os-Linux/skas/process.c` : `proc_data->err = 0;` avant l'attente et traitement `SIGSYS` comme erreur de mapping. Tout autre reject restant est fatal, avec dump des `.rej` et sortie 1.

Réserve : après fallback, aucune assertion grep indépendante ne revérifie les deux lignes sémantiques dans `process.c` ; le rapport final doit montrer le chemin pris (direct, 3way ou manuel) et les lignes résultantes.

Verdict inchangé : aucune installation avant CI 100 % verte, rapport final relu, rollback identifié et GO distinct de Rom. K5, M1, rootfs intacts, arrêt avant V1.
