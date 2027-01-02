# Rapport Iceman — APKarchy Venus/hostlink V0, correctif assets, CI verte

Relayé par Rom le 2027-01-02. Branche `exp/venus-hostlink-spike` tête `5d1f4ba7dd35d882c72dd66a7517a3ccdd9e9875`, base `ae02bd8`, CI run `53253410432` success, `build-guest (exempted)` skipped.

Cause : `UmlService.stageWaylandProbe` ligne 2222, asset `debai-wl/wayland-probe` absent de l'APK V0 sans build-guest. Inventaire complet 12 assets, 11 absents vc27, tous présents vc28 après restaging K5 immutable run 52230936999 et overlay SHM immutable run 52586455891 vérifié SHA/provenance, même voie que M1. Garde CI inventaire APK, ayant échoué une première fois sur overlay SHM manquant puis passé.

Candidat vc28 : SHA-256 `fb5fd8f216d9d31aeabef7ce5859bf1b490d0c3fa3fd1906b8d348fc54273cbe`, 110 137 413 octets, certificat identique rollback. Rollback vc25 inchangé.

Critères : implémenté/compilé/testé CI, non validé appareil. Aucune installation, arrêt avant réinstallation et V1.

Audit Muse : rapport conforme, GO technique pour proposer la réinstallation vc28 par-dessus sur GO distinct de Rom, une action par message.
