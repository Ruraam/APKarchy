# APKarchy/DebAI — Mandat Iceman : correctif lot 2 bis (2026-12-27)

Ré-audit ChatGPT : NO-GO intégration, B1 et B2 partiels, pin incohérent.
Même cadre : branches isolées sans CI, arrêt avant l'appareil, tout poussé
sur GitHub, rien en local seulement, rootfs intouché, K5 seul runtime.

## Corrections exigées

- **B1 complet** : ne jamais retirer une release du driver sans pouvoir conserver
  son ACK de façon réessayable. File `tx_pending_ack` dimensionnée pour le pire cas
  driver (64 releases) ou backpressure avant dequeue quand la file est pleine ;
  aucun abandon explicite d'entrée. `tx_close()` ne doit pas effacer silencieusement
  les ACK en attente : drainage borné ou journalisation explicite de l'abandon à l'arrêt.
- **B2 complet** : ne jamais détruire un slot occupé faute de place dans
  `tx.retired[]`. Capacité dynamique des slots retirés, ou resize refusé/bloqué
  proprement jusqu'à libération, journalisé. Aucune branche de destruction en vol.
- **B3** : propager et traiter les erreurs d'écriture du canal de contrôle
  (`Control::line()` et `write_all()`) au lieu de les ignorer.
- **Pin exact** : corriger `LOT2_DEBAI_PIN.txt` avec le SHA complet réel du nouveau
  commit DebAI corrigé, vérifié sur GitHub après push, et préparer le workflow
  APKarchy pour épingler ce commit et vérifier l'ABI v3. Le SHA précédent
  `821ebf691ef0972c8aa7a0e1a474c9993b3dcb52` est faux ; le vrai était
  `821ebf6d1af4002c0aa2a7bfa2fef7fb5e6ea136`.

## Preuves exigées

Compilation agent aarch64 et backend release, tests backend verts, et tests
déterministes des deux scénarios de perte : ACK multiples en échec au-delà de
l'ancienne capacité, resize répété avec slots retirés occupés au-delà de
l'ancienne limite. Si un harnais C est nécessaire, le créer dans le dépôt.
Résultats réels rapportés, limites honnêtes.

## Rapport attendu

Corrections par constat, branches et HEAD exacts vérifiables, compilations et
tests exécutés, pin corrigé. Retour Muse puis ré-audit ChatGPT avant intégration CI.
