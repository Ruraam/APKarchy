# Relance ChatGPT — lot hyprctl sans checkout complet (2026-12-29)

Rom a choisi de relancer ChatGPT plutôt que Muse exécute le lot.
ChatGPT a bloqué deux fois honnêtement (pas de `bash -n` local, pas de
checkout complet). Voici de quoi débloquer sans checkout : le lot tient
en 3 fichiers, éditables un par un via l'API GitHub, et le workflow a été
relu intégralement par Muse à `d4811e9`.

## Workflow relu par Muse (`.github/workflows/android-uml-bootstrap.yml`, 663 lignes)

- Job `build-uml-apk` ligne 61, `steps:` puis
  `- name: Checkout APKarchy / uses: actions/checkout@v4` lignes 70-71,
  suivi de `- name: Download patched SHM runtime`.
- Un `bash -n` existe déjà ligne 383 dans l'étape
  « Build experimental G2 vhost backend and guest agent », mais seulement
  sur le lanceur externe et après les compilations Rust/C.
- Insertion demandée, immédiatement après l'étape Checkout APKarchy du
  job `build-uml-apk`, avant Download patched SHM runtime, aucune autre
  étape déplacée ni supprimée :

```yaml
      - name: Syntax-check Hyprland first-frame scripts
        run: |
          set -Eeuo pipefail
          bash -n app/src/main/assets/debai-wl/hyprland-first-frame.sh
          awk '/<<.APKARCHY_SESSION./ {f=1; next} /^APKARCHY_SESSION$/ {f=0} f' app/src/main/assets/debai-wl/hyprland-first-frame.sh > /tmp/hyprland-session.sh
          test -s /tmp/hyprland-session.sh
          bash -n /tmp/hyprland-session.sh
          echo APKARCHY_SCRIPT_SYNTAX_OK
```

Si le marqueur heredoc change dans le correctif, adapter l'extraction en
conséquence, l'exigence étant `bash -n` réel sur les deux scripts en
première étape du job.

## Les 3 fichiers du lot

1. `app/src/main/assets/debai-wl/hyprland-first-frame.sh` : découverte de
   signature (`.hyprland.sock` sous `$XDG_RUNTIME_DIR/hypr/*/` et
   `/tmp/hypr/*/`), export `HYPRLAND_INSTANCE_SIGNATURE`, journal
   `APKARCHY_HYPRLAND_SIGNATURE=`, hyprctl du runtime SHM explicite si
   présent avec provenance/version journalisées, attente socket découplée
   de hyprctl, erreurs hyprctl journalisées (pas `/dev/null`), repli
   `grim -t ppm` sans `-o` honnête avec marqueur explicite, chemin
   `files/logs/uml.log` rendu explicite dans le journal.
2. `.github/workflows/android-uml-bootstrap.yml` : l'étape ci-dessus,
   rien d'autre.
3. Fichier de version Android : `versionCode 8` (même signature
   permanente, invariants du mandat `ad8e9fd` et addendum `e7af9f0`
   inchangés).

Édition fichier par fichier via l'API GitHub acceptée, pas de checkout
complet exigé. Un seul commit ou des commits groupés sur
`work/shm-first-frame-integration-2026-12-28`, un seul run, verdict
complet lu, arrêt avant l'appareil, rapport commit/run/APK SHA-256/
versionCode/certificat/SHA K5. Muse revérifiera `bash -n` des deux
scripts depuis GitHub après le push.
