package dev.ruraam.apkarchy;

/**
 * Overflow-safe arithmetic for guest-physical-memory regions and file-backed mmap windows.
 *
 * This class is deliberately Android-independent so its boundary rules can be tested on the
 * host JVM. Mapping and descriptor ownership are handled by DebaiMemoryMap.
 */
final class DebaiMemoryLayout {
    static final class MappingPlan {
        final long guestPhysicalStart;
        final long length;
        final long fileOffset;
        final long alignedFileOffset;
        final long mappingDelta;
        final long mappingLength;
        final long guestPhysicalEnd;
        final long fileEnd;

        private MappingPlan(long guestPhysicalStart, long length, long fileOffset,
                            long alignedFileOffset, long mappingDelta, long mappingLength,
                            long guestPhysicalEnd, long fileEnd) {
            this.guestPhysicalStart = guestPhysicalStart;
            this.length = length;
            this.fileOffset = fileOffset;
            this.alignedFileOffset = alignedFileOffset;
            this.mappingDelta = mappingDelta;
            this.mappingLength = mappingLength;
            this.guestPhysicalEnd = guestPhysicalEnd;
            this.fileEnd = fileEnd;
        }

        long fileOffsetFor(long guestPhysicalAddress, long size) {
            if (!containsRange(guestPhysicalStart, length, guestPhysicalAddress, size)) {
                throw new IllegalArgumentException("Guest range is outside the mapped region");
            }
            return checkedAdd(fileOffset, guestPhysicalAddress - guestPhysicalStart,
                    "file offset");
        }

        long mappedAddressOffsetFor(long guestPhysicalAddress, long size) {
            if (!containsRange(guestPhysicalStart, length, guestPhysicalAddress, size)) {
                throw new IllegalArgumentException("Guest range is outside the mapped region");
            }
            return checkedAdd(mappingDelta, guestPhysicalAddress - guestPhysicalStart,
                    "mapped address offset");
        }
    }

    private DebaiMemoryLayout() {}

    static MappingPlan plan(long guestPhysicalStart, long length, long fileOffset, long pageSize) {
        if (guestPhysicalStart < 0 || length <= 0 || fileOffset < 0) {
            throw new IllegalArgumentException("Invalid guest memory region");
        }
        if (pageSize <= 0) {
            throw new IllegalArgumentException("Invalid host page size");
        }

        long guestPhysicalEnd = checkedAdd(guestPhysicalStart, length, "guest physical range");
        long fileEnd = checkedAdd(fileOffset, length, "backing file range");
        long alignedFileOffset = fileOffset - (fileOffset % pageSize);
        long mappingDelta = fileOffset - alignedFileOffset;
        long mappingLength = checkedAdd(mappingDelta, length, "mmap length");

        return new MappingPlan(guestPhysicalStart, length, fileOffset, alignedFileOffset,
                mappingDelta, mappingLength, guestPhysicalEnd, fileEnd);
    }

    static boolean containsRange(long regionStart, long regionLength,
                                 long requestStart, long requestLength) {
        if (regionStart < 0 || regionLength <= 0 || requestStart < 0 || requestLength <= 0) {
            return false;
        }
        if (requestStart < regionStart) return false;
        long relative = requestStart - regionStart;
        return relative < regionLength && requestLength <= regionLength - relative;
    }

    static long checkedAdd(long left, long right, String what) {
        if (left < 0 || right < 0 || left > Long.MAX_VALUE - right) {
            throw new IllegalArgumentException(what + " overflows or is negative");
        }
        return left + right;
    }
}
