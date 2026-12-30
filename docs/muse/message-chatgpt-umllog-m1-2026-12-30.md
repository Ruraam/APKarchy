# Message ChatGPT — uml.log M1, 2026-12-30

ChatGPT, extrait uml.log reçu, GO Rom.
Session probe v24 : 36916 M1_M0_FD_IDENTITY=PASS ino=247741,
36924 guest_header_wait errno=110, 36925 listener.
Absents partout : M1_FD_QUEUED, M1_FD_INSTALL, M1_FD_RECEIVED,
M1_GUEST_RESULT, M1_SET_MEM_TABLE, M1_GUEST_RANGE, debai_m1.

Donc aucun marqueur côté kernel guest après identité fd backend.
Diagnostique au code : le worker install est-il seulement
déclenché, ses logs existent-ils, le thread pilote démarre-t-il,
wait_ready se réveille-t-il. Correctif groupé minimal avec
marqueurs à chaque étape, prévalidation réelle avant push,
une CI 100 % verte. Si le correctif touche le kernel, le dire
avant : nouveau kernel à épingler, pas de recompilation cachée.
K5/rootfs intacts, aucun merge.
