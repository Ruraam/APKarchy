package dev.ruraam.apkarchy;

import org.junit.Test;

import static org.junit.Assert.*;

public final class DebaiMemoryLayoutTest {
    private static final long PAGE = 16 * 1024L;

    @Test
    public void alignsMmapOffsetDownAndPreservesDelta() {
        DebaiMemoryLayout.MappingPlan plan =
                DebaiMemoryLayout.plan(0x400000L, 0x8000L, 0x12345L, PAGE);

        assertEquals(0x10000L, plan.alignedFileOffset);
        assertEquals(0x2345L, plan.mappingDelta);
        assertEquals(0xa345L, plan.mappingLength);
        assertEquals(0x480000L, plan.guestPhysicalEnd);
        assertEquals(0x1a345L, plan.fileEnd);
    }

    @Test
    public void keepsAlreadyAlignedFileOffset() {
        DebaiMemoryLayout.MappingPlan plan =
                DebaiMemoryLayout.plan(0L, PAGE, 3 * PAGE, PAGE);

        assertEquals(3 * PAGE, plan.alignedFileOffset);
        assertEquals(0L, plan.mappingDelta);
        assertEquals(PAGE, plan.mappingLength);
    }

    @Test
    public void translatesGuestAddressToBackingFileOffset() {
        DebaiMemoryLayout.MappingPlan plan =
                DebaiMemoryLayout.plan(0x100000L, 0x40000L, 0x8000L, PAGE);

        assertEquals(0x9800L, plan.fileOffsetFor(0x100800L, 0x100L));
        assertEquals(0x1800L, plan.mappedAddressOffsetFor(0x100800L, 0x100L));
    }

    @Test
    public void acceptsRangeEndingExactlyAtRegionBoundary() {
        assertTrue(DebaiMemoryLayout.containsRange(100, 50, 125, 25));
    }

    @Test
    public void rejectsRangeCrossingRegionBoundary() {
        assertFalse(DebaiMemoryLayout.containsRange(100, 50, 125, 26));
    }

    @Test
    public void rejectsRangeBeforeRegion() {
        assertFalse(DebaiMemoryLayout.containsRange(100, 50, 99, 1));
    }

    @Test
    public void rejectsZeroLengthRequest() {
        assertFalse(DebaiMemoryLayout.containsRange(100, 50, 100, 0));
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsGuestPhysicalOverflow() {
        DebaiMemoryLayout.plan(Long.MAX_VALUE - 3, 8, 0, PAGE);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsBackingFileOverflow() {
        DebaiMemoryLayout.plan(0, 8, Long.MAX_VALUE - 3, PAGE);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsMmapLengthOverflow() {
        DebaiMemoryLayout.plan(0, Long.MAX_VALUE, 1, PAGE);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsNegativePageSize() {
        DebaiMemoryLayout.plan(0, 1, 0, -PAGE);
    }

    @Test(expected = IllegalArgumentException.class)
    public void refusesAddressTranslationOutsideRegion() {
        DebaiMemoryLayout.plan(100, 10, 200, PAGE).fileOffsetFor(109, 2);
    }
}
