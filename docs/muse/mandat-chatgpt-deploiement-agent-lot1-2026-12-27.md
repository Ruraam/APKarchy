# APKarchy — Mandat ChatGPT : implémentation du déploiement agent lot 1 (2026-12-27)

GO de Rom le 2026-12-27 : « GO implémentation du déploiement, branche isolée, arrêt
avant l'appareil ». ChatGPT implémente ; Iceman uniquement les tests ADB, plus tard ;
Muse architecture, vérification et mandats.

## Base et faits

- Branche CI APKarchy `fix/apk-rootfs-patch-button` à
  `22fba96ab643e593163662f9ea6e692dd0f54c9d`, CI #276 verte (run `52115353648`).
- Agent corrigé embarqué dans l'APK, source `Ruraam/DebAI-Launcher@68a85ad`,
  SHA-256 binaire `ce85f5552dd9a5e8d38a0687d489427e202798a68bd2a70004a717f9fc9b0b40`,
  provenance `experimental-packaged-not-started` : non déployé dans le rootfs.
- Rootfs existant 19 793 969 152 octets : aucun téléchargement, remplacement,
  rebuild ni `pm clear`. Déploiement en place uniquement, sauvegarde et retour arrière.
- Plan validé dans `rapport-chatgpt-integration-lot1-ci276-2026-12-27.md`
  (branche `docs/audits-muse`) : réutiliser `UmlService.patchGuestRootfs()`,
  maintenance K5, agent systemd masqué, remplacement atomique, provenance mise à jour.

## Travail demandé — branche isolée depuis `22fba96`, sans CI

1. **Action explicite et distincte** : le déploiement de l'agent corrigé est une action
   manuelle de l'utilisateur, séparée de la réparation rootfs existante, jamais
   automatique au démarrage ni à la mise à jour de l'APK. Libellé UI clair.
2. **Fail-closed avant maintenance** : refus si instance UML active, si le rootfs ne
   correspond pas au marqueur/format attendus, si l'asset agent ou son manifeste de
   provenance est absent ou incohérent. Le SHA-256 attendu vient du manifeste embarqué,
   jamais codé en dur sans lien avec l'asset.
3. **Staging HostFS** : binaire corrigé, SHA-256 attendu, commit source. Vérification
   côté guest avant toute écriture : SHA-256, ELF AArch64 statique, provenance.
   Tout écart = arrêt sans modification, résultat journalisé.
4. **Idempotence** : si le binaire installé a déjà le SHA-256 corrigé, ne rien
   réécrire, rapporter « déjà à jour » et arrêter proprement.
5. **Sauvegarde** : ancien agent et ses deux fichiers
   (`/usr/share/apkarchy/debai-wl-agent.sha256`,
   `/usr/share/apkarchy/debai-agent-provenance.txt`) sauvegardés avant remplacement,
   permissions et propriétaire conservés, sauvegarde conservée jusqu'à validation
   matérielle. Ne pas écraser une sauvegarde existante sans la versionner ou refuser.
6. **Remplacement atomique** : fichier temporaire sur le même système de fichiers,
   permissions/propriétaire posés avant le renommage, `sync`, puis mise à jour des
   deux fichiers de provenance, `sync` à nouveau, vérification finale du SHA-256
   installé. En cas d'échec à mi-parcours : état rapporté honnêtement, pas de
   demi-état silencieux, procédure de retour arrière applicable.
7. **Retour arrière implémenté**, pas seulement documenté : restauration atomique de
   l'ancien binaire et de ses métadonnées depuis la sauvegarde, vérification des SHA.
   Même garde d'action explicite.
8. **Marqueurs et résultat** : journaux bornés et lisibles (début, vérifications,
   sauvegarde, remplacement, provenance, résultat final, échecs avec raison),
   résultat remonté dans HostFS et affiché à l'utilisateur. Aucun succès annoncé
   sans vérification finale du SHA installé.
9. **Tests** : tests JVM/contrat déterministes pour les décisions pures
   (déjà à jour, SHA incohérent, sauvegarde existante, échec avant remplacement,
   retour arrière), dans le style du banc existant. Dire honnêtement lesquels sont
   exécutés ou non ; un test ajouté non exécuté ne valide rien.
10. **Périmètre strict** : aucun changement K5, protocole, transport, lot 2 CPU,
    Hyprland, pin DebAI, workflow CI. Diff minimal et rapporté fichier par fichier.

## Interdits

- Aucun push sur `fix/apk-rootfs-patch-button` ni `main`, aucune CI, aucun build
  d'artefact de qualification dans ce mandat.
- Aucune installation sur le S24+, aucune exécution de la maintenance, aucun accès
  ADB : l'appareil attend le GO distinct de Rom après relecture Muse et CI.
- Ne pas présenter l'implémentation comme un déploiement ni une qualification.

## Rapport attendu

Branche et HEAD, commits, diff net fichier par fichier, décisions de conception
(action UI, idempotence, sauvegarde, retour arrière), tests ajoutés et leur statut
d'exécution réel, limitations. Arrêt avant CI et avant l'appareil.
