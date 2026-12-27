# APKarchy/DebAI — Mandat correctif CI #281 UAPI K5 (2026-12-27)

CI #281 rouge : patch driver appliqué, driver créé, échec
`grep: include/uapi/linux/debai_wl.h: No such file or directory`.
Le patch ne crée pas l'en-tête UAPI exigé par le workflow.

## Correction exigée

- Intégrer correctement l'UAPI `debai_wl.h` à la recette K5 : le patch ou la
  chaîne d'application doit créer `include/uapi/linux/debai_wl.h` avec le contenu
  exact de l'UAPI v3 auditée, sans changer le code driver B1 à B6 ni la config K5.
- Vérifier toute la chaîne d'assertions du workflow après ce point, pas seulement
  la première qui échoue : lister chaque fichier exigé et prouver qu'il sera créé.
- Branches isolées d'abord, tout poussé sur GitHub, rien en local seulement,
  rootfs intouché, K5 seul runtime, aucun accès appareil.
- Pin et workflow réalignés si le SHA DebAI change, vérifié après push,
  blocs shell revérifiés.

## Suite selon GO de Rom

Sur GO explicite de Rom dans le message de transmission : avancer la branche CI
vers le correctif et relancer la CI dans le même mandat, surveillance jusqu'au
verdict, arrêt après la CI. Sans ce GO, arrêt avant la branche CI.

## Rapport attendu

Cause, correction, branches et HEAD, verdict CI si relancée, artefacts avec
digest d'archive et SHA APK distingués, limites. Retour Muse.
