# APKarchy — Mandat CI Hyprland première frame (2026-12-28)

GO explicite de Rom le 2026-12-28 après revue Muse favorable.

## Opération autorisée, rien d'autre

- Intégrer `feat/hyprland-software-first-frame` à `670e05797ce1bb5f7b1968c7c105a2325cfeea3e`
  dans la branche CI par le mécanisme prévu au workflow, sans force, ou dispatch
  CI équivalent si la branche est déjà configurée pour cela.
- Surveiller la CI jusqu'au verdict, verte ou rouge : compilation forwarder,
  tests, APK produit.
- Arrêt après la CI. Aucun accès S24+/ADB, aucune installation, aucun déploiement
  rootfs, aucune fusion `main`, aucun tag ni release.
- Tout rapport sur GitHub, rien en local seulement. Rootfs intouché, K5 seul runtime.

## Rapport attendu

Verdict CI, numéro de run, preuves compilation et tests, artefacts avec digest
d'archive et SHA APK extrait distingués, échec exact si rouge. Retour Muse.

## Amendement chemin CI (2026-12-28)

Le dispatch n'étant pas disponible à l'exécutant : avancer la branche CI
`fix/apk-rootfs-patch-button` en fast-forward vers le HEAD Hyprland
`670e05797ce1bb5f7b1968c7c105a2325cfeea3e`, dont la base est le HEAD CI actuel.
Cette branche déclenche `build-uml-apk` avec `build-guest` skipped, donc aucune
reconstruction de rootfs. Surveillance jusqu'au verdict, arrêt après la CI.
