package dev.ruraam.apkarchy;

import org.junit.Test;

import static org.junit.Assert.*;

public final class DebaiSlotLayoutTest {
    private static final class FakeLease extends DebaiMemoryMap.Lease {
        FakeLease() { super(null, null); }
    }

    @Test
    public void decodesGeometryAndChecksWaylandPoolBounds() {
        // A 320x200 XRGB image with a 1280-byte stride.
        DebaiSlotLayout.Frame frame = DebaiSlotLayout.validate(
                3, 0x101000L, 256000L, true, (200L << 16) | 320L,
                new LayoutLease(0x4000L, 0x100000L, 0x100000L));

        assertEquals(320, frame.width);
        assertEquals(200, frame.height);
        assertEquals(1280, frame.stride);
        assertEquals(0x5000L, frame.fileOffset);
        assertEquals(0x43800L, frame.poolEnd);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsNonContiguousSlot() {
        DebaiSlotLayout.validate(0, 0x1000, 4096, false, (32L << 16) | 32L,
                new LayoutLease(0, 0, 0x10000));
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsZeroGeometry() {
        DebaiSlotLayout.validate(0, 0x1000, 4096, true, 0,
                new LayoutLease(0, 0, 0x10000));
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsStrideSmallerThanWidthTimesFour() {
        DebaiSlotLayout.validate(0, 0x1000, 2048, true, (32L << 16) | 32L,
                new LayoutLease(0, 0, 0x10000));
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsSlotOutsideMappedGuestRegion() {
        DebaiSlotLayout.validate(0, 0x1fff, 2, true, (1L << 16) | 1L,
                new LayoutLease(0, 0x1000, 0x1000));
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsWaylandPoolBeyondSignedIntRange() {
        DebaiSlotLayout.validate(0, 0x1000, 4096, true, (32L << 16) | 32L,
                new LayoutLease(0, 0, Integer.MAX_VALUE - 100L));
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsSlotIdOutsideUapiLimit() {
        DebaiSlotLayout.validate(64, 0x1000, 4096, true, (32L << 16) | 32L,
                new LayoutLease(0, 0, 0x10000));
    }

    private static final class LayoutLease extends DebaiMemoryMap.Lease {
        private final long gpa;
        private final long offset;
        private final long length;

        LayoutLease(long gpa, long offset, long length) {
            super(null, null);
            this.gpa = gpa;
            this.offset = offset;
            this.length = length;
        }

        @Override synchronized long fileOffsetFor(long address, long size) {
            if (!DebaiMemoryLayout.containsRange(gpa, length, address, size)) {
                throw new IllegalArgumentException("outside region");
            }
            return DebaiMemoryLayout.checkedAdd(offset, address - gpa, "file offset");
        }
    }
}
