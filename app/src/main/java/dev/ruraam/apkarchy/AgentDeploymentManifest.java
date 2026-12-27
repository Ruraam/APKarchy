package dev.ruraam.apkarchy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/** Validates the APK-bundled agent manifest and builds offline maintenance scripts. */
final class AgentDeploymentManifest {
    static final String MANIFEST_ASSET = "debai-wl/agent.manifest";
    static final String BINARY_ASSET = "debai-wl/debai-wl-agent";
    static final String AGENT_PATH = "/usr/local/lib/apkarchy/debai-wl-agent";
    static final String CHECKSUM_PATH = "/usr/share/apkarchy/debai-wl-agent.sha256";
    static final String PROVENANCE_PATH = "/usr/share/apkarchy/debai-agent-provenance.txt";

    final String sourceCommit;
    final String sha256;
    final byte[] manifestBytes;
    final byte[] binaryBytes;

    private AgentDeploymentManifest(String sourceCommit, String sha256, byte[] manifestBytes, byte[] binaryBytes) {
        this.sourceCommit = sourceCommit;
        this.sha256 = sha256;
        this.manifestBytes = manifestBytes;
        this.binaryBytes = binaryBytes;
    }

    static AgentDeploymentManifest read(InputStream manifestInput, InputStream binaryInput) throws IOException {
        byte[] manifest = readAll(manifestInput);
        byte[] binary = readAll(binaryInput);
        Map<String, String> fields = new LinkedHashMap<>();
        for (String line : new String(manifest, StandardCharsets.UTF_8).split("\n")) {
            if (line.isEmpty()) continue;
            int at = line.indexOf('=');
            if (at <= 0 || at == line.length() - 1 || fields.put(line.substring(0, at), line.substring(at + 1)) != null)
                throw new IOException("Malformed or duplicate agent manifest field");
        }
        String commit = fields.get("source_commit"), digest = fields.get("sha256");
        if (fields.size() != 6 || !"apkarchy-debai-agent-v1".equals(fields.get("format"))
                || !"debai-wl-agent".equals(fields.get("asset")) || !"aarch64".equals(fields.get("arch"))
                || !"static".equals(fields.get("linkage")) || commit == null || !commit.matches("[0-9a-f]{40}")
                || digest == null || !digest.matches("[0-9a-f]{64}"))
            throw new IOException("Unsupported or incomplete agent manifest");
        if (!digest.equals(sha256(binary))) throw new IOException("Bundled agent SHA-256 differs from manifest");
        return new AgentDeploymentManifest(commit, digest, manifest, binary);
    }

    static String sha256(byte[] bytes) throws IOException {
        try {
            byte[] value = java.security.MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder out = new StringBuilder(64);
            for (byte b : value) out.append(String.format(java.util.Locale.US, "%02x", b & 255));
            return out.toString();
        } catch (java.security.NoSuchAlgorithmException e) { throw new IOException("SHA-256 unavailable", e); }
    }

    static Decision decide(String installed, String expected, boolean backupExists) {
        if (expected == null || !expected.matches("[0-9a-f]{64}")) return Decision.INVALID_MANIFEST;
        if (expected.equals(installed)) return Decision.ALREADY_CURRENT;
        return backupExists ? Decision.BACKUP_EXISTS : Decision.DEPLOY;
    }
    enum Decision { INVALID_MANIFEST, ALREADY_CURRENT, BACKUP_EXISTS, DEPLOY }

    static boolean validBackupId(String value) {
        return value != null && value.matches("agent-[0-9]{13}-[0-9]{1,6}");
    }

