# APKarchy — Intégration CI du déploiement agent lot 1 (2026-12-27)

GO de Rom le 2026-12-27 : intégration sur la branche CI.
Branche isolée `feat/g2-agent-deployment-manual` à
`72bcfde972a46bb0e56b3924c1e0e8f9a8c7c6aa`, relue par Muse, réserves corrigées,
fragment dupliqué supprimé et vérifié. Base : branche CI
`fix/apk-rootfs-patch-button` à `22fba96`, CI #276 verte.

Travail demandé à ChatGPT :

1. Avancer `fix/apk-rootfs-patch-button` en fast-forward de `22fba96` vers `72bcfde`,
   sans réécriture d'historique. Vérifier avant push que l'avancement est bien un
   fast-forward ; sinon arrêter et rapporter.
2. La CI automatique déclenchée par ce push est autorisée. Une seule relance en cas
   d'échec d'infrastructure documenté ; tout échec de compilation, de test ou de
   vérification arrête et remonte avec l'erreur exacte, pas de correction en douce.
3. Rapport attendu : tête exacte de la branche CI, numéro et verdict du run,
   jobs, tests JVM exécutés et leur résultat, artefact et digest, présence dans
   l'APK de l'agent corrigé et du manifeste généré avec SHA cohérent,
   `build-guest` sauté comme prévu.
4. Arrêt après la CI : aucune installation sur le S24+, aucun déploiement dans le
   rootfs, aucun ADB. L'appareil et la qualification Iceman attendent le GO
   distinct de Rom. Aucune fusion sur `main`.
