# Rapport Iceman probe M1 v26, 2026-12-31

ADB 192.0.0.4:36925 connectée après pair, SM-S926B, APK 0.1.11 CI #44, kernel b4b58ee3.
Probe hash 97a9da02 MATCH, run-as, socket @apkarchy-m1-physmem.
Sortie : AHB PASS, DMABUF PASS, M0_RESULT UNKNOWN guest_header_wait errno=110.
uml.log séquence récente ino=659644 : M1_M0_FD_IDENTITY PASS, SHARED_LOOKUP ACK ack=0, SCM_RIGHTS_FORWARD PASS, puis M1_RESULT BLOCKED guest_header_wait errno=110.
Séquence précédente ino=269828 : CROSS_PATTERN PASS copies/shadow/staging 0, puis BLOCKED backend_memtable_identity errno=5.
M1_BACKEND_MEMTABLE_IDENTITY absent.
