# Rapport appareil — APKarchy Venus/hostlink V0 vc29, ioctl ENOTTY

Test S24+ Rom 2027-01-02, vc29 booté guest-ready, root guest, commande `/mnt/apkarchy-hostfs/hostlink_v0_guest_test v0-hostlink-test` :

```text
V0_GUEST_BEGIN sock=v0-hostlink-test
V0_GUEST_HOSTLINK_MODE=600
V0_GUEST_UNAUTHORIZED_CONNECT_DENIED=1 errno=25
V0_GUEST_CONNECT_FAIL: Inappropriate ioctl for device
```

Diagnostic guest : `/dev/hostlink` présent `crw------- 1 root root 10, 256`, `dmesg | grep -i hostlink` vide.

Acquis : boot candidat, mode 0600, refus non autorisé. Non prouvés : connexion autorisée, message, fd, mémoire partagée, motif.

Hypothèse Muse : décalage numéros ioctl ou structure entre test guest et driver noyau patché, ou driver enregistré sans handler ioctl attendu. Correctif borné demandé à Iceman avec comparaison source des constantes des deux côtés.
