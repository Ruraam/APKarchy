# Message Iceman — probe M1, 2026-12-30

Iceman, exécution ADB probe M1 sur S24+, GO Rom.

Contexte : APKarchy 0.1.9 versionCode 23, kernel M1 épinglé
`libuml-m1-physmem.so` SHA-256
47895ce0f3d5ce673d8b2bf036561e763cf725212c323bc59ac351217e334780,
CI #31 run 52830608675, commit e6a38e2. Le guest boote jusqu'au login
(physmem-complete, guest-ready-systemd). Le probe ne se déclenche pas
tout seul : le dialogue de l'app dit de lancer ahb-probe après démarrage
avec APKARCHY_M0_SOCKET=@apkarchy-m1-physmem.

Mission :
1. Vérifier que la session M1 tourne (ne pas arrêter, ne pas effacer de
   données, ne pas toucher au rootfs 19 793 969 152 octets ni à K5).
   Si elle ne tourne plus, le dire et attendre Rom, ne pas relancer seul.
2. Récupérer ahb-probe-arm64 de Ruraam/Ruraam-Xclipse CI #62
   run 52745010423, artefact ahb-dmabuf-m0-arm64-ndk-r27c,
   SHA-256 attendu
   97a9da02bee4a0fa98b25b1ad43f546aa819b16d55babe7c366ef00eda6ddf9d.
   Arrêt si hash différent.
3. Lancer la sonde sur le téléphone avec
   APKARCHY_M0_SOCKET=@apkarchy-m1-physmem, capturer sortie complète
   et code retour.
4. Récupérer la fin du journal APKarchy après l'envoi.
5. Rapport : marqueurs M1_FD_RECEIVED, motifs croisés, identité
   memtable, compteurs copies/shadow/staging, M1_RESULT, ou erreur
   exacte avec errno. Aucun PASS sans les marqueurs.

Interdits : aucun merge, aucun push, aucune installation, aucun
effacement, rootfs et K5 intacts.
