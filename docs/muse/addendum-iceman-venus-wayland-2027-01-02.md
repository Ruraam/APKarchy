# Addendum Iceman — APKarchy Venus/hostlink, destination Wayland

Préparé par Muse le 2027-01-02, à la question de Rom : « Il sait que se sera avec wayland ? »
À joindre au message GO V0 `docs/muse/message-iceman-venus-v0-go-github-2027-01-02.md`, ou à envoyer en suivi si le message est déjà parti.

---

Précision importante, destination graphique : APKarchy est Wayland, Hyprland, Omarchy. Pas X11, pas Xorg, pas Aurora, pas de bureau X de DroidX.

Le spike Venus/hostlink sert uniquement à donner un GPU Vulkan au guest pour Hyprland en Wayland. La tranche V0 est un transport, elle ne doit contenir aucune hypothèse X11 : pas de pilote dummy X, pas d'extension DAMAGE, pas de WSI X11 comme cible. Les choix de V0 et V1 doivent rester compatibles avec la WSI Wayland de Mesa/Venus, l'allocateur Aquamarine/Hyprland et la présentation par debai-wl ou AHB côté Android, qui seront traités en V2 seulement si V1 passe.

Si un choix d'implémentation V0 fermerait la voie Wayland ou imposerait X11 plus tard, arrête-toi avant de le prendre et rapporte le blocage. Le différenciateur d'APKarchy face à DroidX est précisément Omarchy/Hyprland en Wayland, zéro-copie quand c'est prouvé, sur Exynos/Xclipse.
