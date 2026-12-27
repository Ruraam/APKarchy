# APKarchy/DebAI — Mandat ChatGPT : audit lot 2 puis intégration CI (2026-12-27)

GO de Rom le 2026-12-27 : audit ChatGPT puis intégration CI.
Iceman a implémenté, ChatGPT audite, Muse vérifie, Rom valide les portes.

## État à auditer, têtes vérifiées par Muse

- DebAI-Launcher `impl/lot2-event-driven-release` : `abedd07249f14245e383b01d1031af686d6caa4f`
- APKarchy `impl/lot2-event-driven-release` : `80faff54ecc02e2761435edac35c494e53318f24`
- Rapport Iceman et lecture Muse : `docs/muse/rapport-iceman-lot2-2026-12-27.md`
  sur APKarchy `docs/audits-muse`.
- Preuves rapportées : agent compilé aarch64, backend release Rust 1.101,
  4 tests backend verts. Driver non compilé contre K5, pas de harnais.

## Étape 1 : audit au code, lecture seule

Confronter l'implémentation à ta conception
(`feat/lot2-event-driven-release@853de7c`) et aux invariants du mandat :
une complétion = un slot libéré exactement une fois, aucune perte de notification
sous charge ni sans descripteur, négociation v3 sans repli silencieux,
déconnexion pendant attente sans blocage, file driver bornée 64 et saturation,
publication backend et réessai, drainage agent jusqu'à EAGAIN et ACK exact.
Classer chaque constat bloquant ou non, avec références code.

**Arrêt obligatoire si un constat bloquant est trouvé** : rapporter, ne pas intégrer.

## Étape 2 : intégration CI, seulement sans constat bloquant

- Intégrer la branche APKarchy lot 2 dans `fix/apk-rootfs-patch-button`
  (tête actuelle `1bdc821`, CI #279 verte), pin DebAI sur `abedd07`,
  patch driver et UAPI v3 cohérents entre les deux dépôts.
- CI automatique autorisée par ce GO : elle doit prouver la compilation K5
  avec le nouveau patch, le backend, l'agent et les tests.
- Arrêt après la CI : aucun accès S24+, aucun déploiement rootfs,
  aucune fusion `main`. Déploiement et qualification sur GO distincts de Rom.
- Tout document et rapport commité et poussé sur GitHub, rien en local seulement.
  Rootfs de Rom 19 793 969 152 octets intouché, K5 seul runtime, config K5 inchangée.

## Rapport attendu

Verdict d'audit avec constats classés, puis si intégration : commit d'intégration,
numéro et résultat CI, artefacts et digests distingués archive/APK,
limites restantes avant qualification matérielle.
