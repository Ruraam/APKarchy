# Mandat prototype C+B borné (GO Rom 2026-12-30 00:08)

Étude docs/audits-muse@2426002, sonde AHB PASS 3/3 Xclipse
docs/audits-muse@033bd2b : B prouvée côté pilote Samsung.

## Objectif borné, prototype jetable étiqueté
Prouver ou réfuter : buffer AHardwareBuffer hôte mappable dans
l'invité UML via backend virtio-gpu dédié, rendu ou écriture
invité, présentation hôte sans copie CPU, fences acquire/release.
Critères mesurés : mapping invité réel, contenu vérifié des deux
côtés, zéro copie CPU comptée, fence poll sans busy-wait, temps.
Shadow buffer éventuel mesuré et dit, pas de zéro-copie revendiqué
sans preuve. Échec localisé accepté, rapport honnête.
Tranches rapportées : backend hôte, device invité, mapping, fence.
Invariants : K5 repli, rootfs intouché, même signature APK si APK
candidat, installation par-dessus, repli SHM logiciel préservé,
compatibilité tout matériel, Xclipse optionnel.
Interdits : code produit définitif, fusion main, release, memfd
rendu, remplacement rootfs. Arrêt après prototype et mesure.
