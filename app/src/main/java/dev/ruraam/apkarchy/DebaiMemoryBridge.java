package dev.ruraam.apkarchy;

import android.os.ParcelFileDescriptor;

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

        private Frame(DebaiSlotLayout.Frame layout, long frameSequence,
                      DebaiMemoryMap.Lease lease, SlotReleaser releaser) {
            this.layout = layout;
            this.frameSequence = frameSequence;
            this.lease = lease;
            this.releaser = releaser;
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
            try {
                releaser.release(layout.slotId, frameSequence);
            } catch (RuntimeException e) {
                releaseFailure = e;
            } finally {
                lease.close();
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
    private final AtomicBoolean closed = new AtomicBoolean();

    DebaiMemoryBridge(SlotReleaser releaser, FrameListener listener) {
        if (releaser == null || listener == null) {
            throw new IllegalArgumentException("Slot releaser and frame listener are required");
        }
        this.releaser = releaser;
        this.listener = listener;
    }

    @Override public void onMemoryRegion(ParcelFileDescriptor descriptor, long gpa,
                                         long length, long fileOffset) {
        if (closed.get()) {
            closeQuietly(descriptor);
            return;
        }
        try {
            memory.register(descriptor, gpa, length, fileOffset);
        } catch (IOException e) {
            onFailure("Cannot register DebAI guest RAM: " + e.getMessage());
        }
    }

    @Override public void onSlot(long id, long gpa, long size, boolean contiguous,
                                 long hash, long flags, long frameSequence) {
        if (closed.get()) {
            releaseQuietly(id, frameSequence);
            return;
        }
        DebaiMemoryMap.Lease lease = memory.acquire(gpa, size);
        if (lease == null) {
            reject(id, frameSequence, "slot is outside a unique registered guest-RAM region");
            return;
        }
        try {
            slots.execute(() -> processSlot(id, gpa, size, contiguous, hash, flags, frameSequence, lease));
        } catch (RejectedExecutionException e) {
            lease.close();
            reject(id, frameSequence, "slot processor is shutting down");
        }
    }

    private void processSlot(long id, long gpa, long size, boolean contiguous,
                             long expectedHash, long flags, long frameSequence,
                             DebaiMemoryMap.Lease lease) {
        if (closed.get()) {
            lease.close();
            releaseQuietly(id, frameSequence);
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
            frame = new Frame(layout, frameSequence, lease, releaser);
            if (closed.get()) {
                frame.close();
                return;
            }
            listener.onFrame(frame);
            frame = null; // ownership transferred to the presenter
        } catch (Exception e) {
            if (frame != null) frame.close();
            else {
                lease.close();
                reject(id, frameSequence, e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            }
        }
    }

    private void reject(long id, long frameSequence, String reason) {
        try {
            listener.onRejected(id, frameSequence, reason);
        } finally {
            releaseQuietly(id, frameSequence);
        }
    }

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
