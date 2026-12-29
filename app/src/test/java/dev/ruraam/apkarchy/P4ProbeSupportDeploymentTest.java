package dev.ruraam.apkarchy;

import org.junit.Test;
import static org.junit.Assert.*;

public final class P4ProbeSupportDeploymentTest {
    @Test public void installScriptBacksUpAndAtomicallyInstallsDebugWatcher() {
        String script = P4ProbeSupportDeployment.script("install");
        assertTrue(script.contains("cp -a \"$SCRIPT\" \"$BACKUP/watch.sh\""));
        assertTrue(script.contains("install -m 0755"));
        assertTrue(script.contains("mv -f \"$SCRIPT.new\" \"$SCRIPT\""));
        assertTrue(script.contains("apkarchy-p4-probe-watch.service"));
        assertTrue(script.contains("cp -a \"$WANTS\" \"$BACKUP/wants\""));
        assertTrue(script.contains("result=installed"));
    }

    @Test public void rollbackRestoresPreviousFilesOrRemovesNewOnes() {
        String script = P4ProbeSupportDeployment.script("rollback");
        assertTrue(script.contains("rm -f \"$WANTS\""));
        assertTrue(script.contains("cp -a \"$BACKUP/wants\" \"$WANTS\""));
        assertTrue(script.contains("cp -a \"$BACKUP/watch.sh\""));
        assertTrue(script.contains("else rm -f \"$SCRIPT\""));
        assertTrue(script.contains("result=rolled-back"));
    }

    @Test public void rejectsUnknownMaintenanceMode() {
        try {
            P4ProbeSupportDeployment.script("anything");
            fail("unknown mode accepted");
        } catch (IllegalArgumentException expected) { }
    }
}
