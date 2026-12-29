# APKarchy — tranche A v16 FAIL : le fd du pool est consommé par le message précédent

Date : 2026-12-29. Test appareil v16 (`versionCode 16`, CI #342 verte
vérifiée par Muse, commit `a49b432`) exécuté par Rom sur S24+.

## Résultat

Surface noire, même signature qu'en v15 malgré la synchronisation FD :
`present_total=2`, `releases_total=0`, `slots_occupied=2/2`, drops
croissants, capture vivante, aucune ligne agent `frame surface=...`.
Les marqueurs `APKARCHY_FRAME_STREAM_SHM_POOL_READY` prouvent que les
roundtrips v16 ont bien eu lieu. L'hypothèse « fd fermé trop tôt » était
donc fausse ou insuffisante ; le correctif v16 reste sain mais ne corrige
pas la cause.

## Cause exacte, vérifiée au code des deux côtés

Agent `DebAI-Launcher@3f5d8fa`, `client_read()` dans
`guest/debai-wl/agent.c` : les fd reçus par `recvmsg` sont stockés dans
`c->fds`/`c->nfds`, puis **le premier message dispatché du lot consomme
tout** : après chaque dispatch, `c->nfds = 0`. L'association fd↔message
n'existe pas ; seul le premier message d'un lot `recvmsg` peut récupérer
un fd via `arg_fd()`.

Streamer, `setup_agent()` : `wl_compositor_create_surface()` est mis en
file sans flush ni roundtrip. Puis `make_agent_buffers()` enchaîne
`create_pool` (avec fd), deux `create_buffer`, et le roundtrip v16.
Le lot reçu par l'agent est donc :
`create_surface`, `create_pool`, `create_buffer`, `create_buffer`, `sync`.
Le premier message, `create_surface`, consomme `nfds` ; `create_pool`
reçoit `arg_fd() = -1`, `pool_map()` ne mappe rien (`ref < 0`),
`pool_mapping()` échoue, `frame_commit()` sort avant son log et avant
`wl_buffer.release`. Déterministe, à chaque lancement.

Cohérent avec le journal v16 : objets créés dans l'ordre id 3 surface,
id 6 pool, id 7/8 buffers, id 9 callback de roundtrip supprimé, puis
plus rien. Cohérent aussi avec les clients prouvés : probe et forwarder
sont des clients protocole bruts qui font un `sync_roundtrip` après
chaque étape, donc `create_pool` arrive seul en tête de lot et récupère
son fd.

## Correctif demandé (streamer d'abord, agent ensuite)

1. Streamer : `wl_display_roundtrip(agent_display)` juste après
   `wl_compositor_create_surface()` dans `setup_agent()` (ou avant
   `create_pool`), pour que `create_pool` soit premier de son lot.
   Vérifier qu'aucun autre message agent ne précède un message à fd.
2. Défaut agent à consigner, correction séparée sur GO distinct :
   `client_read()` doit associer chaque fd au message qui le porte,
   pas au premier du lot. Ne pas toucher l'agent dans ce lot.
3. Métriques v16 conservées ; critère appareil inchangé : lignes
   `frame surface=` côté agent, `present_total` > 2, `releases_total`
   croissant, bureau visible, repeint au retour, arrêt guest vivant,
   relance sans ré-extraction.
4. Invariants inchangés : K5, rootfs, agent/transport, runtime r3, pas
   de memfd/GPU/X11/shell. `versionCode 17`, même signature, un lot un
   run, aucun commit docs sur la branche CI, arrêt après CI verte sans
   installation.
