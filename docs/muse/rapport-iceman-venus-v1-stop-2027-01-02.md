# Rapport Iceman — APKarchy Venus V1 STOP, analyse Muse

Relayé par Rom le 2027-01-02. Iceman arrête V1 : Venus stock exige virtgpu/DRM, kernel candidat hostlink seul, aucun code factice. Arrêt honnête, invariants respectés.

Analyse Muse : vrai pour Mesa Venus stock. Mais l'audit DroidX avait relevé un ICD Mesa Venus guest patché et un serveur virglrenderer Venus hôte, transport hostlink, allocations AHB BLOB. La question V1 réelle est donc l'adaptation transport Venus sur hostlink portée de DroidX, patches Mesa/virglrenderer MIT, pas l'ajout virtio-gpu kernel. À auditer au code avant tout mandat : comment le patch remplace virtgpu, socket hostlink, fd mémoire, synchronisation, licences, reproductibilité build.

Décision architecture proposée : V1b adaptation hostlink prouvée par audit du patch, aucun X11, Wayland cible. Aucun code avant audit et GO Rom sur cette voie.
