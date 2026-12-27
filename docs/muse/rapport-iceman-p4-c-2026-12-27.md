# APKarchy — Rapport Iceman P4-IV test C (2026-12-27) et lecture Muse

## Rapport Iceman, intégral

## Verdict

- **Test C : ÉCHEC** — critère bloquant « aucun post de génération invalidée » non tenu : **2 `APKARCHY_PRESENT_POSTED`** émis après `APKARCHY_PRESENTER_RETIRING ... action=detach` (générations 61 et 62).
- **D et E : non exécutés**, conformément à la règle d'arrêt sur critère bloquant.

## Étape 0 et préflight

- Appareil : `192.0.0.4:38869 device` (`SM_S926B`), package `dev.ruraam.apkarchy`.
- Lecture du journal : `run-as dev.ruraam.apkarchy tail ... files/logs/uml.log`.
- UI cartographiée : `P4 DÉBUT`, `P4 FIN`, `TERMINAL INVITÉ`, champ de saisie, `ENVOYER`, `CTRL+C`.
- Préflight après reprise Étape 0, **3 probes 8** au lieu de 2 :
  1. `APKARCHY_WL_PROBE_PASS frames=8 buffers=3 clean_disconnect=1`
  2. `APKARCHY_WL_PROBE_CONNECT ... frames=8` → `get_registry: Broken pipe`
  3. `APKARCHY_WL_PROBE_PASS frames=8 buffers=3 clean_disconnect=1`
- Séquences : **PASS → Broken pipe → PASS**, puis enchaînement immédiat sur le gros run C. La séquence amendée `Broken pipe → PASS → gros run` est respectée sur les deux derniers probes ; écart : 3 probes 8 au lieu de 2.

## Test C — tentatives

| Campagne | Résultat | Détail |
|---|---|---|
| `p4-1-149566048-7` | **Non concluant** | Probe 1000 PASS, mais `TerminalActivity` restée au premier plan : surface déjà détachée avant/après rotation. 328 validées, `presenter_received=0`, `released_without_surface=328`, `copied=0`, `presented_clean=0`, `dropped=0`, `staging_buffers_allocated_peak=0`, `fd_count=190`. Toutes les frames en `no-surface`. Écart de restauration : l'écran est resté paysage jusqu'à un verrouillage portrait puis retour auto à `11:05:57`. |
| `p4-1-149889675-8` | **Non concluant / échec du probe** | Rotation déclenchée dès `PROBE_CONNECT`, avant la fin du handshake : `get_registry: Broken pipe`. `bridge_slots_received=0`, `terminal_count=0`, `fd_count=188`. |
| `p4-1-150040126-9` | **Campagne C retenue — ÉCHEC bloquant** | Probe 1000 PASS, rotation sous charge effective, métriques comptables équilibrées, mais **2 posts de génération invalidée**. Détail ci-dessous. |

### Preuve de rotation sous charge (campagne `p4-1-150040126-9`)

- Retour dans `MainActivity` avec `SurfaceView` visible : `11:10:20.543`.
- Envoi guest : `11:10:18.245` (`sleep 15; probe --frames 1000`).
- Déclenchement sur la première frame validée : `11:10:33.452`.
- Rotation paysage : `ACCEL0 11:10:33.515`, `ROT1 11:10:33.580`.
- Retour portrait : `ROT0 11:10:34.380`, `ACCEL1 11:10:35.346`.
- Frames reçues pendant les rotations :
  - génération 61 : 66 `surface-copy`, puis 40 `release-without-surface` ;
  - génération 62 : 172 `surface-copy`, puis 40 `release-without-surface` ;
  - génération 63 : 119 `surface-copy`.
- `APKARCHY_WL_PROBE_PASS frames=1000 buffers=3 clean_disconnect=1`.

### Échec bloquant : posts de génération invalidée

Génération 61 :
```text
APKARCHY_PRESENTER_RETIRING presenter_id=61 request=122 action=detach
presenter_id=61 APKARCHY_PRESENT_DROPPED seq=620504 generation=61 reason=surface-detached
presenter_id=61 APKARCHY_PRESENT_DROPPED seq=620519 generation=61 reason=surface-detached
presenter_id=61 APKARCHY_PRESENT_POSTED seq=620489 generation=61 evidence=ANativeWindow_unlockAndPost
presenter_id=61 APKARCHY_PRESENTER_DESTROYED generation=61
```

Génération 62 :
```text
APKARCHY_PRESENTER_RETIRING presenter_id=62 request=124 action=detach
presenter_id=62 APKARCHY_PRESENT_DROPPED seq=621272 generation=62 reason=surface-detached
presenter_id=62 APKARCHY_PRESENT_DROPPED seq=621275 generation=62 reason=surface-detached
presenter_id=62 APKARCHY_PRESENT_POSTED seq=621260 generation=62 evidence=ANativeWindow_unlockAndPost
presenter_id=62 APKARCHY_PRESENTER_DESTROYED generation=62
```

Aucun post après `PRESENTER_DESTROYED`, mais **2 posts après `RETIRING`** : critère « aucun post de génération invalidée » en échec.

### Comptabilité et abandons ventilés (C -9)

- Probe : 1000 frames générées.
  - **563** abandons transport : `DEBAI_AGENT: transport: every slot is still held, frame dropped`
  - **437** reçues et validées par le bridge (`bridge_slots_received=437`, `bridge_validated=437`).
