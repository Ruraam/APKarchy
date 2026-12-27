# APKarchy — Intégration lot 1 Wayland, CI #276, plan de déploiement (2026-12-27)

Rapport ChatGPT relayé par Rom le 2026-12-27 à 14:36 CET, vérifié par Muse sur GitHub
(têtes de branches confirmées). Mandat : `mandat-chatgpt-integration-lot1-wayland-2026-12-27.md`.

## Ancestralité et lignée DebAI-Launcher

- `7dd6186` descend directement de `dbde5f2` avec cinq commits intermédiaires ne
  modifiant que `patches/uml/debai-wl-g1.patch` (corrélation des complétions,
  compteur de diagnostics). Lignée conservée, lot 1 reporté dessus.
- Branche `fix/g2-wayland-lot1-on-7dd-pin`, HEAD
  `68a85ad531e7ad532271f0af1e11e4a4b80878a1`, deux commits au-dessus de `7dd6186`.
- Diff net contre `7dd6186` : `guest/debai-wl/agent.c` +9/−7,
  `scripts/test-debai-wl-client-idle.py` +152, aucun autre fichier.

## Pin APKarchy et CI #276

- Un seul commit sur `fix/apk-rootfs-patch-button` :
  `22fba96ab643e593163662f9ea6e692dd0f54c9d`, un commit devant `cb446e6`,
  diff limité à `.github/workflows/android-uml-bootstrap.yml`
  (quatre occurrences de l'ancien SHA remplacées : checkout, clé de cache K5, provenance).
- CI #276, run `52115353648`, **verte** selon le rapport : checkout du nouveau commit
  DebAI, ABI v2 et filtre de complétion, compilation K5 (cache invalidé par la nouvelle
  clé, même commit noyau `32e5e10`, mêmes patches, aucun source K5 modifié),
  backend et agent guest, probe Wayland 3 frames/3 buffers clean disconnect,
  tests UML `BUILD SUCCESSFUL`, APK assemblé et signature vérifiée, artefact téléversé.
  `build-guest` sauté comme prévu.
- Artefact `apkarchy-android-uml-debug`, ID `17978619088`, 5 716 607 octets,
  SHA-256 archive `4187e4c64c215271764edbb87d127db8b24f58afd6421bda367bd536f53ec4fd`.
  APK SHA-256 `07e29f140a63ab3a317fb15cf0a5e3d051a39a0cc1f3ce56a3c1506b4ab8a9b3`.
  Agent AArch64 embarqué SHA-256
  `ce85f5552dd9a5e8d38a0687d489427e202798a68bd2a70004a717f9fc9b0b40`,
  conforme au manifeste `g2-transport.sha256` ; source
  `Ruraam/DebAI-Launcher@68a85ad`, SHA-256 source `agent.c`
  `473619e10a25f76d6b9a4e76bc47fd4746f4d96746260493cb2e519ab1b39b43`,
  ELF AArch64 statique, référence K5 inchangée.
- Limitation décisive inchangée : `g2_transport_payload=experimental-packaged-not-started`.
  Le binaire corrigé est dans l'APK, pas déployé dans le rootfs ; l'agent du S24+
  reste l'ancien.

## Plan de déploiement proposé, aucune exécution

Réutiliser `UmlService.patchGuestRootfs()` (image Btrfs existante, marqueur SHA et
format vérifiés, refus si instance UML active, HostFS, maintenance K5, arrêt propre) :

1. Staging HostFS du binaire corrigé extrait des assets APK, SHA-256 attendu et commit source.
2. Maintenance K5 sur le rootfs existant, agent systemd masqué.
3. Vérification du binaire reçu : SHA-256, ELF AArch64 statique, provenance.
4. Sauvegarde de l'ancien agent et de ses deux fichiers de provenance/checksum,
   permissions et propriétaire conservés.
5. Installation dans `/usr/local/lib/apkarchy/debai-wl-agent` via fichier temporaire
   sur le même système de fichiers, remplacement atomique.
6. Mise à jour de `/usr/share/apkarchy/debai-wl-agent.sha256` et
   `/usr/share/apkarchy/debai-agent-provenance.txt`.
7. `sync`, vérification du binaire installé, résultats dans HostFS, arrêt propre.
8. Démarrage UML normal suivant : `apkarchy-debai-agent.service` lance le binaire corrigé.

Garanties : aucun téléchargement/rebuild/remplacement du rootfs, taille attendue
19 793 969 152 octets avant/après, sauvegarde conservée jusqu'à validation matérielle,
retour arrière par la même procédure avec restauration atomique et vérification des SHA.
Pas de redémarrage du seul service dans une session active : arrêt maintenance propre
puis démarrage normal.

## Qualification Iceman prévue après déploiement autorisé

Provenance `68a85ad` et SHA-256 du binaire actif, démarrage du service, premier probe
`get_registry`, reconnexions après 60 s et 10 min d'idle sans Broken pipe, taille du
rootfs et sauvegarde confirmées. P4 D/E après cette qualification seulement.

## Lecture Muse

- Têtes vérifiées sur GitHub : APKarchy `22fba96` un commit devant `cb446e6`,
  DebAI-Launcher `68a85ad` sur la branche annoncée. Rapport conforme au mandat,
  arrêt avant déploiement respecté.
- Le plan exige un lot de code dans l'APK (staging du binaire en maintenance) avant
  toute exécution sur l'appareil : branche isolée, relecture, CI, installation de
  l'APK par-dessus l'existant, puis maintenance déclenchée sur le S24+ et qualification
  Iceman. Le GO de Rom doit couvrir explicitement l'implémentation du mécanisme et,
  séparément ou non selon sa décision, son exécution sur le rootfs existant.
