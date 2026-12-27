# APKarchy — Mandat ChatGPT : instrumentation de test P4 (2026-12-27)

GO de Rom le 2026-12-27 : lot instrumentation de test, puis D/E par Iceman.
ChatGPT exécute et audite le code, Iceman uniquement les tests ADB,
Muse architecture, vérification et mandats.

## Contexte

P4 A/B/C conformes, lot 1 agent qualifié matériellement le 2026-12-27
(idle 3/3 PASS). D/E non concluants trois fois sur la méthode : lancement du probe
depuis la console invitée fragile (login tty1, saisie ADB, argument `--socket` omis),
taps UI ADB peu fiables, `P4 FIN` sans ligne campaign-end à deux reprises,
dialogue ANR Android pendant la charge le 2026-12-27 à 16:02.
Branche CI `fix/apk-rootfs-patch-button` à `72bcfde`, CI #277 verte.
Rootfs de Rom 19 793 969 152 octets : aucun téléchargement, remplacement ou rebuild ;
toute pièce guest se déploie en place par le mécanisme de maintenance existant,
avec sauvegarde et retour arrière, sur GO distinct de Rom.

## Travail demandé, branche isolée sans CI

1. **Lancement du probe sans console** : bouton debug explicite dans l'app
   (par exemple « Lancer probe 10000 ») qui déclenche l'exécution du probe côté guest
   sans login ni saisie, avec les arguments corrects figés côté code
   (`--socket /run/apkarchy/wayland-0`, frames paramétrable 8/1000/10000,
   timeout borné). Mécanisme au choix de ChatGPT, à justifier : déclencheur HostFS
   surveillé par un service guest déployé par maintenance, ou équivalent.
   Résultat du probe (PASS/échec, code de sortie) visible dans le log APK.
   Une seule exécution à la fois, refus explicite si un probe tourne déjà ou si
   UML n'est pas prêt. Aucun lancement automatique au démarrage.
2. **P4 FIN fiable** : diagnostiquer pourquoi `P4 FIN` n'a émis aucune ligne
   campaign-end lors des campagnes `p4-1-167318468-2` et `p4-2-170739586-1`
   (tap manqué, état de campagne, thread bloqué), corriger pour que la clôture
   émette toujours la ligne ou un état d'erreur explicite dans le log et l'UI.
   Une campagne ouverte sans fin doit être visible comme telle.
3. **ANR pendant la charge** : audit du thread principal pendant un run probe
   (dialogue « APKarchy ne répond pas », 2026-12-27 16:02, input dispatching timeout).
   Identifier le blocage éventuel, corriger si c'est un défaut du code,
   sinon documenter la cause avec preuves. Aucun contournement cosmétique.
4. Tests JVM pour la logique nouvelle et la clôture de campagne ; statut
   d'exécution réel rapporté honnêtement, jamais présenté comme exécuté s'il ne l'est pas.

## Garde-fous

- Branche isolée non déclenchante, aucune CI, aucun push branche CI ou `main`.
- Aucun accès au S24+, aucun déploiement rootfs : arrêt avant l'appareil,
  intégration CI et déploiement sur GO distincts de Rom après relecture Muse.
- K5 seul runtime, K3 retiré, aucun changement de config noyau, de protocole
  debai-wl ou de l'agent lot 1 ; lot 2 CPU transport hors périmètre.
- Instrumentation de test uniquement : rien qui parte dans l'APK final sans
  décision de Rom, mécanisme désactivable ou retirable proprement.

## Rapport attendu

Branche et HEAD exacts, base, diff net fichier par fichier, mécanisme de lancement
choisi et justification, diagnostic P4 FIN et ANR avec preuves code,
tests ajoutés et leur statut d'exécution, limites restantes.
