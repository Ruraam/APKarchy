# APKarchy/DebAI — Mandat SubQ : implémentation lot 2 transport événementiel (2026-12-27)

GO de Rom le 2026-12-27 : lot 2 transport événementiel.
Répartition : ChatGPT conception et audit, SubQ implémentation et compilation locale,
Iceman tests ADB uniquement, Muse architecture, vérification et mandats.
ChatGPT ne peut ni cloner ni compiler dans son environnement ; SubQ a l'atelier.

## Conception arrêtée, à implémenter telle quelle sauf preuve contraire rapportée

Documents : DebAI-Launcher branche `feat/lot2-event-driven-release` à `853de7c`
(`docs/architecture/lot2-event-driven-release-2026-12-27.md`),
APKarchy branche `feat/g2-lot2-event-driven-release` à `6dc8670`.
Audit cause : DebAI-Launcher `audit/agent-probe-blockage-2026-12-27` à `0988bc0`.

- Notifications de release asynchrones via la virtqueue d'événements existante,
  exposées au guest par `poll()` sur `/dev/debai-wl`.
- Agent : multiplexage sockets clients et FD transport dans un seul `poll()`,
  drainage non bloquant, acquittement `ACK_RELEASE`, suppression de
  `ioctl(WAIT_RELEASE)` bloquant dans la boucle principale.
- Backend Rust : lecteur `release2` réveillant via `eventfd` intégré au poll Vhost
  (`VhostUserDaemon::get_epoll_handlers()`, `VringEpollHandler::register_listener()`,
  API épinglée vhost-user-backend 0.20.0), publication fiable dans la virtqueue,
  conservation en file si aucun descripteur disponible, réessai au retour des
  descripteurs. Corriger au passage l'abandon silencieux à file de 128 entrées.
- ABI négociée explicitement : un agent récent ne retombe jamais silencieusement
  sur l'attente bloquante d'un ancien driver. K5 seul runtime, config K5 inchangée.

## Preuve matérielle à reproduire puis à fermer

S24+ 2026-12-27 au soir : probe 8 PASS, probe 10000 `globals-timeout`,
probe suivant sans résultat, journal figé, `release_wait` arrêté.
Objectif : cycles répétés connexion/déconnexion sans blocage, CPU agent au repos
proche de zéro, plus de spam `release_wait`.

## Travail demandé, branches isolées sans CI

1. Implémenter driver VirtIO (file de releases, `poll()`, drainage non bloquant),
   backend Rust (eventfd, publication fiable), agent C multiplexé,
   pin DebAI et patch de compilation K5 côté APKarchy.
2. Compiler localement ce qui peut l'être : backend Rust, agent, patches driver
   appliqués sur les sources K5 épinglées. Rapporter les commandes et résultats réels.
3. Reproduction locale avant/après si le harnais le permet : cycles probe 8 répétés,
   probe long, probe 8, sans redémarrage agent ; CPU idle avant/après si mesurable.
   Échecs rapportés tels quels, jamais présentés comme exécutés s'ils ne le sont pas.
4. Invariants : une complétion = un slot libéré exactement une fois, aucune perte
   de notification sous charge, déconnexion pendant attente sans blocage,
   arrêt propre.

## Garde-fous

Aucune CI, aucun push branche CI ou `main`, aucun accès S24+, aucun déploiement
rootfs : arrêt avant l'appareil, intégration CI et déploiement en place avec
sauvegarde sur GO distincts de Rom après relecture Muse et audit ChatGPT.
Rootfs de Rom 19 793 969 152 octets intouché. Périmètre borné au transport release.

## Rapport attendu

Branches et HEAD exacts par dépôt, diff net, compilations et tests réellement
exécutés avec résultats, reproduction avant/après, limites restantes,
ce que la qualification Iceman devra prouver avant D/E.

## Règle de Rom ajoutée le 2026-12-27 au soir

Ne rien garder uniquement en local : chaque branche de travail, document et rapport
du lot 2 est commité et poussé sur GitHub dans sa branche isolée dès sa production,
hashes rapportés. Aucun travail seulement sur la machine de SubQ.
