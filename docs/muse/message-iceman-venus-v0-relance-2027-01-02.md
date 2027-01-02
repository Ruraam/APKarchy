# Message Iceman — APKarchy Venus/hostlink V0, relance exécution

Préparé par Muse le 2027-01-02. Constat de Rom sur capture : Iceman s'est arrêté après l'accusé de réception de la contrainte Wayland, sans implémentation. Ce message le relance dans le périmètre déjà autorisé : GO V0 implémentation et push GitHub (`docs/audits-muse@5de835e`), addendum Wayland (`5014a70`), arrêt avant installation, V1 et fusion.

---

Iceman, tu t'es arrêté après l'accusé de réception. Ce n'est pas une implémentation. Le GO de Rom est déjà donné, tu n'as pas à attendre une confirmation supplémentaire. Exécute maintenant la tranche V0 complète, dans ce cadre exact :

1. Pars de ta branche locale exp/venus-hostlink-spike, base ae02bd89120570c6bc237d625afcb4e1fd4a092f. Vérifie git status et rapporte tout écart avant d'écrire.
2. Implémente le noyau candidat séparé, base zalexdev/linux-um-arm64@32e5e10b, patches hostlink DroidX 0001/0003/0004/0005 de ecooxai/droidx@bc0e3cc, GPLv2 attribuée fichier par fichier, memfd du patch 0003 accepté pour ce seul candidat, permissions durcies, jamais /dev/hostlink en 0666.
3. Destination Wayland/Hyprland/Omarchy uniquement, aucun X11/Xorg/Aurora/dummy/DAMAGE/WSI X11. V0 transport neutre compatible WSI Wayland Mesa/Venus, allocateur Aquamarine/Hyprland, présentation debai-wl/AHB en V2.
4. Mode expérimental dans le même APK, désactivé par défaut, même package, même signature, versionCode supérieur, modes K5 et M1 inchangés. Programme guest de test du canal : message, fd, mémoire hôte partagée, motif guest relu hôte, compteurs de copie, permission refusée non autorisé. Assets hors rootfs uniquement.
5. Workflow : branche exemptée de build-guest, release rootfs épinglée réutilisée exactement, assertion tag et SHA-256.
6. Commit, push de exp/venus-hostlink-spike sur Ruraam/APKarchy pour audit Muse, CI verte complète si elle se déclenche, build-guest skipped prouvé. Si la CI est rouge, corrige dans le périmètre V0 ou arrête-toi avec le log exact.

Interdits inchangés : K5, M1, debai-wl et rootfs de 19 793 969 152 octets intacts, aucun code DroidX sans licence, aucune extension Venus/Zink/Hyprland dans ce lot, aucune fusion, tag, release ni installation sur le téléphone.

Ne réponds pas par un accusé de réception. Travaille jusqu'au rapport final : base et tête poussée avec hashes, lien de branche, fichiers touchés, provenance, diff de config noyau contre K5, état CI exact avec lien du run, tests et sorties, critères V0 distinguant conçu, implémenté, compilé, testé, validé sur appareil, limites, état K5/M1/rootfs. Arrêt après ce rapport, avant installation et avant V1.
