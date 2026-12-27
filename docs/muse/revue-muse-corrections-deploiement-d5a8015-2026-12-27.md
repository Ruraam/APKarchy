# APKarchy — Revue Muse des corrections déploiement agent, HEAD d5a8015 (2026-12-27)

Rapport ChatGPT relayé par Rom le 2026-12-27 à 15:08 CET. Branche isolée
`feat/g2-agent-deployment-manual`, base `47b6d5e`, HEAD
`d5a80150cc8a71c7447b344c44152079f0e6b2ad`, 4 commits, diff net vérifié par Muse
via comparaison GitHub : workflow +25/−1, agent.manifest supprimé,
AgentDeploymentManifest.java +11/−3, UmlService.java +95/−6, test +6.
Aucune CI, aucun build, tests non exécutés, aucun accès appareil.

## Réserves corrigées, vérifiées dans le code

1. Manifeste généré par le workflow après compilation de l'agent : commit DebAI
   épinglé `68a85ad` vérifié contre le checkout, SHA-256 calculé sur le binaire
   construit, six champs générés, manifeste inclus dans `g2-transport.sha256`,
   extraction et comparaison depuis l'APK en vérification. Manifeste statique supprimé.
2. Vérification ELF sans `readelf` côté guest : `od`/`wc`, magic, classe 64 bits,
   little-endian, version, machine AArch64 (183), table des segments bornée
   (offset ≤ 1 Mio, ≤ 128 entrées, entrée 56 octets), rejet si segment PT_INTERP.
3. Timeout de maintenance 240 s, états timeout explicites, aucun destroy,
   moniteur de réconciliation du résultat HostFS.
4. Taille rootfs : constante supprimée, taille réelle mémorisée avant et comparée après.

## Réserve bloquante nouvelle, trouvée en relecture

`AgentDeploymentManifest.java` contient une **queue dupliquée après la fermeture de
la classe** : la classe se ferme ligne 155, puis les lignes 156 à 183 répètent un
fragment orphelin du script de déploiement (`|| { STAGE=old-checksum-invalid…`,
`.append(...)`, fermetures en trop). Vérifié sur le blob GitHub au HEAD `d5a8015`
(183 lignes, 16 588 octets) : ce n'est pas un artefact de lecture.
**Le fichier ne compilera pas.** Le défaut existait déjà à `47b6d5e` et a échappé
à la première relecture Muse comme à ChatGPT, faute de compilation exécutée.

Correction demandée : supprimer le fragment dupliqué après la fermeture de la classe,
vérifier l'équilibre syntaxique du fichier, et rapporter le nouveau HEAD.
Aucune autre modification. La CI, quand Rom l'autorisera, exécutera compilation et tests.

## Verdict Muse

Corrections des trois réserves conformes, mais intégration CI bloquée par le fragment
dupliqué. Correction minimale sur la branche isolée, puis relecture, puis décision CI de Rom.

## Correction du fragment dupliqué (2026-12-27)

ChatGPT a supprimé le fragment orphelin : nouveau HEAD
`72bcfde972a46bb0e56b3924c1e0e8f9a8c7c6aa`, un commit, un fichier,
0 ajout / 28 suppressions. Vérifié par Muse : fichier de 155 lignes,
terminé sur la fermeture de la classe. Réserve bloquante levée ;
compilation et tests restent à prouver par la CI, sur GO de Rom.
