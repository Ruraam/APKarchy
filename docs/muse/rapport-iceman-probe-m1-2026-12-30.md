# Rapport Iceman — probe M1, 2026-12-30 (relayé par Rom)

Session M1 active, guest login, rootfs/K5 intacts. ahb-probe-arm64
SHA-256 vérifié 97a9da02bee4a0fa98b25b1ad43f546aa819b16d55babe7c366ef00eda6ddf9d.

Tentative 1 shell adb : M0_RESULT=UNKNOWN SCM_RIGHTS_send errno=13
Permission denied (cross-UID socket abstrait app).

Tentative 2 run-as dev.ruraam.apkarchy : envoi fd effectué,
AHB_PROBE_RESULT=PASS, AHB_DMABUF_RESULT=PASS, exit 0,
M0_RESULT=UNKNOWN operation=backend_req_channel errno=5 I/O error.
Identité sonde : dev=9 ino=238992 size=8294400.

Journal APKarchy :
- M1_M0_FD_IDENTITY=PASS dev=9 ino=238992 size=8294400 offset=0 length=8294400 fd=9
- M1_RESULT=BLOCKED stage=backend_req_channel errno=5
  detail=backend request channel not negotiated
- M1_RESULT=BLOCKED stage=listener, même cause

Absents : M1_FD_RECEIVED, motifs croisés, identité memtable,
compteurs copies/shadow/staging. Verdict : pas de PASS M1.
Le fd DMA-BUF est reçu et identifié côté backend ; le handoff
échoue avant réception kernel/memtable/motifs, canal backend
req non négocié.
