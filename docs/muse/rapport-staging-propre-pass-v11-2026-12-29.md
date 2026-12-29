# APKarchy — staging propre qualifié sur S24+ (v11)

Date : 2026-12-29, vers 04:41 CET. Preuves : captures envoyées par Rom.

## Séquence exécutée par Rom, sans ADB

1. APK `versionCode 11` / `0.1.5` installé par-dessus l'existant, rootfs préservé.
   Code : branche `work/shm-first-frame-integration-2026-12-28` à `478b54b`,
   depuis `9362e3a`, 5 commits. CI #326 (run `52441536102`) verte,
   vérifiée par Muse, K5 non reconstruit.
2. Bouton « Installer le watcher Hyprland » : dialogue de maintenance du
   rootfs existant, sauvegarde et retour arrière annoncés, état final
   `p4-probe-support-installed`, code de sortie 0.
3. Bouton « Démarrer » : état `guest-ready-systemd`, console Arch/Omarchy
   tty1, invite `apkarchy login:`.
4. Bouton « Lancer Hyprland » : bureau Hyprland affiché dans la surface
   APKarchy, bandeau « started without start-hyprland », curseur visible
   au centre, état guest toujours `guest-ready-systemd`.

## Verdict

PASS de bout en bout du lot staging propre : installation du watcher par
l'UI, démarrage guest, lancement Hyprland par bouton, frame affichée,
sans ADB ni contournement. Le contournement Iceman (copie `/tmp`, patch
du script) n'est plus nécessaire.

## Limites

- Une seule frame statique, comme la qualification v10 : pas de boucle
  continue, pas de tactile/clavier/resize, pas de shell Omarchy/Quickshell.
- Journal hôte et état guest/agent/rootfs après lancement non relus ;
  taille rootfs et marqueur de release non revérifiés après ce test.
- Extraction runtime r3 idempotente : première extraction prouvée par
  l'affichage ; un second lancement prouverait la réutilisation sans
  ré-extraction.
