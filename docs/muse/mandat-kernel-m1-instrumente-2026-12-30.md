# Mandat kernel M1 instrumenté, 2026-12-30 — GO Rom

Objectif unique : instrumenter le chemin guest M1 pour localiser
pourquoi aucun marqueur après M1_M0_FD_IDENTITY=PASS
(guest_header_wait errno 110, uml.log lignes 36916-36925).
Marqueurs déjà dans le kernel épinglé 47895ce0… mais absents du
log : M1_FD_QUEUED, M1_FD_RECEIVED, M1_GUEST_RESULT.

Cadre strict, non négociable :
- Même source zalexdev/linux-um-arm64@32e5e10b, même config K5
  option par option + seule CONFIG_DEBAI_M1_PHYSMEM=y, comparaison
  CI bloquante comme CI #31.
- Même chaîne K5 : NDK 27.0.12077973, cible
  aarch64-linux-android30, bionic, wrapper no-PIE. Interdits :
  glibc, android29, LLVM=1 écrasant la cible, contournement memfd.
- Seul changement kernel : marqueurs M1_GUEST_DRIVER_INIT,
  M1_GUEST_THREAD_START, M1_GUEST_WAIT_READY_BEGIN/END,
  M1_VU_SHARED_LOOKUP_RX, M1_FD_QUEUE_BEGIN/QUEUED/FAIL,
  M1_WORKER_BEGIN, M1_WORKER_STAGE, M1_FD_READY_WAKE,
  M1_GUEST_HEADER_WRITE. Aucun changement de comportement.
- Backend : marqueurs avant/après shared_object_lookup + ACK,
  annonce PROTOCOL_FEATURES mode M1 seulement inchangée.
- Prévalidation réelle avant push : patches régénérés par git diff
  (jamais de compteurs à la main), git apply --check sur checkout
  épinglé, preuves dans le rapport. Si prévalidation impossible,
  le dire avant push, ne pas brûler de CI.
- Un seul commit groupé, une seule CI, 100 % verte avant
  installation. Nouveau kernel : nouvel artefact, SHA-256,
  épinglage explicite, ancien kernel 47895ce0… conservé en réserve.
- APK version incrémentée, signature permanente c5bddb73…,
  K5 et rootfs intacts, aucun merge sans GO distinct.
- Rapport : cause visée, fichiers, preuves prévalidation, run CI,
  hashes kernel/stub/APK, marqueurs attendus au test probe.
