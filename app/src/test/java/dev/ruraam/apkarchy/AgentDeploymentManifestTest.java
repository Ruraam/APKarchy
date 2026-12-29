package dev.ruraam.apkarchy;

import org.junit.Test;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;

public final class AgentDeploymentManifestTest {
    private static final String COMMIT = "68a85ad531e7ad532271f0af1e11e4a4b80878a1";
    private static byte[] bytes(String s) { return s.getBytes(StandardCharsets.UTF_8); }

    @Test public void manifestMustMatchBundledAgentBytesAndProvenance() throws Exception {
        byte[] binary = bytes("test-agent-binary");
        String sha = AgentDeploymentManifest.sha256(binary);
        String manifest = "format=apkarchy-debai-agent-v1\nasset=debai-wl-agent\nsource_commit=" + COMMIT
                + "\nsha256=" + sha + "\narch=aarch64\nlinkage=static\n";
        AgentDeploymentManifest parsed = AgentDeploymentManifest.read(
                new ByteArrayInputStream(bytes(manifest)), new ByteArrayInputStream(binary));
        assertEquals(COMMIT, parsed.sourceCommit);
        assertEquals(sha, parsed.sha256);
    }

    @Test(expected = java.io.IOException.class) public void rejectsManifestDigestMismatch() throws Exception {
        String manifest = "format=apkarchy-debai-agent-v1\nasset=debai-wl-agent\nsource_commit=" + COMMIT
                + "\nsha256=" + "0".repeat(64) + "\narch=aarch64\nlinkage=static\n";
        AgentDeploymentManifest.read(new ByteArrayInputStream(bytes(manifest)), new ByteArrayInputStream(bytes("wrong")));
    }

    @Test public void alreadyCurrentIsIdempotentEvenIfBackupExists() {
        String sha = "a".repeat(64);
        assertEquals(AgentDeploymentManifest.Decision.ALREADY_CURRENT, AgentDeploymentManifest.decide(sha, sha, true));
    }

    @Test public void backupCollisionBlocksReplacement() {
        assertEquals(AgentDeploymentManifest.Decision.BACKUP_EXISTS,
                AgentDeploymentManifest.decide("b".repeat(64), "a".repeat(64), true));
    }

    @Test public void invalidManifestFailsClosed() {
        assertEquals(AgentDeploymentManifest.Decision.INVALID_MANIFEST,
                AgentDeploymentManifest.decide("b".repeat(64), "bad", false));
    }

    @Test public void backupIdentifierIsConstrained() {
        assertTrue(AgentDeploymentManifest.validBackupId("agent-1790000000000-42"));
        assertFalse(AgentDeploymentManifest.validBackupId("../../root"));
        assertFalse(AgentDeploymentManifest.validBackupId("agent-1-x"));
    }

    @Test public void scriptsSeparateDeploymentAndRollback() {
        String deploy = AgentDeploymentManifest.maintenanceScript(false, "agent-1790000000000-42", "a".repeat(64), COMMIT);
        String rollback = AgentDeploymentManifest.maintenanceScript(true, "agent-1790000000000-42", null, null);
        assertTrue(deploy.contains("result=deployed"));
        assertTrue(deploy.contains("result=already-current"));
        assertTrue(deploy.contains("chown --reference"));
        assertTrue(deploy.contains("chmod --reference"));
        assertTrue(deploy.contains("mv -f"));
        assertTrue(deploy.indexOf("STAGE=backup-preflight") < deploy.indexOf("STAGE=atomic-agent-replacement"));
        assertTrue(deploy.contains("MUTATED=0"));
        assertTrue(deploy.contains("ERROR_SOURCE"));
        assertTrue(rollback.contains("ERROR_SOURCE"));
        assertTrue(rollback.contains("result=rolled-back"));
        assertTrue(rollback.contains("backup-binary-corrupt"));
        assertTrue(rollback.contains("ROLLBACK_SNAPSHOT"));
        assertTrue(rollback.contains("current-install-incomplete"));
        assertTrue(deploy.contains("old-checksum-invalid"));
        assertTrue(deploy.contains("old-agent-sha-mismatch"));
        assertTrue(deploy.contains("backup-copy-sha-mismatch"));
        assertFalse(deploy.contains("readelf"));
        assertTrue(deploy.contains("od -An -tu1"));
        assertTrue(deploy.contains("ELF"));
        assertTrue(deploy.contains("elf-interp-present"));
        assertTrue(deploy.contains("elf-phdr-table-truncated"));
        assertTrue(deploy.contains("elf-static-verified"));
    }
}
