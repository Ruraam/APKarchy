# APKarchy — Rapport Iceman déploiement et qualification lot 1 (2026-12-27)

Rapport relayé par Rom le 2026-12-27 à 16:25 CET, exécuté par Iceman via ADB sans fil.
Lecture Muse intégrée à la fin.

## Étapes 1 à 5 : PASS

- Préflight : un appareil `192.0.0.4:41645`, package présent, log lisible,
  rootfs 19 793 969 152 octets.
- Installation APK CI #277 par-dessus l'existant (`adb install -r`, Success),
  APK extrait SHA-256 `7edc91c2…`, rootfs inchangé.
- Déploiement agent : UML arrêté proprement, action UI, marqueurs
  `result=deployed;backup_id=agent-1798381359290-206215;sha256=ce85f555…;source_commit=68a85ad…`,
  `APKARCHY_AGENT_MAINTENANCE_VERIFIED=1`, aucune erreur, aucune restauration.
- Post-déploiement : rootfs inchangé, sauvegarde conservée, redémarrage normal,
  quatre témoins agent, écoute `/run/apkarchy/wayland-0`.
- **Qualification idle 3/3 PASS, aucun Broken pipe** : probe 8 immédiat,
  après 60 s sans client, après 10 min sans client, sans procédure sacrificielle.

## Étape 6 : D et E non concluants

### D detach/attach, campagne `p4-1-167005738-1`

Probe 1000 PASS, mais détachement effectif après la fin des frames :
`released_without_surface=0`, aucun abandon `surface-detached`.
Comptabilité exhaustive et propre : 412 validées au bridge, 412 reçues Presenter,
78 présentées + 334 abandonnées `staging-pool-exhausted`, terminal 412,
doublons/manquantes 0, slots 412/412, staging peak 3, `fd_count=187`.
Condition D non exercée : non concluant, pas un échec du produit.

Ligne campaign-end intégrale :

```text
APKARCHY_P4_METRICS reason=campaign-end campaign=p4-1-167005738-1 guest_epoch=1 transport_first=220804 transport_last=244700 bridge_slots_received=412 bridge_validated=412 presenter_received=412 released_without_surface=0 bridge_invalid=0 bridge_validation_unresolved=0 validated_disposition_unresolved=0 guest_slots_acquired=412 guest_slots_released=412 guest_slot_release_failures=0 guest_slots_in_flight=0 guest_slots_peak=3 copied=78 copy_failed=0 presented_clean=78 presented_fallback=0 post_failed=0 dropped=334 dropped_by_reason=staging-pool-exhausted:334 terminal_count=412 terminal_duplicates=0 terminal_missing=0 staging_allocations=3 staging_reuses=75 staging_recycled=78 staging_discarded=3 staging_buffers_allocated_current=0 staging_buffers_allocated_peak=3 fd_count=187 java_heap_used_bytes=70082848 process_rss_bytes=-1 process_data_bytes=-1 process_vmsize_bytes=-1 copy_distribution=n=78;min_ns=7461;median_bucket=8192..16383;p95_bucket=32768..65535;max_ns=132734 present_distribution=n=78;min_ns=8258946;median_bucket=8388608..16777215;p95_bucket=16777216..33554431;max_ns=31452696 copy_hist=13:14,14:59,15:1,16:3,18:1 present_hist=23:2,24:46,25:30 generation_histograms=7{copy=n=78;min_ns=7461;median_bucket=8192..16383;p95_bucket=32768..65535;max_ns=132734;present=n=78;min_ns=8258946;median_bucket=8388608..16777215;p95_bucket=16777216..33554431;max_ns=31452696}
```

### E arrêt UML sous charge, campagne `p4-1-167318468-2`

Probe 1000 PASS, arrêt déclenché mais dialogue ANR Android « APKarchy ne répond
pas » (choix Attendre par Rom) ; frames terminées avant l'arrêt effectif.
`P4 FIN` tapé deux fois sans ligne campaign-end émise. Arrêt ensuite propre
(`APKARCHY_PROCESS_EXIT=0`, `stopped-by-user`), redémarrage avec quatre témoins.
Probe 8 post-redémarrage non exécuté : blocage login tty1 dans la console.
Rootfs inchangé. Non concluant.

## État final rapporté

Session UML en cours, agent prêt, rootfs 19 793 969 152 octets inchangé,
rotation restaurée, sauvegarde agent conservée, débogage sans fil à désactiver par Rom.
Aucune action interdite.

## Lecture Muse

1. **Lot 1 qualifié matériellement** : déploiement en place, sauvegarde, provenance,
   reconnexions après 60 s et 10 min d'inactivité sans Broken pipe. Le bug
   d'acceptation client est corrigé sur l'appareil. CPU au repos du lot 2 toujours ouvert.
2. D/E échouent sur la méthode, pas sur le produit : le probe 1000 se termine avant
   que l'action UI ADB ne produise son effet. Reprise avec une charge plus longue
   (frames augmentées) et déclenchement concurrent scripté, pour que detach et arrêt
   tombent pendant les frames.
3. Deux points à traiter dans la reprise : le dialogue ANR pendant la charge
   (thread principal occupé ?) et `P4 FIN` sans campaign-end après ANR ;
   le login console tty1 pour le probe post-redémarrage.
4. `fd_count=187` en fin de campagne D : toujours dans la zone haute observée,
   tendance FD non tranchée, référence à froid toujours à faire en P4-V.
