# Message ChatGPT — guest_header_wait, 2026-12-30

ChatGPT, revue après Iceman v24, GO Rom.
CI #33 verte, APK 0.1.10 vc24, kernel épinglé réutilisé.
Probe : fd envoyé, backend_req_channel disparu, nouveau blocage
M0_RESULT=UNKNOWN operation=guest_header_wait errno=110 timeout.
Marqueurs M1 absents dans le rapport, mais Iceman a lu logcat,
pas files/logs/uml.log.

Mission : diagnostiquer au code guest_header_wait : qui écrit
l'en-tête guest, quel pilote guest doit répondre, est-il présent
dans le rootfs actuel ou faut-il un module/service guest, timeout
combien. Correctif groupé minimal, prévalidation réelle avant
push (apply --check sur checkout épinglé), une CI 100 % verte,
kernel épinglé inchangé, K5/rootfs intacts, aucun merge.
Si le guest doit recevoir un composant, le dire clairement avec
le plus petit déploiement en place possible, sans remplacer le
rootfs.
