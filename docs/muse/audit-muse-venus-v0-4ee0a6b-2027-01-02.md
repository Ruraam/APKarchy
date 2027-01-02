# Audit Muse — APKarchy Venus/hostlink V0 @ 4ee0a6b

Ré-audit du diff `9529a21..4ee0a6b`, branche `exp/venus-hostlink-spike`, pendant le run CI `53227946675`. Base toujours `ae02bd8`.

## Corrections de l'audit précédent, état au code

1. Constante `KERNEL_V0_HOSTLINK = "V0-HOSTLINK"` déclarée. Corrigé.
2. Secrets de signature permanente fournis au workflow, certificat vérifié contre `APKARCHY_CERT_SHA256`. Corrigé au code, verdict CI en attente.
3. Comparateur config réparé : `result[key] = value` et `return` hors boucle, self-test CI avec diff volontaire rejeté et comptes d'options assertés. Corrigé.
4. Runtime câblé : argument `hostlink=` avec dossier dédié `uml-runtime/v0-hostlink`, binaires de test packagés en assets APK, stagés hors rootfs, serveur hôte lancé par l'app en mode V0, binaire guest stagé dans hostfs. Corrigé au code, exécution appareil non prouvée.
5. Hash M1 vérifiés 3/3 : noyau et stub contre `m1-binaries.sha256`, backend épinglé aux octets de l'APK M1 immutable du run `53211669535` (`3e8990b8…`), incohérence du fichier de hashes documentée dans le workflow, aucun rebuild M1. Acceptable : ce sont les octets M1 réellement livrés qui sont préservés.

## Correctif de ce cycle

- Patch `patches/uml/debai-wl-g1.patch` ajouté au build V0 : nécessaire, sans lui `CONFIG_VIRTIO_DEBAI_WL` tombait et le candidat n'était pas K5 + hostlink.
- Clés PAHOLE (`CONFIG_PAHOLE_HAS_BTF_TAG`, `CONFIG_PAHOLE_HAS_LANG_EXCLUDE`, `CONFIG_PAHOLE_VERSION`) reportées en `ENV_ALLOWED_*` si retirées ou changées, tout autre delta bloquant. Acceptable comme métadonnée d'environnement de build, à condition que le rapport final montre les valeurs exactes et qu'aucune option fonctionnelle ne bouge.

## Réserves avant GO d'installation

- CI `53227946675` pas encore verte au moment de l'audit : règle Rom, CI 100 % verte ou rien.
- Exécution du serveur hôte depuis `filesDir` non prouvée sur Android (W^X/SELinux possibles) ; le log `APKARCHY_V0_HOST_TEST_STARTED` et la sortie du test trancheront sur appareil.
- Chemin guest exact du binaire stagé dans hostfs et commande guest à lancer : à donner dans le rapport final, une action par message pour Rom.
- Critères runtime V0 toujours non exécutés : boot candidat, message, fd, mémoire partagée, motif, permissions.

## Verdict

Corrections conformes au code. GO d'installation seulement après CI verte complète, rapport final d'Iceman relu, APK de rollback identifié par hash, et GO distinct de Rom. K5, M1, rootfs intacts, arrêt avant V1.
