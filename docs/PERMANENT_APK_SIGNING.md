# Permanent APK signing

APKarchy test APKs and release APKs use one permanent signing certificate so Android can install future APK updates without clearing app-private data, including the guest rootfs.

## Create the key once

On a trusted local machine with a JDK:

    bash scripts/create-apk-signing-key.sh "$HOME/.local/share/apkarchy/apkarchy-release.jks"

The script refuses to overwrite an existing keystore. Keep at least two encrypted offline backups of the JKS file and store/key passwords. Loss of this key prevents ordinary APK updates. Do not rotate it.

## Configure GitHub

In Settings -> Secrets and variables -> Actions, create these repository secrets:

- APKARCHY_KEYSTORE_BASE64: the complete one-line Base64 output from the script.
- APKARCHY_KEYSTORE_PASSWORD: the keystore password entered during generation.
- APKARCHY_KEY_ALIAS: apkarchy (unless changed at first creation).
- APKARCHY_KEY_PASSWORD: the key password entered during generation.

Create this Actions variable:

- APKARCHY_CERT_SHA256: the certificate SHA-256 fingerprint printed by the script (colons optional).

CI must fail closed if a value is absent or if the built APK certificate does not match the pinned fingerprint. The keystore must exist only in the ephemeral runner temp directory and must never be uploaded as an artifact.

## One-time migration from debug-signed APKs

Android rejects an APK update when its signing certificate differs. Previously distributed CI debug APKs were signed with ephemeral runner debug keys, so the first permanent-key APK cannot update them in place. Before installing it, export and preserve the existing guest image (about 20 GB) or accept that uninstalling the old app will erase it. After installing the first permanent-key APK, all later APK updates signed with this same key preserve app-private data and the rootfs.

Never uninstall APKarchy for routine updates. Increment versionCode for every installable APK.
