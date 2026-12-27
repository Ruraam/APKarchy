# APKarchy/DebAI — Mandat Iceman : correctif lot 2 quinquies (2026-12-27)

Cinquième audit ChatGPT : NO-GO, bloquant B4 driver.
Même cadre : branches isolées sans CI, arrêt avant l'appareil, tout poussé
sur GitHub, rien en local seulement, rootfs intouché, K5 seul runtime.

## Corrections exigées, rien d'autre

- **B4 raccordement poll** : ajouter `.poll = debwl_poll` dans `debwl_fops`
  du patch driver DebAI, et la copie APKarchy du patch si elle existe encore
  dans le chemin de build. Sans ce raccordement, `/dev/debai-wl` n'expose pas
  les releases à `poll()` et peut apparaître constamment prêt.
- **Contrôle workflow renforcé** : exiger l'affectation exacte `.poll = debwl_poll`
  dans le patch, pas seulement la présence du symbole `debwl_poll`.
- **Test** : descripteur non lisible à vide, lisible après notification,
  non lisible après drainage — au niveau possible sans arbre K5 ni appareil,
  méthode et limites rapportées honnêtement.
- Pin et workflow réalignés sur le nouveau SHA DebAI corrigé exact, vérifié après push,
  blocs shell revérifiés syntaxiquement.

## Preuves exigées

Compilation agent et backend inchangés ou revérifiés, tests verts, contrôle
workflow rapporté. K5 et VirtIO réel prouvés ensuite par CI et qualification.

## Rapport attendu

Correction B4, branches et HEAD exacts, preuves exécutées, limites.
Retour Muse puis ré-audit ChatGPT avant intégration CI.
