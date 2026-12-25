package dev.ruraam.apkarchy;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import static org.junit.Assert.*;

public final class DebaiVhostBackendTest {
    @Test
    public void parsesMemoryRegionControlFrame() throws Exception {
        DebaiVhostBackend.ControlMessage message =
                DebaiVhostBackend.parseControlLine("mem 4096 8192 16384");

        assertEquals(DebaiVhostBackend.ControlMessage.MEMORY, message.type);
        assertEquals(4096L, message.a);
        assertEquals(8192L, message.b);
        assertEquals(16384L, message.c);
    }

    @Test
    public void parsesSlotControlFrame() throws Exception {
        DebaiVhostBackend.ControlMessage message =
                DebaiVhostBackend.parseControlLine("slot2 7 65536 4096 1 18446744073709551615 3 42");

        assertEquals(DebaiVhostBackend.ControlMessage.SLOT, message.type);
        assertEquals(7L, message.a);
        assertEquals(65536L, message.b);
        assertEquals(4096L, message.c);
        assertTrue(message.contiguous);
        assertEquals(-1L, message.hash);
        assertEquals(3L, message.flags);
        assertEquals(42L, message.frameSequence);
    }

    @Test(expected = IOException.class)
    public void rejectsMemoryRegionOverflow() throws Exception {
        DebaiVhostBackend.parseControlLine("mem 9223372036854775800 64 0");
    }

    @Test
    public void acceptsLastUapiSlot() throws Exception {
        DebaiVhostBackend.ControlMessage message =
                DebaiVhostBackend.parseControlLine("slot2 63 65536 4096 1 1 0 1");
        assertEquals(63L, message.a);
    }

    @Test(expected = IOException.class)
    public void rejectsSlotOutsideUapiLimit() throws Exception {
        DebaiVhostBackend.parseControlLine("slot2 64 65536 4096 1 1 0 1");
    }

    @Test(expected = IOException.class)
    public void rejectsUnsignedSlotOverflow() throws Exception {
        DebaiVhostBackend.parseControlLine("slot2 18446744073709551615 65536 4096 1 1 0 1");
    }

    @Test(expected = IOException.class)
    public void rejectsMalformedSlotContiguityFlag() throws Exception {
        DebaiVhostBackend.parseControlLine("slot2 1 4096 4096 true 1 0 1");
    }

    @Test(expected = IOException.class)
    public void rejectsUnknownControlFrame() throws Exception {
        DebaiVhostBackend.parseControlLine("ready 1");
    }

    @Test
    public void createsDistinctSocketPathsUnderPrivateRuntimeDirectory() throws Exception {
        File runtime = Files.createTempDirectory("apkarchy-g2").toFile();
        File[] paths = DebaiVhostBackend.socketPaths(runtime);

        assertEquals("vhost.sock", paths[0].getName());
        assertEquals("vhost-ctl.sock", paths[1].getName());
        assertNotEquals(paths[0].getAbsolutePath(), paths[1].getAbsolutePath());
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsUnixSocketPathBeyondSunPathLimit() throws Exception {
        File root = Files.createTempDirectory("apkarchy-g2").toFile();
        File tooLong = new File(root, repeat('x', 120));
        DebaiVhostBackend.socketPaths(tooLong);
    }


    @Test
    public void rejectsSlotWithoutFrameSequence() throws Exception {
        try {
            DebaiVhostBackend.parseControlLine("slot2 1 4096 4096 1 1 0");
            fail("missing frame sequence must be rejected");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("malformed"));
        }
    }

    @Test
    public void rejectsZeroFrameSequence() throws Exception {
        try {
            DebaiVhostBackend.parseControlLine("slot2 1 4096 4096 1 1 0 0");
            fail("zero frame sequence must be rejected");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("sequence"));
        }
    }


    @Test
    public void formatsVersionedSlotReleaseLine() {
        assertEquals("release2 7 42\n", DebaiVhostBackend.releaseControlLine(7, 42));
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsReleaseOutsideSlotRange() {
        DebaiVhostBackend.releaseControlLine(64, 42);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsZeroReleaseSequence() {
        DebaiVhostBackend.releaseControlLine(7, 0);
    }

    private static String repeat(char value, int count) {
        StringBuilder result = new StringBuilder(count);
        for (int i = 0; i < count; i++) result.append(value);
        return result.toString();
    }
}
