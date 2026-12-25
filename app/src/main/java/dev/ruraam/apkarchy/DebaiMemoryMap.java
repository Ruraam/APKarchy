package dev.ruraam.apkarchy;

import android.os.ParcelFileDescriptor;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Owns mmap windows for DebAI guest-RAM descriptors.
 *
 * The listener transfers each ParcelFileDescriptor to this object. Replaced regions are retired,
 * but remain mapped and keep their descriptor open while any slot lease is using them.
 */
final class DebaiMemoryMap implements AutoCloseable {
    private final Object lock = new Object();
    private final List<Region> regions = new ArrayList<>();
    private boolean closed;

    static final class Lease implements AutoCloseable {
        private DebaiMemoryMap owner;
        private Region region;

        private Lease(DebaiMemoryMap owner, Region region) {
            this.owner = owner;
            this.region = region;
        }

        synchronized int fileDescriptor() {
            Region current = requireOpen();
            return current.descriptor.getFd();
        }

        synchronized ParcelFileDescriptor duplicateDescriptor() throws IOException {
            return ParcelFileDescriptor.dup(requireOpen().descriptor.getFileDescriptor());
        }

        synchronized long guestPhysicalStart() {
            return requireOpen().plan.guestPhysicalStart;
        }

        synchronized long regionLength() {
            return requireOpen().plan.length;
        }

        synchronized long regionFileOffset() {
            return requireOpen().plan.fileOffset;
        }

        /** Computes the pinned DebAI FNV-1a variant without creating a second mmap. */
        synchronized long fnv(long fileOffset, long length) throws IOException {
            Region current = requireOpen();
            if (fileOffset < current.plan.fileOffset || length <= 0
                    || fileOffset > current.plan.fileEnd
                    || length > current.plan.fileEnd - fileOffset) {
                throw new IOException("Hash range is outside the mapped backing-file region");
            }
            ParcelFileDescriptor duplicate = duplicateDescriptor();
            try {
                ByteBuffer buffer = ByteBuffer.allocateDirect(64 * 1024);
                long remaining = length;
                long position = fileOffset;
                long hash = DebaiFnv.OFFSET_BASIS; // Matches DebAI DirectImage.kt exactly.
                while (remaining > 0) {
                    buffer.clear();
                    buffer.limit((int) Math.min(buffer.capacity(), remaining));
                    int count = Os.pread(duplicate.getFileDescriptor(), buffer, position);
                    if (count <= 0) throw new IOException("Unexpected EOF while hashing DebAI slot");
                    buffer.flip();
                    while (buffer.hasRemaining()) {
                        hash = DebaiFnv.update(hash, buffer.get());
                    }
                    position = DebaiMemoryLayout.checkedAdd(position, count, "hash file position");
                    remaining -= count;
                }
                return hash;
            } catch (ErrnoException e) {
                throw new IOException("Cannot read DebAI slot for hash verification", e);
            } finally {
                duplicate.close();
            }
        }

        synchronized long fileOffsetFor(long guestPhysicalAddress, long size) {
            return requireOpen().plan.fileOffsetFor(guestPhysicalAddress, size);
        }

        synchronized long mappedAddressFor(long guestPhysicalAddress, long size) {
            Region current = requireOpen();
            long offset = current.plan.mappedAddressOffsetFor(guestPhysicalAddress, size);
            return DebaiMemoryLayout.checkedAdd(current.mappingBase, offset, "mapped address");
        }

        private Region requireOpen() {
            if (owner == null || region == null) {
                throw new IllegalStateException("DebAI memory lease is closed");
            }
            return region;
        }

        @Override public synchronized void close() {
            DebaiMemoryMap currentOwner = owner;
            Region currentRegion = region;
            owner = null;
            region = null;
            if (currentOwner != null && currentRegion != null) {
                currentOwner.release(currentRegion);
            }
        }
    }

    private static final class Region {
        final ParcelFileDescriptor descriptor;
        final DebaiMemoryLayout.MappingPlan plan;
        final long mappingBase;
        int leases;
        boolean retired;
        boolean unmapped;

