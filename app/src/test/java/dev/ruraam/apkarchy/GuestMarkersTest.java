package dev.ruraam.apkarchy;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.junit.Assert.*;

public final class GuestMarkersTest {
    @Test
    public void hostfsWitnessConfirmsGuestReadyWhenConsoleMarkersAreUnavailable() throws Exception {
        File hostfs = Files.createTempDirectory("apkarchy-hostfs-ready").toFile();
        Files.write(new File(hostfs, "guest-ready.txt").toPath(), (
                "ready=1\n" +
                "init=systemd\n" +
                "root_fstype=btrfs\n" +
                "root_options=rw,relatime,space_cache=v2\n"
        ).getBytes(StandardCharsets.UTF_8));

        UmlService.GuestMarkers markers = UmlService.GuestMarkers.parse(
                "APKARCHY_SESSION_START utc=2026-12-25T22:15:48Z\n", hostfs);

        assertTrue(markers.initStarted);
        assertTrue(markers.btrfsMounted);
        assertTrue(markers.rootRw);
        assertTrue(markers.guestReady);
        assertEquals("hostfs-ready", markers.witness);
        assertEquals(-1, markers.cpuCount);
        assertEquals(-1L, markers.memTotalKb);
    }

    @Test
    public void hostfsWitnessDoesNotAcceptReadOnlyRoot() throws Exception {
        File hostfs = Files.createTempDirectory("apkarchy-hostfs-ro").toFile();
        Files.write(new File(hostfs, "guest-ready.txt").toPath(), (
                "ready=1\n" +
                "init=systemd\n" +
                "root_fstype=btrfs\n" +
                "root_options=ro,relatime\n"
        ).getBytes(StandardCharsets.UTF_8));

        UmlService.GuestMarkers markers = UmlService.GuestMarkers.parse("", hostfs);

        assertTrue(markers.initStarted);
        assertTrue(markers.btrfsMounted);
        assertFalse(markers.rootRw);
        assertFalse(markers.guestReady);
        assertEquals("unknown", markers.witness);
    }

    @Test
    public void consoleMarkersRemainSupportedWithoutHostfsWitness() {
        UmlService.GuestMarkers markers = UmlService.GuestMarkers.parse(
                "APKARCHY_GUEST_INIT_STARTED\n" +
                "APKARCHY_ROOTFS_BTRFS_MOUNTED\n" +
                "APKARCHY_ROOTFS_RW_OK\n" +
                "APKARCHY_GUEST_READY\n");

        assertTrue(markers.initStarted);
        assertTrue(markers.btrfsMounted);
        assertTrue(markers.rootRw);
        assertTrue(markers.guestReady);
    }
}