    static String maintenanceScript(boolean rollback, String backupId, String expected, String commit) {
        if (!validBackupId(backupId)) throw new IllegalArgumentException("Invalid backup identifier");
        if (!rollback && (expected == null || !expected.matches("[0-9a-f]{64}")
                || commit == null || !commit.matches("[0-9a-f]{40}")))
            throw new IllegalArgumentException("Invalid deployment provenance");
        String backup = "/var/lib/apkarchy/debai-agent-backups/" + backupId;
        StringBuilder s = new StringBuilder();
        s.append("#!/bin/sh\nset -eu\nHOST=/mnt/apkarchy-hostfs\nRESULT=$HOST/apkarchy-agent-maintenance.result\n")
         .append("AGENT=").append(AGENT_PATH).append("\nCHECKSUM=").append(CHECKSUM_PATH)
         .append("\nPROVENANCE=").append(PROVENANCE_PATH).append("\nBACKUP=").append(backup)
         .append("\nSTAGE=preflight\nMUTATED=0\nERROR_SOURCE=\"$BACKUP\"\n")
         .append("on_error() { rc=$?; trap - EXIT; rb=not-needed; restore_rc=0; if [ \"$MUTATED\" = 1 ]; then rb=failed; ")
         .append("cp -a \"$ERROR_SOURCE/debai-wl-agent\" \"$AGENT.restore.$$\" && mv -f \"$AGENT.restore.$$\" \"$AGENT\" || restore_rc=1; ")
         .append("cp -a \"$ERROR_SOURCE/debai-wl-agent.sha256\" \"$CHECKSUM.restore.$$\" && mv -f \"$CHECKSUM.restore.$$\" \"$CHECKSUM\" || restore_rc=1; ")
         .append("cp -a \"$ERROR_SOURCE/debai-agent-provenance.txt\" \"$PROVENANCE.restore.$$\" && mv -f \"$PROVENANCE.restore.$$\" \"$PROVENANCE\" || restore_rc=1; ")
         .append("if [ \"$restore_rc\" = 0 ]; then sync; rb=restored; fi; fi; ")
         .append("printf 'result=error\\nexit_code=%s\\nstage=%s\\nrollback=%s\\nbackup_id=%s\\n' \"$rc\" \"$STAGE\" \"$rb\" '")
         .append(backupId).append("' > \"$RESULT\"; sync; if [ \"$restore_rc\" != 0 ]; then exit 91; fi; exit \"$rc\"; }\ntrap on_error EXIT\n")
         .append("[ -f /etc/systemd/system/apkarchy-debai-agent.service ] || { STAGE=unit-missing; exit 20; }\n")
         .append("grep -Fq '").append(AGENT_PATH).append("' /etc/systemd/system/apkarchy-debai-agent.service || { STAGE=unit-path-mismatch; exit 21; }\n")
         .append("[ -L /etc/systemd/system/multi-user.target.wants/apkarchy-debai-agent.service ] || { STAGE=unit-not-enabled; exit 22; }\n");
        if (rollback) {
            s.append("STAGE=backup-verify\n[ -d \"$BACKUP\" ] || { STAGE=backup-missing; exit 30; }\n")
             .append("[ -f \"$BACKUP/debai-wl-agent\" ] && [ -f \"$BACKUP/debai-wl-agent.sha256\" ] && [ -f \"$BACKUP/debai-agent-provenance.txt\" ] || { STAGE=backup-incomplete; exit 31; }\n")
             .append("OLD_SHA=$(awk 'NR==1 {print $1}' \"$BACKUP/debai-wl-agent.sha256\")\n")
             .append("printf '%s' \"$OLD_SHA\" | grep -Eq '^[0-9a-f]{64}$' || { STAGE=backup-checksum-invalid; exit 32; }\n")
             .append("[ \"$(sha256sum \"$BACKUP/debai-wl-agent\" | awk '{print $1}')\" = \"$OLD_SHA\" ] || { STAGE=backup-binary-corrupt; exit 33; }\n")
             .append("STAGE=rollback-snapshot\n[ -f \"$AGENT\" ] && [ -f \"$CHECKSUM\" ] && [ -f \"$PROVENANCE\" ] || { STAGE=current-install-incomplete; exit 35; }\n")
             .append("ROLLBACK_SNAPSHOT=\"$BACKUP/.rollback-current.$$\"; mkdir \"$ROLLBACK_SNAPSHOT\"; cp -a \"$AGENT\" \"$ROLLBACK_SNAPSHOT/debai-wl-agent\"; cp -a \"$CHECKSUM\" \"$ROLLBACK_SNAPSHOT/debai-wl-agent.sha256\"; cp -a \"$PROVENANCE\" \"$ROLLBACK_SNAPSHOT/debai-agent-provenance.txt\"; ERROR_SOURCE=\"$ROLLBACK_SNAPSHOT\"; MUTATED=1; sync\n")
             .append("STAGE=restore\ncp -a \"$BACKUP/debai-wl-agent\" \"$AGENT.restore.$$\"; mv -f \"$AGENT.restore.$$\" \"$AGENT\"\n")
             .append("cp -a \"$BACKUP/debai-wl-agent.sha256\" \"$CHECKSUM.restore.$$\"; mv -f \"$CHECKSUM.restore.$$\" \"$CHECKSUM\"\n")
             .append("cp -a \"$BACKUP/debai-agent-provenance.txt\" \"$PROVENANCE.restore.$$\"; mv -f \"$PROVENANCE.restore.$$\" \"$PROVENANCE\"\n")
             .append("sync\n[ \"$(sha256sum \"$AGENT\" | awk '{print $1}')\" = \"$OLD_SHA\" ] || { STAGE=restore-sha-failed; exit 34; }\n")
             .append("printf 'result=rolled-back\\nbackup_id=%s\\nsha256=%s\\n' '").append(backupId)
             .append("' \"$OLD_SHA\" > \"$RESULT\"; sync; trap - EXIT; rm -rf \"$ROLLBACK_SNAPSHOT\"; sync; exit 0\n");
        } else {
            s.append("STAGE=staged-payload-verify\n[ -f \"$HOST/apkarchy-debai-wl-agent\" ] && [ -f \"$HOST/apkarchy-debai-wl-agent.manifest\" ] || { STAGE=staged-payload-missing; exit 40; }\n")
             .append("grep -Fxq 'format=apkarchy-debai-agent-v1' \"$HOST/apkarchy-debai-wl-agent.manifest\" || { STAGE=manifest-format; exit 41; }\n")
             .append("grep -Fxq 'asset=debai-wl-agent' \"$HOST/apkarchy-debai-wl-agent.manifest\" || { STAGE=manifest-asset; exit 42; }\n")
             .append("grep -Fxq 'source_commit=").append(commit).append("' \"$HOST/apkarchy-debai-wl-agent.manifest\" || { STAGE=manifest-source; exit 43; }\n")
             .append("grep -Fxq 'sha256=").append(expected).append("' \"$HOST/apkarchy-debai-wl-agent.manifest\" || { STAGE=manifest-sha; exit 44; }\n")
             .append("grep -Fxq 'arch=aarch64' \"$HOST/apkarchy-debai-wl-agent.manifest\" && grep -Fxq 'linkage=static' \"$HOST/apkarchy-debai-wl-agent.manifest\" || { STAGE=manifest-abi; exit 45; }\n")
             .append("[ \"$(sha256sum \"$HOST/apkarchy-debai-wl-agent\" | awk '{print $1}')\" = '").append(expected).append("' ] || { STAGE=staged-sha; exit 46; }\n")
             .append("ELF=\"$HOST/apkarchy-debai-wl-agent\"; command -v od >/dev/null 2>&1 && command -v wc >/dev/null 2>&1 || { STAGE=elf-tools-unavailable; exit 47; }\n")
             .append("ELF_SIZE=$(wc -c < \"$ELF\"); [ \"$ELF_SIZE\" -ge 64 ] || { STAGE=elf-truncated; exit 48; }\n")
             .append("set -- $(od -An -tu1 -j 0 -N 7 \"$ELF\"); [ \"$#\" -eq 7 ] && [ \"$1\" -eq 127 ] && [ \"$2\" -eq 69 ] && [ \"$3\" -eq 76 ] && [ \"$4\" -eq 70 ] && [ \"$5\" -eq 2 ] && [ \"$6\" -eq 1 ] && [ \"$7\" -eq 1 ] || { STAGE=elf-header; exit 49; }\n")
             .append("set -- $(od -An -tu1 -j 18 -N 2 \"$ELF\"); [ \"$#\" -eq 2 ] && [ \"$1\" -eq 183 ] && [ \"$2\" -eq 0 ] || { STAGE=elf-architecture; exit 50; }\n")
             .append("set -- $(od -An -tu1 -j 32 -N 8 \"$ELF\"); [ \"$#\" -eq 8 ] && [ \"$5\" -eq 0 ] && [ \"$6\" -eq 0 ] && [ \"$7\" -eq 0 ] && [ \"$8\" -eq 0 ] || { STAGE=elf-phoff-invalid; exit 51; }\n")
             .append("PHOFF=$(($1 + ($2 << 8) + ($3 << 16) + ($4 << 24))); [ \"$PHOFF\" -le 1048576 ] || { STAGE=elf-phoff-out-of-range; exit 52; }\n")
             .append("set -- $(od -An -tu1 -j 54 -N 2 \"$ELF\"); [ \"$#\" -eq 2 ] && [ \"$1\" -eq 56 ] && [ \"$2\" -eq 0 ] || { STAGE=elf-phentsize; exit 53; }\n")
             .append("set -- $(od -An -tu1 -j 56 -N 2 \"$ELF\"); [ \"$#\" -eq 2 ] && [ \"$2\" -eq 0 ] && [ \"$1\" -gt 0 ] && [ \"$1\" -le 128 ] || { STAGE=elf-phnum; exit 54; }; PHNUM=$1\n")
             .append("[ $((PHOFF + PHNUM * 56)) -le \"$ELF_SIZE\" ] || { STAGE=elf-phdr-table-truncated; exit 55; }\n")
             .append("PHIDX=0; while [ \"$PHIDX\" -lt \"$PHNUM\" ]; do PHENTRY=$((PHOFF + PHIDX * 56)); set -- $(od -An -tu1 -j \"$PHENTRY\" -N 4 \"$ELF\"); [ \"$#\" -eq 4 ] || { STAGE=elf-phdr-read; exit 56; }; if [ \"$1\" -eq 3 ] && [ \"$2\" -eq 0 ] && [ \"$3\" -eq 0 ] && [ \"$4\" -eq 0 ]; then STAGE=elf-interp-present; exit 57; fi; PHIDX=$((PHIDX + 1)); done\n")
             .append("STAGE=elf-static-verified\\n")
             .append("STAGE=idempotence\nif [ -f \"$AGENT\" ] && [ \"$(sha256sum \"$AGENT\" | awk '{print $1}')\" = '").append(expected)
             .append("' ]; then printf 'result=already-current\\nsha256=%s\\n' '").append(expected)
             .append("' > \"$RESULT\"; sync; trap - EXIT; exit 0; fi\n")
             .append("STAGE=backup-preflight\n[ -f \"$AGENT\" ] && [ -f \"$CHECKSUM\" ] && [ -f \"$PROVENANCE\" ] || { STAGE=old-install-incomplete; exit 50; }\n")
              .append("OLD_INSTALLED_SHA=$(awk 'NR==1 {print $1}' \"$CHECKSUM\")\nprintf '%s' \"$OLD_INSTALLED_SHA\" | grep -Eq '^[0-9a-f]{64}$' || { STAGE=old-checksum-invalid; exit 53; }\n")
             .append("[ \"$(sha256sum \"$AGENT\" | awk '{print $1}')\" = \"$OLD_INSTALLED_SHA\" ] || { STAGE=old-agent-sha-mismatch; exit 54; }\n")
             .append("[ ! -e \"$BACKUP\" ] || { STAGE=backup-exists; exit 51; }\nmkdir -p \"$(dirname \"$BACKUP\")\"; mkdir \"$BACKUP\"\n")
             .append("cp -a \"$AGENT\" \"$BACKUP/debai-wl-agent\"; cp -a \"$CHECKSUM\" \"$BACKUP/debai-wl-agent.sha256\"; cp -a \"$PROVENANCE\" \"$BACKUP/debai-agent-provenance.txt\"; sync\n")
             .append("[ \"$(sha256sum \"$BACKUP/debai-wl-agent\" | awk '{print $1}')\" = \"$OLD_INSTALLED_SHA\" ] || { STAGE=backup-copy-sha-mismatch; exit 55; }\n")
.append("STAGE=atomic-agent-replacement\nTMP=\"$AGENT.apkarchy-new.$$\"; cp \"$HOST/apkarchy-debai-wl-agent\" \"$TMP\"; chown --reference=\"$AGENT\" \"$TMP\"; chmod --reference=\"$AGENT\" \"$TMP\"; mv -f \"$TMP\" \"$AGENT\"; MUTATED=1\n")
             .append("STAGE=provenance-update\nTMP=\"$CHECKSUM.apkarchy-new.$$\"; printf '%s  debai-wl-agent\\n' '").append(expected)
             .append("' > \"$TMP\"; chown --reference=\"$CHECKSUM\" \"$TMP\"; chmod --reference=\"$CHECKSUM\" \"$TMP\"; mv -f \"$TMP\" \"$CHECKSUM\"\n")
             .append("TMP=\"$PROVENANCE.apkarchy-new.$$\"; printf 'source=Ruraam/DebAI-Launcher@%s\\nsha256=%s\\nformat=apkarchy-debai-agent-v1\\n' '")
             .append(commit).append("' '").append(expected)
             .append("' > \"$TMP\"; chown --reference=\"$PROVENANCE\" \"$TMP\"; chmod --reference=\"$PROVENANCE\" \"$TMP\"; mv -f \"$TMP\" \"$PROVENANCE\"\nsync\n")
             .append("STAGE=final-sha-verification\n[ \"$(sha256sum \"$AGENT\" | awk '{print $1}')\" = '").append(expected)
             .append("' ] || { STAGE=installed-sha-mismatch; exit 52; }\n")
             .append("printf 'result=deployed\\nbackup_id=%s\\nsha256=%s\\nsource_commit=%s\\n' '")
             .append(backupId).append("' '").append(expected).append("' '").append(commit)
             .append("' > \"$RESULT\"; sync; trap - EXIT; exit 0\n");
        }
        return s.toString();
    }

