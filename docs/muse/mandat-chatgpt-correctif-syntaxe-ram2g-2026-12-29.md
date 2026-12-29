# Mandat ChatGPT — correctif syntaxe lanceur Hyprland, CI RAM 2 Gio (2026-12-29)

## Verdict Muse sur le rapport ChatGPT du 2026-12-29 01:12 CET

Périmètre conforme à l'arbitrage : `mem=2048M` au démarrage normal seulement,
maintenance inchangée à 512 Mio, 4 CPU conservés, K5 réutilisé sans rebuild
(SHA `libuml-k5.so` `e52578602121e0db60789f25a378acfefd41fc620d324bc8c460af2c5877a898`,
`libumlstub-k5.so` `2fe92cfd72e82f6eb37c5647fcbc63472e750ec210f0fda404d0ea94c3a72d24`),
`versionCode 7` / `versionName 0.1.4`, même signature, diagnostics mémoire
invité (MemAvailable, PSI, OOM, RSS Hyprland) et hôte (`/proc/meminfo`,
`/proc/pressure/memory`, LMK/OOM logcat), pas de memfd, rootfs intouché.

Mais le run CI `52414173599` (commit `1c7e9f98f249e59fa1a74ebc26c359558f2968c0`,
branche `work/shm-first-frame-integration-2026-12-28`) est **terminé en échec**,
pas en cours :

- `build-guest` : skipped
- `build-shm-runtime` : succès, artefact `apkarchy-shm-runtime` 89,7 Mo
- `build-uml-apk` : **échec en 1 min 16 s**, étape
  « Build experimental G2 vhost backend and guest agent » (25 s)
- artefact `apkarchy-android-uml-debug` : 11,3 Ko seulement, **aucun APK produit**
- étapes suivantes (tests, build APK, vérification payload) : skipped

## Cause établie (capture Rom 01:14 + relecture du script à `1c7e9f9`)

