#!/usr/bin/env bash
set -Eeuo pipefail
OUT="${1:-$PWD/apkarchy-release.jks}"
ALIAS="${APKARCHY_KEY_ALIAS:-apkarchy}"
command -v keytool >/dev/null || { echo "keytool (JDK) is required" >&2; exit 1; }
[[ ! -e "$OUT" ]] || { echo "Refusing to overwrite existing keystore: $OUT" >&2; exit 1; }
umask 077
mkdir -p "$(dirname "$OUT")"
echo "Creating the permanent APKarchy signing key. Keep this keystore and its passwords backed up offline."
keytool -genkeypair -v -keystore "$OUT" -storetype JKS -alias "$ALIAS" -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Ruraam APKarchy, OU=APKarchy, O=Ruraam, C=FR"
chmod 600 "$OUT"
echo "Certificate fingerprint (SHA-256):"
keytool -list -v -keystore "$OUT" -alias "$ALIAS" | awk '/SHA256:/{print; exit}'
echo "Base64 for GitHub Actions secret APKARCHY_KEYSTORE_BASE64:"
base64 -w 0 "$OUT"; echo
echo "Configure the documented GitHub Actions secrets and certificate variable."
echo "Never commit or send the keystore or its passwords."
