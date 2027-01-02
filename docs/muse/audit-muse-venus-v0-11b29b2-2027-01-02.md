# Audit Muse — APKarchy Venus/hostlink V0 @ 11b29b2

Note d'audit du correctif build kernel, branche `exp/venus-hostlink-spike` à `11b29b2` (historique resquashé, remplace `4ee0a6b`), run CI `53229434501` en cours.

Le script `scripts/build-v0-hostlink-kernel.sh` applique `debai-wl-g1.patch` seulement si `git apply --check` passe, installe explicitement `include/uapi/linux/debai_wl.h` depuis `patches/uml/debai_wl.h` (version 2, événement 3, ID `0xDEBA1001`), puis assert l'existence du header et de `drivers/virtio/virtio_debai_wl.c`. Le conditionnel n'est donc pas silencieux : si le patch ne s'applique pas et que le driver est absent, le build échoue ; si le symbole Kconfig manquait, `CONFIG_VIRTIO_DEBAI_WL` tomberait et le comparateur K5/V0 strict rejetterait le delta.

Réserve : le driver candidat est celui du patch local `debai-wl-g1.patch`, sans le patch remove-aware du build K5 complet ; acceptable pour un candidat V0 distinct, à déclarer dans le rapport final, K5 et M1 inchangés.

Verdict inchangé : aucune installation avant CI 100 % verte, rapport final relu, rollback identifié et GO distinct de Rom.
