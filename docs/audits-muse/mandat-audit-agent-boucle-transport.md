# APKarchy — Mandat d'audit du code agent (boucle transport)

Validé par Rom le 2026-12-27. Audit en lecture seule d'abord : aucun correctif, aucun push sur la branche CI, aucune CI, rootfs intouchable, aucun pm clear.

## Faits établis (S24+, 2026-12-27)

- Agent guest debai-wl-agent : ~50 % d'un CPU au repos, dès après redémarrage frais (delta +663 ticks / ~12 s), 2,17 M voluntary ctxt switches en 2 h 23, messages répétés `transport: wait release: Connection timed out`.
- Agent frais : 2 probes 8 PASS immédiats, puis Broken pipe `get_registry` après 60 s d'inactivité. La dégradation vient de l'idle, pas des campagnes.
- Backend hôte nominal tout du long (heartbeat release_wait, seq monotones), FD hôte stables (155), FD guest 5, socket wayland-0 en écoute.
- Tests D/E P4 en pause tant que ce défaut n'est pas compris.

## Questions auxquelles l'audit doit répondre, preuves à l'appui (fichier:ligne)

1. Comment la boucle transport attend-elle les releases ? poll/epoll/ioctl bloquant, timeout exact, que se passe-t-il à chaque expiration ?
2. Pourquoi ~50 % CPU au repos ? Identifier la boucle qui tourne : timeout trop court, fd toujours prêt, réveil systématique sans travail.
3. Qu'est-ce que chaque timeout modifie dans l'état de l'agent (clients Wayland, registre, slots, compteurs) ? Mécanisme précis par lequel, après N timeouts/idle, get_registry casse en Broken pipe.
4. Le timeout WAIT_RELEASE est-il nécessaire au repos, sans frame en vol ? Que se passerait-il avec une attente bloquante sans échéance, réveillée par les événements Wayland et transport ?
5. Où vit le code source de l'agent (dépôt, branche, commit épinglé dans l'APK testée) ? Le binaire guest correspond-il à ce source ?

## Livrable

Rapport d'audit avec mécanisme prouvé (pas d'hypothèse présentée comme fait), plus proposition de correctif bornée : attente bloquante propre, CPU ~0 au repos, aucun timeout dégradant la négociation, critères de qualification (probe PASS après 60 s et 10 min d'idle, CPU repos mesuré, campagnes A rejouées). Aucun correctif implémenté sans GO distinct de Rom, d'abord branche isolée sans CI, puis GO distinct pour la branche CI.
