# Rapport Iceman — APKarchy Venus/hostlink V0, serveur hôte nativeLibraryDir, CI verte

Relayé par Rom le 2027-01-02. Branche `exp/venus-hostlink-spike` tête `5caa303c583856cb2840986979f37f950a778028`, base `ae02bd8`, CI run `53258331443` success, build-guest skipped.

Serveur hôte packagé jniLib `lib/arm64-v8a/libv0hostlink_server.so`, exécuté depuis nativeLibraryDir, jamais filesDir, protocole inchangé, garde CI présence jniLib et absence ancien chemin. Commande guest : `/mnt/apkarchy-hostfs/hostlink_v0_guest_test v0-hostlink-test`, succès attendu `V0_HOST_RESULT=PASS copies=0(shared_fd_mapping)`.

Candidat vc29 SHA `376aec6e842e0773859e0d772732e97bb794e3ca702d35bb71bb898f6c964a91`, 110 137 014 octets, certificat identique rollback vc25.

Audit Muse : diff 3 fichiers vérifié, GO technique pour proposer réinstallation vc29 par-dessus sur GO distinct, une action par message, puis boot V0 et commande guest dans le terminal invité.
