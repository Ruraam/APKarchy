# ChatGPT — cause backend_req_channel, 2026-12-30 (relayé par Rom)

Cause identifiée au code : kernel M1 négocie SLAVE_REQ via
VHOST_USER_F_PROTOCOL_FEATURES puis SET_SLAVE_REQ_FD, mais backend
Rust main.rs n'annonce que VIRTIO_F_VERSION_1 dans features(), pas
PROTOCOL_FEATURES. Le kernel n'envoie donc jamais le FD de requête,
set_backend_req_fd() jamais appelé, BackendReqSlot::wait() expire.
Explique M1_M0_FD_IDENTITY=PASS puis backend_req_channel errno 5.

Correctif : annoncer PROTOCOL_FEATURES seulement si
APKARCHY_M1_PHYSMEM=1, annonce K5 inchangée en mode normal, test
deux modes, réutilisation payload kernel CI #31 SHA 47895ce0…,
compilation backend+APK seulement, APK 0.1.10 vc24 visé.

Défauts avoués dans commit 201e561baab47c2c6f378df25123d8e511481196 :
hunk patch compteur lignes incorrect (git apply --check risque rejet),
script build mode 100644 exécuté directement par workflow.
CI #32 run 52848174097 en cours au rapport, aucun merge/installation,
pas de deuxième run sans autorisation distincte.
