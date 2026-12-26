package dev.ruraam.apkarchy;

import android.view.Surface;

import java.io.IOException;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Service-owned bounded presenter. Guest memory is copied synchronously into a
 * bounded staging pool; the guest lease is returned before asynchronous Surface posting.
 */
final class DebaiSurfacePresenter implements AutoCloseable {
    interface Logger { void log(String line); }

    private static final int STAGING_BUFFERS = 3;
    private static final int PENDING_FRAMES = 2;

    static { System.loadLibrary("debaipresenter"); }

    private final long nativeHandle;
    private final Logger logger;
    private final ArrayBlockingQueue<byte[]> pool = new ArrayBlockingQueue<>(STAGING_BUFFERS);
    private final ArrayBlockingQueue<StagedFrame> pending = new ArrayBlockingQueue<>(PENDING_FRAMES);
    private final AtomicBoolean closed = new AtomicBoolean();
    private final Thread presentationThread;

    private static final class StagedFrame {
        final byte[] pixels;
        final int width;
        final int height;
        final int stride;
        final long sequence;
        final long generation;

        StagedFrame(byte[] pixels, int width, int height, int stride,
                    long sequence, long generation) {
            this.pixels = pixels;
            this.width = width;
            this.height = height;
            this.stride = stride;
            this.sequence = sequence;
            this.generation = generation;
        }
    }

    DebaiSurfacePresenter(Surface surface, int width, int height, Logger logger) {
        if (surface == null || !surface.isValid()) {
            throw new IllegalArgumentException("A valid Android Surface is required");
        }
        if (width <= 0 || height <= 0 || width > 16384 || height > 16384) {
            throw new IllegalArgumentException("Unsupported DebAI Surface dimensions");
        }
        this.logger = logger;
        nativeHandle = nativeCreate(surface, width, height);
        if (nativeHandle == 0) {
            throw new IllegalStateException("Could not create the DebAI Android Surface presenter");
        }
        presentationThread = new Thread(this::runPresentation, "apkarchy-surface-present");
        presentationThread.setDaemon(true);
        presentationThread.start();
    }

    /** Copies while the frame lease is valid, then closes it before queueing any post. */
    void present(DebaiMemoryBridge.Frame frame, long generation) {
        if (frame == null) return;
        DebaiSlotLayout.Frame layout = frame.layout;
        byte[] staging = null;
        boolean copied = false;
        try {
            if (closed.get()) throw new IllegalStateException("Surface presenter is closed");
            DebaiSurfaceLayout.validate(layout.width, layout.height, layout.stride, layout.size);
            staging = acquire((int) layout.size);
            log("APKARCHY_PRESENT_COPY_BEGIN seq=" + frame.frameSequence
                    + " generation=" + generation + " bytes=" + layout.size);
            int status = nativeCopyFrame(frame.mappedAddress(), staging,
                    layout.width, layout.height, layout.stride);
            if (status != 0) throw new IOException("Guest-to-staging copy failed: " + status);
            copied = true;
            log("APKARCHY_PRESENT_COPIED seq=" + frame.frameSequence
                    + " generation=" + generation + " bytes=" + layout.size);
        } catch (Exception e) {
            log("APKARCHY_PRESENT_COPY_FAILED seq=" + frame.frameSequence
                    + " generation=" + generation + " error=" + e.getMessage());
        } finally {
            try {
                frame.close();
                log("APKARCHY_BUFFER_RELEASED seq=" + frame.frameSequence
                        + " generation=" + generation + " action=slot-return");
            } catch (RuntimeException e) {
                log("APKARCHY_BUFFER_RELEASE_FAILED seq=" + frame.frameSequence
                        + " generation=" + generation + " error=" + e.getMessage());
            }
        }

        if (!copied) {
            if (staging != null) recycle(staging);
            return;
        }
        StagedFrame next = new StagedFrame(staging, layout.width, layout.height,
                layout.stride, frame.frameSequence, generation);
        if (closed.get()) {
            recycle(staging);
            log("APKARCHY_PRESENT_DROPPED seq=" + frame.frameSequence
                    + " generation=" + generation + " reason=presenter-closed");
            return;
        }
        if (!pending.offer(next)) {
            StagedFrame stale = pending.poll();
            if (stale != null) {
                recycle(stale.pixels);
                log("APKARCHY_PRESENT_DROPPED seq=" + stale.sequence
                        + " generation=" + stale.generation + " reason=latest-frame-wins");
            }
            if (!pending.offer(next)) {
                recycle(staging);
                log("APKARCHY_PRESENT_DROPPED seq=" + frame.frameSequence
                        + " generation=" + generation + " reason=queue-full");
            }
        }
    }

    private byte[] acquire(int required) {
        byte[] candidate;
        while ((candidate = pool.poll()) != null) {
            if (candidate.length == required) return candidate;
        }
        return new byte[required];
    }

    private void recycle(byte[] pixels) {
        if (pixels != null && !closed.get()) pool.offer(pixels);
    }

    private void runPresentation() {
        try {
            while (!closed.get()) {
                StagedFrame frame;
                try {
                    frame = pending.poll(250, TimeUnit.MILLISECONDS);
                } catch (InterruptedException e) {
                    if (closed.get()) break;
                    continue;
                }
                if (frame == null) continue;
                try {
                    if (closed.get()) {
                        log("APKARCHY_PRESENT_DROPPED seq=" + frame.sequence
                                + " generation=" + frame.generation + " reason=presenter-closed");
                        continue;
                    }
                    int status = nativePresent(nativeHandle, frame.pixels,
                            frame.width, frame.height, frame.stride);
                    if (status == 0) {
                        log("APKARCHY_PRESENT_POSTED seq=" + frame.sequence
                                + " generation=" + frame.generation
                                + " evidence=ANativeWindow_unlockAndPost");
                    } else {
                        log("APKARCHY_PRESENT_POST_FAILED seq=" + frame.sequence
                                + " generation=" + frame.generation + " status=" + status);
                    }
                } finally {
                    recycle(frame.pixels);
                }
            }
        } finally {
            StagedFrame frame;
            while ((frame = pending.poll()) != null) {
                log("APKARCHY_PRESENT_DROPPED seq=" + frame.sequence
                        + " generation=" + frame.generation + " reason=presenter-closed");
                recycle(frame.pixels);
            }
            nativeDestroy(nativeHandle);
        }
    }

    private void log(String line) {
        if (logger != null) logger.log(line);
    }

    @Override public void close() {
        if (!closed.compareAndSet(false, true)) return;
        presentationThread.interrupt();
        pool.clear();
    }

    private static native long nativeCreate(Surface surface, int width, int height);
    private static native int nativeCopyFrame(long pixelsAddress, byte[] destination,
                                              int width, int height, int sourceStride);
    private static native int nativePresent(long handle, byte[] pixels,
                                            int width, int height, int sourceStride);
    private static native void nativeDestroy(long handle);
}
