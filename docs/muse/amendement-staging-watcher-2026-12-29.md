# Amendement lot staging propre — autorisation watcher (2026-12-29)

Mandat de référence : `docs/audits-muse@98f7f26`. Base confirmée par
ChatGPT : `work/shm-first-frame-integration-2026-12-28@9362e3a`.

Rom autorise le 2026-12-29 ~04:24 CET la mise à jour ciblée du
script et de l'unité du watcher P4 dans le rootfs existant, sans
remplacement de l'image, sans modification de K5 ni de l'agent.

Solution retenue (proposée par ChatGPT, cosignée Muse) :
- HostFS traversable, fichiers stagés 0644 données / 0755 exécutables.
- Watcher étendu : requête Hyprland strictement validée, vérification
  manifeste + SHA-256 r3, extraction unique idempotente dans
  `/var/tmp/apkarchy-hyprland`, copie lanceur/forwarder propriétaire
  `alarm`, lancement via `runuser` uid 1000.
- Bouton « Lancer Hyprland » en haut de MainActivity, avant la surface
  graphique, immédiatement visible.

Garde-fous ajoutés par Muse :
- Sauvegarde de l'ancien watcher (script + unité) avant remplacement,
  retour arrière possible et documenté.
- Après déploiement : taille rootfs 19 793 969 152 octets et marqueur
  release inchangés, vérifiés et rapportés.
- Déploiement par le canal maintenance existant, comme l'agent lot 2
  et le watcher P4 d'origine ; aucun ADB requis pour Rom.
- Arrêt avant installation de l'APK candidat : Rom installe par-dessus
  et teste le bouton lui-même.
