# APKarchy M1 — archive des pièces du 1er janvier 2027

Consolidation des 44 pièces locales (19 mandats, 24 rapports, 1 spec) produites dans la nuit du 2026-12-31 au 2027-01-01 et le 2027-01-01 pendant le diagnostic M1, restées en local chez Muse au lieu d'être poussées sur GitHub le jour même, contrairement à la règle de Rom. Ce sont des résumés courts horodatés, pas les textes intégraux des messages échangés ; la référence M1 PASS complète a été poussée séparément sur docs/audits-muse (4957455). Ordre chronologique.

---

## rapport-iceman-probe-m1-v28-2027-01-01.md

# Rapport Iceman probe M1 v28 2027-01-01
CI #48 verte 96d1967. Backend startup m1_enabled=true, VHOST features/protocol/set_backend_req_fd/acked, FD PASS, header READY, CROSS_PATTERN PASS 0 copie, memtable generation=0 total_entries=0, SET_REGIONS_UPDATE absent tout log. update_memory/SET_MEM_TABLE jamais dispatché.

---

## mandat-iceman-m1-set-mem-table-trace-2027-01-01.md

# Mandat Iceman trace SET_MEM_TABLE 2027-01-01
APKarchy exp tête 96d1967 CI #48 verte, kernel b4b58ee3 réutilisé, K5/rootfs intacts.
v28: backend startup, négociation, FD/header/cross PASS, update_memory jamais appelé, generation=0.
Lot observabilité chemin SET_MEM_TABLE: marqueurs frontend émission, transport réception type/statut, dispatch, entrée update_memory, régions/file_offset. Aucun changement protocole/comportement mémoire, slot inchangé.
Patch régénéré, git apply --check PASS DebAI 4ee8eaf, tests, push exp, CI verte, rapport. Interdits kernel/K5/rootfs/merge/installation.

---

## rapport-iceman-probe-m1-v29-2027-01-01.md

# Rapport Iceman probe M1 v29 2027-01-01
CI #49 verte 3d84186. Backend startup, négociation, FD/header/cross PASS 0 copie, SET_MEM_TABLE_DISPATCH absent, SET_REGIONS absent, generation=0. update_memory jamais atteint.

---

## mandat-iceman-m1-frontiere-dispatch-2027-01-01.md

# Mandat Iceman frontière dispatch 2027-01-01
exp tête 3d84186 CI #49 verte, kernel b4b58ee3, K5/rootfs intacts.
v29 dispatch absent, update_memory jamais atteint.
Lot frontière réception/dispatch: réception message, décodage type, dispatch handler, appel callback. Si crate non observable, frontière instrumentable code contrôlé, pas preuve inventée. Slot/protocole/mémoire inchangés.
Patch régénéré, apply-check PASS 4ee8eaf, tests, push, CI verte, rapport.

---

## rapport-iceman-probe-m1-v30-2027-01-01.md

# Rapport Iceman probe M1 v30 2027-01-01
CI #50 verte ff9d14b. Callbacks vhost jusqu'à acked/set_event_idx, FD/header/cross PASS, dispatch absent, generation=0. update_memory jamais invoqué.

---

## mandat-iceman-m1-contrat-vhost-2027-01-01.md

# Mandat Iceman contrat vhost 2027-01-01
exp ff9d14b CI #50, callbacks vhost OK, update_memory jamais invoqué.
Investigation code, sans patch: quand frontend envoie SET_MEM_TABLE, features/protocole rendent commande attendue, conditions vhost-user-backend 0.20.0 déclenchant update_memory, config initiale autre voie, séquence conditionnelle.
Rapport preuves fichier/ligne, cause classée, correctif proposé non appliqué. Interdits patch/push code/CI/installation/kernel/K5/rootfs/merge.

---

## rapport-iceman-contrat-vhost-2027-01-01.md

# Rapport Iceman contrat vhost 2027-01-01
SET_MEM_TABLE seulement find_vqs virtio_uml.c, init négociation seule. Driver debai-wl probe/ready non observé, find_vqs non atteint probable. Correctif: prouver probe/find_vqs, corriger binding, pas injection artificielle.

---

## mandat-iceman-m1-observabilite-guest-2027-01-01.md

