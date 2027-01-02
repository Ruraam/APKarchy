# Audit Muse — APKarchy Venus/hostlink V0 alignement UAPI 87c7916

Rapport intermédiaire Iceman relayé par Rom le 2027-01-02, CI run 53262731496 en cours.

Cause confirmée : test guest avec constantes inventées magic 0xC3, driver réel magic 'h', CONNECT 0x404068e0 contre 0x4070c301, etc. Handler driver présent. Correctif test aligné UAPI patch GPLv2, garde CI scripts/check-v0-hostlink-uapi.py, versionCode 30.

Diff vérifié : 4 fichiers, workflow, build.gradle, test guest, garde UAPI. Attente CI verte complète, hash vc30, rapport final, ré-audit avant réinstallation.
