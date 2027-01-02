# Message Iceman — APKarchy Venus/hostlink V0, GO implémentation et push GitHub

Préparé par Muse le 2027-01-02. Décisions de Rom : M1 gardé de côté intact, tester dans le même APK sur une branche à part, memfd accepté pour le seul noyau candidat du spike, travail sur GitHub pour permettre l'audit Muse du diff. Ce message vaut GO d'implémentation V0 et de push de la branche `exp/venus-hostlink-spike` lorsqu'il est transmis par Rom. Il ne vaut ni GO d'installation sur le téléphone, ni GO V1, ni GO de fusion, tag ou release.

---

APKarchy — spike Venus/hostlink, tranche V0 implémentation, GO de Rom.

Contexte établi, à ne pas rouvrir :
- Mandat : `docs/muse/mandat-iceman-venus-hostlink-spike-2027-01-02.md`, audit : `docs/muse/audit-droidx-2027-01-02.md`, rapport V0 analyse : `docs/muse/rapport-iceman-venus-v0-analyse-2027-01-02.md`, branche `docs/audits-muse`.
- Ton rapport V0 analyse est validé : voie 1 hostlink retenue, voie 2 proxy agent écartée, branche locale `exp/venus-hostlink-spike` à la base `ae02bd89120570c6bc237d625afcb4e1fd4a092f`, aucun diff à ce stade.
- M1 est gardé de côté, intact, sans nouveau lot ni fusion. K5 est le noyau stable figé, intouchable. Le rootfs existant de 19 793 969 152 octets ne doit jamais être téléchargé, remplacé, reconstruit, effacé ou muté. Aucune écriture dans le rootfs pour ce spike.
- Memfd : Rom lève la réserve pour le seul noyau candidat du spike. Tu peux porter le patch DroidX `0003` avec sa partie memfd. K5 et M1 restent sans memfd ajouté.
- Même APK : même package, même signature permanente, versionCode supérieur, mode expérimental désactivé par défaut, démarrage normal K5 et mode M1 inchangés.
- Travail sur GitHub : Rom veut le diff poussé pour audit Muse. Tu as le GO pour pousser la branche `exp/venus-hostlink-spike` sur Ruraam/APKarchy. Aucune fusion, aucun tag, aucune release.

À implémenter, tranche V0 uniquement :
1. Noyau candidat séparé, distinct de K5 et du noyau M1, base épinglée `zalexdev/linux-um-arm64@32e5e10b`. Porte les patches hostlink DroidX `0001/0003/0004/0005` de `ecooxai/droidx@bc0e3cc`, GPLv2, avec attribution et provenance fichier par fichier. Corrige le défaut de sécurité : pas de `/dev/hostlink` en 0666, permissions par service, seuls les sockets du spike accessibles au processus guest concerné, dossier de sockets dédié au spike.
2. Config du noyau candidat comparée option par option contre K5, diff archivé dans le rapport, toute régression non justifiée rejetée. Chaîne de compilation conforme à K5 : NDK 27, `aarch64-linux-android30`, bionic, sauf justification explicite arrêtée avant push.
3. Mode expérimental dans le même APK, désactivé par défaut, action explicite pour l'activer, aucun changement de comportement des modes K5 et M1, prouvé par les tests existants.
4. Programme guest de test du canal : échange de message, réception d'un fd, mapping d'une mémoire hôte partagée, motif écrit côté guest relu côté hôte, compteurs de copie, test de permission refusée pour un processus guest non autorisé. Assets stagés hors rootfs uniquement.
5. Workflow : la branche `exp/venus-hostlink-spike` doit être exemptée de `build-guest`, réutilisation exacte de la release rootfs épinglée, assertion tag et SHA-256, job `build-guest` skipped dans la CI. Si le push déclenche une CI, elle doit aller au vert complet ; si elle est rouge, corrige dans le périmètre V0 ou arrête-toi avec le log exact, sans élargir le périmètre. CI 100 % verte ou rien pour installer, et aucune installation dans ce lot.

Interdits : modifier K5, le code M1 ou debai-wl ; toucher au rootfs ; changer package ou signature ; copier du code DroidX sans licence ; étendre à Venus, Zink, Hyprland, caméra, audio ou patches noyau de performance ; fusionner, taguer, publier ; installer quoi que ce soit sur le téléphone.

Rapport attendu, puis arrêt avant V1 : base et tête poussée avec hashes, lien de la branche, fichiers touchés, provenance et licence des reprises, diff de config noyau, état CI exact avec lien du run et `build-guest` skipped prouvé, tests locaux et leurs sorties, critères V0 un par un en distinguant conçu, implémenté, compilé, testé et validé sur appareil, limites honnêtes, état de K5, M1 et du rootfs. Les critères runtime sur le S24+ restent non exécutés tant que Rom n'a pas donné le GO d'installation distinct, avec APK de rollback identifié par hash.
