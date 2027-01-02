# Rapport appareil — APKarchy Venus/hostlink V0 PASS S24+

Test Rom 2027-01-02, vc30, session V0 `versionCode=30`, rootfs 19 793 969 152 octets, serveur hôte démarré depuis nativeLibraryDir.

Résultat guest :

```text
V0_GUEST_BEGIN sock=v0-hostlink-test
V0_GUEST_HOSTLINK_MODE=600
V0_GUEST_UNAUTHORIZED_CONNECT_DENIED=1 errno=2
V0_GUEST_CONNECTED fd=4
V0_GUEST_MEMFD_WRITTEN bytes=33
V0_GUEST_SENT bytes=8 fd=5
V0_GUEST_RECV bytes=5 msg=V0_FD fd_count=1
V0_GUEST_END=PASS
```

V0 transport validé appareil : boot candidat, mode 0600, refus non autorisé, connexion, mémoire écrite, envoi message+fd, réception message+fd.

Réserve honnête : le journal collé ne montre pas `V0_HOST_RESULT=PASS copies=0` côté serveur hôte, sa sortie n'est pas capturée dans uml.log. Le PASS guest prouve l'échange complet avec réponse serveur, pas le compteur de copies hôte.

Prochain pas : V1 Venus/Vulkan seulement sur GO distinct de Rom.