# Mandat Iceman observabilité guest 2027-01-01
exp ff9d14b CI #50. SET_MEM_TABLE seulement find_vqs, driver debai-wl probe hypothèse.
Lot observabilité guest sans correctif: DEBAI_WL_DRIVER_REGISTER, PROBE_ENTER, PROBE_RESULT, UML_FIND_VQS_ENTER, UML_SET_MEM_TABLE_BEGIN, RESULT envoi/ACK distingués.
Kernel M1 = K5 + seule CONFIG_DEBAI_M1_PHYSMEM=y, NDK27 android30 bionic, marqueurs seuls, K5/rootfs intacts, slot/identité inchangés, pas injection.
Push exp, CI verte, rapport commit/diff/CI/kernel hash/preuves.

---

## mandat-iceman-m1-recompilation-kernel-2027-01-01.md

# Mandat Iceman recompilation kernel M1 2027-01-01
exp 3948c27 CI #51 verte, kernel b4b58ee3 réutilisé, marqueurs guest absents binaire.
Forcer recompilation kernel M1 instrumenté, workflow seul, source 32e5e10b, K5 + seule CONFIG_DEBAI_M1_PHYSMEM=y, NDK27 android30 bionic, config bloquante, marqueurs prouvés binaire/APK, nouveau SHA/provenance, kernel_recompiled=true.
K5/rootfs/transport/protocole inchangés. Push exp, CI verte, rapport. Interdits merge/installation/glibc/android29/memfd.

---

## rapport-iceman-probe-m1-v31-2027-01-01.md

# Rapport Iceman probe M1 v31 2027-01-01
CI #56 verte cc5d13b kernel recompilé 00734223 marqueurs binaire. Runtime: DEBAI_WL/UML/dispatch absents, cross PASS, generation=0. Driver jamais enregistré/probé observé.

---

## mandat-iceman-m1-binding-debai-wl-2027-01-01.md

# Mandat Iceman binding debai-wl 2027-01-01
exp cc5d13b CI #56 verte kernel recompilé 00734223 marqueurs binaire, runtime DEBAI_WL/UML absents, cross PASS generation=0.
Correctif binding/enregistrement driver debai-wl: config built-in/module, autoload, ID 0xDEBA1001, features, initramfs/userspace, atteindre virtio_find_vqs naturellement SET_MEM_TABLE.
Kernel K5 + seule CONFIG_DEBAI_M1_PHYSMEM=y, NDK27 android30 bionic, marqueurs conservés prouvés, K5/rootfs/slot/identité inchangés, pas injection.
Push exp, CI verte, rapport commit/diff/CI/kernel/marqueurs/preuves.

---

## rapport-iceman-probe-m1-v32-2027-01-01.md

# Rapport Iceman probe M1 v32 2027-01-01
CI #59 b1c3d7a kernel 3ec41c69 installé hash confirmé. DEBAI_WL/UML/dispatch absents, cross PASS generation=0. Binding toujours non effectif runtime.

---

## mandat-iceman-m1-cycle-vie-driver-2027-01-01.md

# Mandat Iceman cycle vie driver 2027-01-01
exp b1c3d7a CI #59 kernel 3ec41c69 installé, marqueurs runtime absents.
Investigation lecture seule, sans patch: built-in/module, objet/initcall binaire, enregistrement démarrage, device Virtio 0xDEBA1001 créé, matching, erreurs avant probe, journalisation marqueur visible/inconditionnel, /dev/debai-wl attendu étape.
Rapport preuves fichier/ligne, hypothèses classées, correctif proposé non appliqué. Interdits patch/push/CI/installation/kernel/K5/rootfs/merge.

---

## mandat-iceman-m1-wait-ready-2027-01-01.md

# Mandat Iceman wait_ready 2027-01-01
exp b1c3d7a CI #59, H1 probe bloquée wait_ready plausible.
Vérifier statiquement même wait_queue/ready/error/sync/réveil/contexte/interruptible. Instrumentation corrélée identifiant appel: M1_WAIT_READY_ENTER/EXIT/WAKE, M1_REGION_INIT, UML_SET_MEM_TABLE_SEND/ACK, erreurs/interruptions.
Kernel K5 + seule CONFIG_DEBAI_M1_PHYSMEM=y, NDK27 android30 bionic, marqueurs prouvés, K5/rootfs/slot/identité inchangés, pas déplacement SET_MEM_TABLE/injection/non bloquant.
Push exp, CI verte, rapport.

