# APKarchy/DebAI — Mandat Iceman : correctif lot 2 sexies (2026-12-27)

Sixième audit ChatGPT : NO-GO intégration, deux bloquants.
Même cadre : branches isolées sans CI, arrêt avant l'appareil, tout poussé
sur GitHub, rien en local seulement, rootfs intouché, K5 seul runtime.

## Corrections exigées, rien d'autre

- **B4 saturation driver** : quand la file `releases[]` du driver est pleine
  (64), une notification valide ne doit jamais être perdue ni le buffer virtqueue
  recyclé en abandonnant l'événement. Backpressure réelle backend-driver ou
  conservation et reprise : l'événement reste récupérable jusqu'à drainage.
  Démontrer l'invariant : notifications publiées = lues = acquittées, même saturé.
- **B5 release inconnue** : dans `tx_drain_releases()`, une release ne correspondant
  à aucun slot actif ou retiré reçoit un traitement terminal explicite :
  ACK idempotent ou rejet terminal reconnu par le backend, sans libérer un slot
  d'une génération plus récente. Aucun `continue` sans issue terminale.
- Tests déterministes des deux cas : saturation file driver au-delà de 64 sans
  perte, release inconnue traitée terminalement sans effet sur les slots vivants.
  Méthode et limites rapportées honnêtement sans arbre K5 ni appareil.
- Pin et workflow réalignés sur le nouveau SHA DebAI corrigé exact, vérifié après
  push, contrôles workflow étendus si nécessaire, blocs shell revérifiés.

## Preuves exigées

Compilation agent aarch64, harnais exécuté, backend tests verts, résultats réels.
K5 et VirtIO réel prouvés ensuite par CI et qualification.

## Rapport attendu

Corrections par constat, branches et HEAD exacts, preuves exécutées, limites.
Retour Muse puis ré-audit ChatGPT avant intégration CI.
