# APKarchy — mandat SubQ diagnostic CI #248 (2026-12-26)

Prêt à coller, rien transmis. Diagnostic lecture seule, aucun correctif ni
relance CI sans GO distinct de Rom.

```text
APKarchy — diagnostic CI #248, lecture seule, aucun correctif sans GO de Rom

Contexte : run 51895649076, branche fix/apk-rootfs-patch-button à cf1aded
« fix(g2): pin final DebAI completion filter » (driver DebAI épinglé
depuis DebAI-Launcher 7dd6186, après 685aba7, 549716a, 5e9cde8).
Checkout APKarchy, checkout du driver et vérification ABI v2 : réussis.
Échec : étape « Build K5 kernel with DebAI VirtIO driver », après
environ 3 min 44 s de compilation. Aucun noyau vérifié, aucun APK produit.
Ordre de Rom : WAIT_RELEASE d'abord, test S24+, vrai client Wayland,
APK final seulement ensuite. Le rootfs de 19 793 969 152 octets ne doit
être ni remplacé, ni retéléchargé, ni reconstruit.

À faire, en lecture seule uniquement :
1. Récupérer le log de l'étape échouée (gh run view 51895649076
   --log-failed, ou équivalent) et citer verbatim les lignes d'erreur
   décisives, pas un résumé.
2. Classer la cause avec preuve : compilation du driver filtré par
   séquence, config K5, chaîne d'outils, ou autre — en nommant le
   fichier et la ligne concernés.
3. Dire si le défaut vient du nouveau driver épinglé ou s'il préexistait
   (comparer avec le dernier build K5 vert, en nommant son commit).
4. Proposer le plus petit correctif local, sans l'appliquer.

Interdits sans GO distinct de Rom : relancer la CI, pousser un commit,
modifier le pin du driver, toucher au rootfs, préparer un APK final.

Rapport attendu : erreur exacte citée, cause classée avec preuve,
préexistant ou nouveau, correctif minimal proposé, ce qui reste inconnu.
```
