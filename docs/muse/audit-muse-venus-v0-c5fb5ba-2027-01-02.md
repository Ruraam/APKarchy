# Audit Muse — APKarchy Venus/hostlink V0 @ c5fb5ba

Correctif guest release, branche `exp/venus-hostlink-spike` tête `c5fb5ba`, CI run `53250340142` en cours.

Cause exacte confirmée : `UmlService.ensureGuestImage()` comparait le digest installé `349f4a49…` (`arch-rootfs-51869548063`, état réel du S24+) au digest embarqué par défaut `5d448778…` (`arch-rootfs-51654181280`) et refusait le démarrage. Faux refus, garde saine.

Diff vérifié, 5 fichiers : workflow et `build.gradle.kts` alignent tag et digest sur l'état installé, versionCode 27, `GuestImageGuard` extrait avec tests reuse même release, refus mismatch, refus digest inconnu. Aucun contournement de la garde, aucun téléchargement ni mutation rootfs.

Verdict : correctif conforme. Réinstallation seulement après CI 100 % verte, rapport final avec hash APK vc27, ré-audit Muse et GO distinct de Rom. Arrêt avant V1.
