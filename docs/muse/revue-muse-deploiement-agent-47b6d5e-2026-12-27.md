# APKarchy — Revue Muse du déploiement agent lot 1, HEAD 47b6d5e (2026-12-27)

Rapport ChatGPT relayé par Rom le 2026-12-27 à 14:58 CET. Branche isolée
`feat/g2-agent-deployment-manual`, base `22fba96`, HEAD
`47b6d5e23b682fca7c24f94d998e38607396afa3`, 16 commits, diff net 5 fichiers
(MainActivity +24, UmlService +159, AgentDeploymentManifest nouveau 175 lignes,
agent.manifest nouveau, AgentDeploymentManifestTest nouveau 70 lignes, 7 tests).
Aucune CI, aucun build, tests ajoutés non exécutés, aucun accès appareil.
Diff vérifié par Muse via comparaison GitHub `22fba96...47b6d5e` et relecture des fichiers.

## Conforme

- Deux actions UI explicites et distinctes (déployer / restaurer), confirmations,
  aucune exécution automatique.
- Refus si UML actif, marqueur rootfs, format Btrfs et taille vérifiés avant maintenance.
- Manifeste validé côté hôte (format, asset, commit, SHA-256 du binaire embarqué,
  arch, linkage) puis côté guest (manifest, SHA du payload stagé, ELF AArch64, pas d'INTERP).
- Idempotence already-current sans réécriture ; sauvegarde ancien agent + métadonnées,
  refus d'écraser une sauvegarde, vérification SHA de la copie de sauvegarde et de
  l'ancien installé contre son checksum avant remplacement.
- Remplacement atomique avec propriétaire/permissions repris par référence,
  provenance mise à jour, sync, vérification SHA finale, trap de restauration
  automatique si échec après mutation.
- Retour arrière implémenté avec snapshot de l'état courant, vérification du backup
  contre son checksum avant restauration.
- Résultat HostFS, journal dédié borné, états de service explicites.

## Réserves avant CI

1. **Manifeste statique contre binaire recompilé en CI** : `agent.manifest` est commité
   dans les assets avec le SHA-256 du binaire de la CI #276
   (`ce85f555…9b0b40`), alors que le workflow recompile l'agent à chaque build
   (`aarch64-linux-gnu-gcc -static`, ligne 230) sans régénérer le manifeste.
   Si le binaire reconstruit diffère d'un octet (toolchain du runner), le contrôle
   fail-closed refusera tout déploiement. Sûr, mais potentiellement bloquant.
   Correctif propre : générer `agent.manifest` dans le workflow depuis le binaire
   effectivement construit et le commit épinglé, au lieu de le committer figé.
   Cela touche le workflow, hors du mandat d'implémentation initial.
2. **`readelf` côté guest non prouvé** : le script de maintenance exige `readelf`
   dans le rootfs Arch (exit 47 sinon). Sa présence dans l'image existante n'est pas
   établie. Correctif : vérifier l'en-tête ELF sans binutils (magic, classe, machine
   AArch64, absence d'INTERP via lecture bornée), ou prouver `readelf` dans le rootfs
   de référence avant l'exécution sur l'appareil.
3. **Attente maintenance sans borne** : `maintenance.waitFor()` sans timeout, là où la
   réparation rootfs existante borne à 240 s. Un guest de maintenance qui ne s'éteint
   pas laisserait le service bloqué indéfiniment. Aligner sur un timeout explicite
   avec état rapporté, sans tuer brutalement un guest en pleine écriture sans décision.
4. Mineur : taille rootfs attendue codée en dur (`19793969152L`) dans UmlService.
   Correct pour l'image de Rom, fragile pour toute future image ; à terme, dériver
   l'attendu du manifeste de release plutôt que d'une constante.

## Tests

7 tests JVM ajoutés, non exécutés par ChatGPT, non exécutés par Muse (pas de JDK
dans l'environnement de relecture). Ils couvrent manifeste, idempotence, collision
de sauvegarde, identifiant et présence des étapes dans les scripts générés.
Leur exécution réelle attend la CI.

## Verdict Muse

Implémentation conforme au mandat et aux garde-fous, arrêt avant appareil respecté.
Réserves 1 à 3 à corriger sur la branche isolée avant intégration CI, ou à accepter
explicitement par Rom en connaissance de cause. Aucune qualification matérielle.
