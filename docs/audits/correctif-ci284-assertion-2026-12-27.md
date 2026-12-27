# Correctif CI #284 — assertions lifecycle driver (2026-12-27)

## Décision technique

L'assertion `READ_ONCE(d->removed)` était fondée, pas obsolète.

Audit des accès dans `drivers/virtio/virtio_debai_wl.c` :
- `d->removed` est écrit par `debwl_remove()`, alors que `debwl_poll()` et `debwl_ioctl()` peuvent le lire sans verrou commun avec le chemin de retrait.
- `debwl_poll()` lit aussi `d->failed` sous `d->lock`, tandis que `debwl_send_locked()` peut l'écrire sous `ioctl_lock`. Ces deux chemins ne partagent pas le même verrou.
- Un accès simple à ces booléens ne documente pas correctement les accès concurrents pour le compilateur/kernel memory model.

Correction retenue : paire explicite pour les deux indicateurs :
- `READ_ONCE(d->removed)` dans poll et ioctl ; `WRITE_ONCE(d->removed, true)` dans remove.
- `READ_ONCE(d->failed)` dans poll ; `WRITE_ONCE(d->failed, true)` dans le chemin de timeout.
- Les accès de `failed` confinés à `ioctl_lock` dans le chemin d'envoi restent sous ce verrou.

Ce n'est pas une modification de protocole ou d'ABI. Aucun comportement B1-B6 de la file release, des ACK ou des slots n'a été changé.

**Limite explicitée :** READ_ONCE/WRITE_ONCE traite la concurrence des indicateurs, pas la durée de vie de `struct debwl` si un descripteur de fichier reste ouvert pendant un retrait du périphérique. La qualification de cette durée de vie est un sujet distinct et n'a pas été démontrée par cette CI ni par un essai matériel.

## Branches et commits

### DebAI

- Branche isolée : `fix/ci284-driver-removed-assertion`
- HEAD : `a5b0c0a493308b435a3ecb16df45e861df676dd8`
- Base : `b9ca2d250584459288cbfb13892dcfd24106c90e`
- Un seul fichier modifié : `patches/uml/debai-wl-g1.patch`, 4 lignes remplacées (4 insertions / 4 suppressions).
- Aucun changement des harnais C, du protocole, de l'UAPI ou des files B1-B6.

### APKarchy

- Branche isolée : `fix/ci284-driver-removed-assertion`
- HEAD : `defb3a4d5f1ebd8fd6bad19a303c73f4336d2bff`
- Base : `227a94d5796df9193e0a5b4a125a4f5555a6bb2f`
- Un seul fichier modifié : `.github/workflows/android-uml-bootstrap.yml`.
- Pin DebAI aligné sur `a5b0c0a493308b435a3ecb16df45e861df676dd8` dans les six occurrences.
- Cache K5 incrémenté de `k5-r4` à `k5-r5`.
- Assertions driver complétées pour les quatre accès READ_ONCE/WRITE_ONCE et négatives sur les anciennes conditions simples.

Les deux branches isolées étaient chacune en avance directe d'un commit, sans divergence. La branche CI a été avancée en fast-forward sans force.

## Vérification statique complète en une passe

Sur les sources épinglées et le workflow final :
- 62 assertions statiques préflight + post-application K5 : **62/62 PASS**.
- UAPI créée par le patch identique octet pour octet à `guest/debai-wl/debai_wl.h`.
- Les sept ancres du script de diagnostics RELEASE_WAIT apparaissent chacune exactement une fois.
- Les motifs de sortie attendus après application du script de diagnostics sont présents.
- Les contrôles SIGIO sont cohérents avec le patch SIGIO.
- Les quatre accès lifecycle READ_ONCE/WRITE_ONCE sont présents ; les deux anciennes conditions simples sont absentes.
- Les six références du workflow pointent sur le même commit DebAI ; ancien pin absent.
- Cache K5 `r5`.

Cette passe est une vérification statique des motifs et de la cohérence des sources. L'application réelle du patch et les vérifications dynamiques ont ensuite été exécutées par CI #285.

## CI #285 — verdict final

- Run : https://github.com/Ruraam/APKarchy/actions/runs/52184202623
- ID : `52184202623`
- Run number : `285`
- HEAD testé : `defb3a4d5f1ebd8fd6bad19a303c73f4336d2bff`
- Conclusion : **SUCCESS**.
- Job `build-uml-apk` : success.
- Job `build-guest` : skipped (comportement attendu sur cette branche).
- 29 étapes du job `build-uml-apk` terminées en succès.

Étapes significatives PASS :
- Vérification statique transport et harnais C agent/driver.
- Diagnostics RELEASE_WAIT.
- Checkout K5, application du patch DebAI et vérifications UAPI/driver.
- Compilation effective du noyau K5.
- Sauvegarde et vérification du cache/binaire K5.
- Build backend vhost Rust et agent guest.
- Provenance Android.
- Tests UML command contract.
- Build APK et vérification de l'APK/payload.

## Artefacts et empreintes

Artefact APK publié : `apkarchy-android-uml-debug`.

- SHA-256 du fichier APK : `955c091a031caff3b15c9c55387450d79abd7c9bf90b3f86938081becdca7768`.
- Digest SHA-256 de l'archive ZIP de l'artefact : `370909c93a61b3b8ba538f7c83e3da7e1501f1c14e253d040894f3da5fde651f`.
- Taille archive ZIP : 5,750,447 octets.
- Source commit de l'agent dans le manifeste APK : `a5b0c0a493308b435a3ecb16df45e861df676dd8`, vérifié par le job.

Artefact rapports unitaires : `apkarchy-unit-test-reports`.
- Digest SHA-256 archive ZIP : `196296f6d5d757594c8b28636e518fafcceb29e2f56f5b474cf65b533e08517a`.
- Taille : 38,896 octets.

Le SHA de l'APK et les digests d'archives sont des objets différents et ne doivent pas être confondus.

## Retour Muse / conclusion d'audit

Le motif bloquant relevé à #284 est confirmé comme une vraie concurrence d'accès aux indicateurs lifecycle. Le correctif ajoute les primitives de lecture/écriture explicites et rend les assertions du workflow cohérentes avec le code livré. La vérification complète 62/62 puis la CI #285 verte valident la correction dans le périmètre du build.

Aucune review Muse indépendante n'est revendiquée dans ce rapport : les preuves ci-dessus proviennent de l'inspection des sources épinglées, de la passe statique et du run GitHub Actions.

## Limites et arrêt

- Aucun accès S24+, ADB ou appareil.
- Aucun déploiement ni modification du rootfs.
- Aucun changement du noyau K5 runtime.
- Aucun merge `main`, tag ou release.
- Aucun push ni lancement CI après le verdict #285.
- Le succès CI qualifie la construction et les tests automatisés, pas le comportement matériel ni le cycle de vie lors d'un retrait physique du périphérique.

**Conclusion :** correctif assertion intégré à la branche CI et CI #285 verte. Arrêt après CI respecté.
