# APKarchy — Intégration CI instrumentation P4 (2026-12-27)

GO de Rom le 2026-12-27 : intégration CI, puis watcher et D/E par Iceman.
Branche isolée `feat/g2-p4-test-instrumentation` à
`b8bd8f1d9450a402461bade00de5c659a022457c`, relue par Muse
(`revue-muse-instrumentation-p4-b8bd8f1-2026-12-27.md` sur cette branche).
Base : branche CI `fix/apk-rootfs-patch-button` à `72bcfde`, CI #277 verte.

Travail demandé à ChatGPT :

1. Avancer `fix/apk-rootfs-patch-button` en fast-forward de `72bcfde` vers `b8bd8f1`,
   sans réécriture d'historique ; vérifier le fast-forward avant push, sinon arrêter.
2. CI automatique autorisée. Une seule relance en cas d'échec d'infrastructure
   documenté ; tout échec de compilation, test ou vérification arrête et remonte
   avec l'erreur exacte, pas de correction en douce.
3. Rapport : tête exacte, numéro et verdict du run, jobs, tests JVM exécutés
   (dont les 9 nouveaux) et résultat, artefact et digest, `build-guest` sauté.
4. Arrêt après la CI : aucune installation S24+, aucun déploiement watcher,
   aucun ADB. L'appareil, le watcher et D/E attendent le mandat Iceman de Muse
   sur le GO déjà donné par Rom. Aucune fusion sur `main`.

## Résultat CI #278 (2026-12-27)

Fast-forward vers `b8bd8f1`, run `52137782323` success vérifié par Muse,
96 tests JVM, 0 échec, `build-guest` sauté. Artefact ID `17987422321`,
archive 5 741 843 octets digest `sha256:ac546b95…`, APK SHA-256 `300d81ff…`.
Aucun accès appareil. Watcher et D/E : mandat Iceman séparé.
