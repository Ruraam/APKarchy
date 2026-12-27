# APKarchy — Lot 1 correction Wayland : rapport ChatGPT et exécution Muse (2026-12-27)

## Rapport ChatGPT relayé par Rom

Branche isolée `fix/g2-wayland-agent-client-accept-eagain` dans `Ruraam/DebAI-Launcher`,
HEAD `166a6a85c2ac1d9e051fd9486b1fe63a620fb5a5`, base `dbde5f2197716c35aaef3b2b83bd1284fe17c20b`
(source du binaire agent présent dans le rootfs ; le pin `7dd6186` est le binaire
expérimental embarqué dans l'APK, non démarré). Deux commits : `e816407`
(Keep new Wayland clients out of the current poll batch), `166a6a8`
(Test Wayland client acceptance across idle periods).

Correctifs dans `guest/debai-wl/agent.c` :
- Snapshot de `nclients` dans `polled_clients` avant construction du tableau `pollfd` ;
  `poll()` reçoit exactement `polled_clients + 1` descripteurs ; traitement des clients
  déjà présents avant acceptation des nouveaux ; parcours inverse conservé.
- `recvmsg()` non bloquant : `EAGAIN`/`EWOULDBLOCK` = absence momentanée de données,
  plus une déconnexion ; EOF et autres erreurs restent des déconnexions.

Test ajouté `scripts/test-debai-wl-client-idle.py` : compile l'agent C, serveur Wayland
isolé en mode capture, injection déterministe d'EAGAIN via shim `LD_PRELOAD`,
`get_registry` immédiat, second client pendant que le premier est connecté,
connexions après 60 s et 600 s d'inactivité. ChatGPT n'a pas pu l'exécuter
(pas d'environnement GCC connecté) et n'a présenté aucun PASS non observé.
Aucune CI, aucun push branche CI APKarchy, rootfs intact, arrêt avant intégration.

## Exécution Muse (2026-12-27, fil principal)

Vérification GitHub : branche à `166a6a8`, correctifs aux lignes annoncées.
Premier lancement local échoué à la compilation : copie partielle de Muse sans
`debai_wl.h`, pas un défaut du lot. En-tête récupéré depuis la même branche, test relancé.

Résultat brut, durée 11 min 02, exit 0 :

```text
PASS immediate-client: get_registry global name=1 interface=wl_compositor version=4
PASS second-client-while-first-open: get_registry global name=1 interface=wl_compositor version=4
WAIT 60s idle before after-60s-idle
PASS after-60s-idle: get_registry global name=1 interface=wl_compositor version=4
WAIT 600s idle before after-600s-idle
PASS after-600s-idle: get_registry global name=1 interface=wl_compositor version=4
PASS recvmsg EAGAIN injection preserved the client until get_registry
PASS all Wayland client acceptance and idle checks
```

Seuls avertissements : fonctions d'entrée inutilisées en mode capture, préexistantes.

Portée honnête : agent compilé localement en mode capture, pas le binaire guest du
rootfs sur le S24+. Le correctif et le test sont prouvés ; le comportement matériel
reste à qualifier par Iceman (tests ADB uniquement) après intégration sur la branche CI,
sur GO distinct de Rom. Le bug CPU au repos (~50 %, polling transport) reste le lot 2.
P4 D/E en pause jusqu'à qualification du lot 1 sur matériel.
