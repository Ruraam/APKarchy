# Rapport appareil — V1 vc32 démarre K5, pas V1

S24+ 2027-01-02 14:45 CET, vc32 installé par-dessus, bouton V1, confirmation conforme, boot guest-ready-systemd, login root. Script /mnt/apkarchy-hostfs/v1-venus/venus_v1_guest_test.sh absent, dossier v1-venus absent du hostfs.

Journal session 13:45:22Z : versionCode=32 mais APKARCHY_KERNEL_VARIANT=K5, commande libuml-k5.so, aucun argument hostlink=, aucun marqueur staging V1 ni serveur virglrenderer. Rootfs 19793969152 intact.

Diagnostic : câblage variante V1 retombe sur K5 par défaut, staging/serveur V1 jamais exécutés. Aucune preuve Vulkan.
