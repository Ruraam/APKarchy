# APKarchy/DebAI — Mandat exécutant : correctif lot 2 nonies (2026-12-27)

Neuvième audit ChatGPT : NO-GO, bloquant B6 couverture CI. B1 à B5 corrigés.
Même cadre : branches isolées sans CI, arrêt avant l'appareil, tout poussé
sur GitHub, rien en local seulement, rootfs intouché, K5 seul runtime.

## Correction exigée, rien d'autre

- Étape workflow APKarchy compilant et exécutant `agent_b1b2_test.c` et
  `driver_release_model_test.c` depuis le commit DebAI épinglé, pas une copie.
- `-Wall -Wextra -Werror` si compatible ; échec d'un harnais = échec CI explicite.
- Aucun élargissement fonctionnel.
- Pin et workflow réalignés si le SHA DebAI change, vérifié après push,
  blocs shell revérifiés syntaxiquement, YAML valide.

## Preuves exigées

Commandes exactes des harnais exécutées localement, résultats réels,
compilation agent et tests backend inchangés ou revérifiés.

## Rapport attendu

Correction, branches et HEAD exacts, preuves exécutées, limites.
Retour Muse puis ré-audit ChatGPT avant intégration CI.