    private static byte[] readAll(InputStream input) throws IOException {
        try (InputStream in = input; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[32768]; int count;
            while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
            return out.toByteArray();
        }
    }
}
 || { STAGE=old-checksum-invalid; exit 53; }\n")
             .append("[ \"$(sha256sum \"$AGENT\" | awk '{print $1}')\" = \"$OLD_INSTALLED_SHA\" ] || { STAGE=old-agent-sha-mismatch; exit 54; }\n")
             .append("[ ! -e \"$BACKUP\" ] || { STAGE=backup-exists; exit 51; }\nmkdir -p \"$(dirname \"$BACKUP\")\"; mkdir \"$BACKUP\"\n")
             .append("cp -a \"$AGENT\" \"$BACKUP/debai-wl-agent\"; cp -a \"$CHECKSUM\" \"$BACKUP/debai-wl-agent.sha256\"; cp -a \"$PROVENANCE\" \"$BACKUP/debai-agent-provenance.txt\"; sync\n")
             .append("[ \"$(sha256sum \"$BACKUP/debai-wl-agent\" | awk '{print $1}')\" = \"$OLD_INSTALLED_SHA\" ] || { STAGE=backup-copy-sha-mismatch; exit 55; }\n")
             .append("STAGE=atomic-agent-replacement\nTMP=\"$AGENT.apkarchy-new.$$\"; cp \"$HOST/apkarchy-debai-wl-agent\" \"$TMP\"; chown --reference=\"$AGENT\" \"$TMP\"; chmod --reference=\"$AGENT\" \"$TMP\"; mv -f \"$TMP\" \"$AGENT\"; MUTATED=1\n")
             .append("STAGE=provenance-update\nTMP=\"$CHECKSUM.apkarchy-new.$$\"; printf '%s  debai-wl-agent\\n' '").append(expected)
             .append("' > \"$TMP\"; chown --reference=\"$CHECKSUM\" \"$TMP\"; chmod --reference=\"$CHECKSUM\" \"$TMP\"; mv -f \"$TMP\" \"$CHECKSUM\"\n")
             .append("TMP=\"$PROVENANCE.apkarchy-new.$$\"; printf 'source=Ruraam/DebAI-Launcher@%s\\nsha256=%s\\nformat=apkarchy-debai-agent-v1\\n' '")
             .append(commit).append("' '").append(expected)
             .append("' > \"$TMP\"; chown --reference=\"$PROVENANCE\" \"$TMP\"; chmod --reference=\"$PROVENANCE\" \"$TMP\"; mv -f \"$TMP\" \"$PROVENANCE\"\nsync\n")
             .append("STAGE=final-sha-verification\n[ \"$(sha256sum \"$AGENT\" | awk '{print $1}')\" = '").append(expected)
             .append("' ] || { STAGE=installed-sha-mismatch; exit 52; }\n")
             .append("printf 'result=deployed\\nbackup_id=%s\\nsha256=%s\\nsource_commit=%s\\n' '")
             .append(backupId).append("' '").append(expected).append("' '").append(commit)
             .append("' > \"$RESULT\"; sync; trap - EXIT; exit 0\n");
        }
        return s.toString();
    }

    private static byte[] readAll(InputStream input) throws IOException {
        try (InputStream in = input; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[32768]; int count;
            while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
            return out.toByteArray();
        }
    }
}