- Terminaisons : **437** validées, **437** `APKARCHY_BUFFER_RELEASED`, séquences identiques, `terminal_count=437`, `terminal_duplicates=0`, `terminal_missing=0`.
- Slots guest : `acquired=437`, `released=437`, `in_flight=0`, `peak=3`, échecs=0.
- Présentation : `presenter_received=357`, `copied=119`, `presented_clean=115`, `presented_fallback=0`, `post_failed=0`.
  - `released_without_surface=80` (raison `no-surface`)
  - abandons présentation : **242** = `staging-pool-exhausted:238` + `surface-detached:4`
- Staging : `staging_allocations=9`, `reuses=110`, `recycled=113`, `discarded=6`, `current=3`, `peak=3`.
- **`fd_count=201`**.

### Ligne `campaign-end` intégrale

```text
APKARCHY_P4_METRICS reason=campaign-end campaign=p4-1-150040126-9 guest_epoch=1 transport_first=549739 transport_last=621968 bridge_slots_received=437 bridge_validated=437 presenter_received=357 released_without_surface=80 bridge_invalid=0 bridge_validation_unresolved=0 validated_disposition_unresolved=0 guest_slots_acquired=437 guest_slots_released=437 guest_slot_release_failures=0 guest_slots_in_flight=0 guest_slots_peak=3 copied=119 copy_failed=0 presented_clean=115 presented_fallback=0 post_failed=0 dropped=242 dropped_by_reason=staging-pool-exhausted:238,surface-detached:4 terminal_count=437 terminal_duplicates=0 terminal_missing=0 staging_allocations=9 staging_reuses=110 staging_recycled=113 staging_discarded=6 staging_buffers_allocated_current=3 staging_buffers_allocated_peak=3 fd_count=201 java_heap_used_bytes=50668160 process_rss_bytes=-1 process_data_bytes=-1 process_vmsize_bytes=-1 copy_distribution=n=119;min_ns=7578;median_bucket=8192..16383;p95_bucket=16384..32767;max_ns=45782 present_distribution=n=115;min_ns=6457696;median_bucket=8388608..16777215;p95_bucket=8388608..16777215;max_ns=48173789 copy_hist=13:2,14:102,15:10,16:5 present_hist=23:36,24:74,25:4,26:1 generation_histograms=61{copy=n=14;min_ns=8555;median_bucket=8192..16383;p95_bucket=32768..65535;max_ns=36211;present=n=12;min_ns=8495234;median_bucket=8388608..16777215;p95_bucket=33554432..67108863;max_ns=48173789};62{copy=n=54;min_ns=8008;median_bucket=8192..16383;p95_bucket=16384..32767;max_ns=36758;present=n=52;min_ns=9773203;median_bucket=8388608..16777215;p95_bucket=8388608..16777215;max_ns=15342070};63{copy=n=51;min_ns=7578;median_bucket=8192..16383;p95_bucket=16384..32767;max_ns=45782;present=n=51;min_ns=6457696;median_bucket=4194304..8388607;p95_bucket=8388608..16777215;max_ns=10308515}
```

## Écarts au protocole

- 3 probes 8 au préflight, séquence PASS → Broken pipe → PASS.
- Deux tentatives C préalables non concluantes (`p4-1-149566048-7` par mauvaise activité au premier plan, `p4-1-149889675-8` par rotation trop précoce → Broken pipe).
- Restauration de rotation différée sur la première tentative, puis corrigée : `accelerometer_rotation=1`, `user_rotation=0`.
- Campagne `p4-1-150040126-9` : échec bloquant sur les 2 posts après `RETIRING`.

## État final

- Session UML : active, `État : guest-ready-systemd`, PID guest `10955`, code de sortie `(aucun)`.
- Rootfs guest : **`19 793 969 152` octets**, inchangé.
- Rotation : `accelerometer_rotation=1`, `user_rotation=0`, affichage portrait `1440×3120`.
- Focus : `dev.ruraam.apkarchy/.MainActivity`.
- Aucun `pm clear`, aucune installation/désinstallation, aucun effacement, aucun push/CI/fusion.

## Lecture Muse (2026-12-27, après rapport)

- Iceman a correctement arrêté D/E selon le mandat littéral.
- Les 2 posts incriminés portent des `seq` plus anciennes que les frames abandonnées
  `surface-detached` qui les précèdent dans le log (620489 < 620504/620519 ;
  621260 < 621272/621275), et ils se terminent avant `PRESENTER_DESTROYED`.
  Lecture probable : posts déjà engagés avant l'invalidation, complétés pendant le retrait
  asynchrone — comportement prévu par le design P3 (barrière post/close, destruction après
  fin du post engagé). L'ordre des lignes de log seul ne prouve pas qu'un post a *commencé*
  après `RETIRING`.
- Critère précisé : échec si un post commence après l'invalidation ou après
  `PRESENTER_DESTROYED` ; un post engagé avant `RETIRING` et terminé avant `DESTROYED`
  est conforme. Preuve à extraire du log : ordre de `PRESENT_COPY_BEGIN`/`PRESENT_COPIED`
  des seq 620489 et 621260 par rapport aux lignes `RETIRING`.
- Comptabilité C conforme : 437 validées, 357 reçues Presenter + 80 sans Surface,
  115 présentées + 242 abandonnées journalisées, terminal 437, doublons/manquantes 0,
  slots 437/437, staging peak 3 (9 allocations, 6 discarded : réallocations au resize,
  current=3 car le Presenter génération 63 est encore actif en fin de campagne).
- **FD : 201**, après 175 (A-100), 179 (A-500), 183 (A-1000), 190 (C tentative 1),
  188 (C tentative 2). Hausse persistante à investiguer : snapshot FD par type et
  corrélation aux cycles Presenter/générations avant de conclure à une fuite.
