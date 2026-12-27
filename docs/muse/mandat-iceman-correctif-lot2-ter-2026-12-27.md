# APKarchy/DebAI — Mandat Iceman : correctif lot 2 ter (2026-12-27)

Troisième audit ChatGPT : NO-GO intégration. Même cadre : branches isolées
sans CI, arrêt avant l'appareil, tout poussé sur GitHub, rien en local seulement,
rootfs intouché, K5 seul runtime, config K5 inchangée.

## Corrections exigées, rien d'autre

- **B1 fermeture** : `tx_close()` ne détruit plus l'état des ACK non acquittés.
  Politique explicite : fermeture refusée ou différée tant que des ACK restent
  en attente, avec réessais bornés dans la boucle ; abandon uniquement si le
  transport est prouvé mort (ENODEV ou équivalent), journalisé comme tel.
  Aucune remise à zéro silencieuse ni journalisée comme perte acceptable.
- **B3 propagation** : échec `Control::line()` remonté jusqu'au traitement de la
  commande ; le slot n'est pas enregistré comme publié si la notification a échoué.
  Test déterministe de ce chemin.
- **Workflow APKarchy complet** : remplacer toutes les références `68a85ad` et
  attentes ABI v2 par le nouveau commit DebAI corrigé exact et la négociation v3 :
  checkout, vérifications ABI, provenance, `PINNED_AGENT_COMMIT`, manifeste APK,
  patch driver K5, clé de cache K5. Le workflow doit construire exactement le
  code annoncé par le pin.
- **B2 test** : resize interrompu par saturation en cours de boucle, puis reprise
  après libération des slots retirés, dans le harnais déterministe existant.

## Preuves exigées

Compilation agent aarch64, harnais B1/B2 étendu exécuté, backend release et
tests verts dont le nouveau test B3, résultats réels. Driver K5 toujours prouvé
par la CI après audit favorable, le dire honnêtement.

## Rapport attendu

Corrections par constat, branches et HEAD exacts vérifiables sur GitHub,
pin et workflow alignés sur le même SHA, limites restantes.
Retour Muse puis ré-audit ChatGPT avant intégration CI.
