# Mandat ChatGPT — attendre le socket IPC, versionCode 10 (2026-12-29)

## Diagnostic v9 (rapport Iceman relayé par Rom 03:29 CET, code relu par Muse)

- Signature trouvée par le repli journal, `IPC_SOCKET=not-found`,
  monitors sautés, grim `no wl_output`, rc=1. Listing post-mortem :
  `.socket2.sock` présent, `.socket.sock` absent — mais le destructeur
  Socket1 unlink `.socket.sock` à la sortie, donc ce listing ne prouve
  pas son absence pendant le run.
- Cause dans le lanceur relu à la tête de branche (12 514 octets) :
  la boucle d'attente casse dès `socket` Wayland + `signature` présents,
  y compris quand la signature vient du journal, ce qui arrive tôt,
  avant la création du socket IPC. Ensuite
  `[[ -n "$signature" && -S "$hypr_socket" ]]` est faux car
  `hypr_socket` est vide, donc aucun `hyprctl monitors`, aucun
  `output create headless`, grim sans output.
- Chemin IPC total 103 caractères, sous la limite `sun_path` : pas un
  problème de longueur.

## Correctif borné, un seul lot, un seul run

Branche `work/shm-first-frame-integration-2026-12-28`. Deux fichiers :

1. `hyprland-first-frame.sh` :
   - ne pas casser la boucle sur la seule signature du journal :
     continuer d'attendre que `"$runtime"/hypr/<signature>/.socket.sock`
     existe comme socket, jusqu'au timeout existant ;
   - quand il apparaît, poser `hypr_socket` sur ce chemin et journaliser
     `APKARCHY_HYPRLAND_IPC_SOCKET=<chemin>` ;
   - si le timeout expire sans IPC : listing `hypr/` journalisé, puis
     repli grim existant, honnête ;
   - rien d'autre : monitors, create headless, grim, forwarder inchangés.
2. `app/build.gradle.kts` : `versionCode = 10`, assertion workflow alignée.

Invariants inchangés : K5, runtime r3, agent, transport, rootfs,
mem=2048M, signature permanente, aucun memfd, étape `bash -n` précoce
conservée. Arrêt après CI verte, pas d'appareil, rapport commit/run/
taille/SHA/certificat.
