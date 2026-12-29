# APKarchy — tranche A v15, addendum : ChatGPT a raison sur le callback, cause probable = fd du pool fermé trop tôt

Date : 2026-12-29. Suite du rapport
`rapport-tranche-a-fail-v15-buffers-2026-12-29.md` (`docs/audits-muse@e26e65b`).

## Correction acceptée

ChatGPT a relu l'agent épinglé `DebAI-Launcher@3f5d8fa` et contesté
l'hypothèse Muse : `frame_commit()` envoie `wl_buffer.release` en fin de
traitement, indépendamment de `wl_surface.frame`, dont le `done` est émis
immédiatement. Muse a revérifié dans `guest/debai-wl/agent.c` : exact.
Le callback n'explique pas le blocage. Ne pas l'ajouter en prétendant
corriger.

## Ce que le journal prouve de plus

`frame_commit()` journalise `frame surface=... buffer=... hash=...` avant
tout envoi transport. Le journal v15 ne contient aucune ligne de ce type,
alors que les objets agent sont créés (buffers id 8 et 9). Donc soit le
commit n'arrive pas, soit `frame_commit()` sort avant la journalisation :
buffer introuvable, `pool_mapping()` en échec (mapping absent), ou bornes
hors pool. Les bornes sont arithmétiquement correctes
(8 294 400 + 7 680 × 1 080 = 16 588 800 = taille du pool).

## Cause probable, vérifiée au code du streamer

`make_agent_buffers()` dans `scripts/wayland-frame-streamer.c` :

1. crée le pool et les deux buffers ;
2. `wl_display_flush(agent_display)` — retour ignoré ;
3. `close(agent_fd)` immédiatement.

Si le flush n'a pas tout émis (EAGAIN, écriture partielle), libwayland
garde le numéro de fd en file pour l'envoi SCM_RIGHTS ultérieur ; le fermer
avant l'envoi réel rend le fd invalide ou réutilisé. Côté agent,
`pool_map()` fait `fstat` + `mmap` sur ce fd : en échec, `map` reste NULL,
`pool_mapping()` renvoie 0, `frame_commit()` sort sans journaliser et sans
envoyer `wl_buffer.release`. Exactement le symptôme v15 : 2 presents, 0
release, aucun log frame, surface noire.

Les clients prouvés ne ferment pas ainsi : probe et forwarder font un
`sync_roundtrip` après `create_pool` et après `create_buffer`, avant tout
commit, et gardent le fd ouvert jusqu'à la fin.

Même motif à risque dans `make_capture_buffer()` (flush puis close du fd
capture) : la capture a fonctionné en v15, mais le motif est le même.

## Lot demandé à ChatGPT (unique, remplace le précédent)

1. Confirmer ou infirmer au code (libwayland, file d'envoi des fd) et
   nommer la cause exacte ; si autre cause, preuves.
2. Correctif streamer : ne jamais fermer un fd de pool avant confirmation
   d'envoi — `wl_display_roundtrip` après création pool+buffers avant
   close, ou fd conservé pendant toute la vie du pool ; appliquer aux deux
   pools (agent et capture). Vérifier les retours de flush.
3. Instrumentation : métriques `releases_total` et slots occupés ; un
   blocage de ce type doit se voir en une ligne.
4. Frame callback : seulement si justifié comme cadence, pas comme
   correctif du blocage ; le dire explicitement dans le rapport.
5. Invariants inchangés : K5, rootfs, agent/transport, runtime r3, pas de
   memfd/GPU/X11/shell. `versionCode 16`, même signature, un lot un run,
   aucun commit docs sur la branche CI, arrêt après CI verte sans
   installation.
6. Critère appareil : lignes `frame surface=` côté agent,
   `present_total` croissant au-delà de 2, bureau visible, repeint au
   retour, arrêt Hyprland guest vivant, relance sans ré-extraction.
