# APKarchy/DebAI — Mandat Iceman : correctif lot 2 B1 à B3 (2026-12-27)

Audit ChatGPT du lot 2 : NO-GO intégration, trois constats bloquants.
GO de Rom déjà donné pour le lot 2 ; ce correctif en fait partie, branches isolées
sans CI, arrêt avant l'appareil, tout poussé sur GitHub, rien en local seulement.

## Constats à corriger

- **B1, ACK perdu définitivement** : `tx_drain_releases()` retire la release de la
  file driver puis tente `ACK_RELEASE` ; en cas d'échec, aucune reprise possible.
  Correction : conserver la release jusqu'à ACK réussi, réessai borné et journalisé,
  ou état driver permettant la reprise. Une complétion = un slot libéré exactement une fois.
- **B2, slots retirés au resize jamais acquittés** : `tx_configure()` déplace les
  slots actifs dans `tx.retired[]`, mais le drainage ne cherche que `tx.slots[]`.
  Correction : rechercher aussi les slots retirés et acquitter leurs releases.
- **B3, backend abandonne sous saturation** : `read_release_stream()` jette la
  release quand la file bornée est pleine, sans backpressure ni réessai.
  Correction : backpressure sur le lecteur ou conservation pour réessai,
  aucune perte silencieuse, propriété démontrée par test.
- **Workflow APKarchy** : épingler réellement le nouveau commit DebAI lot 2 corrigé
  et vérifier l'ABI v3 et le nouveau patch, sinon la CI ne prouve pas le lot 2.

## Preuves exigées

Compilation agent aarch64 et backend release Rust récent, tests backend étendus
couvrant B1 (échec ACK et reprise), B2 (resize slot retiré acquitté),
B3 (saturation sans perte), résultats réels rapportés. Driver toujours non compilé
contre K5 ici : le dire, la CI le prouvera après audit de retour.

## Garde-fous

Branches `impl/lot2-event-driven-release` des deux dépôts, aucune CI, aucun push
`main`/branche CI, aucun accès S24+, aucun déploiement rootfs.
Rootfs de Rom 19 793 969 152 octets intouché, K5 seul runtime, config K5 inchangée.

## Rapport attendu

Corrections par constat avec références code, branches et HEAD exacts,
compilations et tests réellement exécutés, limites restantes.
Retour ensuite à Muse et audit ChatGPT avant toute intégration CI.
