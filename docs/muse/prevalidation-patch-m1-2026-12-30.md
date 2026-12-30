# Prévalidation Muse patch M1, 2026-12-30

Checkout DebAI épinglé 4ee8eaff82fb0fd399fb6c3262b4408cd4e49a05.
Patch ChatGPT 201e561 corrompu : compteurs hunks faux et premier
hunk sans contexte, git apply échoue même après correction des
compteurs annoncée par ChatGPT (@@ -801,3 +805,27 @@ également faux).
Patch régénéré par édition réelle + git diff, SHA-256
0ed8b106fd1ca6f035b110311fd4ad84249c92c372b710c2cca3813d5f3d73b9,
git apply --check PASS sur checkout propre épinglé.
cargo absent de la VM Muse : cargo test non exécuté ici, à prouver
en CI. Reste workflow : bash scripts/build-m1-physmem-prototype-b.sh backend.
