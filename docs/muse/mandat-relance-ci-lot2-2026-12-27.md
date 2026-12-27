# APKarchy — Mandat relance CI lot 2 (2026-12-27)

GO explicite de Rom le 2026-12-27 au soir : validation par la CI, pas d'atelier local.

## Opération autorisée, rien d'autre

- Avancer `fix/apk-rootfs-patch-button` de `a2e58d8` vers
  `fix/ci280-k5-patch-application` à `5ccf014a460caaf9dd7a9fbd52e2c4807c75a765`,
  sans force. Pin DebAI `6d2cd8217e2789e10ff6a43969707ea2a25f2354`.
- CI automatique déclenchée : la surveiller jusqu'au verdict, verte ou rouge.
- Arrêt après la CI. Aucun accès S24+/ADB, aucun déploiement rootfs,
  aucune fusion `main`, aucun tag ni release.
- Tout rapport sur GitHub, rien en local seulement. Rootfs intouché, K5 seul runtime.

## Rapport attendu

Verdict CI, numéro de run, harnais et tests exécutés, compilation K5 prouvée
ou échec exact, artefacts avec digest d'archive et SHA APK extrait distingués.
Retour Muse.
