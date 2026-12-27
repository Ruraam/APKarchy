# APKarchy/DebAI — Mandat Iceman : correctif lot 2 quater (2026-12-27)

Quatrième audit ChatGPT : NO-GO intégration, deux bloquants précis.
Même cadre : branches isolées sans CI, arrêt avant l'appareil, tout poussé
sur GitHub, rien en local seulement, rootfs intouché, K5 seul runtime.

## Corrections exigées, rien d'autre

- **B1 cycle d'arrêt réel** : `main()` ne doit pas retourner tant que des ACK
  restent en attente et que le transport est vivant. Boucle d'arrêt bornée mais
  réelle dans le processus : réessais ACK jusqu'à résolution complète ou transport
  prouvé mort (ENODEV/ENXIO/EBADF), journalisation explicite dans ce seul cas.
  Test déterministe du comportement d'arrêt complet, pas seulement de `tx_close()`.
- **Workflow shell** : corriger la ligne
  `grep -Fq 'return -EPROTO;' "$DRIVER_PATCH\"` en
  `grep -Fq 'return -EPROTO;' "$DRIVER_PATCH"`, puis vérifier syntaxiquement
  l'ensemble des blocs `run` du workflow (extraction et `bash -n` ou équivalent,
  résultat rapporté).
- **B2 réserve** : renforcer le test par un nouvel appel réel à `tx_configure()`
  après saturation et libération, au lieu d'appels manuels à `tx_retire()`.
- Pin et workflow réalignés sur le nouveau SHA DebAI corrigé exact, vérifié après push.

## Preuves exigées

Compilation agent aarch64, harnais étendu exécuté, backend tests verts,
vérification syntaxique workflow rapportée. K5 et VirtIO réel prouvés ensuite
par CI et qualification, le dire honnêtement.

## Rapport attendu

Corrections par constat, branches et HEAD exacts, preuves exécutées, limites.
Retour Muse puis ré-audit ChatGPT avant intégration CI.
