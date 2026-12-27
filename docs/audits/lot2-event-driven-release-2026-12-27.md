# APKarchy — rapport Lot 2 transport événementiel

Date : 2026-12-27  
Mandat : `docs/muse/mandat-chatgpt-lot2-transport-evenementiel-2026-12-27.md`  
Branche isolée APKarchy : `feat/g2-lot2-event-driven-release`  
Base APKarchy : `1bdc82133cad6bf9464c428bef7b8a456cb11f1c`  
Branche isolée DebAI : `feat/lot2-event-driven-release`  
HEAD DebAI : `853de7c83d6e70e4c8bc2f706b3fd8a59b859440`

## Verdict

**Lot 2 non implémenté dans cette passe.** La conception est documentée dans DebAI-Launcher, mais aucun changement runtime n'a été apporté à l'agent, au backend, au patch driver, au pin APKarchy ou au workflow. Les branches isolées sont créées, sans push vers une branche CI et sans déclenchement de CI.

Ce rapport ne prétend pas que le blocage est corrigé.

## Analyse confirmée

- L'agent appelle `WAIT_RELEASE` avant son `poll()` Wayland.
- Le driver traite `WAIT_RELEASE` sous `ioctl_lock` et attend une complétion VirtIO ; SEND et ACK partagent le même verrou.
- Le backend reçoit les lignes `release2` dans une file, mais ne les publie au guest qu'en réponse à `CMD_RELEASE_WAIT`.
- Une notification événementielle nécessite donc une chaîne complète : lecteur host → réveil epoll du backend → virtqueue → file de releases driver → waitqueue/poll device → drain non bloquant agent → ACK.

## Conception proposée

Voir [la conception DebAI](https://github.com/Ruraam/DebAI-Launcher/blob/feat/lot2-event-driven-release/docs/architecture/lot2-event-driven-release-2026-12-27.md).

La proposition conserve les ioctl ABI v2 pour le chemin legacy, ajoute une négociation explicite v3, expose les releases asynchrones via `poll()` et un ioctl de drain non bloquant, et conserve les releases côté backend si la virtqueue n'a pas de descripteur disponible. Un agent v3 refuse le transport si la capacité n'est pas négociée ; aucun fallback silencieux vers l'attente bloquante.

## Diff net et HEAD

- APKarchy : rapport seul, base `1bdc82133cad6bf9464c428bef7b8a456cb11f1c`.
- DebAI-Launcher : document de conception seul, base `68a85ad531e7ad532271f0af1e11e4a4b80878a1`.
- Aucun code source, patch noyau, script de build, pin, workflow ou configuration K5 modifié.

## Reproduction et tests

Aucun build, test ou harnais n'a été exécuté. Aucune mesure CPU idle n'a été faite. Il n'y a donc pas de résultat avant/après à revendiquer. La conception identifie les tests driver/backend/agent et les mesures nécessaires, mais elle ne constitue pas leur preuve.

## Garde-fous respectés

- Aucune CI, aucun push vers branche CI ou `main`.
- Aucun build APK/K5 et aucun test lancé.
- Aucun accès S24+, ADB ou appareil.
- Aucun déploiement, lecture ou modification du rootfs.
- Aucun changement de K5, de configuration K5 ou du protocole graphique.
- Arrêt avant qualification matérielle.

## Porte suivante

La suite nécessite l'implémentation réelle driver + backend + agent, l'adaptation du pin et du patch de compilation APKarchy, puis compilation et tests locaux déterministes. Après revue Muse et GO distinct de Rom seulement : intégration CI, puis qualification Iceman sur appareil. D/E et Hyprland restent bloqués jusque-là.
