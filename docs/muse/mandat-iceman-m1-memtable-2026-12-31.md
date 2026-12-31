# Mandat Iceman — correctif M1 memtable, 2026-12-31

## Contexte complet
APKarchy M1 physmem, branche exp/m1-physmem-prototype-b, tête 0e5c512, CI #44 verte, APK 0.1.11, kernel instrumenté b4b58ee3 réutilisé, jamais recompilé.
v25 : CROSS_PATTERN PASS zéro copie, blocage backend_memtable_identity errno=5.
v26 : régression guest_header_wait errno=110 après SCM_RIGHTS_FORWARD PASS.
Rapport docs/audits-muse@031842c.

## Travail, un seul lot groupé
1. Stockage régions non destructif : set_regions ne doit plus écraser un SET_MEM_TABLE anticipé. Générations explicites, pas d'accumulation illimitée, pas de mélange de générations.
2. wait_for : ne plus rejeter immédiatement une région de même taille identité différente, attendre l'identité exacte dev/ino/size/offset/fd_size/gpa jusqu'à échéance.
3. Instrumentation : update_memory génération, set_regions nombre+identités, wait_for entrée/sortie candidats, point guest header.
Patch : patches/uml/m1-backend-protocol-features.patch, régénéré proprement, git apply --check PASS sur DebAI épinglé 4ee8eaf avant push.
Tests backend inclus.

## Interdits
Kernel, K5, rootfs, workflow hors nécessité prouvée, merge, installation.
CI 100 % verte ou rien.

## Fin
Push sur exp/m1-physmem-prototype-b, rapport complet : commit, diff résumé, CI, preuves.
