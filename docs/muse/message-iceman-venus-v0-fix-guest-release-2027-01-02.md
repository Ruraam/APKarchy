# Message à Iceman — APKarchy Venus/hostlink V0, correctif guest release

```text
APKarchy Venus/hostlink V0 — correctif borné après test appareil S24+, arrêt avant V1.

Contexte complet : branche exp/venus-hostlink-spike tête 67a5371, base ae02bd8, CI run 53237613705 verte, APK candidat vc26 SHA 52dd92aacbe6dab88d4dfc3927a137aff5d36f48b2c7d496744166c313ca0dba installé par Rom par-dessus le vc25, même signature, données conservées, bouton V0 présent. Démarrage V0 refusé immédiatement, aucun boot guest, journal exact :

APKARCHY_STATE=starting
APKARCHY_START_FAILED=java.lang.IllegalStateException: A different Arch guest release is already installed; refusing destructive replacement
APKARCHY_STATE=error

Diagnostic Muse : APK candidat 15 142 234 octets contre rollback 105 059 493, build-guest exempté, la garde de release guest compare la release attendue/embarquée à celle déjà installée et refuse tout remplacement destructeur. La garde a raison, ne la contourne pas en autorisant un remplacement.

Correctif demandé, même branche exp/venus-hostlink-spike, périmètre V0 uniquement :
1. Le mode V0 réutilise le rootfs déjà installé sans exiger la release guest embarquée, ou l'APK embarque exactement les mêmes métadonnées de release guest que l'APK rollback ae02bd8/vc25. Choisis la voie la plus petite et la plus sûre, explique-la.
2. Jamais de téléchargement, remplacement, effacement ni mutation du rootfs existant de 19 793 969 152 octets. La garde anti-remplacement destructeur reste active pour tout vrai changement de release.
3. K5, M1, debai-wl inchangés, aucun X11, destination Wayland/Hyprland/Omarchy, mode V0 désactivé par défaut.
4. versionCode supérieur à 26, même package, même signature permanente.
5. Test unitaire ou garde CI couvrant ce cas : rootfs installé d'une release connue + APK sans guest embarqué = démarrage V0 autorisé sans remplacement ; vraie release différente avec remplacement demandé = toujours refusé.
6. Push GitHub, CI 100 % verte avec build-guest exempted skipped, aucun merge/tag/release/installation.
7. Rapport final : cause exacte au code fichier:ligne, voie choisie, diff, run CI et lien, hash/taille/versionCode/certificat du nouvel APK candidat, rollback inchangé vc25 SHA 60d2358bb8de874d3ce2660e5d9c8bb5cb689251ca02efe0d2a04292cf627570, critères conçu/implémenté/compilé/testé/validé appareil sans gonfler, arrêt avant réinstallation et avant V1. Ré-audit Muse avant tout nouvel essai appareil.
```