---

## rapport-iceman-probe-m1-v33-2027-01-01.md

# Rapport Iceman probe M1 v33 2027-01-01
CI #60 626c9a1 kernel af6d01d6 installé. M1_WAIT_READY/DEBAI_WL/UML/dispatch absents, cross PASS generation=0, /dev/debai-wl timeout. H1 non confirmée, blocage amont binding/probe.

---

## mandat-iceman-m1-driver-fantome-2027-01-01.md

# Mandat Iceman driver fantôme 2027-01-01
exp 626c9a1 CI #60 kernel af6d01d6 installé, DEBAI_WL/M1_WAIT_READY absents, /dev/debai-wl timeout.
Investigation exhaustive lecture seule, sans APK aveugle: config built-in/module, objet/initcall binaire, symbols, registration, device Virtio 0xDEBA1001 créé guest, matching ID, logs boot complets, erreurs, journalisation marqueurs, initramfs/userspace, comparaison K5 fonctionnel.
Rapport preuves fichier/ligne/symbole, cause localisée, correctif proposé non appliqué. Interdits patch/push/CI/installation/kernel/K5/rootfs/merge.

---

## mandat-iceman-m1-chaine-patches-2027-01-01.md

# Mandat Iceman chaîne patches 2027-01-01
exp 626c9a1 CI #60. Audit Muse: ID/cmdline/module/probe cohérents, marqueurs patch imbriqué m1-backend-protocol-features.patch appliqué dépôt DebAI, application kernel non prouvée.
Prouver chaîne complète lecture seule: workflow/build, uml-kernel-variant.sh M1, debai-wl-g1.patch source/destination, config VIRTIO_DEBAI_WL=y, objet/symboles/initcall kernel livré, marqueurs émis code compilé.
Rapport preuves fichier/ligne, trou localisé, correctif proposé non appliqué. Interdits patch/push/CI/installation/kernel/K5/rootfs/merge.

---

## mandat-iceman-m1-virtio-core-probe-2027-01-01.md

# Mandat Iceman virtio core probe 2027-01-01
exp 626c9a1 CI #60. acked_features prouve matching, trou features_ok->debwl_probe/logs.
Intégrer fragment ChatGPT observabilité virtio.c au script M1, marqueurs VIRTIO_CORE_PROBE_ENTER/FINALIZE/VALIDATE/FEATURES_OK/DRIVER_PROBE_CALL/RESULT/EXIT, aucun changement fonctionnel.
Kernel K5 + seule CONFIG_DEBAI_M1_PHYSMEM=y, NDK27 android30 bionic, marqueurs prouvés, K5/rootfs/slot/identité inchangés.
Push exp, CI verte, rapport.

---

## rapport-iceman-probe-m1-v34-2027-01-01.md

# Rapport Iceman probe M1 v34 2027-01-01
CI #62 e643261 kernel 0252834a installé. Header PENDING/TIMEOUT errno110, handshake vhost incomplet, VIRTIO_CORE absents, run non concluant.

---

## rapport-iceman-probe-m1-v35-2027-01-01.md

# Rapport Iceman probe M1 v35 2027-01-01
CI #62 e643261 kernel 0252834a, handshake complet acked_features, cross PASS, VIRTIO_CORE/DEBAI_WL/find_vqs absents, generation=0.

---

## mandat-iceman-m1-virtio-amont-2027-01-01.md

# Mandat Iceman virtio amont 2027-01-01
exp e643261 CI #62. Préparation observabilité uniquement, pas push/CI sans GO distinct.
Marqueurs pr_info/pr_err: VIRTIO_BUS_REGISTER_RESULT, VIRTIO_DRIVER_REGISTER_RESULT, VIRTIO_DEVICE_REGISTER_RESULT, VIRTIO_MATCH_RESULT, VIRTIO_BIND_ATTEMPT, VIRTIO_DRIVER_PROBE_CALL/RESULT, VIRTIO_BIND_RESULT.
Corrélation boot/device, marqueurs existants préservés, aucun changement fonctionnel/K5/M1/slot/identité/transport/rootfs, pas memfd/merge/installation/push/CI.
Livrable modification groupée, vérification statique, rapport, non compilé/exécuté qualifié.

