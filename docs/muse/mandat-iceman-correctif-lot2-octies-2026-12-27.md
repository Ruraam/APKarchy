# APKarchy/DebAI — Mandat exécutant : correctif lot 2 octies (2026-12-27)

Huitième audit ChatGPT : NO-GO, un seul bloquant B5 sémantique ACK.
Même cadre : branches isolées sans CI, arrêt avant l'appareil, tout poussé
sur GitHub, rien en local seulement, rootfs intouché, K5 seul runtime.

## Correction exigée, rien d'autre

- Traitement terminal confirmé réservé à `STATUS_RELEASE_TERMINAL` / `EALREADY`.
- `ESTALE`, `EPROTO`, `EINVAL`, `ENOENT` ne libèrent jamais un slot local et
  ne suppriment jamais un ACK en attente comme résolu : conservation ou erreur
  transport explicite, journalisée, sans désynchronisation silencieuse.
- Tests : ces rejets ne libèrent pas un slot encore occupé et ne résolvent pas
  l'ACK pending ; test distinct `STATUS_RELEASE_TERMINAL` résolvant un ACK
  obsolète ou déjà traité. Corriger le test qui validait le classement erroné.
- Pin et workflow réalignés sur le nouveau SHA DebAI corrigé exact, vérifié après
  push, blocs shell revérifiés.

## Preuves exigées

Compilation agent aarch64, harnais exécuté, backend tests verts, résultats réels.

## Rapport attendu

Correction, branches et HEAD exacts, preuves exécutées, limites.
Retour Muse puis ré-audit ChatGPT avant intégration CI.
