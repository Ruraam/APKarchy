# APKarchy — Archive de la matinée du 27 décembre 2026 : P3-07, clôture P3, GO P4

Document d'archive préparé par Muse le 2026-12-27 au matin, en application de la règle permanente de Rom : tout document et tout message à l'exécutant part sur GitHub, dans la bonne branche, pour tous les projets. Les messages à ChatGPT de cette matinée avaient été livrés en chat sans hash ; ce dossier les rassemble intégralement, avec les rapports reçus et les GO de Rom, dans l'ordre chronologique.

## Faits vérifiés au moment de la préparation

- Branche CI `fix/apk-rootfs-patch-button` à `87fbc8b0224f5a9eea4c4b776966be0e06dd4cd6` (relu via GitHub le 2026-12-27 au matin).
- CI #271 rouge sur le banc de test uniquement, CI #272 verte : P3 close côté code et CI.
- GO de Rom : implémentation P4 sur branche isolée uniquement, depuis `87fbc8b`. Aucun push CI/main, aucun build, aucune campagne matérielle sans GO distinct.
- Branche `docs/audits-muse` : **inexistante sur Ruraam/APKarchy** au moment de la préparation (404 relu via GitHub) ; à créer pour héberger ce dossier.
- Workflow `android-uml-bootstrap.yml` relu : déclenché uniquement sur les branches nommées (`feat/android-uml-bootstrap`, `feat/g2-virtio-debai`, `fix/clean-k5-console-and-sigio`, `fix/guest-readiness-hostfs`, `feat/permanent-apk-signing`, `fix/apk-rootfs-patch-button`) et `workflow_dispatch` : un push sur `docs/audits-muse` ne déclenche aucune CI.
- Garde-fous inchangés : rootfs existant de 19 793 969 152 octets jamais remplacé ni retéléchargé, K5 référence stable, Hyprland bloqué jusqu'à qualification P4.

## Chronologie intégrale (rapports, GO et messages à l'exécutant)


### [381] Rom / rapport transmis par Rom

Réfléchi pendant 2m 7s

GO reçu. Je valide donc le design 1 : vidange des frames sans retrait du Presenter.

La distinction sera explicite :

* arrêt du guest UML : fermeture du bridge, abandon des frames en attente avec `reason=uml-guest-stopped`, blocage de tout nouveau post jusqu'au redémarrage du guest ;

* redémarrage du guest : réactivation du Presenter existant, sans recréation ;

* destruction réelle d'`UmlService` : seul cas où `presenterLifecycle.shutdown()` reste terminal.

Je reste sur `fix/g2-p3-presenter-lifecycle`. Aucun build, test exécuté, push vers la branche CI ou lancement de CI.

Correctif préparé

P3-07 corrigé sur la branche isolée `fix/g2-p3-presenter-lifecycle`.

HEAD : `e229add20b9e51e4c147d37e7c6a8c53165aee23`

### Modifications

* `DebaiSurfacePresenter` dispose maintenant de `pauseGuestFrames()` et `resumeGuestFrames()`.

* La pause attend la fin d'un éventuel post natif déjà engagé.

* Les frames en file sont abandonnées avec `reason=uml-guest-stopped`.

* Une frame déjà récupérée par le worker, mais pas encore postée, est également rejetée.

* `UmlService.closeDebaiTransport()` ne détruit plus le Presenter.

* Le démarrage d'une nouvelle session UML réactive le Presenter existant.

* `presenterLifecycle.shutdown()` reste réservé à `onDestroy()`.

### Tests préparés

Le test P3-07 vérifie désormais :

* abandon de la frame en attente ;

* aucun post pendant l'arrêt ;

* Presenter toujours `ACTIVE` ;

* identité du Presenter conservée après redémarrage ;

* destruction unique lors de l'arrêt réel du service.

Un contrôle contractuel vérifie également le raccordement dans `UmlService`.

### État des opérations

| Contrôle                           | État    |
| ---------------------------------- | ------- |
| Modifications sur branche isolée   |         |
| Vérification des références GitHub |         |
| Branche CI inchangée à 788a3f3     |         |
| Build / tests exécutés             | Non     |
| Relecture Muse                     | À faire |
| Push CI / nouvelle CI              | Non     |

La branche isolée est maintenant 11 commits devant la base CI, sans divergence. Les 5 nouveaux commits concernent cette correction et ses tests.

Prochaine étape : relecture Muse de ce HEAD, puis décision sur la validation locale. Je n'ai déclenché ni build, ni test, ni CI.


### [382] Muse

Relecture faite, Rom. Conforme au design 1, et la réserve est levée :

- `pauseGuestFrames()` prend le verrou de présentation — attend donc la fin d'un post natif déjà engagé — pose `guestFramesEnabled = false`, puis vidange la file avec `reason=uml-guest-stopped`. Le worker revérifie le drapeau sous le même verrou avant tout post : une frame récupérée mais pas postée est rejetée avec la même raison. Aucun post après l'arrêt, point de linéarisation net.
- `present()` rejette aussi à l'entrée et à l'enqueue quand le guest est arrêté, slot libéré dans tous les cas.
- `closeDebaiTransport()` ne détruit plus le Presenter : fermeture du bridge, pause, arrêt du backend. `resumeGuestFrames()` au démarrage de la session suivante sur le même Presenter, `shutdown()` terminal réservé à `onDestroy()`.
- Test P3-07 corrigé : abandon journalisé, aucun post, Presenter toujours `ACTIVE`, identité conservée après redémarrage, destruction unique à l'arrêt réel du service.

Une remarque mineure, non bloquante : un Presenter créé pendant que le guest est arrêté naît avec les frames activées ; sans bridge ouvert, aucune frame ne peut arriver, et le démarrage de session réactive de toute façon le snapshot courant. Pas de trou fonctionnel.

Preuve restante : exécution en CI. Ton GO distinct pour intégrer :

[Choices shown with this message: "GO, pousse P3-07 sur la branche CI"; "Pas encore, je relis".]


### [383] Rom / rapport transmis par Rom

GO, pousse P3-07 sur la branche CI


### [384] Muse

Voici le texte à transmettre, Rom :

