# APKarchy G2 — diagnostic `WAIT_RELEASE` / `EPROTO` (2026-12-26)

## Contexte prouvé sur S24+

Après réparation de `apkarchy-debai-agent.service` (retrait de
`ConditionKernelCommandLine=`), le boot normal du 2026-12-26 émet les quatre
témoins `UNIT_STARTED`, `DEVICE_READY`, `LAUNCH_ATTEMPTED`, `AGENT_READY`,
puis :

```text
DEBAI_AGENT: transport: /dev/debai-wl open
DEBAI_AGENT: agent listening on /run/apkarchy/wayland-0 keymap=/usr/share/apkarchy/g2-keymap.xkb capture=off
DEBAI_AGENT: transport: wait release: Protocol error
```

Décision de Rom : l'APK final avec maintenance désactivée est retiré de la
prochaine étape. Ordre retenu : diagnostic, correction, test S24+ sans
répétition de l'erreur et arrêt propre, vrai client Wayland (surface + frame),
seulement ensuite APK final.

## Contrat lu dans le code épinglé

Référence DebAI-Launcher `dbde5f2197716c35aaef3b2b83bd1284fe17c20b`, utilisée
par le workflow APKarchy pour l'agent, le backend vhost et le patch noyau.

- Agent invité `guest/debai-wl/agent.c` : `tx_poll_release()` appelle
  `DEBAI_WL_IOC_WAIT_RELEASE` à chaque itération ; `EAGAIN`, `EINTR` et
  `ENODEV` sont silencieux, toute autre erreur est journalisée. L'agent ne
  sort pas sur cette erreur.
- Driver noyau `patches/uml/debai-wl-g1.patch` : `WAIT_RELEASE` envoie
  `CMD_RELEASE_WAIT` (3) au backend ; `STATUS_EMPTY` (7) devient `-EAGAIN`,
  tout autre statut non nul devient `-EIO`.
- Backend `host/vhost/src/main.rs` : file de releases vide ou releases
  périmées écartées => `Done::new(STATUS_EMPTY, hdr.seq)`, avec écho du `seq`
  de la requête. Les layouts `hdr` (48 o) et `done` (48 o) correspondent
  champ par champ entre noyau et backend, magics compris
  (`0x314c5742` / `0x314c5744`, version 2).

Conclusion intermédiaire : le contrat « absence de release = état normal »
existe déjà des deux côtés. `EPROTO` ne vient ni du statut `EMPTY` ni d'un
désaccord de layout.

## Chemin exact qui renvoie `EPROTO`

Un seul endroit du driver renvoie `-EPROTO` : `debwl_send_locked()`, après
l'attente de complétion, si `done.magic != DEBWL_DONE_MAGIC` ou
`done.seq != msg->seq`.

Le mécanisme de complétion est fragile :

- un seul emplacement `completion { bool done; struct debwl_done value; }` ;
- `debwl_send_locked()` remet `completion.done = false`, kick la queue ctrl,
  puis attend `completion.done` (timeout `HZ`) ;
- le callback event copie **toute** complétion reçue dans l'emplacement et
  réveille l'attente, sans filtrer par `seq` ;
- le contrôle magic/seq n'a lieu qu'après le réveil, et un échec est fatal
  pour la requête (`-EPROTO`), même si la vraie réponse arrive ensuite.

Donc une complétion parasite, périmée ou initiale (buffer event complété avec
un contenu nul/ancien, réponse tardive d'une requête précédente) réveille
l'attente avec un mauvais `seq` et transforme un `EMPTY` normal en
`EPROTO`. Le log S24+ ne montre qu'une ligne avant la fin de l'extrait :
impossible de distinguer à ce stade un événement unique au premier poll d'une
répétition à chaque poll (5 ms). Cette distinction fait partie de la preuve à
recueillir.

Hypothèses restantes, par ordre :

1. Complétion event parasite/périmée consommée par le premier
   `WAIT_RELEASE` (le premier ioctl de l'agent, `seq=1`).
2. Écriture backend `post_done` dans un buffer event que le guest ne relit
   pas au même endroit (mapping mémoire), laissant un contenu nul : magic
   invalide. Dans ce cas l'erreur se répéterait à chaque poll et aucun
   échange ctrl n'aboutirait, y compris `CREATE`/`SEND`.
3. Réponse backend perdue puis complétion d'une requête suivante consommée
   par la précédente (décalage de `seq` permanent).

## Correction proposée (à valider, non appliquée)

Durcir le driver, là où le contrat est cassé, plutôt que masquer `EPROTO`
dans l'agent :

- Attendre une complétion **correspondante** : prédicat d'attente
  `completion.done && completion.value.magic == DEBWL_DONE_MAGIC &&
  completion.value.seq == msg->seq`, sous le même timeout.
- Ignorer et compter les complétions périmées/parasites au lieu de les
  transformer en erreur fatale ; journaliser de façon bornée (compteur stats
  ou premier événement) pour garder la preuve sans spam.
- Conserver `EMPTY -> -EAGAIN`, `ENODEV` si device retiré, `ETIMEDOUT` si
  aucune complétion correspondante dans le délai : un backend muet doit
  rester visible, pas devenir un faux `EAGAIN`.
- Ne pas changer l'ABI ni le backend dans le même lot sauf preuve contraire.

Si l'hypothèse 2 est la vraie, ce durcissement transformera `EPROTO` en
`ETIMEDOUT` répété : c'est un résultat de diagnostic utile, pas un succès, et
le lot suivant visera alors `post_done`/mapping mémoire.

## Preuve de clôture exigée

1. CI verte du lot (build noyau K5 + APK, tests de contrat).
2. S24+, rootfs existant conservé : boot normal, quatre témoins agent,
   **aucune** ligne `wait release` pendant une fenêtre d'observation idle
   explicite (au moins 60 s), arrêt propre exit 0.
3. Vrai client Wayland dans le guest : connexion à
   `/run/apkarchy/wayland-0`, surface créée, frame présentée, release/ACK
   observés sans `stale release` ni erreur transport.
4. Seulement après 2 et 3 : APK final, mécanisme de maintenance conservé
   mais désactivé par défaut.

## Hors périmètre de ce diagnostic

Aucun code modifié, aucun build, aucune installation, aucun changement de
rootfs. Le plan de consolidation des branches vers `main` reste en réserve.
