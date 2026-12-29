package dev.ruraam.apkarchy;

import org.junit.Test;
import static org.junit.Assert.*;

public final class P4ProbeRequestTest {
    @Test public void acceptsOnlyMandatedFrameCountsAndSerializesFixedSocketArguments() {
        int[] supported = {8, 1000, 10000};
        for (int frames : supported) {
            P4ProbeRequest request = P4ProbeRequest.create("p4-probe-1", frames, 5000);
            assertEquals("format=apkarchy-p4-probe-v1\nid=p4-probe-1\nframes=" + frames
                    + "\ntimeout_ms=5000\n", request.serialize());
        }
    }

    @Test public void rejectsUnboundedOrUnsupportedFrameCounts() {
        int[] invalid = {0, 7, 9, 999, 1001, 100000};
        for (int frames : invalid) {
            try {
                P4ProbeRequest.create("probe", frames, 5000);
                fail("unsupported frames accepted: " + frames);
            } catch (IllegalArgumentException expected) { }
        }
    }

    @Test public void rejectsInvalidIdsAndTimeouts() {
        try {
            P4ProbeRequest.create("../bad", 8, 5000);
            fail("path traversal id accepted");
        } catch (IllegalArgumentException expected) { }
        try {
            P4ProbeRequest.create("probe", 8, 30001);
            fail("unbounded timeout accepted");
        } catch (IllegalArgumentException expected) { }
    }
}
