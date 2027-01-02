# Message à Iceman — APKarchy Venus/hostlink V0, ioctl ENOTTY

```text
APKarchy Venus/hostlink V0 — correctif borné après test appareil vc29, arrêt avant V1.

Contexte : branche exp/venus-hostlink-spike tête 5caa303, base ae02bd8, CI 53258331443 verte, APK vc29 SHA 376aec6e842e0773859e0d772732e97bb794e3ca702d35bb71bb898f6c964a91 installé par Rom, boot V0 guest-ready, root guest.

Résultat commande /mnt/apkarchy-hostfs/hostlink_v0_guest_test v0-hostlink-test :
V0_GUEST_BEGIN sock=v0-hostlink-test
V0_GUEST_HOSTLINK_MODE=600
V0_GUEST_UNAUTHORIZED_CONNECT_DENIED=1 errno=25
V0_GUEST_CONNECT_FAIL: Inappropriate ioctl for device

Diagnostic guest : /dev/hostlink présent crw------- 1 root root 10, 256 ; dmesg | grep -i hostlink vide.

Acquis : boot, mode 0600, refus non autorisé. Non prouvés : connexion autorisée, message, fd, mémoire, motif.

Correctif demandé, même branche, V0 uniquement :
1. Cause exacte fichier:ligne des deux côtés : numéros ioctl, structures et handler driver dans les patches hostlink, contre constantes du test guest. Montrer les valeurs numériques comparées.
2. Aligner test et driver sur le contrat réel des patches GPLv2, sans inventer de nouveau protocole. Si le handler manque côté driver à cause de l'application des patches, le prouver et corriger l'application.
3. Garde CI : assertion automatique que constantes test guest et driver concordent, échec franc sinon.
4. Rootfs intouchable, K5/M1 inchangés, aucun X11, Wayland/Hyprland/Omarchy, V0 désactivé par défaut.
5. versionCode supérieur à 29, même package/signature, push GitHub, CI 100 % verte build-guest skipped, aucun merge/tag/release/installation.
6. Rapport final diff, run CI, hash/taille/versionCode/certificat, rollback vc25, critères sans gonfler, arrêt avant réinstallation/V1, ré-audit Muse.
```