---

## rapport-iceman-probe-m1-v36-2027-01-01.md

# Rapport Iceman probe M1 v36 2027-01-01
CI #63 eda34fb kernel 9c6f2ee3 installé match, backend écart hash. Handshake complet, cross PASS, VIRTIO_*/DEBAI_WL absents uml.log, generation=0. Canal pr_info virtio non prouvé capturé.

---

## mandat-iceman-m1-provenance-log-2027-01-01.md

# Mandat Iceman provenance/log 2027-01-01
exp eda34fb CI #63 kernel 9c6f2ee3 installé, backend 3e8990b8 ≠ artifact 7b009f8f, VIRTIO_* absents uml.log, cross PASS generation=0.
Investigation observationnelle ordre figé: 1 provenance libdebaivhost installé sans remplacement, 2 preuve capture pr_info virtio.c VIRTIO_BUS_REGISTER_RESULT uml.log, 3 interprétation matching/probe seulement après.
Interdits modification/compilation/installation/push/publication/CI/kernel/K5/rootfs/merge.
Rapport preuves, inconnues explicites.

---

## mandat-iceman-m1-inventaire-2027-01-01.md

# Mandat Iceman inventaire M1 2027-01-01
Lecture seule, provenance backend 3e8990b8 prioritaire.
Inventaire horodaté complet: contexte, binaires installés chemin/taille/SHA/ELF/build ID/provenance/CI, historique backend APK/artifacts/commits/runs/SHA/dates/écarts, GitHub/CI M1, runtime logs existants sans relance, confirmation aucun changement.
Rapport tabulaire, chronologie, preuves brutes, écarts/manques, faits/hypothèses/inconnues séparés, données inaccessibles signalées.
Interdits modification/build/installation/commit/push/CI/K5/rootfs/transport/protocole, pas VIRTIO_BUS_REGISTER_RESULT sans GO.

---

## rapport-iceman-inventaire-m1-2027-01-01.md

# Rapport Iceman inventaire M1 2027-01-01
Backend installé 3e8990b8 = backend réel APK CI #63/#59/#60/#62. m1-binaries.sha256 7b009f8f incohérent stale. Kernel 9c6f2ee3 CI #63. SET_MEM_TABLE ouvert.

---

## mandat-iceman-m1-observabilite-virtio-2027-01-01.md

# Mandat Iceman observabilité VirtIO 2027-01-01
Lecture seule, chemin capture VIRTIO_BUS_REGISTER_RESULT, preuves émission/routage/comparaison M1/recherche logs/critères conclusion, aucune correction.

---

## rapport-iceman-observabilite-virtio-2027-01-01.md

# Rapport Iceman observabilité VirtIO 2027-01-01
M1_INIT os_info stderr capturé, M1_GPA_RESERVED pr_info même bloc absent: printk kernel non capturé uml.log. VIRTIO_* indéterminé émission, non-capture forte. SET_MEM_TABLE ouvert.

---

## mandat-iceman-m1-printk-2027-01-01.md

# Mandat Iceman printk 2027-01-01
Lecture seule, routage pr_info→uml.log, con=null con1=fd, preuve indépendante M1_GPA_RESERVED, méthodes futures non appliquées.

---

## rapport-iceman-printk-2027-01-01.md

# Rapport Iceman printk 2027-01-01
M1_GPA_RESERVED pr_info non capturé, os_info capturé, con=null hypothèse, routage console non tranché. SET_MEM_TABLE ouvert.

---

## mandat-iceman-m1-runtime-printk-2027-01-01.md

# Mandat Iceman runtime printk 2027-01-01
Préparation lecture seule preuve runtime console/printk, méthodes classées, aucune application.

---

## rapport-iceman-runtime-printk-2027-01-01.md

# Rapport Iceman runtime printk 2027-01-01
Méthode minimale M1 paire témoin os_info/pr_info + M4 A/B con. Cause probable routage console, non tranché.

