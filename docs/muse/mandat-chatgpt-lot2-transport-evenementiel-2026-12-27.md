# APKarchy/DebAI — Mandat ChatGPT : lot 2 transport événementiel (2026-12-27)

GO de Rom le 2026-12-27 : « GO lot 2 transport événementiel ».
ChatGPT exécute et audite le code, Iceman uniquement les tests ADB,
Muse architecture, vérification et mandats.

## Pourquoi maintenant

Audit ChatGPT `audit/agent-probe-blockage-2026-12-27` à `0988bc0` sur DebAI-Launcher :
`tx_poll_release()` appelle l'ioctl synchrone `DEBAI_WL_IOC_WAIT_RELEASE` avant
`poll()` et avant le traitement des clients, dans le thread unique de l'agent.
Blocage matériel prouvé le 2026-12-27 au soir : probe 8 PASS, probe 10000
`globals-timeout`, probe suivant sans résultat, journal figé, `release_wait` arrêté.
Même cause racine que le CPU ~50 % au repos et le spam journal `release_wait`.
Le lot 2, en réserve jusque-là, devient le chemin critique avant D/E et Hyprland.

## Objectif

Supprimer toute attente bloquante de release dans la boucle principale de l'agent :
notification de complétion asynchrone ou pollable intégrée au `poll()` existant,
acceptation et `get_registry` toujours servis, ACK et libération exacte des slots
conservés, CPU au repos proche de zéro, plus de spam `release_wait` en régime normal.

## Travail demandé, branches isolées sans CI

1. **Conception d'abord, dans le rapport** : mécanisme choisi et justification
   (fd pollable du driver, eventfd, ou équivalent), ABI hôte-invité versionnée et
   négociée, compatibilité avec l'agent lot 1 épinglé `68a85ad` et le noyau K5,
   comportement si l'hôte ne supporte pas la notification. Aucun changement de
   config K5 ; patch driver local à la compilation comme aujourd'hui.
2. **Implémentation** côté driver (patch DebAI-Launcher) et agent
   (`guest/debai-wl/agent.c`), plus l'adaptation APKarchy du pin et du patch local
   si nécessaire, sur branches isolées non déclenchantes dans chaque dépôt concerné.
3. **Reproduction et preuve locale** : cycles répétés connexion probe 8 /
   déconnexion, probe long, probe 8, sans redémarrage agent, en mode capture ou
   harnais équivalent ; mesure CPU agent au repos avant/après si le harnais le permet.
   Résultats réels rapportés, échecs compris, jamais présentés comme exécutés s'ils ne le sont pas.
4. Invariants à démontrer dans le code et les tests : une complétion = un slot
   libéré exactement une fois, aucune perte de notification sous charge,
   déconnexion client pendant attente sans blocage, arrêt propre de l'agent.

## Garde-fous

- Aucune CI, aucun push branche CI ou `main`, aucun accès S24+, aucun déploiement
  rootfs : arrêt avant l'appareil, intégration et déploiement sur GO distincts de Rom
  après relecture Muse.
- Rootfs de Rom 19 793 969 152 octets intouché ; déploiement ultérieur en place
  avec sauvegarde, comme pour le lot 1.
- K5 seul runtime, K3 retiré. Périmètre borné au transport release :
  pas de refonte graphique, pas de Hyprland, pas de consolidation de branches.

## Rapport attendu

Conception et ABI, branches et HEAD exacts par dépôt, diff net, reproduction
avant/après avec résultats réels, CPU idle si mesuré, limites restantes,
ce que la qualification matérielle Iceman devra prouver avant D/E.
