package dev.ruraam.apkarchy;

import android.os.ParcelFileDescriptor;
import android.system.ErrnoException;
import android.system.Os;
import android.system.StructStat;
import android.util.Log;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Joins the vhost control stream to guest-RAM mappings and validated image slots.
 *
 * A delivered Frame owns a memory lease. Its consumer must close it only after the
 * synchronous read/copy is complete; closing also returns the slot to the guest agent.
 */
final class DebaiMemoryBridge implements DebaiVhostBackend.Listener, AutoCloseable {
    interface SlotReleaser {
        void release(long slotId, long frameSequence);
    }

    interface FrameListener {
        /** Ownership transfers to the listener. It must close the frame after synchronous consumption. */
        void onFrame(Frame frame);
        void onRejected(long slotId, long frameSequence, String reason);
        void onFailure(String reason);
    }

    static final class Frame implements AutoCloseable {
        final DebaiSlotLayout.Frame layout;
        final long frameSequence;
        private final DebaiMemoryMap.Lease lease;
        private final SlotReleaser releaser;
        private final AtomicBoolean released = new AtomicBoolean();

        private final P4MetricsCollector metrics;
        private final Runnable onClosed;

        private Frame(DebaiSlotLayout.Frame layout, long frameSequence,
                      DebaiMemoryMap.Lease lease, SlotReleaser releaser,
                      P4MetricsCollector metrics, Runnable onClosed) {
            this.layout = layout;
            this.frameSequence = frameSequence;
            this.lease = lease;
            this.releaser = releaser;
            this.metrics = metrics;
            this.onClosed = onClosed;
        }

        ParcelFileDescriptor duplicateDescriptor() throws IOException {
            if (released.get()) throw new IllegalStateException("DebAI frame is already released");
            return lease.duplicateDescriptor();
        }

        /** Address remains valid while this frame is owned and has not been closed. */
        synchronized long mappedAddress() {
            if (released.get()) throw new IllegalStateException("DebAI frame is already released");
            return lease.mappedAddressFor(layout.guestPhysicalAddress, layout.size);
        }

        @Override public synchronized void close() {
            if (!released.compareAndSet(false, true)) return;
            RuntimeException releaseFailure = null;
            boolean releasedSuccessfully = false;
            try {
                releaser.release(layout.slotId, frameSequence);
                releasedSuccessfully = true;
            } catch (RuntimeException e) {
                releaseFailure = e;
            } finally {
                try { lease.close(); }
                finally {
                    metrics.guestSlotReleased(frameSequence, releasedSuccessfully);
                    onClosed.run();
                }
            }
            if (releaseFailure != null) {
                throw new IllegalStateException("DebAI slot release failed; slot remains unavailable", releaseFailure);
            }
        }
    }

