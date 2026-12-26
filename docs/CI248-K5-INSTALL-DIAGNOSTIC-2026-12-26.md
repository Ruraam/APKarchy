# APKarchy — diagnostic CI #248 (2026-12-26)

Run 51895649076, branche `fix/apk-rootfs-patch-button` à `cf1aded`,
driver DebAI épinglé depuis DebAI-Launcher `7dd6186`.

## Erreur exacte (capture du log transmise par Rom)

```text
2481  LINK linux
2482  ./arch/um/kernel/skas/stub_exe
2483  ../libuml-k5.so: ELF 64-bit LSB executable, ARM aarch64, version 1 (SYSV),
      statically linked, with debug_info, not stripped
2484  ../libumlstub-k5.so: ELF 64-bit LSB executable, ARM aarch64, version 1 (SYSV),
      statically linked, stripped
2485  install: cannot create regular file '../app/src/main/jniLibs/arm64-v8a/libuml-k5.so': No such file or directory
2486  Error: Process completed with exit code 1.
```

## Cause classée, avec preuve

Ce n'est ni le driver filtré par séquence, ni la config K5, ni la chaîne
d'outils : la compilation noyau est allée jusqu'au bout (`LINK linux`,
stub produit, contrôles `file` des deux binaires affichés). L'échec est
après le build, à la copie dans l'arbre Android.

Dans `.github/workflows/android-uml-bootstrap.yml`, étape
« Build K5 kernel with DebAI VirtIO driver » (working-directory `kernel`) :

```yaml
install -m 755 ../libuml-k5.so ../app/src/main/jniLibs/arm64-v8a/libuml-k5.so
install -m 755 ../libumlstub-k5.so ../app/src/main/jniLibs/arm64-v8a/libumlstub-k5.so
```

Le répertoire `app/src/main/jniLibs/arm64-v8a/` n'existe pas dans un
checkout propre (aucun fichier suivi ne le crée) et cette étape ne le crée
pas. Le seul `mkdir -p app/src/main/jniLibs/arm64-v8a` du workflow est
dans l'étape backend/agent, qui vient après et n'a jamais tourné.
`install` sans `-D` ne crée pas les répertoires parents : échec
déterministe dès que le cache K5 est manqué et que le noyau est
réellement reconstruit. Les runs verts précédents passaient par le cache
(restauration des `.so` directement aux bons chemins), ce qui masquait le
défaut. Le nouveau pin du driver a changé la clé de cache, forcé la
reconstruction, et révélé un défaut préexistant du workflow.

## Plus petit correctif proposé (non appliqué, GO de Rom requis)

Dans l'étape build K5, avant les deux `install` :

```yaml
mkdir -p ../app/src/main/jniLibs/arm64-v8a
```

Alternative équivalente : `install -D -m 755 ...` sur les deux lignes.
Une seule des deux formes, pas les deux. Aucun changement de pin, de
driver, de config K5 ni de rootfs.

## Suite

Après correctif et accord de Rom : nouvelle CI, vérifier build K5 vert,
vérification noyau, backend/agent, APK produit. Puis seulement le test
S24+ WAIT_RELEASE (idle sans ligne `wait release`, arrêt propre), le vrai
client Wayland, et en dernier l'APK final maintenance désactivée.
