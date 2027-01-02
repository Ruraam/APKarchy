# Audit Muse — patch Mesa Venus DroidX, voie V1b APKarchy

Source auditée : `ecooxai/droidx@bc0e3cc`, `guest/mesa.patch` 1009 lignes, `app/native/virgl.patch` 43 lignes, scripts build-mesa/build-virgl.

## Mécanisme prouvé au code

- Venus stock a déjà un transport vtest par socket Unix. Le patch ajoute `hostlink:NAME` dans `vn_renderer_vtest.c` : connexion via `hostlink_connect(path+9, SOCK_STREAM)`, donc `/dev/hostlink`, aucun virtio-gpu kernel requis.
- Échange de fd adapté : `hostlink_receive`/`hostlink_send` remplacent recvmsg/sendmsg SCM_RIGHTS pour les BLOB.
- Mémoire dédiée image : requête socket séparée `DBX_GPU_SOCKET`, token fd reçu, allocations AHB côté serveur.
- Cohérence cache explicite `vn_device_memory_sync_caches`, fences feedback, timeline sync désactivée, direct mappings activés.
- Serveur : virglrenderer Venus `virgl_test_server`, patch cache AHB + timerslack.

## Réserves

- Build non reproductible tel quel : sysroots privés droidbox, sources Mesa/virglrenderer non épinglées dans les scripts, NDK 28, clang 15.
- `build-mesa.sh` compile `-Dplatforms=x11` : à remplacer par wayland/headless pour APKarchy, aucun X11.
- `hostlink_client.h` présent dans guest/src, licence du code DroidX hors patches Mesa/virglrenderer MIT à traiter : réécrire le client hostlink APKarchy depuis l'UAPI V0 plutôt que copier sans licence.
- Testé Adreno seulement chez DroidX, Xclipse à prouver.

## Verdict

Voie V1b viable et bornée : porter l'adaptation transport, pas inventer un protocole, pas ajouter virtio-gpu. Mandat Iceman V1b préparé.
