# Rapport Iceman — APKarchy Venus/hostlink V0, correctif guest release

Relayé par Rom le 2027-01-02. Branche `exp/venus-hostlink-spike` tête `c5fb5bad3c6678d825e981542770358f6568c45a`, base `ae02bd8`, CI run `53250340142` success, `build-guest (exempted)` skipped.

Cause : `UmlService.ensureGuestImage()` refusait le démarrage car le digest installé `349f4a49…` (`arch-rootfs-51869548063`) différait du pin embarqué vc26 `5d448778…` (`arch-rootfs-51654181280`). Garde saine, faux refus par métadonnées.

Correctif : alignement du pin guest sur l'état installé/rollback, `GuestImageGuard` extrait avec tests reuse/refus mismatch/refus digest inconnu, versionCode 27, même package et signature, aucun contournement de la garde, aucun téléchargement ni mutation du rootfs.

Nouvel APK candidat : SHA-256 `e368435ac87bee2fc61034da7e7bde056a06560e829d90b116c98826c6ca0ff7`, 15 142 522 octets, vc27, certificat `c5bddb73ae95f702fedf1be3f6779a3f8d32d4ed45532d206313e0d4ef1ec18f`. Rollback vc25 inchangé SHA `60d2358bb8de874d3ce2660e5d9c8bb5cb689251ca02efe0d2a04292cf627570`.

Critères : conçu/implémenté/compilé/testé CI, non validé appareil. Aucune installation, arrêt avant réinstallation et V1.

Audit Muse : rapport conforme au diff vérifié, GO technique pour proposer la réinstallation vc27 par-dessus, une action par message, sur GO distinct de Rom.
