# APKarchy/DebAI — Mandat correctif CI #280 patch K5 (2026-12-27)

CI #280 rouge : harnais C PASS en CI, échec application patch driver K5,
`The next patch would delete the file drivers/virtio/virtio_debai_wl.c, which does not exist`.
K5 non compilé, APK non produit. Branche CI à `a2e58d8`, arrêt respecté.

## Correction exigée

- Diagnostiquer pourquoi le patch lot 2 ne s'applique pas à l'arbre K5 épinglé
  dans le workflow : sens du patch, contexte, fichier créé par un patch antérieur
  de la chaîne, ou régénération défectueuse. Preuve par reproduction locale si
  l'arbre est accessible, sinon par lecture exacte de la chaîne de patches du workflow.
- Corriger le patch ou son application pour que la chaîne complète s'applique
  proprement à l'arbre K5 épinglé, sans changer la config K5 ni le code driver
  audité B1 à B6. Tout écart de code driver doit être signalé, pas glissé.
- Branches isolées sans CI, tout poussé sur GitHub, rien en local seulement,
  arrêt avant l'appareil, rootfs intouché, K5 seul runtime.
- Pin et workflow réalignés si le SHA DebAI change, vérifié après push,
  blocs shell revérifiés.

## Preuves exigées

Chaîne de patches appliquée ou simulée jusqu'au point d'échec CI et au-delà,
commandes et résultats réels, harnais et tests inchangés ou revérifiés.

## Rapport attendu

Cause exacte, correction, branches et HEAD, preuves, limites.
Retour Muse puis ré-audit ChatGPT avant relance CI.