```
app/src/main/assets/debai-wl/hyprland-first-frame.sh: line 106: syntax error near unexpected token `('
app/src/main/assets/debai-wl/hyprland-first-frame.sh: line 106: `    awk '/^(MemTotal|MemFree|MemAvailable|SwapTotal|SwapFree):/ {print "APKARCHY_GUEST_MEMINFO " $0}' /proc/meminfo'
Error: Process completed with exit code 2.
```

Le script interne est passé à `dbus-run-session -- bash -c '...'` entre
apostrophes simples, mais le code ajouté pour les diagnostics contient
lui-même des apostrophes simples : `printf 'APKARCHY_GUEST_MEMORY_SAMPLE uptime='`,
`awk '{print $1}'`, `awk '/^(MemTotal|...):/ {...}'`,
`echo 'APKARCHY_GUEST_PSI unavailable'`, `echo 'state=not-present'`,
`awk '/^(State|VmPeak|...):/ {...}'`. Chaque apostrophe ferme/rouvre la
chaîne du `bash -c`, le shell externe parse alors les parenthèses du motif
awk comme de la syntaxe : erreur ligne 106. Le backend Rust et l'agent C
compilent (warnings seulement : `len` inutilisé dans `debai-vhost`,
fonctions `type_text`/`key_event`/`pointer_*` définies non utilisées dans
`agent.c` — préexistants, hors périmètre de ce lot, ne pas toucher).

## Correctif demandé (un seul lot, un seul nouveau run)

1. Éliminer le problème de quoting à la racine : écrire le script interne
   dans un fichier du répertoire de log/runtime via heredoc quoté
   (`cat > "$LOG_DIR/hyprland-session.sh" <<'EOF' ... EOF`), puis l'exécuter
   par `dbus-run-session -- bash "$LOG_DIR/hyprland-session.sh" args...`.
   Aucun `bash -c '...'` contenant des apostrophes. Ne pas empiler
   d'échappements `'\''`.
2. Conserver exactement le comportement et les marqueurs actuels :
   `APKARCHY_GUEST_MEMORY_SAMPLE`, `APKARCHY_GUEST_MEMINFO`,
   `APKARCHY_GUEST_PSI`, `APKARCHY_GUEST_VMSTAT`,
   `APKARCHY_GUEST_HYPRLAND_SAMPLE`, première frame grim + forwarder,
   `APKARCHY_HYPRLAND_FIRST_FRAME_PASS/FAIL`.
3. Preuves locales avant push : `bash -n` sur le lanceur externe **et** sur
   le script interne extrait, les deux verts ; montrer la sortie. Si
   shellcheck est disponible, le passer sur les deux et rapporter.
4. Rien d'autre ne change : `mem=2048M` démarrage normal, maintenance
   512 Mio, K5 réutilisé sans rebuild, runtime SHM r3 réutilisé sans
   recompilation, `versionCode 7`, même signature permanente, pas de
   memfd, rootfs jamais remplacé ni retéléchargé, aucun `pm clear`,
   aucune désinstallation.
5. Pousser sur la même branche `work/shm-first-frame-integration-2026-12-28`,
   attendre le verdict complet du run, lire tous les logs rouges avant
   tout autre correctif (règle Rom : corrections CI par lots).
6. Arrêt avant qualification appareil : rapporter commit, run, verdict par
   job, taille et SHA-256 de l'APK produit, `versionCode`, empreinte du
   certificat de signature, SHA K5 du payload, et confirmer que les
   étapes tests/build/vérification ont réellement tourné (pas skipped).
   Installation par-dessus par Rom puis qualification Iceman ADB sur GO
   distinct de Rom.

## Annexe — rapport ChatGPT relayé par Rom le 2026-12-29 01:12 CET (transcription intégrale)

Réfléchi pendant 1m 54s

Le point de réglage est identifié : le démarrage UML principal construit actuellement `mem=512M` dans `UmlService`. Le noyau K5 accepte déjà jusqu'à 8192 Mio ; le passage à `2048M` ne nécessite donc ni recompilation ni modification du binaire K5.

Je limite le changement au démarrage normal du guest et à l'instrumentation mémoire. Les démarrages de maintenance resteront inchangés à 512 Mio.Le correctif est poussé sur la branche APKarchy.

* UML principal : `mem=2048M` ; 4 CPU conservés.
* K5 réutilisé : aucun changement ni rebuild des binaires.
* APK : `versionCode 7`, `versionName 0.1.4`, même configuration de signature.
* Diagnostic invité : `MemAvailable`, PSI mémoire, compteurs OOM et RSS de Hyprland pendant l'attente du socket.
* Diagnostic hôte : `/proc/meminfo`, `/proc/pressure/memory` et extraction des événements LMK/OOM de logcat.
* Pas de `memfd`, pas de mutation du rootfs.

Commit final : `1c7e9f98f249e59fa1a74ebc26c359558f2968c0`.

### CI et état de validation

Run CI #52414173599 : https://github.com/Ruraam/APKarchy/actions/runs/52414173599

État relevé :

```text
head_sha=1c7e9f98f249e59fa1a74ebc26c359558f2968c0
build-guest: skipped
build-shm-runtime: in_progress
Initialize containers: in_progress
Checkout APKarchy: pending
Build pinned Aquamarine and Hyprland: pending
```

Le run précédent, sur le commit intermédiaire, a été annulé automatiquement par la concurrence GitHub Actions. Le run correspondant au commit final est celui à suivre.

### Traces brutes ajoutées

Le journal UML contiendra notamment :

```text
APKARCHY_HOST_MEMORY phase=before-uml-start ...
APKARCHY_HOST_MEMORY phase=after-uml-start ...
APKARCHY_HOST_MEMORY phase=uml-running ...
APKARCHY_HOST_MEMORY phase=after-uml-exit ...
APKARCHY_LMK_LOG_RAW <ligne logcat originale>
APKARCHY_LMK_LOG_STATUS=complete matching_lines=<n> exit=<code>
```

Le journal invité `guest-memory-pressure.log` enregistrera :

```text
APKARCHY_GUEST_MEMORY_SAMPLE uptime=...
APKARCHY_GUEST_MEMINFO MemAvailable: ...
APKARCHY_GUEST_PSI some ...
APKARCHY_GUEST_VMSTAT oom_kill ...
APKARCHY_GUEST_HYPRLAND_SAMPLE pid=... VmRSS=...
```

Ce sont les formats de traces instrumentés, pas encore des mesures réelles : le job n'a pas atteint la compilation et aucune nouvelle exécution sur le S24+ n'a été faite.

### SHA et invariants

| Élément          | SHA-256                                                          |
| ---------------- | ---------------------------------------------------------------- |
| libuml-k5.so     | e52578602121e0db60789f25a378acfefd41fc620d324bc8c460af2c5877a898 |
| libumlstub-k5.so | 2fe92cfd72e82f6eb37c5647fcbc63472e750ec210f0fda404d0ea94c3a72d24 |

Ces empreintes K5 restent celles du payload réutilisé. Le nouvel APK n'a pas encore été produit : son SHA-256 n'est donc pas disponible.

Arrêt au stade CI. Pas de qualification appareil, pas de merge, pas de modification du rootfs. La validation finale devra confirmer la compilation, le versionCode 7, la signature et l'intégrité du payload K5 avant toute qualification du premier frame.

## Annexe — capture Rom 2026-12-29 01:14 CET (transcription des lignes utiles)

```
build-uml-apk failed 4 minutes ago in 1m 16s
build-guest (skipped) / build-shm-runtime (succès) / build-uml-apk (échec)
Build experimental G2 vhost backend and guest agent — 25s
warning: unused variable: `len` --> src/main.rs:380:29 (debai-vhost)
Finished `release` profile [optimized] target(s) in 5.58s
reference/debai/guest/debai-wl/agent.c:1305:13: warning: 'type_text' defined but not used
reference/debai/guest/debai-wl/agent.c:1293:13: warning: 'key_event' defined but not used
reference/debai/guest/debai-wl/agent.c:1249:13: warning: 'pointer_axis' defined but not used
reference/debai/guest/debai-wl/agent.c:1237:13: warning: 'pointer_button' defined but not used
reference/debai/guest/debai-wl/agent.c:1224:13: warning: 'pointer_motion' defined but not used
app/src/main/assets/debai-wl/hyprland-first-frame.sh: line 106: syntax error near unexpected token `('
Error: Process completed with exit code 2.
Étapes suivantes skipped : Write Android build provenance, Set up Java and Gradle,
Set up Gradle, Prepare permanent APK signing identity, Run UML command contract tests,
Build APKarchy debug APK, Verify APK and payload.
```
