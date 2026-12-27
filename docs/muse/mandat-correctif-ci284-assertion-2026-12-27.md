# APKarchy/DebAI — Mandat correctif CI #284 assertion driver (2026-12-27)

CI #284 rouge après UAPI créé : assertion workflow `READ_ONCE(d->removed)`
non satisfaite par le patch driver épinglé, qui contient `if (d->removed || d->failed)`.

## Correction exigée

- Auditer l'exigence : soit `READ_ONCE` est réellement nécessaire à la correction
  du driver, concurrence et accès concurrents prouvés, et le driver est corrigé
  proprement ; soit l'assertion est un reste d'une ancienne génération et elle est
  alignée sur le code audité B1 à B6, justification écrite. Aucun affaiblissement
  silencieux, aucune modification driver de complaisance.
- Vérifier toutes les assertions restantes du workflow contre le patch épinglé,
  en une passe complète, pour ne pas découvrir un échec par run.
- Branches isolées d'abord, tout poussé sur GitHub, rien en local seulement,
  rootfs intouché, K5 seul runtime, aucun accès appareil.
- Pin et workflow réalignés si le SHA DebAI change, vérifié après push.

## Suite selon GO de Rom

Sur GO explicite de Rom dans le message de transmission : avancer la branche CI
vers le correctif et relancer la CI dans le même mandat, surveillance jusqu'au
verdict, arrêt après la CI. Sans ce GO, arrêt avant la branche CI.

## Rapport attendu

Décision et justification, correction, branches et HEAD, verdict CI si relancée,
artefacts avec digest d'archive et SHA APK distingués, limites. Retour Muse.
