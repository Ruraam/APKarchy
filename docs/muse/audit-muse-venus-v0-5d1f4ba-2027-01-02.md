# Audit Muse — APKarchy Venus/hostlink V0 @ 5d1f4ba

La garde assets a fait son travail : CI précédente rouge car `apkarchy-wayland-frame-streamer` et runtime SHM absents, l'overlay SHM immutable de M1 manquait au workflow V0.

Correctif vérifié : téléchargement de l'artefact SHM immutable run `52586455891`, vérification SHA256SUMS et hashes individuels, provenance manifest r5 aquamarine/Hyprland assertée, overlay streamer/fps-generator/runtime.tgz/manifest comme M1, en plus des assets K5. Garde des 12 assets conservée, échec franc.

CI run `53253410432` en cours. Réinstallation seulement après verte complète, hash vc28, rapport final, GO distinct de Rom. Arrêt avant V1.
