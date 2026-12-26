package dev.ruraam.apkarchy;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

import static org.junit.Assert.assertTrue;

/** Source-level lifecycle contract for the Android service startup sequence. */
public final class WaylandProbeStagingOrderTest {
    @Test
    public void commandValidatesEmptyHostfsBeforeProbeStagingAndUmlLaunch() throws Exception {
        String service = new String(Files.readAllBytes(Paths.get(
                "src/main/java/dev/ruraam/apkarchy/UmlService.java")), StandardCharsets.UTF_8);
        String command = new String(Files.readAllBytes(Paths.get(
                "src/main/java/dev/ruraam/apkarchy/UmlKernelCommand.java")), StandardCharsets.UTF_8);

        int startGuest = service.indexOf("private void startGuest(");
        int create = service.indexOf("UmlKernelCommand.Result command = UmlKernelCommand.create(", startGuest);
        int stage = service.indexOf("stageWaylandProbe(command.hostfsDir, log);", startGuest);
        int launch = service.indexOf("process = command.builder.start();", startGuest);

        assertTrue("startGuest() must contain command creation", startGuest >= 0);
        assertTrue("UmlKernelCommand.create() must precede Wayland probe staging", create > startGuest && create < stage);
        assertTrue("Wayland probe staging must precede UML process launch", stage < launch);

        assertTrue("hostfs empty-directory guard must remain present",
                command.contains("if (hostEntries.length != 0)"));
        assertTrue("hostfs guard must continue rejecting non-empty directories",
                command.contains("UML hostfs directory must be empty:"));
    }
}
