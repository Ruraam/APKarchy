# Mandat Iceman — producteur FD in-app
22e9599 CI 53189613995 verte APK 6740da4d installé, mais wait_ready timeout -110, aucun FD reçu: logs seuls, pas automatisation. FrameMetrics UI non corrélé guest.
Correction: app produit AHB/DMA-BUF et envoie SCM_RIGHTS depuis uid app dès démarrage session, avant/dans fenêtre wait_ready, identité exacte, M1 PASS reproductible sans probe manuelle. Preuve présentation corrélée seq/génération postée, sinon submitted only. CI verte avant install, signature permanente, par-dessus, rootfs/K5 intacts, aucun merge sans GO.
