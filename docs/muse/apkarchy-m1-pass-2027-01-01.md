# APKarchy M1 — référence qualifiée PASS (2027-01-01)

## Provenance
- Branche : `exp/m1-physmem-prototype-b` @ `cd4eacf`
- CI : run 53170736988, 100 % verte
- APK : `aeab380255b6773bc713772405c884ad8383c271faf643cc962c8289ddb14702`
- Kernel : `1f18848857ea6128cbcbd2ab4ba9c8ac5e70de56189e16fa893236825d3cd8a9` (K5 + seule `CONFIG_DEBAI_M1_PHYSMEM=y`, NDK 27, android30, bionic)
- Session : UML pid 29619, runtime `6MzPlX`, S24+

## Ce qui est prouvé
1. Marqueurs `OSCTRL_` sur le canal `os_info` (capturé dans `uml.log`, contrairement aux `pr_info`) : `OSCTRL_FIND_VQS_ENTER nvqs=2`, `OSCTRL_SET_MEM_TABLE_BEGIN`, `OSCTRL_WAIT_READY_ENTER ready=0 timeout_ms=120000` — le driver atteint `find_vqs` et attend le FD host.
2. Probe AHB depuis le shell adb, dans la fenêtre : refusée, `SCM_RIGHTS_send errno=13` (EACCES), `ready` non armé. Le transfert doit venir du contexte applicatif autorisé.
3. Même probe en uid app (`run-as dev.ruraam.apkarchy`), ~63 s après l'observation de `WAIT_READY_ENTER`, toujours dans la fenêtre de 120 s : `M0_RESULT=PASS`, `AHB_DMABUF_RESULT=PASS`.
4. Déblocage corrélé dans `uml.log` : `OSCTRL_WAIT_READY_EXIT ready=1`, `SET_MEM_TABLE` envoyé, identité memtable exacte génération 2 (`gpa=0x7f814000 size=8294400 dev=9 ino=866096`), `M1_CROSS_PATTERN=PASS` avec copies/shadow/staging = 0 octet, `M1_BACKEND_MEMTABLE_IDENTITY=PASS`, **`M1_RESULT=PASS`**.

Conclusion : le guest UML lit et écrit dans le même DMA-BUF que l'hôte, sans copie. Le blocage historique n'était pas `wait_ready` lui-même : il attendait un FD que seul le contexte applicatif peut délivrer.

## Ce qui n'est pas démontré
- Présentation effective à l'écran du S24+ et parcours complet Hyprland/Wayland.
- Automatisation du transfert FD dans l'app (le PASS repose encore sur une probe manuelle dans la fenêtre de 120 s).
- Cadence, stabilité longue, tactile/clavier/resize.

## Suite recommandée (tranches distinctes, GO de Rom)
1. Vérification présentation en lecture seule, sans toucher à la chaîne M1 qualifiée.
2. Automatisation du transfert SCM_RIGHTS dans l'app (contexte uid app), puis présentateur.
3. Vitesse de démarrage de session à traiter dans le produit final (remarque de Rom).

Aucun merge. K5 et rootfs intacts.
