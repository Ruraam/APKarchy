# Message ChatGPT — CI #32 rouge, correctif groupé, 2026-12-30

ChatGPT, GO Rom distinct après CI #32 rouge (run 52848174097).

Corrige en un seul commit groupé les deux défauts que tu as avoués :
1. hunk de patch au compteur de lignes incorrect ;
2. script de build en mode 100644 exécuté directement par le workflow.

Avant push, prouve localement : git apply --check passe, script
exécutable (mode 100755) ou workflow l'appelant via bash, test
PROTOCOL_FEATURES deux modes vert, annonce K5 inchangée hors M1.
Kernel M1 épinglé réutilisé SHA
47895ce0f3d5ce673d8b2bf036561e763cf725212c323bc59ac351217e334780,
aucune recompilation kernel, K5 et rootfs intacts.
Une seule CI ensuite, 100 % verte avant installation, APK 0.1.10
vc24 vérifié signature permanente. Aucun merge sans GO distinct.
Rapport : commit, preuves locales, run CI, hashes.
