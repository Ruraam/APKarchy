# APKarchy — Mandat correctif CI #292 Hyprland (2026-12-28)

CI #292 rouge, étape Build experimental G2 vhost backend and guest agent,
exit code 1 après des logs montrant probe PASS, forwarder PASS 2x2 et frames
sauvegardées en mode capture. Cause exacte à établir depuis le journal complet.

## Correction exigée

- Identifier la première assertion ou commande en échec dans l'étape, pas seulement
  la dernière ligne. Vérifier toutes les assertions restantes de l'étape en une passe.
- Corriger la cause, sans affaiblir un contrôle utile ni rouvrir le transport qualifié,
  sans toucher rootfs, config K5 ni memfd.
- Branches isolées d'abord, tout poussé sur GitHub, rien en local seulement,
  aucun accès appareil.
- Sur GO explicite de Rom dans le message de transmission : avancer la branche CI
  vers le correctif et relancer la CI dans le même mandat, surveillance jusqu'au
  verdict, arrêt après la CI. Sans ce GO, arrêt avant la branche CI.

## Rapport attendu

Cause exacte, correction, branches et HEAD, verdict CI si relancée, artefacts
digest archive et SHA APK distingués, limites. Retour Muse.
