package dev.ruraam.apkarchy;

/** Validates a VirtIO DebAI image slot before exposing it to the Wayland presenter. */
final class DebaiSlotLayout {
    static final class Frame {
        final long slotId;
        final long guestPhysicalAddress;
        final long size;
        final int width;
        final int height;
        final int stride;
        final long fileOffset;
        final long poolEnd;

        Frame(long slotId, long guestPhysicalAddress, long size, int width, int height,
              int stride, long fileOffset, long poolEnd) {
            this.slotId = slotId;
            this.guestPhysicalAddress = guestPhysicalAddress;
            this.size = size;
            this.width = width;
            this.height = height;
            this.stride = stride;
            this.fileOffset = fileOffset;
            this.poolEnd = poolEnd;
        }
    }

    private DebaiSlotLayout() {}

    static Frame validate(long slotId, long guestPhysicalAddress, long size,
                          boolean contiguous, long flags, long regionGuestPhysicalStart,
                          long regionLength, long regionFileOffset) {
        if (slotId < 0 || slotId >= 64) throw new IllegalArgumentException("Slot ID outside UAPI limit");
        if (!contiguous) throw new IllegalArgumentException("Non-contiguous slot is unsupported");
        if (guestPhysicalAddress < 0 || size <= 0) throw new IllegalArgumentException("Invalid slot range");

        int width = (int) (flags & 0xffffL);
        int height = (int) ((flags >>> 16) & 0xffffL);
        if (width <= 0 || height <= 0 || size % height != 0) {
            throw new IllegalArgumentException("Slot has invalid image geometry");
        }
        long strideLong = size / height;
        long minimumStride = (long) width * 4L;
        if ((strideLong & 3L) != 0 || strideLong < minimumStride
                || strideLong > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Slot stride is invalid");
        }

        if (!DebaiMemoryLayout.containsRange(regionGuestPhysicalStart, regionLength,
                guestPhysicalAddress, size)) {
            throw new IllegalArgumentException("Slot lies outside mapped guest memory");
        }
        long fileOffset = DebaiMemoryLayout.checkedAdd(regionFileOffset,
                guestPhysicalAddress - regionGuestPhysicalStart, "slot file offset");
        long poolEnd = DebaiMemoryLayout.checkedAdd(fileOffset, size, "Wayland shm pool end");
        // wl_shm.create_pool and wl_shm_pool.create_buffer use signed 32-bit sizes/offsets
        // in the current JNI bridge. Refuse values that cannot be represented safely.
        if (fileOffset > Integer.MAX_VALUE || poolEnd > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Slot exceeds the 32-bit Wayland shm pool range");
        }
        return new Frame(slotId, guestPhysicalAddress, size, width, height,
                (int) strideLong, fileOffset, poolEnd);
    }
}
