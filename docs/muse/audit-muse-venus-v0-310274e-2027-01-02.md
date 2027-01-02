# Audit Muse — APKarchy Venus/hostlink V0 @ 310274e

Correctif assets debai-wl, branche `exp/venus-hostlink-spike` tête `310274e`, CI run `53252366092` en cours.

Cause exacte : `UmlService.stageWaylandProbe` ligne 2222 ouvre `assets/debai-wl/wayland-probe` sans fallback, absent de l'APK V0 sans build-guest.

Inventaire Iceman : 12 assets rollback, 11 absents V0, seul `hyprland-first-frame.sh` présent. Diff vérifié, 2 fichiers : workflow restage tous `assets/debai-wl/*` depuis l'APK K5 immutable CI 293 déjà téléchargé, préserve le launcher local, garde CI vérifiant les 12 assets dans l'APK final, versionCode 28.

Réserve : assets restagés depuis K5 CI 293 et non du rollback M1 vc25, parité fonctionnelle à confirmer dans le rapport final, notamment frame streamer et runtime SHM. Aucun changement K5/M1, rootfs intact.

Verdict : conforme, réinstallation seulement après CI 100 % verte, hash vc28, rapport final et GO distinct de Rom. Arrêt avant V1.
