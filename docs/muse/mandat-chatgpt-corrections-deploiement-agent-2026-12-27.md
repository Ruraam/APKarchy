# APKarchy — Mandat ChatGPT : corrections des réserves déploiement agent (2026-12-27)

GO de Rom le 2026-12-27 : « GO corrections des réserves, branche isolée ».
Revue Muse : `revue-muse-deploiement-agent-47b6d5e-2026-12-27.md` (branche `docs/audits-muse`).
Base de travail : branche isolée `feat/g2-agent-deployment-manual` à `47b6d5e`.
ChatGPT corrige le code ; Iceman uniquement les tests ADB, plus tard.

## Corrections demandées

1. **Manifeste généré par le workflow, pas figé dans le dépôt**
   - Le workflow compile l'agent à chaque build ; il doit générer
     `app/src/main/assets/debai-wl/agent.manifest` depuis le binaire effectivement
     construit : format, asset, commit source épinglé, SHA-256 calculé sur le binaire
     produit, arch, linkage. Génération déterministe, échec du job si le binaire ou
     le commit épinglé est introuvable.
   - Retirer le manifeste figé commité dans les assets, ou le remplacer par un
     mécanisme qui rend impossible l'embarquement d'un manifeste périmé. Un build
     local sans génération doit échouer proprement au déploiement, jamais déployer
     avec une empreinte devinée.
   - Vérification dans le workflow : le manifeste généré correspond au binaire
     embarqué dans l'APK (même esprit que le contrôle `g2-transport.sha256` existant).
   - Le changement de workflow est autorisé dans ce mandat ; la branche isolée
     `feat/g2-agent-deployment-manual` n'est pas dans les branches déclenchantes,
     donc aucune CI ne doit partir. Vérifier et rapporter qu'aucun run n'a été déclenché.

2. **Vérification ELF sans `readelf` côté guest**
   - Remplacer l'exigence `readelf` du script de maintenance par une vérification
     bornée de l'en-tête ELF avec les outils de base du guest : magic ELF, classe
     64 bits, boutisme, machine AArch64, et absence de segment INTERP établie de
     façon fiable — ou, si l'absence d'INTERP ne peut pas être établie sans binutils,
     le dire et proposer le contrôle équivalent le plus fort possible, sans affaiblir
     silencieusement la garantie. Le SHA-256 reste le contrôle principal.
   - Tests du script généré mis à jour en conséquence.

3. **Attente de maintenance bornée**
   - Aligner sur la réparation rootfs existante : timeout explicite de l'attente du
     guest de maintenance, état et journal explicites en cas d'expiration, pas de
     tuerie brutale d'un guest susceptible d'être en pleine écriture sans décision
     documentée. Le comportement en cas de timeout doit être rapporté honnêtement :
     résultat inconnu tant que le fichier résultat HostFS ne prouve pas l'issue.

4. **Mineur, si le correctif reste petit** : ne plus coder en dur la taille rootfs
   attendue, ou documenter pourquoi la constante est le garde-fou voulu pour
   l'image de référence. Ne pas élargir le périmètre pour ce point seul.

## Interdits

- Aucun push sur `fix/apk-rootfs-patch-button` ni `main`, aucune CI déclenchée,
  aucun build de qualification, aucune installation ni accès au S24+.
- Aucun changement K5, protocole, transport, pin DebAI, lot 2 CPU, Hyprland.
- Ne pas affaiblir les garde-fous existants : action manuelle, sauvegarde non
  écrasable, remplacement atomique, retour arrière, fail-closed.

## Rapport attendu

Nouveau HEAD de la branche isolée, commits, diff net depuis `47b6d5e` fichier par
fichier, comment le manifeste est généré et vérifié, comment l'ELF est contrôlé
sans `readelf`, timeout retenu et comportement en expiration, tests ajoutés ou
modifiés et leur statut d'exécution réel, confirmation qu'aucune CI n'a été
déclenchée. Arrêt avant intégration CI et avant l'appareil.