---

## rapport-iceman-ring-buffer-2027-01-01.md

# Rapport Iceman ring buffer 2027-01-01
Lecture indépendante non établie, mconsole proc printk partiel, pas contenu.

---

## spec-client-mconsole-2027-01-01.md

# Spec client mconsole 2027-01-01
SOCK_DGRAM magic cafebabe v2, version/proc printk, reply len inclut NUL, more.

---

## mandat-iceman-mconsole-client-2027-01-01.md

# Mandat Iceman client mconsole 2027-01-01
GO réaliser/compiler/tester S24+, version/proc printk/cmdline, restrictions.
Correction GO: commit groupé branche dédiée, push, CI autorisée, artefact, test S24+.

---

## rapport-iceman-mconsole-ci-2027-01-01.md

# Rapport Iceman mconsole CI 2027-01-01
Run 53142846746 commit 940acbc en cours, source ff203c9b.

---

## rapport-iceman-mconsole-test-2027-01-01.md

# Rapport Iceman mconsole test 2027-01-01
CI verte 940acbc client 55031fd8, EACCES runas_app sendto socket, aucune réponse.

---

## rapport-iceman-mconsole-selinux-2027-01-01.md

# Rapport Iceman mconsole SELinux 2027-01-01
runas_app EACCES, aucun hook app, options modification.

---

## mandat-iceman-mconsole-inprocess-2027-01-01.md

# Mandat Iceman mconsole in-process 2027-01-01
GO code+CI+session, probe allowlist, signature permanente, install par-dessus, nouvelle session, rapport.

---

## rapport-iceman-mconsole-bouton-2027-01-01.md

# Rapport Iceman mconsole bouton 2027-01-01
abf74e2 CI 53156244143 en cours.

---

## rapport-iceman-mconsole-inprocess-2027-01-01.md

# Rapport Iceman mconsole in-process 2027-01-01

Commits a08240d puis abf74e2, CI M1 53153991850 et 53156244143 vertes, APK b227579b installé par-dessus signature permanente.
Probe in-process exécuté domaine app, Connection refused socket stale yTrtgH, pas EACCES. Aucune réponse version/printk/cmdline sur socket actif.
Blocage résiduel: sélection socket stale par mtime et déclenchements ultérieurs non journalisés sur session G2qUgb.
SET_MEM_TABLE toujours bloqué, printk/ring buffer non prouvés.
Refinement: associer socket à session/PID actif si connu, fallback candidats validés par version; tracer livraison intent/worker.

---

## rapport-iceman-mconsole-worker-2027-01-01.md

# Rapport mconsole worker 2027-01-01
CI 53161522172, intent reçu, PID/socket actif identifiés, worker unique saturé par process.waitFor pendant session UML. Correctif executor dédié probe.

---

## rapport-iceman-mconsole-actif-2027-01-01.md

# Rapport Iceman mconsole actif 2027-01-01
f603f3e CI 53164223913 verte APK 766a3740 installé. Executor dédié OK, socket PID actif 0BRdE9, version OK, cmdline OK con=null con1=fd:0,fd:1 console=tty0 sans loglevel, proc sys/kernel/printk Failed to open file err=1. Loglevel non obtenu.

---

## rapport-iceman-osctrl-2027-01-01.md

# Rapport Iceman OSCTRL 2027-01-01
cd4eacf CI 53170736988 verte APK aeab3802 kernel 1f188488 installé. OSCTRL_FIND_VQS_ENTER, SET_MEM_TABLE_BEGIN, WAIT_READY_ENTER ready=0 timeout 120000, aucun EXIT. Driver atteint find_vqs, blocage wait_ready signal FD host.

---

## rapport-iceman-m1-pass-2027-01-01.md

# M1 PASS 2027-01-01
cd4eacf CI 53170736988 APK aeab3802 kernel 1f188488. Probe uid app dans fenêtre wait_ready 63s: WAIT_READY_EXIT ready=1, SET_MEM_TABLE OK, identité exacte generation=2 gpa 0x7f814000 dev9 ino866096, cross PASS zéro copie, M1_RESULT=PASS. Probe shell EACCES.
Présentation écran/Hyprland non démontrée, référence qualifiée à conserver.

