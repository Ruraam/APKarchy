# APKarchy/DebAI — Mandat Iceman : correctif lot 2 septies (2026-12-27)

Septième audit ChatGPT : NO-GO intégration, deux bloquants.
Même cadre : branches isolées sans CI, arrêt avant l'appareil, tout poussé
sur GitHub, rien en local seulement, rootfs intouché, K5 seul runtime.

## Corrections exigées, rien d'autre

- **B4 débordement sans écrasement** : remplacer l'overflow mono-entrée par une
  conservation bornée qui ne peut jamais écraser une release, ou démontrer
  formellement, code à l'appui, l'invariant rendant une seconde notification
  distincte impossible quand l'overflow est occupé, générations obsolètes incluses.
  Aucun `WARN_ON_ONCE` suivi d'écrasement. Test déterministe au-delà de la capacité.
- **B5 sémantique terminale vérifiable** : définir un résultat terminal explicite
  pour releases inconnues et obsolètes, distinct côté backend et driver, sans
  transformer tout statut non nul en `-ESTALE` ambigu. Tests couvrant les réponses
  backend réelles, dont `STATUS_SLOT` et le rejet terminal, pas seulement l'ACK simulé réussi.
- Pin et workflow réalignés sur le nouveau SHA DebAI corrigé exact, vérifié après
  push, contrôles workflow étendus si nécessaire, blocs shell revérifiés.

## Preuves exigées

Compilation agent aarch64, harnais exécuté, backend tests verts, résultats réels.
K5 et VirtIO réel prouvés ensuite par CI et qualification.

## Rapport attendu

Corrections par constat, branches et HEAD exacts, preuves exécutées, limites.
Retour Muse puis ré-audit ChatGPT avant intégration CI.
