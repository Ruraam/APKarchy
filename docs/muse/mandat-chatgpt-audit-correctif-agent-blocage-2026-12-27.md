# APKarchy/DebAI — Mandat ChatGPT : audit et correctif blocage agent (2026-12-27)

GO de Rom le 2026-12-27 : audit et correctif agent.
ChatGPT exécute et audite le code, Iceman uniquement les tests ADB,
Muse architecture, vérification et mandats.

## Fait matériel nouveau, S24+, 2026-12-27 au soir

Session UML normale, agent lot 1 déployé (source DebAI-Launcher `68a85ad`,
qualification idle 3/3 PASS le même jour), watcher P4 installé, APK CI #279.

1. Probe 8 par bouton : PASS complet, globals, 8 frames présentées, déconnexion propre.
2. Probe 10000 immédiatement après : `APKARCHY_WL_PROBE_FAIL globals-timeout`,
   aucune frame, aucune réponse `get_registry` en 5 s.
3. Probe 8 relancé ensuite : aucun résultat, journal figé, flux
   `debai-wl release_wait_*` arrêté. Agent ou transport bloqué, pas transitoire.

Rapports complets : `mandat-iceman-watcher-p4-de-2026-12-27.md` sur cette branche,
sections reprise CI #279 et diagnostic relance.

## Travail demandé, branche isolée DebAI-Launcher sans CI

Base : lignée agent épinglée `68a85ad` (lot 1 inclus), pas de retour arrière du lot 1.

1. **Audit au code** de `guest/debai-wl/agent.c` : cycle de vie client complet
   (acceptation, lecture, déconnexion propre et brutale, libération des objets,
   slots et buffers), boucle principale et polling transport `tx_poll_release`,
   chemins pouvant bloquer la boucle après une première déconnexion ou empêcher
   de servir `get_registry` à un nouveau client. Confronter chaque hypothèse
   à la séquence matérielle ci-dessus, distinguer prouvé et plausible.
2. **Reproduction locale** en mode capture : enchaîner au minimum 10 cycles
   connexion probe 8 / déconnexion propre, puis un probe long, puis un probe 8,
   sans redémarrage de l'agent. Le test existant
   `scripts/test-debai-wl-client-idle.py` peut être étendu ou complété.
   Rapporter le résultat réel, échec compris.
3. **Correctif minimal** de la cause prouvée, sans réécriture du transport.
   Le lot 2 événementiel complet reste hors périmètre sauf si le blocage
   l'exige, auquel cas arrêter et rapporter avant d'élargir.
4. Reproduction relancée après correctif, mêmes cycles, résultat réel rapporté.
   Aucune promesse de qualification matérielle : l'appareil attendra le GO de Rom.

## Garde-fous

- Branche isolée non déclenchante dans DebAI-Launcher, aucune CI, aucun push
  branche CI APKarchy ni `main`, aucun accès S24+, aucun déploiement rootfs.
- K5 seul runtime, config noyau et protocole debai-wl inchangés sauf preuve contraire
  rapportée avant modification.
- Rootfs de Rom 19 793 969 152 octets intouché ; déploiement ultérieur en place
  avec sauvegarde, sur GO distinct.

## Rapport attendu

Cause prouvée avec références code, reproduction avant/après avec résultats réels,
branche et HEAD exacts, diff net, limites restantes, ce que la qualification
matérielle devra prouver.
