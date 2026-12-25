package dev.ruraam.apkarchy;

import org.junit.Test;
import static org.junit.Assert.*;

public class DebaiSurfaceLayoutTest {
    @Test public void acceptsPaddedXrgbRows() {
        DebaiSurfaceLayout.validate(100, 50, 416, 20_800);
    }

    @Test public void rejectsStrideShorterThanPixels() {
        assertThrows(IllegalArgumentException.class,
                () -> DebaiSurfaceLayout.validate(100, 50, 396, 19_800));
    }

    @Test public void rejectsNonPixelAlignedStride() {
        assertThrows(IllegalArgumentException.class,
                () -> DebaiSurfaceLayout.validate(100, 50, 401, 20_050));
    }

    @Test public void rejectsMismatchedBufferLength() {
        assertThrows(IllegalArgumentException.class,
                () -> DebaiSurfaceLayout.validate(100, 50, 400, 19_999));
    }

    @Test public void rejectsFramesAboveSurfaceLimit() {
        assertThrows(IllegalArgumentException.class,
                () -> DebaiSurfaceLayout.validate(4097, 4096, 4097 * 4, (long) 4097 * 4 * 4096));
    }

    @Test public void rejectsDimensionsAboveProtocolLimit() {
        assertThrows(IllegalArgumentException.class,
                () -> DebaiSurfaceLayout.validate(16385, 1, 65540, 65540));
    }
}