```text
GO de Rom : intégration P3-07 corrigé à la branche CI

Autorisé, et uniquement ceci :
- Fast-forward de fix/apk-rootfs-patch-button de 788a3f3 vers e229add20b9e51e4c147d37e7c6a8c53165aee23, sans réécriture d'historique ni force push.
- La CI déclenchée automatiquement par ce push : banc déterministe complet, test P3-07 corrigé inclus, assembleDebug si les tests passent. Verdict attendu tel quel, succès ou échec, avec diagnostic visible le cas échéant.

Non autorisé sans GO distinct de Rom :
- Relance de CI en cas d'échec.
- Push sur main, fusion, tag, release.
- Modification du rootfs, de K5, du transport guest ou du protocole Wayland.
- Hyprland, Canvas, PTY de contrôle.
- Démarrage P4 : préparation seulement après clôture P3.

Rappel du contrat validé par Muse : arrêt du guest = pause du Presenter, vidange journalisée reason=uml-guest-stopped, aucun post après arrêt, Presenter conservé et réactivé à la session suivante ; shutdown terminal réservé à onDestroy. P3 close côté code et CI si verdict vert ; limite conservée, courses fines prouvées en JVM déterministe, pas provoquées matériellement sur le S24+.

Rapport attendu : HEAD après push, numéro et lien du run CI, état build-uml-apk et build-guest, résultat de testDebugUnitTest, artefacts produits. Muse vérifiera la tête et le verdict de son côté.
```


### [385] Rom / rapport transmis par Rom

Réfléchi pendant 38s

Fast-forward effectué

La branche `fix/apk-rootfs-patch-button` pointe maintenant exactement sur `e229add20b9e51e4c147d37e7c6a8c53165aee23`.

* Mise à jour strictement fast-forward, sans réécriture ni force push.

* Vérification GitHub : branche CI identique au HEAD demandé.

* CI #271 déclenchée par le push : [ouvrir le run](https://github.com/Ruraam/APKarchy/actions/runs/52076802061?utm_source=chatgpt.com).

* État au premier relevé : `in_progress`.

### CI #271 — état constaté

En cours

| Élément                   | État                   |
| ------------------------- | ---------------------- |
| build-uml-apk             | En cours               |
| build-guest               | skipped                |
| Tests (testDebugUnitTest) | Pas encore démarrés    |
| assembleDebug             | Pas encore démarré     |
| Artefacts APK / rapports  | Pas encore disponibles |

Le job `build-uml-apk` est encore sur Use preinstalled Android SDK. Les étapes de tests et de compilation sont en attente.

