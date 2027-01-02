# Audit Muse — APKarchy Venus/hostlink V0 @ cc5ffb1

Note d'audit, branche `exp/venus-hostlink-spike` à `cc5ffb1`, run CI `53234339464` en cours.

Constat rapporté par Iceman et cohérent avec le code : le noyau V0 a compilé au run précédent, `V0_HOSTLINK_KERNEL_BUILD=PASS`, diff config `RESULT=PASS` avec 1 différence autorisée (`CONFIG_UML_HOSTLINK=y`) et 3 clés PAHOLE `ENV_ALLOWED`. L'échec était le post-check workflow exigeant un tab littéral avant `= 0600`.

Correctif vérifié : script et workflow utilisent `grep -Eq '\.mode[[:space:]]*=[[:space:]]*0600,'`, le script rejette `.mode = 0666`, le workflow rejette toute occurrence `0666` dans `hostlink_kern.c`. Tolérance d'espacement seulement, pas d'affaiblissement de la permission.

Verdict inchangé : aucune installation avant CI 100 % verte complète, rapport final relu avec valeurs PAHOLE exactes et chemin patch 0005, rollback identifié et GO distinct de Rom.
