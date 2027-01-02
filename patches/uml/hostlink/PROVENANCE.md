# Hostlink patch provenance (V0 spike)

Source: `ecooxai/droidx` commit `bc0e3cc` (audited 2027-01-02).
Upstream kernel base: `zalexdev/linux-um-arm64@32e5e10b81d8882bdaf77b71e4106a941840c750` (same as APKarchy K5).

| File | Origin | License | Notes |
|---|---|---|---|
| 0001-um-dev-hostlink-sockets-fds-and-memory-of-the-host-f.patch | droidx bc0e3cc `kernel/patches/0001-...` | GPL-2.0 (SPDX in patch) | Imported unchanged; provides /dev/hostlink (sockets/fd/hostmem). |
| 0003-um-guest-memory-in-a-memfd-SIGIO-for-hostlink-by-the.patch | droidx bc0e3cc `kernel/patches/0003-...` | GPL-2.0 | Imported unchanged; memfd guest memory + SIGIO wake (Rom GO for spike-kernel memfd only). |
| 0004-um-hostlink-files-of-host-memory-have-its-size.patch | droidx bc0e3cc `kernel/patches/0004-...` | GPL-2.0 | Imported unchanged. |
| 0005-um-hostlink-mappings-share-the-file-s-fd-and-are-nev.patch | droidx bc0e3cc `kernel/patches/0005-...` | GPL-2.0 | Imported unchanged. |
| 0006-apkarchy-hostlink-restrict-permissions.patch | APKarchy local (this spike) | GPL-2.0 | Local security hardening: mode 0666 -> 0600; dedicated socket dir enforced by runtime arg. |

No DroidX app/guest non-licensed code copied. Only GPLv2 kernel patches reused with attribution preserved.
