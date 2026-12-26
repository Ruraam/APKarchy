# APKarchy G2 — diagnostic de l'occurrence WAIT_RELEASE à l'arrêt

Date : 2026-12-26. Lecture Muse du code épinglé (APKarchy branche
`fix/apk-rootfs-patch-button` à `b6c2b77`, DebAI-Launcher `7dd6186`),
confrontée au diagnostic relayé par Rom. Aucun code modifié.

## Faits des logs S24+

Trois sessions avec agent (04:01Z et 10:23Z ancien APK, 10:27Z nouvel
APK installé) : une seule ligne
`DEBAI_AGENT: transport: wait release: Protocol error` par session,
toujours en fin de session au voisinage de l'arrêt demandé, jamais en
rafale pendant l'idle. Session 10:27Z : 213 s, idle > 60 s sans
erreur, ligne après `STOP_REQUESTED`, arrêt propre exit 0.

## Points vérifiés dans le code

1. **Filtrage par séquence dans les sources de build** : le workflow
   APKarchy épingle DebAI-Launcher `7dd6186`, vérifie par `grep` la
   présence de `debwl_completion_matches`, `expected_seq`,
   `stale_completions`, et inclut ce SHA dans la clé de cache K5.
   Probable que l'APK du run vert 51931288937 contienne le driver
   filtré ; l'identité de l'APK installé sur le S24+ n'est pas
   certifiée par les logs (chemin d'installation changé, build non
   identifié).
2. **Backend Android fermé après le guest** : dans `UmlService`,
   `requestStop()` écrit `poweroff` dans hostfs ;
   `closeDebaiTransport()` est dans le `finally` après la sortie du
   processus UML. La fermeture du backend Android n'explique donc pas
   directement l'erreur guest.
3. **Faiblesse réelle de `debwl_remove()`** (patch driver `7dd6186`) :
   `removed = true`, `misc_deregister`, `virtio_break_device`, puis
   attente de `ioctl_lock`, sans réveil explicite de `d->wait`.
   `debwl_send_locked()` ne revérifie ni `removed` ni l'état de la
   virtqueue après son attente de complétion.
4. **Agent** : `tx_poll_release()` journalise toute erreur sauf
   `EAGAIN`/`EINTR`/`ENODEV` ; `SIGTERM` met `running = 0` via
   `signal()`. Un ioctl interrompu par le signal donnerait `EINTR`
   (silencieux), pas `EPROTO`.

## Le point que le diagnostic relayé laisse ouvert

Avec le driver filtré, le chemin `-EPROTO` de `debwl_send_locked()`
exige `left > 0` (attente réveillée avant timeout, sans signal) et une
complétion non correspondante. Or le callback event ne pose
`completion.done = true` que pour une complétion correspondant à
`expected_seq`, et c'est cette condition seule qui réveille l'attente.
En lecture statique, `EPROTO` est donc quasi inaccessible avec le
driver filtré, y compris pendant `debwl_remove()` (qui ne réveille
personne : l'attente irait au timeout `ETIMEDOUT` ou au signal
`EINTR`). Deux explications restent :

- l'APK installé à 10:27Z ne contient pas le driver filtré
  (réinstallation d'un artefact plus ancien) ; ou
- un chemin non vu en lecture statique (complétion d'arrêt, virtqueue
  cassée, course callback/remove) produit ce réveil non correspondant.

Le correctif remove-aware proposé (réveil au retrait, revérification
`removed`/virtqueue après attente, `-ENODEV` si interrompu par le
retrait, `EPROTO` conservé pour vraie incohérence) est sain et borné,
mais il ne doit pas être appliqué avant d'avoir tranché entre les deux
explications, sinon il peut masquer la vraie cause.

## Prochaine action recommandée

1. Certifier l'identité de l'APK installé (hash ou version d'artefact
   rapprochée du run 51931288937) — question à Rom/SubQ, pas un lot.
2. Instrumentation bornée côté driver au moment de l'échec
   (`expected_seq`, `done.seq`, `magic`, `removed`, `left`) dans le
   même lot que le correctif remove-aware, pour que le retest S24+
   prouve le mécanisme au lieu de seulement faire disparaître la ligne.
3. Retest : idle ≥ 60 s, arrêt propre, aucune ligne `wait release`,
   puis vrai client Wayland. APK final seulement ensuite, ordre de Rom
   inchangé. Rootfs de 19 793 969 152 octets intouchable.