        Region(ParcelFileDescriptor descriptor, DebaiMemoryLayout.MappingPlan plan,
               long mappingBase) {
            this.descriptor = descriptor;
            this.plan = plan;
            this.mappingBase = mappingBase;
        }
    }

    /**
     * Takes ownership of descriptor on every path. The file offset passed to mmap is rounded
     * down to the actual Android host page size; mappingDelta restores the original file offset.
     */
    void register(ParcelFileDescriptor descriptor, long guestPhysicalStart,
                  long length, long fileOffset) throws IOException {
        if (descriptor == null) throw new IllegalArgumentException("Memory descriptor is required");

        Region incoming = null;
        try {
            long pageSize = Os.sysconf(OsConstants._SC_PAGESIZE);
            DebaiMemoryLayout.MappingPlan plan =
                    DebaiMemoryLayout.plan(guestPhysicalStart, length, fileOffset, pageSize);
            long base = Os.mmap(0L, plan.mappingLength, OsConstants.PROT_READ,
                    OsConstants.MAP_SHARED, descriptor.getFileDescriptor(), plan.alignedFileOffset);
            incoming = new Region(descriptor, plan, base);
        } catch (ErrnoException | IllegalArgumentException e) {
            closeDescriptor(descriptor);
            throw new IOException("Cannot map DebAI guest memory region", e);
        }

        synchronized (lock) {
            if (closed) {
                retire(incoming);
                throw new IOException("DebAI memory map is closed");
            }

            // Validate against every other region before retiring a same-base mapping. A
            // rejected replacement must not destroy the currently valid mapping.
            for (Region existing : regions) {
                if (existing.plan.guestPhysicalStart == guestPhysicalStart) continue;
                if (rangesOverlap(existing.plan.guestPhysicalStart, existing.plan.length,
                        incoming.plan.guestPhysicalStart, incoming.plan.length)) {
                    retire(incoming);
                    throw new IOException("Overlapping DebAI guest physical memory regions");
                }
            }

            Iterator<Region> iterator = regions.iterator();
            while (iterator.hasNext()) {
                Region existing = iterator.next();
                if (existing.plan.guestPhysicalStart == guestPhysicalStart) {
                    iterator.remove();
                    retire(existing);
                }
            }
            regions.add(0, incoming);
        }
    }

    Lease acquire(long guestPhysicalAddress, long size) {
        synchronized (lock) {
            if (closed) return null;
            Region match = null;
            for (Region region : regions) {
                if (DebaiMemoryLayout.containsRange(region.plan.guestPhysicalStart,
                        region.plan.length, guestPhysicalAddress, size)) {
                    if (match != null) return null;
                    match = region;
                }
            }
            if (match == null || match.retired || match.unmapped) return null;
            match.leases++;
            return new Lease(this, match);
        }
    }

    private static boolean rangesOverlap(long firstStart, long firstLength,
                                         long secondStart, long secondLength) {
        long firstEnd = firstStart + firstLength;
        long secondEnd = secondStart + secondLength;
        return firstStart < secondEnd && secondStart < firstEnd;
    }

    private void release(Region region) {
        synchronized (lock) {
            if (region.leases <= 0) throw new IllegalStateException("Unbalanced DebAI memory lease");
            region.leases--;
            if (region.retired && region.leases == 0) closeRegion(region);
        }
    }

    private void retire(Region region) {
        region.retired = true;
        if (region.leases == 0) closeRegion(region);
    }

    private void closeRegion(Region region) {
        if (region.unmapped) return;
        region.unmapped = true;
        try {
            Os.munmap(region.mappingBase, region.plan.mappingLength);
        } catch (ErrnoException ignored) {
            // The descriptor is still closed; the mapping is no longer reachable by this owner.
        }
        closeDescriptor(region.descriptor);
    }

    private static void closeDescriptor(ParcelFileDescriptor descriptor) {
        try { descriptor.close(); } catch (IOException ignored) {}
    }

    @Override public void close() {
        synchronized (lock) {
            if (closed) return;
            closed = true;
            for (Region region : regions) retire(region);
            regions.clear();
        }
    }
}
