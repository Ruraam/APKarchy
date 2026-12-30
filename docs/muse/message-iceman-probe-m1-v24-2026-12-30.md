# Message Iceman — probe M1 v24, 2026-12-30

Iceman, exécution ADB probe M1 v24 sur S24+, GO Rom.
APKarchy 0.1.10 vc24, CI #33 verte run 52849571579, commit e1438a9,
kernel M1 épinglé réutilisé 47895ce0f3d5ce673d8b2bf036561e763cf725212c323bc59ac351217e334780,
backend corrigé PROTOCOL_FEATURES en mode M1 seulement.
Précédent : M1_M0_FD_IDENTITY=PASS puis backend_req_channel errno 5.

1. Vérifier session M1 v24 active, guest login. Si arrêtée, dire et
   attendre Rom. Rootfs/K5 intacts, aucun effacement.
2. ahb-probe-arm64 SHA-256
   97a9da02bee4a0fa98b25b1ad43f546aa819b16d55babe7c366ef00eda6ddf9d,
   arrêt si différent.
3. Lancer en run-as dev.ruraam.apkarchy avec
   APKARCHY_M0_SOCKET=@apkarchy-m1-physmem, sortie complète.
4. Fin journal APKarchy après envoi.
5. Rapport marqueurs : M1_FD_RECEIVED, motifs croisés, identité
   memtable, compteurs copies/shadow/staging, M1_RESULT, ou erreur
   exacte errno. Aucun PASS sans marqueurs.
Interdits : merge, push, installation, effacement.