    private final DebaiMemoryMap memory = new DebaiMemoryMap();
    private final ExecutorService slots = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "apkarchy-debai-slots");
        thread.setDaemon(true);
        return thread;
    });
    private final SlotReleaser releaser;
    private final FrameListener listener;
    private final P4MetricsCollector metrics;
    private final AtomicBoolean closed = new AtomicBoolean();
    private final java.util.concurrent.atomic.AtomicInteger inFlightSlots = new java.util.concurrent.atomic.AtomicInteger();

    DebaiMemoryBridge(SlotReleaser releaser, FrameListener listener) {
        this(releaser, listener, P4MetricsCollector.disabled());
    }

    DebaiMemoryBridge(SlotReleaser releaser, FrameListener listener, P4MetricsCollector metrics) {
        if (releaser == null || listener == null || metrics == null) {
            throw new IllegalArgumentException("Slot releaser and frame listener are required");
        }
        this.releaser = releaser;
        this.listener = listener;
        this.metrics = metrics;
    }

    @Override public void onMemoryRegion(ParcelFileDescriptor descriptor, long gpa,
                                         long length, long fileOffset, long expectedDev,
                                         long expectedIno, long expectedSize) {
        if (closed.get()) {
            closeQuietly(descriptor);
            return;
        }
        try {
            boolean expectedIdentity = expectedDev >= 0 && expectedIno >= 0 && expectedSize > 0;
            boolean m1Region = expectedIdentity && expectedSize == 8_294_400L;
            if (expectedIdentity) {
                StructStat stat = Os.fstat(descriptor.getFileDescriptor());
                String identityTag = m1Region
                        ? "APKARCHY_M1_MEMORY_REGION_IDENTITY"
                        : "APKARCHY_MEMORY_REGION_IDENTITY";
                boolean rangeMatches = length > 0 && expectedSize >= length
                        && fileOffset >= 0 && fileOffset <= expectedSize - length;
                if (m1Region) {
                    rangeMatches = rangeMatches && length == expectedSize && fileOffset == 0;
                }
                boolean identityMatches = rangeMatches
                        && stat.st_dev == expectedDev && stat.st_ino == expectedIno
                        && stat.st_size == expectedSize;
                if (!identityMatches) {
                    Log.e("APKarchy-M1", identityTag + "=BLOCKED gpa=0x" + Long.toHexString(gpa)
                            + " length=" + length + " offset=" + fileOffset
                            + " actual_dev=" + stat.st_dev + " actual_ino=" + stat.st_ino
                            + " actual_size=" + stat.st_size + " expected_dev=" + expectedDev
                            + " expected_ino=" + expectedIno + " expected_size=" + expectedSize);
                    closeQuietly(descriptor);
                    onFailure("DebAI memory fd identity mismatch at GPA 0x" + Long.toHexString(gpa));
                    return;
                }
                Log.i("APKarchy-M1", identityTag + "=PASS"
                        + " gpa=0x" + Long.toHexString(gpa)
                        + " length=" + length + " fileOffset=" + fileOffset
                        + " dev=" + stat.st_dev + " ino=" + stat.st_ino + " fdSize=" + stat.st_size
                        + " expected_dev=" + expectedDev + " expected_ino=" + expectedIno
                        + " expected_size=" + expectedSize);
            }
            memory.register(descriptor, gpa, length, fileOffset);
            if (m1Region) {
                Log.i("APKarchy-M1", "APKARCHY_M1_SCM_RIGHTS_RECEIVED=PASS context=app-uid"
                        + " gpa=0x" + Long.toHexString(gpa)
                        + " length=" + length + " fileOffset=" + fileOffset
                        + " expected_dev=" + expectedDev + " expected_ino=" + expectedIno
                        + " expected_size=" + expectedSize
                        + " note=automated_in_app_no_manual_probe");
            }
        } catch (IOException e) {
            onFailure("Cannot register DebAI guest RAM: " + e.getMessage());
        } catch (ErrnoException e) {
            onFailure("Cannot stat DebAI memory fd: " + e.getMessage());
        }
    }

    @Override public void onSlot(long id, long gpa, long size, boolean contiguous,
                                 long hash, long flags, long frameSequence) {
        metrics.bridgeSlotReceived(frameSequence);
        if (closed.get()) {
            metrics.bridgeInvalid(frameSequence);
            releaseQuietly(id, frameSequence);
            return;
        }
        DebaiMemoryMap.Lease lease = memory.acquire(gpa, size);
        if (lease == null) {
            metrics.bridgeInvalid(frameSequence);
            reject(id, frameSequence, "slot is outside a unique registered guest-RAM region", false);
            return;
        }
        metrics.guestSlotAcquired(frameSequence);
        inFlightSlots.incrementAndGet();
        try {
            slots.execute(() -> processSlot(id, gpa, size, contiguous, hash, flags, frameSequence, lease));
        } catch (RejectedExecutionException e) {
            lease.close();
            metrics.bridgeInvalid(frameSequence);
            reject(id, frameSequence, "slot processor is shutting down", true);
        }
    }

    private void processSlot(long id, long gpa, long size, boolean contiguous,
                             long expectedHash, long flags, long frameSequence,
                             DebaiMemoryMap.Lease lease) {
        if (closed.get()) {
            lease.close();
            metrics.bridgeInvalid(frameSequence);
            releaseTracked(id, frameSequence);
            return;
        }
        Frame frame = null;
        try {
            DebaiSlotLayout.Frame layout = DebaiSlotLayout.validate(id, gpa, size, contiguous,
                    flags, lease.guestPhysicalStart(), lease.regionLength(),
                    lease.regionFileOffset());
            long actualHash = lease.fnv(layout.fileOffset, size);
            if (actualHash != expectedHash) {
                throw new IOException("FNV mismatch expected=0x"
                        + Long.toHexString(expectedHash) + " actual=0x"
                        + Long.toHexString(actualHash));
            }
            frame = new Frame(layout, frameSequence, lease, releaser, metrics,
                    () -> inFlightSlots.decrementAndGet());
            metrics.bridgeValidated(frameSequence);
            if (closed.get()) {
                metrics.bridgeReleasedWithoutSurface(frameSequence);
                frame.close();
                return;
            }
            listener.onFrame(frame);
            frame = null; // ownership transferred to the presenter
        } catch (Exception e) {
            if (frame != null) {
                metrics.dropped(frameSequence, "presenter-closed");
                frame.close();
            } else {
                lease.close();
                metrics.bridgeInvalid(frameSequence);
                reject(id, frameSequence, e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(), true);
            }
        }
    }

    private void reject(long id, long frameSequence, String reason, boolean acquired) {
        try {
            listener.onRejected(id, frameSequence, reason);
        } finally {
            if (acquired) releaseTracked(id, frameSequence);
            else releaseQuietly(id, frameSequence);
        }
    }

    private void releaseTracked(long id, long frameSequence) {
        boolean success = false;
        try { releaser.release(id, frameSequence); success = true; }
        catch (RuntimeException e) {
            listener.onFailure("Cannot return rejected DebAI slot " + id
                    + " sequence " + frameSequence + ": " + e.getMessage());
        } finally {
            metrics.guestSlotReleased(frameSequence, success);
            inFlightSlots.decrementAndGet();
        }
    }

    int inFlightSlots() { return inFlightSlots.get(); }

    private void releaseQuietly(long id, long frameSequence) {
        try {
            releaser.release(id, frameSequence);
        } catch (RuntimeException e) {
            listener.onFailure("Cannot return rejected DebAI slot " + id
                    + " sequence " + frameSequence + ": " + e.getMessage());
        }
    }

    private static void closeQuietly(ParcelFileDescriptor descriptor) {
        if (descriptor == null) return;
        try { descriptor.close(); } catch (IOException ignored) {}
    }

    @Override public void onFailure(String reason) {
        if (closed.compareAndSet(false, true)) {
            slots.shutdown();
            memory.close();
            listener.onFailure(reason);
        }
    }

    @Override public void close() {
        if (!closed.compareAndSet(false, true)) return;
        slots.shutdown();
        memory.close();
    }
}