Je ne peux donc pas annoncer de verdict vert ou rouge à ce stade. Le run à suivre est [CI #271](https://github.com/Ruraam/APKarchy/actions/runs/52076802061?utm_source=chatgpt.com).

Aucune relance n'a été effectuée. En cas d'échec, j'attendrai ton GO distinct avant toute relance.


### [386] Muse

Intégration confirmée de mon côté, Rom : branche CI à `e229add`. CI #271 en cours, `build-guest` sauté comme prévu.

Je vérifie le verdict vers 8 h 55. Si vert : P3 close côté code et CI, préparation P4 ensuite. Aucune relance sans ton GO.


### [387] Muse

[Shown to the user as its own item: a directions card "Vérification CI #271 APKarchy P3-07", widget widget-0f3f09a2-c059-41e0-b144-84f70cc6ced7.]
- Vérifier le verdict de la CI #271 APKarchy (P3-07 corrigé)


### [388] Rom / rapport transmis par Rom

[The user attached a photo: workspace/user/files/1000048514_0_2n75.jpg. Open it with `muse.read`.]


### [389] Muse

CI #271 rouge, Rom — mais encore le banc, pas la production : la compilation du code principal est passée, c'est `compileDebugUnitTestJavaWithJavac` qui échoue, 1 erreur :

`PresenterLifecycleCoordinatorTest.java:346: incompatible types: PresenterLifecycleCoordinator<String,QueuedFramePresenter> cannot be converted to PresenterLifecycleCoordinator<String,FakePresenter>`

Le helper `awaitState` du banc est typé pour `FakePresenter`, et le nouveau test P3-07 l'appelle avec un coordinateur de `QueuedFramePresenter`. Correctif minimal : généraliser la signature, `awaitState(PresenterLifecycleCoordinator<?, ?>, State)`, ou surcharge. Aucun changement de production, le design pause/vidange n'est pas en cause — il n'a même pas encore été exécuté. Vérification programmée annulée.

[Choices shown with this message: "Message à ChatGPT avec le diagnostic"; "GO, corrige le banc sur branche isolée".]


### [390] Rom / rapport transmis par Rom

Message à ChatGPT avec le diagnostic


### [391] Muse

Voici, Rom :

```text
APKarchy G2 P3-07 — CI #271 rouge : erreur de compilation du banc, awaitState trop typé

Run 52076802061, tête e229add. Échec à compileDebugUnitTestJavaWithJavac, 1 erreur, code de production compilé sans erreur :

PresenterLifecycleCoordinatorTest.java:346: error: incompatible types:
PresenterLifecycleCoordinator<String,QueuedFramePresenter> cannot be converted to
PresenterLifecycleCoordinator<String,FakePresenter>
    awaitState(lifecycle, PresenterLifecycleCoordinator.State.ACTIVE);

Diagnostic Muse : le helper awaitState du banc est typé pour les coordinateurs de FakePresenter, et le nouveau test P3-07 l'appelle avec un coordinateur de QueuedFramePresenter. Le design pause/vidange n'est pas en cause, il n'a pas encore été exécuté.

Correctif proposé, banc uniquement, sur la branche isolée fix/g2-p3-presenter-lifecycle :
- Généraliser la signature : awaitState(PresenterLifecycleCoordinator<?, ?>, State), ou surcharge équivalente.
- Vérifier les autres helpers du banc pour le même typage trop étroit.
- Aucun changement du coordinateur, du Presenter ou du code de production.
- Diff rapporté avec hashes pour relecture Muse.

Garde-fous : aucun push vers fix/apk-rootfs-patch-button ni main, aucune relance CI sans GO distinct de Rom. Rootfs et K5 intacts, P4 en attente, Hyprland bloqué jusqu'à qualification P4. P3 close côté code et CI seulement après un verdict vert complet.
```


### [392] Rom / rapport transmis par Rom

Le diagnostic est cohérent : l’échec intervient à la compilation des tests, avant leur exécution. Il ne remet donc pas en cause le comportement de pause/vidange P3-07, qui n’a pas encore été testé.

Le correctif doit rester strictement limité au banc JVM :

* Généraliser `awaitState` à `PresenterLifecycleCoordinator<?, ?>`.

* Examiner les autres helpers pour détecter le même couplage à `FakePresenter`.

* Ne modifier aucun code de production.

* Préparer le diff avec les hashes des fichiers et du commit pour relecture Muse.

État des validations :

* CI #271 : rouge, compilation des tests échouée.

* P3-07 : comportement non exécuté, donc non validé.

* P3 : pas encore clôturée.

* P4 : en attente.

Est-ce que tu me donnes le GO pour préparer ce correctif sur `fix/g2-p3-presenter-lifecycle` uniquement, sans build, tests, push vers la branche CI ni relance CI ?


### [393] Muse

Diagnostic partagé, correctif strictement limité au banc, aucun code de production : je cosigne, Rom.

[Choices shown with this message: "GO, correctif du banc sur branche isolée uniquement".]


### [394] Rom / rapport transmis par Rom

GO, correctif du banc sur branche isolée uniquement


### [395] Muse

Voici le texte à transmettre, Rom :

```text
GO de Rom : correctif de compilation du banc P3-07, branche isolée uniquement

Autorisé, et uniquement ceci, sur fix/g2-p3-presenter-lifecycle :
- Généraliser awaitState à PresenterLifecycleCoordinator<?, ?>.
- Examiner les autres helpers du banc pour le même couplage à FakePresenter, corriger dans le banc uniquement si présent.
- Diff rapporté avec hashes pour relecture Muse.

Non autorisé sans GO distinct de Rom :
- Push vers fix/apk-rootfs-patch-button ou main, relance CI, build, exécution de tests.
- Modification du coordinateur, du Presenter ou de tout code de production : le design pause/vidange P3-07 n'a pas encore été exécuté, il n'est pas en cause.
- Rootfs, K5, transport, protocole guest, Hyprland, Canvas, PTY.
- Démarrage P4.

Rappel : CI #271 rouge à compileDebugUnitTestJavaWithJavac, ligne 346, incompatible types QueuedFramePresenter vers FakePresenter. P3 close côté code et CI seulement après verdict vert complet.
```


### [396] Rom / rapport transmis par Rom

Réfléchi pendant 31s

Le correctif est préparé et commité sur la branche isolée `fix/g2-p3-presenter-lifecycle`.

Diff limité au banc JVM

Commit : `87fbc8b0224f5a9eea4c4b776966be0e06dd4cd6`

Dans `PresenterLifecycleCoordinatorTest.java`, la signature de `awaitState` est maintenant :

```java
private static void awaitState(
        PresenterLifecycleCoordinator<?, ?> lifecycle,
        PresenterLifecycleCoordinator.State expected)
```

Cela permet au helper d'accepter aussi bien le coordinateur associé à `FakePresenter` que celui associé à `QueuedFramePresenter`.

Contrôle des autres helpers :

* `awaitDestroyOrFail` reste typé `FakePresenter` à juste titre : il accède à `destroyCount` et aux données propres à ce faux Presenter.

* `Fixture.awaitState` délègue au helper désormais générique.

* Aucun autre helper nécessitant une généralisation n'a été identifié dans ce banc.

Hashes et périmètre :

| Élément       | SHA                                      |
| ------------- | ---------------------------------------- |
| Fichier avant | aeb4b05c39ce8306cb0b9e309565949845f6f7c3 |
| Fichier après | 90abdb4976c5bcb5d31c6e241dc7fcea1dbdc82e |
| Commit        | 87fbc8b0224f5a9eea4c4b776966be0e06dd4cd6 |

Comparaison `e229add` → `87fbc8b` : 1 fichier modifié, +1 / -1 ligne, zéro commit derrière. Aucun fichier de production touché.

[Voir le commit et son diff](https://github.com/Ruraam/APKarchy/commit/87fbc8b0224f5a9eea4c4b776966be0e06dd4cd6?utm_source=chatgpt.com)

À transmettre à Muse pour relecture. Je n'ai lancé ni build, ni test, ni CI, et je n'ai effectué aucun push vers la branche CI ou `main`.

La prochaine étape est la validation Muse, puis ton GO distinct pour l'intégration CI. P3-07 reste non validé tant que le banc n'a pas été exécuté avec succès.


### [397] Muse

Relecture faite, Rom. Conforme : `awaitState` généralisé en `PresenterLifecycleCoordinator<?, ?>`, une ligne, banc uniquement, `awaitDestroyOrFail` gardant à juste titre son typage `FakePresenter` puisqu'il lit `destroyCount`.

Preuve restante : exécution du banc et build complet en CI. Ton GO distinct pour intégrer :

[Choices shown with this message: "GO, pousse le correctif sur la branche CI"; "Pas encore, je relis".]


### [398] Rom / rapport transmis par Rom

GO, pousse le correctif sur la branche CI


### [399] Muse

Voici le texte à transmettre, Rom :

```text
GO de Rom : intégration du correctif de compilation du banc P3-07 à la branche CI

Autorisé, et uniquement ceci :
- Fast-forward de fix/apk-rootfs-patch-button de e229add vers 87fbc8b0224f5a9eea4c4b776966be0e06dd4cd6, sans réécriture d'historique ni force push.
- La CI déclenchée automatiquement par ce push : compilation du banc corrigé, exécution complète de testDebugUnitTest, assembleDebug si les tests passent. Verdict attendu tel quel, succès ou échec, avec diagnostic visible le cas échéant.

Non autorisé sans GO distinct de Rom :
- Relance de CI en cas d'échec.
- Push sur main, fusion, tag, release.
- Modification du coordinateur, du Presenter, du rootfs, de K5, du transport guest ou du protocole Wayland.
- Hyprland, Canvas, PTY de contrôle.
- Démarrage P4.

P3 close côté code et CI si verdict vert complet ; limite conservée, courses fines prouvées en JVM déterministe, pas provoquées matériellement sur le S24+.

Rapport attendu : HEAD après push, numéro et lien du run CI, état build-uml-apk et build-guest, résultat de testDebugUnitTest, artefacts produits. Muse vérifiera la tête et le verdict de son côté.
```


### [400] Rom / rapport transmis par Rom

Réfléchi pendant 20s

Le fast-forward a été effectué sans réécriture d’historique ni force push.

* Branche : `fix/apk-rootfs-patch-button`

* Ancienne tête : `e229add20b9e51e4c147d37e7c6a8c53165aee23`

* Nouvelle tête : `87fbc8b0224f5a9eea4c4b776966be0e06dd4cd6`

* Vérification après push : branche CI identique au commit cible.

Fast-forward confirmé

CI #272 a été déclenchée automatiquement : [ouvrir le run GitHub Actions](https://github.com/Ruraam/APKarchy/actions/runs/52078083555?utm_source=chatgpt.com).

État du run au dernier relevé :

| Élément       | État                        |
| ------------- | --------------------------- |
| build-uml-apk |                             |
| build-guest   | skipped                     |
| Tests du banc | Pas encore démarrés         |
| assembleDebug | Pas encore démarré          |
| Artefacts     | Aucun disponible à ce stade |

Le job `build-uml-apk` est encore sur Use preinstalled Android SDK. La step `Run UML command contract tests` est en attente : il n'y a donc pas encore de résultat `testDebugUnitTest`.

Je n'ai effectué aucune relance. Je ne peux pas encore déclarer P3 close.


### [401] Muse

Intégration confirmée de mon côté, Rom : branche CI à `87fbc8b`. CI #272 en cours, `build-guest` sauté comme prévu.

Je vérifie le verdict vers 9 h 07. Si vert : P3 close côté code et CI, préparation P4 ensuite. Aucune relance sans ton GO.


### [402] Muse

[Shown to the user as its own item: a directions card "Vérification CI #272 APKarchy P3-07", widget widget-902ba25e-091f-4e75-91ca-881e714d3ed9.]
- Vérifier le verdict de la CI #272 APKarchy (P3-07)


### [403] Rom / rapport transmis par Rom

CI #272 verte. Le correctif `87fbc8b` est donc validé par le workflow.

Bilan P3 :

* Cycle de vie Presenter : corrigé.

* Retrait asynchrone et sérialisation des posts : intégrés.

* P3-07 : pause/vidange à l’arrêt du guest, reprise sur le même Presenter.

* Banc JVM : intégré avec attentes déterministes.

* CI : verte.

La porte CI de P3 est franchie. Je propose de clôturer P3 et de passer à la préparation de P4 : campagne 100/500/1000 frames, saturation, resize, detach/attach et arrêt en charge.

Je n'engage aucun build, test, push ou CI supplémentaire sans ton GO explicite.


### [404] Muse

CI #272 verte, Rom. **P3 est close côté code et CI** : retrait asynchrone, sérialisation des posts, génération publiée à l'activation, P3-07 pause/vidange à l'arrêt du guest avec reprise sur le même Presenter, banc déterministe exécuté. Vérification programmée annulée.

Limite honnête conservée dans la clôture : les courses fines sont prouvées en JVM déterministe, pas provoquées matériellement sur le S24+ dans tous leurs scénarios. P1 et P2 restent les portes qualifiées sur matériel.

Suite : préparation P4 — compteurs internes journalisés, campagne 100/500/1 000 frames, saturation, resize, detach/attach, arrêt en charge, comptabilité exhaustive sans taux arbitraire. Hyprland toujours bloqué jusqu'à qualification P4.

[Choices shown with this message: "Message à ChatGPT : clôture P3, préparation P4".]


### [405] Rom / rapport transmis par Rom

Message à ChatGPT : clôture P3, préparation P4


### [406] Muse

Voici, Rom :

```text
APKarchy G2 — Clôture P3, préparation P4

CI #272 verte sur 87fbc8b, branche fix/apk-rootfs-patch-button. P3 close côté code et CI.

Bilan P3 validé : cycle de vie Presenter corrigé, retrait asynchrone sans blocage du thread UI, sérialisation des posts natifs avec l'invalidation, génération publiée seulement à l'activation, presenterId unique par instance, journalisation hors verrous, P3-07 pause/vidange à l'arrêt du guest avec raison uml-guest-stopped et reprise sur le même Presenter, shutdown terminal réservé à onDestroy, banc JVM déterministe exécuté en CI.

Limite honnête conservée : courses fines prouvées en JVM déterministe, pas provoquées matériellement sur le S24+ dans tous leurs scénarios. P1 client Wayland et P2 présentation Android restent les portes qualifiées sur matériel.

Préparation P4 demandée, conception à soumettre à relecture Muse avant implémentation :
- Instrumentation à compteurs internes journalisés en fin de campagne, pas de dépendance dumpsys : frames reçues/copiées/présentées/abandonnées par raison, slots guest acquis/libérés, allocations staging et réutilisations, buffers simultanés, FD et mémoire avant/après, temps de copie et de présentation.
- Campagne 100 / 500 / 1 000 frames, pool saturé, charge + resize, charge + detach/attach, arrêt en charge.
- Critère : comptabilité exhaustive, aucun slot retenu, pool staging limité à trois buffers, aucun abandon silencieux, pas de taux de présentation arbitraire. Référence P2 : 5 posts sur 8 frames, observation et non objectif.
- Probe étendu ou mode campagne déterministe à concevoir : motif, cadence, marqueurs corrélables par séquence et génération.
- Hyprland bloqué jusqu'à qualification P4.

Garde-fous : aucun push, build ou CI sans GO distinct de Rom. Rootfs de 19 793 969 152 octets et K5 intacts, aucun PTY de contrôle, pas de Canvas. Design P4 d'abord, implémentation sur branche isolée après GO, intégration CI après relecture Muse.
```


### [407] Rom / rapport transmis par Rom

Réfléchi pendant 26s

### APKarchy G2 — P4 : proposition de conception

P3 clôturéeP4 — conception uniquement

Référence : branche `fix/apk-rootfs-patch-button`, HEAD `87fbc8b`, CI #272 verte.

L'objectif de P4 n'est pas de démontrer un taux de présentation arbitraire. Il est de démontrer que la chaîne de présentation reste comptable, bornée et récupérable sous charge, y compris lors des transitions de cycle de vie.

Je propose de séparer P4 en trois parties : instrumentation, stimulation/campagne et critères de qualification.

### 1\. Instrumentation interne

### 1.1 Compteurs de frames

Les compteurs doivent être alimentés aux véritables points de transition, pas déduits des logs.

| Compteur           | Événement de comptabilisation      |
| ------------------ | ---------------------------------- |
| frames_received    | Frame remise au Presenter          |
| frames_copied      | Copie guest → staging terminée     |
| frames_posted      | ANativeWindow_unlockAndPost réussi |
| frames_dropped     | Abandon terminal                   |
| frames_post_failed | Échec de présentation native       |

Les abandons doivent être ventilés par raison, avec une nomenclature stable :

* `pool-saturated`

* `queue-full` si cette situation est atteignable dans le chemin retenu

* `surface-unavailable`

* `generation-obsolete`

* `presenter-closed`

* `uml-guest-stopped`

* `invalid-frame`

* `copy-failed`

* `post-failed`

Une raison ne doit être comptée qu'une fois par frame. `PRESENT_POST_FAILED` reste un marqueur distinct, mais son résultat doit aussi avoir une issue terminale comptabilisée.

Comptabilité attendue en fin de campagne :

received = copied + dropped_{\\text{before-copy}}copied = posted + dropped_{\\text{after-copy}} + postFailed

À la fin de la vidange, aucune frame ne doit rester en attente ou en cours de présentation.

Ces équations supposent que les frames sont comptabilisées à l'entrée du Presenter et que les échecs de copie et de post ont des catégories terminales disjointes. Le modèle devra être adapté si l'audit du chemin réel révèle un autre point d'entrée.

### 1.2 Slots guest

Instrumentation au point réel d'acquisition et de libération :

* `guest_slots_acquired`

* `guest_slots_released`

* `guest_slots_in_flight`

* `guest_slots_peak`

Invariant final :

acquired = released

Et :

inFlight = 0

Le compteur de libération doit être incrémenté au moment où le slot est effectivement rendu, notamment lors de `Frame.close()`. Il ne faut pas le déduire d'un abandon ou d'un événement de présentation.

### 1.3 Pool staging

Compteurs :

* `staging_allocations`

* `staging_reuses`

* `staging_buffers_active`

* `staging_buffers_peak`

* `staging_buffers_recycled`

* `staging_buffers_discarded`

Invariants :

* Maximum absolu de 3 buffers staging simultanés.

* Aucun buffer conservé après fermeture complète du Presenter.

* Une frame abandonnée libère ou recycle son buffer selon l'état réel du pool.

* Allocation et réutilisation restent deux événements distincts.

La campagne devra permettre de distinguer une saturation normale du pool d'une fuite de buffers.

### 1.4 Durées

Mesurer avec une horloge monotone (`System.nanoTime()`), sans horodatage mural dans les calculs :

| Mesure           | Début                         | Fin                     |
| ---------------- | ----------------------------- | ----------------------- |
| copy_duration    | début copie guest → staging   | copie terminée          |
| present_duration | entrée du worker dans le post | retour de unlockAndPost |

Produire, en fin de campagne :

* minimum ;

* médiane ;

* p95 ;

* maximum ;

* nombre d'échantillons.

Les mesures doivent être ventilées au minimum par campagne et par génération. Les frames abandonnées ne doivent pas être intégrées aux durées de présentation réussie.

### 1.5 FD et mémoire

Pas de dépendance à `dumpsys`.

Mesures au démarrage, après échauffement, à la fin de la campagne et après vidange :

* nombre de FD du processus, par lecture de `/proc/self/fd` ;

* compteurs internes des FD possédés par le Presenter et le backend ;

* mémoire Java utilisée ;

* mémoire native allouée ;

* état du pool et nombre de workers actifs.

Il faut distinguer les FD du processus des FD possédés par le composant : les premiers peuvent varier à cause de l'environnement Android.

Pour la mémoire, comparer des mesures prises dans des états équivalents, après une phase de stabilisation. Une différence ponctuelle de heap ne constitue pas à elle seule une fuite.

### 2\. Corrélation des événements

Chaque campagne reçoit un identifiant unique :

`campaignId`

Chaque frame reçoit un numéro monotone :

`frameSeq`

Chaque événement doit inclure, lorsque disponible :

* `campaignId`

* `frameSeq`

* `presenterId`

* `surfaceGeneration`

* `guestSessionEpoch`

* dimensions du buffer

* type d'événement

* raison d'abandon ou résultat du post

Exemple de séquence logique :

```text
P4_FRAME_RECEIVED
PRESENT_COPY_BEGIN
PRESENT_COPIED
BUFFER_RELEASED
PRESENT_POSTED
```

Pour un abandon après copie :

```text
P4_FRAME_RECEIVED
PRESENT_COPY_BEGIN
PRESENT_COPIED
BUFFER_RELEASED
PRESENT_DROPPED reason=pool-saturated
```

Les événements doivent être produits à partir des transitions réelles. Ils ne doivent pas être écrits sur disque sous les verrous de présentation ou du coordinateur. Le writer asynchrone existant doit être réutilisé.

En fin de campagne, un résumé unique doit permettre de rapprocher les compteurs, les séquences et les générations sans devoir analyser manuellement des milliers de lignes.

### 3\. Probe P4

Je recommande un probe dédié en mode debug/campagne, sans modifier le protocole guest ni le transport UML.

### Motif visuel déterministe

Le flux doit contenir un motif XRGB8888 reconnaissable :

* fond quadrillé ;

* bandes de couleur ;

* repère visuel de génération ;

* numéro de séquence encodé dans une zone identifiable.

Cela permet de repérer une frame ancienne, une génération incorrecte ou une image figée lors de l'inspection matérielle.

Le numéro de séquence hôte doit également être conservé dans les événements de la campagne : le motif visuel seul ne suffit pas à prouver la comptabilité.

### Cadence

Le probe utilise une cadence configurable et constante pendant chaque séquence. Je propose 33 ms comme cadence nominale initiale, soit environ 30 images/s.

Cette cadence sert uniquement à rendre les campagnes reproductibles. Elle n'est ni un objectif de performance ni un critère de réussite.

Chaque rapport doit enregistrer la cadence demandée et les conditions réelles d'exécution.

### Contrôle de saturation

Le probe doit pouvoir provoquer une pression contrôlée sur le worker de présentation, sans modifier les règles du pool.

Deux mesures complémentaires :

* saturation par cadence de production supérieure à la capacité momentanée de consommation ;

* blocage contrôlé du chemin de présentation dans un banc déterministe JVM.

Le premier observe le comportement sur appareil. Le second permet de reproduire précisément les situations difficiles. Il ne faut pas confondre les deux preuves.

### 4\. Matrice de campagne

Je propose de traiter les cinq scénarios suivants séparément.

| Scénario                     | Charge                   | Vérification principale                                      |
| ---------------------------- | ------------------------ | ------------------------------------------------------------ |
| P4-A — nominal               | 100 / 500 / 1 000 frames | Comptabilité et stabilité                                    |
| P4-B — saturation            | 100 / 500 / 1 000        | Pool borné, abandons et libérations                          |
| P4-C — resize sous charge    | 100 / 500 / 1 000        | Générations, invalidation, absence de post obsolète          |
| P4-D — detach/attach         | 100 / 500 / 1 000        | Libération des frames, reprise et absence de worker orphelin |
| P4-E — arrêt UML sous charge | 100 / 500 / 1 000        | Vidange, raison uml-guest-stopped, reprise                   |

Pour les scénarios avec transition, le probe doit définir des barrières de séquence : par exemple, déclencher le resize ou le detach après une séquence donnée, et non après un délai approximatif.

P4-E doit vérifier précisément le contrat déjà validé en P3 :

* l'arrêt du guest ferme le bridge ;

* les frames en attente sont abandonnées avec `uml-guest-stopped` ;

* aucun post ne survient après l'invalidation ;

* les slots sont libérés ;

* le Presenter reste réutilisable ;

* une nouvelle session peut reprendre la présentation sur le même Presenter ;

* seul `onDestroy` provoque le shutdown terminal.

Les campagnes 100, 500 et 1 000 frames doivent chacune produire leur propre rapport. Les résultats ne doivent pas être agrégés de façon à masquer un défaut sur une campagne courte.

### 5\. Critères de qualification P4

Critères bloquants

* Comptabilité exhaustive des frames reçues.

* Chaque frame possède exactement une issue terminale.

* Aucun abandon silencieux.

* `guest_slots_acquired == guest_slots_released`.

* Aucun slot guest restant après vidange.

* Maximum de trois buffers staging simultanés.

* Aucun post d'une génération invalidée.

* Aucun post après arrêt du guest.

* Aucun worker ou buffer orphelin après destruction du service.

* Reprise correcte après arrêt et redémarrage du guest.

    Critères de stabilité

* Pas de croissance persistante inexpliquée des FD.

* Pas de croissance persistante inexpliquée de la mémoire native.

* État du pool et des workers cohérent après chaque campagne.

* Durées de copie et de présentation mesurées et rapportées.

* Aucun taux de présentation minimal arbitraire.

La référence P2 reste une observation : 5 posts sur 8 frames sur le S24+. Elle ne devient pas un objectif P4. Les abandons sont attendus sous saturation ; c'est leur comptabilisation et la libération correcte des ressources qui sont évaluées.

### 6\. Architecture proposée

Je recommande de ne pas concentrer toute l'instrumentation dans `DebaiSurfacePresenter`.

P4CampaignController

Démarrage, configuration, barrières, fin de campagne

P4MetricsCollector

Compteurs atomiques, histogrammes, snapshots

Presenter

Frames, copie, post, drops

Frame / Bridge

Acquisition et libération slots

Staging pool

Allocations, réutilisations, peak

Native presenter

Post, durée, FD possédés

P4ReportWriter

Rapport final, compteurs, séquences, générations, mesures système

Principe important : `P4MetricsCollector` observe les transitions et expose des snapshots. Il ne doit pas prendre le contrôle du cycle de vie du Presenter, du pool ou du bridge. Le désactiver ne doit pas modifier le comportement fonctionnel de présentation.

### 7\. Points à faire arbitrer par Muse

Je soumettrais explicitement ces questions à Muse avant toute implémentation :

* Comptabilité : les points d'instrumentation proposés permettent-ils de garantir les deux équations sans double comptage, notamment entre copie, abandon et échec natif ?

* Slots guest : où se trouvent exactement les points d'acquisition et de libération permettant de mesurer le nombre de slots en vol sans toucher au protocole ?

* Staging : le comptage des buffers actifs et recyclés correspond-il à leur véritable ownership, notamment pendant un post engagé ?

* FD et mémoire : quelles mesures internes sont suffisamment fiables sur Android pour distinguer une fuite d'une variation normale de l'allocateur ?

* Saturation : le probe peut-il ralentir le consommateur sans introduire de comportement artificiel qui masquerait un défaut réel ?

* Générations : les barrières de séquence permettent-elles de prouver qu'aucune ancienne génération n'est postée après resize, detach ou arrêt ?

* Seuils : quels critères quantitatifs de stabilité mémoire et FD sont défendables, sans inventer des seuils arbitraires ?

### 8\. Séquence proposée après revue

* Soumettre cette conception à Muse.

* Intégrer ses remarques au plan P4.

* Présenter à Rom le périmètre d'implémentation et les fichiers concernés.

* Attendre le GO explicite pour travailler sur une branche isolée.

* Implémenter uniquement l'instrumentation et le probe approuvés.

* Relecture Muse du diff préparé.

* Attendre un GO distinct avant intégration CI.

Périmètre strictement inchangé : rootfs de 19 793 969 152 octets intact, K5 intact, pas de changement du transport guest ou du protocole Wayland, aucun PTY, aucun Canvas. Hyprland reste bloqué jusqu'à qualification P4.

Mon avis technique : le point le plus important à faire valider par Muse est la comptabilité à deux niveaux — propriété des slots guest d'un côté, propriété des buffers staging de l'autre. C'est ce qui permettra de prouver qu'un abandon est propre, plutôt que simplement de constater que le nombre de frames postées est inférieur au nombre de frames reçues.

Ce document constitue une proposition de conception, pas une implémentation ni un audit Muse déjà réalisé. Aucun changement de dépôt, build, test ou CI n'a été engagé.


### [408] Muse

Conception solide, Rom, je cosigne l'architecture — collecteur observateur séparé, comptabilité à deux niveaux slots/staging, pas de taux arbitraire. Quatre corrections avant implémentation :

1. **Point d'entrée comptable** : `frames_received` au Presenter ne couvre pas les frames validées par le bridge parties en `release-without-surface` — justement le scénario detach. L'équation complète part du bridge : validées = reçues Presenter + libérées sans Surface + invalides. Sinon P4-D comptera des frames « perdues » qui sont en fait libérées proprement.
2. **Raisons réelles, pas renommées** : le code émet `staging-pool-exhausted`, `latest-frame-wins`, `presenter-invalidated`, `surface-detached/replaced`, `uml-guest-stopped`. La nomenclature P4 doit mapper ces raisons existantes, pas en inventer de nouvelles qui divergeraient des logs. Et un échec de copie émet `PRESENT_COPY_FAILED` sans `PRESENT_DROPPED` : catégorie terminale à part, sinon double comptage ou trou. Même vigilance pour le fallback noir `-10001` : `unlockAndPost` a réussi, ce n'est ni un post propre ni un échec de post.
3. **Saturation réelle** : le probe actuel attend release et callback à chaque frame, sa production est auto-limitée par la copie, pas par le post. Pour saturer le pool il faut plusieurs buffers en rotation côté probe, sinon la campagne B ne prouvera que le régime nominal. Les 3 slots guest bornent de toute façon la pression.
4. **Barrières de transition** : le probe guest ne peut pas déclencher un resize ou un detach Android. Barrière de séquence = marqueur dans le log, action manuelle de ta part sur l'écran, ou contrôleur hôte en mode debug. À figer avant d'écrire le probe, sinon les scénarios C/D/E resteront théoriques. Même limite pour `campaignId` : sans toucher au protocole, c'est une fenêtre hôte délimitée par plage de séquences transport, pas un champ propagé du guest.

Détails sains à conserver : histogrammes bornés plutôt que tous les échantillons, FD de `/proc/self/fd` en sachant que la lecture elle-même ouvre un FD, seuils mémoire en tendance après stabilisation, pas en valeur absolue.

[Choices shown with this message: "Message à ChatGPT avec ta revue P4".]


### [409] Rom / rapport transmis par Rom

Message à ChatGPT avec ta revue P4


### [410] Muse

Voici, Rom :

```text
APKarchy G2 P4 — Revue Muse de la conception

Conception cosignée : collecteur de métriques observateur séparé du cycle de vie, comptabilité à deux niveaux slots guest / buffers staging, campagnes séparées 100/500/1 000, aucun taux de présentation arbitraire, référence P2 5 posts sur 8 = observation. Quatre corrections à intégrer avant implémentation :

1. Point d'entrée comptable : frames_received au Presenter ne couvre pas les frames validées par le bridge parties en release-without-surface, justement le scénario detach/attach P4-D. Équation complète depuis le bridge : frames validées = reçues par le Presenter + libérées sans Surface + invalides. Les slots sont acquis/libérés au niveau du bail bridge, Frame.close() ; le Presenter n'en voit qu'un sous-ensemble.

2. Raisons réelles, pas renommées : le code émet staging-pool-exhausted, latest-frame-wins, presenter-invalidated, presenter-invalidated-before-post, surface-detached, surface-replaced, presenter-closed, uml-guest-stopped. La nomenclature P4 mappe ces raisons existantes, sans en inventer qui divergeraient des logs. Deux catégories terminales à traiter explicitement : échec de copie, PRESENT_COPY_FAILED sans PRESENT_DROPPED, ni trou ni double comptage ; fallback noir opaque, statut -10001, unlockAndPost réussi mais contenu de secours, ni post propre ni échec de post.

3. Saturation réelle : le probe actuel attend release et callback à chaque frame, production auto-limitée par la copie, pas par le post. Pour saturer le pool staging, probe à plusieurs buffers en rotation ; les 3 slots guest bornent la pression maximale. Sans cela, P4-B ne prouve que le régime nominal. Blocage contrôlé JVM en preuve complémentaire, distincte de la preuve matérielle.

4. Barrières de transition et campaignId : le probe guest ne peut pas déclencher resize ou detach Android. Barrière de séquence = marqueur log puis action manuelle de Rom, ou contrôleur hôte en mode debug, à figer avant d'écrire le probe. Sans toucher au protocole guest, campaignId est une fenêtre hôte délimitée par plage de séquences transport et guestSessionEpoch, pas un champ propagé depuis le guest.

Détails validés : histogrammes bornés plutôt que stockage de tous les échantillons, durées nanoTime ventilées par campagne et génération, FD /proc/self/fd en tenant compte du FD ouvert par la lecture elle-même, mémoire jugée en tendance après stabilisation, pas en seuil absolu inventé, writer asynchrone existant réutilisé, aucun log sous verrou.

Séquence : intégrer ces corrections au plan P4, présenter à Rom le périmètre d'implémentation et les fichiers concernés, GO explicite avant branche isolée, relecture Muse du diff, GO distinct avant intégration CI. Garde-fous inchangés : rootfs de 19 793 969 152 octets et K5 intacts, transport et protocole guest intacts, aucun PTY, aucun Canvas, Hyprland bloqué jusqu'à qualification P4.
```


### [411] Rom / rapport transmis par Rom

### APKarchy G2 — P4 révisée après revue Muse

Conception cosignéeImplémentation en attente du GO

Les quatre corrections Muse sont intégrées. Elles changent notamment le périmètre de la comptabilité : P4 doit mesurer toute la chaîne depuis le bridge, et pas uniquement les frames arrivant au Presenter.

### 1\. Contrat de comptabilité corrigé

### 1.1 Frames : point d'entrée au bridge

`frames_received` reste un compteur du Presenter, mais ne constitue plus le point d'entrée global.

Le bilan global commence au niveau des frames validées par le bridge :

bridgeValidated =
presenterReceived +
releasedWithoutSurface +
invalidFrames

Les catégories doivent être mutuellement exclusives et couvrir chaque frame validée.

Au niveau Presenter :

presenterReceived =
presentedClean +
presentedFallback +
dropped +
copyFailed +
postFailed

Avec les distinctions suivantes :

* `presentedClean` : post réussi avec contenu de frame attendu.

* `presentedFallback` : post réussi avec fallback noir opaque.

* `dropped` : abandon effectif, avec raison réelle.

* `copyFailed` : échec de copie, identifié par `PRESENT_COPY_FAILED`.

* `postFailed` : échec réel de présentation native.

Le fallback noir opaque (`status = -10001`) n'est ni un post propre ni un échec de post. Il doit avoir sa propre catégorie terminale.

Un échec de copie ne doit pas produire artificiellement `PRESENT_DROPPED`. Il doit être comptabilisé directement comme `copyFailed`.

### 1.2 Slots guest : propriété du bridge

Le Presenter ne voit qu'un sous-ensemble des frames validées par le bridge.

Les compteurs sont donc placés au niveau du bail bridge :

* `guest_slots_acquired`

* `guest_slots_released`

* `guest_slots_in_flight`

* `guest_slots_peak`

La libération est comptabilisée à l'exécution effective de `Frame.close()`.

Invariant :

acquired = released

Après vidange complète :

inFlight = 0

### 1.3 Buffers staging : propriété du Presenter

Le deuxième niveau reste indépendant :

* allocations ;

* réutilisations ;

* buffers actifs ;

* maximum simultané ;

* buffers recyclés ;

* buffers abandonnés.

Invariant : maximum de trois buffers simultanés.

Cette séparation permet de détecter deux problèmes différents : un slot guest retenu et un buffer staging retenu.

### 2\. Raisons d'abandon : conserver les événements réels

Le collecteur ne doit pas introduire une nomenclature concurrente des logs de production.

Il doit reprendre les raisons déjà émises :

| Raison réelle                     | Catégorie P4              |
| --------------------------------- | ------------------------- |
| staging-pool-exhausted            | Saturation du pool        |
| latest-frame-wins                 | Remplacement dans la file |
| presenter-invalidated             | Invalidation du Presenter |
| presenter-invalidated-before-post | Invalidation avant post   |
| surface-detached                  | Surface détachée          |
| surface-replaced                  | Surface remplacée         |
| presenter-closed                  | Presenter fermé           |
| uml-guest-stopped                 | Arrêt du guest            |

Les libellés originaux restent conservés dans le rapport. Une éventuelle catégorie agrégée ne remplace jamais la raison d'origine.

Deux cas sont explicitement séparés :

* `PRESENT_COPY_FAILED` : échec de copie terminal, sans double comptage comme abandon.

* Fallback noir `-10001` : post réussi avec contenu de secours, compté comme `presentedFallback`.

### 3\. Probe et saturation matérielle

Correction importante de P4-B

Le probe actuel attend un release et un callback à chaque frame. Il limite donc naturellement la production et ne démontre pas une saturation réelle du pool staging.

La nouvelle conception prévoit :

* plusieurs buffers en rotation ;

* des séquences de production suffisamment rapprochées pour exercer le pool ;

* conservation du plafond de trois slots guest ;

* mesure de la pression réellement observée sur les trois buffers staging ;

* comptabilisation des abandons par raison.

La preuve sera divisée en deux parties :

* Preuve matérielle S24+ : comportement du pipeline réel avec le probe en rotation.

* Preuve JVM déterministe : blocage contrôlé du consommateur et vérification des transitions impossibles à provoquer de façon reproductible sur le téléphone.

La preuve JVM ne sera pas présentée comme une saturation matérielle.

### 4\. Barrières de transition et identifiant de campagne

Le probe guest ne contrôle pas les événements Android tels que resize ou detach.

Deux solutions sont possibles :

* marqueur de séquence dans les logs, suivi d'une action manuelle de Rom ;

* contrôleur hôte en mode debug déclenchant la transition.

Proposition retenue pour le premier périmètre : marqueur de séquence et action manuelle.

C'est le chemin le plus réduit : aucune nouvelle commande de contrôle, aucun changement du protocole guest et aucune dépendance à un canal PTY.

Chaque campagne sera définie par une fenêtre hôte comprenant :

* `campaignId` ;

* `guestSessionEpoch` ;

* séquence transport de début ;

* séquence transport de fin ;

* marqueurs de transition ;

* génération Surface concernée.

`campaignId` est attribué par l'hôte. Il n'est jamais propagé depuis le guest.

Le choix d'un éventuel contrôleur hôte pourra être réexaminé ultérieurement, mais ne doit pas retarder la première campagne.

### 5\. Instrumentation et rapports

Détails Muse conservés :

* histogrammes bornés, pas de stockage de tous les échantillons ;

* `System.nanoTime()` pour les durées ;

* ventilation par campagne et génération ;

* FD mesurés via `/proc/self/fd`, en tenant compte du FD temporaire ouvert pendant l'énumération ;

* mémoire évaluée en tendance après stabilisation, sans seuil absolu inventé ;

* writer asynchrone existant réutilisé ;

* aucun log sous verrou.

Le rapport final contiendra :

* identité et paramètres de campagne ;

* comptabilité globale bridge ;

* comptabilité Presenter ;

* slots guest ;

* pool staging ;

* histogrammes de copie et de présentation ;

* snapshots FD et mémoire ;

* transitions et générations ;

* verdict des invariants.

### 6\. Périmètre d'implémentation proposé

Voici les fichiers que je propose d'examiner et de modifier. Les chemins exacts devront être confirmés sur le HEAD de la branche au moment du GO.

| Fichier / composant                      | Travail prévu                                                                     |
| ---------------------------------------- | --------------------------------------------------------------------------------- |
| DebaiMemoryBridge.java                   | Compter les frames validées, les frames invalides et les releases sans Surface    |
| Frame.java                               | Mesurer acquisition et libération effective des slots au niveau du bail           |
| DebaiSurfacePresenter.java               | Compter copie, fallback, post, drops, staging et durées                           |
| UmlService.java                          | Délimiter les campagnes hôte, epochs guest et transitions de session              |
| MainActivity.java                        | Marqueurs de transitions Android et action manuelle de campagne                   |
| PresenterLifecycleCoordinator.java       | Instrumentation observatrice des transitions utiles, sans changer le cycle de vie |
| PresenterLifecycleCoordinatorTest.java   | Tests déterministes des compteurs et transitions                                  |
| DebaiPresenterLifecycleContractTest.java | Vérification des contrats de source concernés                                     |
| Nouveaux fichiers P4                     | Collecteur, histogrammes bornés, contrôleur de campagne, probe et tests dédiés    |

### Hors périmètre

* `rootfs` : aucun accès en écriture, aucun remplacement, aucune reconstruction.

* K5 : aucune modification ni recompilation.

* Transport guest et protocole Wayland : intacts.

* Aucun changement fonctionnel du pipeline de présentation.

* Aucun PTY, aucun Canvas.

* Pas de Hyprland avant qualification P4.

### 7\. Découpage d'implémentation proposé

* P4-I — Instrumentation

    Collecteur, compteurs bridge/Presenter, histogrammes et snapshots FD/mémoire.

* P4-II — Probe

    Motif déterministe, séquences, buffers en rotation, marqueurs de campagne.

* P4-III — Banc JVM

    Saturation contrôlée, transitions, comptabilité exhaustive et tests de libération.

* P4-IV — Campagne matérielle

    100, 500 et 1 000 frames pour les cinq scénarios, avec rapports indépendants.

* P4-V — Qualification

    Vérification des invariants, analyse des tendances mémoire/FD et décision de clôture.

### 8\. Autorisation nécessaire

Aucun GO d'implémentation reçu

Le périmètre proposé est limité aux instruments, au probe et aux tests P4. Il ne comprend aucun changement de protocole ou de comportement fonctionnel de production.

Pour passer à l'étape suivante, il me faut ton GO pour :

* créer une branche isolée P4 ;

* inspecter les fichiers et confirmer leurs chemins ;

* préparer l'implémentation du collecteur et du probe selon cette conception ;

* ne réaliser aucun build, test exécuté, push CI/main ou lancement CI sans autorisation distincte ;

* soumettre le diff à Muse avant toute intégration.

La conception P4 est maintenant corrigée et le périmètre technique est défini. La prochaine porte est ton GO d'implémentation.


### [412] Muse

Conception révisée conforme à ma revue, Rom : comptabilité depuis le bridge, raisons réelles conservées, fallback et échec de copie en catégories terminales propres, probe en rotation pour la saturation, barrières manuelles sur marqueur, `campaignId` hôte par fenêtre de séquences. Je cosigne.

Deux remarques de périmètre, non bloquantes : `Frame` est probablement une classe interne du bridge, pas un fichier séparé — à confirmer à l'inspection ; et les marqueurs dans `MainActivity` ne sont nécessaires que si l'action manuelle a besoin d'un repère visuel, les logs de transition existants suffisent peut-être. Découpage I→V sain, instrumentation d'abord.

Il ne manque que ton GO d'implémentation sur branche isolée :

[Choices shown with this message: "GO, implémentation P4 sur branche isolée".]


### [413] Rom / rapport transmis par Rom

GO, implémentation P4 sur branche isolée


### [414] Muse

Voici le texte à transmettre, Rom :

```text
GO de Rom : implémentation P4 sur branche isolée uniquement

Conception de référence : P4 révisée après revue Muse, cosignée. Comptabilité depuis le bridge, raisons d'abandon réelles conservées, fallback noir et échec de copie en catégories terminales propres, probe à buffers en rotation, barrières de transition manuelles sur marqueur, campaignId hôte par fenêtre de séquences transport.

Autorisé, et uniquement ceci :
- Créer une branche isolée P4 depuis 87fbc8b, tête de fix/apk-rootfs-patch-button, CI #272 verte.
- Inspecter les fichiers et confirmer leurs chemins réels avant modification, Frame probablement classe interne du bridge.
- Implémenter par découpage : P4-I instrumentation, collecteur observateur, compteurs bridge/Presenter, histogrammes bornés, snapshots FD/mémoire ; P4-II probe, motif déterministe, séquences, buffers en rotation, marqueurs ; P4-III banc JVM, saturation contrôlée, transitions, comptabilité exhaustive.
- Aucun changement fonctionnel du pipeline de présentation : le collecteur observe, désactivé il ne change rien.
- Diff rapporté par lot avec hashes pour relecture Muse.

Non autorisé sans GO distinct de Rom :
- Push vers fix/apk-rootfs-patch-button ou main, CI, build, exécution de tests.
- Campagne matérielle P4-IV : après relecture Muse et intégration CI verte seulement.
- Modification du rootfs, de K5, du transport guest ou du protocole Wayland.
- Hyprland, Canvas, PTY de contrôle, contrôleur hôte de transition.

Critères P4 rappelés : comptabilité exhaustive, chaque frame exactement une issue terminale, slots acquis = libérés, maximum trois buffers staging, aucun post de génération invalidée ni après arrêt du guest, aucun abandon silencieux, aucun taux de présentation arbitraire.
```
