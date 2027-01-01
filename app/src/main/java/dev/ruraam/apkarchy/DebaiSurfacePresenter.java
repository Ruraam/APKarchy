package dev.ruraam.apkarchy;

import android.view.Surface;

import java.io.IOException;
import java.util.ArrayList;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.List;

/**
 * Service-owned bounded presenter. Guest memory is copied synchronously into a
 * bounded staging pool; the guest lease is returned before asynchronous Surface posting.
 */
final class DebaiSurfacePresenter implements AutoCloseable, PresenterLifecycleCoordinator.Presenter {
    interface Logger { void log(String line); }

    private static final int STAGING_BUFFERS = 3;
    private static final int PENDING_FRAMES = 2;
    static volatile long lastSubmittedSeq = -1L;
    static volatile long lastSubmittedGeneration = -1L;
    static volatile long lastSubmittedUptimeMs = -1L;
    static volatile long submittedCount = 0L;
    static volatile long firstSubmittedUptimeMs = -1L;

    static { System.loadLibrary("debaipresenter"); }

    private final long nativeHandle;
    private final Logger logger;
    private final P4MetricsCollector metrics;
    private final long presenterGeneration;
    private final Object presentationLock = new Object();
    private final ArrayBlockingQueue<byte[]> pool = new ArrayBlockingQueue<>(STAGING_BUFFERS);
    private final ArrayBlockingQueue<StagedFrame> pending = new ArrayBlockingQueue<>(PENDING_FRAMES);
    private final Object poolLock = new Object();
    private final Object queueLock = new Object();
    private volatile boolean closed;
    private volatile boolean guestFramesEnabled = true;
    private volatile String closeDropReason = "presenter-closed";
    private final P4StagingPoolAccounting stagingBudget = new P4StagingPoolAccounting();
    private final Thread presentationThread;
    private final Object closeCallbackLock = new Object();
    private final List<Runnable> closeCallbacks = new ArrayList<>();
    private boolean destroyComplete;
    private final AtomicInteger outstandingStagedFrames = new AtomicInteger();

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

    DebaiSurfacePresenter(Surface surface, int width, int height, long generation, Logger logger) {
        this(surface, width, height, generation, logger, P4MetricsCollector.disabled());
    }

    DebaiSurfacePresenter(Surface surface, int width, int height, long generation, Logger logger,
                         P4MetricsCollector metrics) {
        if (surface == null || !surface.isValid()) {
            throw new IllegalArgumentException("A valid Android Surface is required");
        }
        if (width <= 0 || height <= 0 || width > 16384 || height > 16384) {
            throw new IllegalArgumentException("Unsupported DebAI Surface dimensions");
        }
        this.logger = logger;
        this.metrics = metrics;
        this.presenterGeneration = generation;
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
        boolean rejectedBeforeCopy = false;
        long copyStartedNanos = 0L;
        try {
            if (closed || generation != presenterGeneration) {
                String reason = closed ? closeDropReason : "presenter-invalidated";
                metrics.dropped(frame.frameSequence, reason);
                log("APKARCHY_PRESENT_DROPPED seq=" + frame.frameSequence
                        + " generation=" + generation + " reason=" + reason);
                rejectedBeforeCopy = true;
                return;
            }
            if (!guestFramesEnabled) {
                metrics.dropped(frame.frameSequence, "uml-guest-stopped");
                log("APKARCHY_PRESENT_DROPPED seq=" + frame.frameSequence
                        + " generation=" + generation + " reason=uml-guest-stopped");
                rejectedBeforeCopy = true;
                return;
            }
            try {
                DebaiSurfaceLayout.validate(layout.width, layout.height, layout.stride, layout.size);
            } catch (RuntimeException invalid) {
                metrics.dropped(frame.frameSequence, "invalid-frame");
                log("APKARCHY_PRESENT_DROPPED seq=" + frame.frameSequence
                        + " generation=" + generation + " reason=invalid-frame");
                rejectedBeforeCopy = true;
                return;
            }
            staging = acquire((int) layout.size);
            if (staging == null) {
                metrics.dropped(frame.frameSequence, "staging-pool-exhausted");
                log("APKARCHY_PRESENT_DROPPED seq=" + frame.frameSequence
                        + " generation=" + generation + " reason=staging-pool-exhausted");
                rejectedBeforeCopy = true;
                return;
            }
            log("APKARCHY_PRESENT_COPY_BEGIN seq=" + frame.frameSequence
                    + " generation=" + generation + " bytes=" + layout.size);
            copyStartedNanos = System.nanoTime();
            int status = nativeCopyFrame(frame.mappedAddress(), staging,
                    layout.width, layout.height, layout.stride);
            if (status != 0) throw new IOException("Guest-to-staging copy failed: " + status);
            copied = true;
            metrics.copied(frame.frameSequence, generation, System.nanoTime() - copyStartedNanos);
            log("APKARCHY_PRESENT_COPIED seq=" + frame.frameSequence
                    + " generation=" + generation + " bytes=" + layout.size);
        } catch (Exception e) {
            if (!rejectedBeforeCopy) {
                metrics.copyFailed(frame.frameSequence, generation,
                        copyStartedNanos == 0L ? 0L : System.nanoTime() - copyStartedNanos);
                log("APKARCHY_PRESENT_COPY_FAILED seq=" + frame.frameSequence
                        + " generation=" + generation + " error=" + e.getMessage());
            }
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
        synchronized (queueLock) {
            if (closed || !guestFramesEnabled || generation != presenterGeneration) {
                metrics.dropped(frame.frameSequence, closed ? closeDropReason
                        : (!guestFramesEnabled ? "uml-guest-stopped" : "presenter-invalidated"));
                recycle(staging);
                String reason = closed ? closeDropReason
                        : (!guestFramesEnabled ? "uml-guest-stopped" : "presenter-invalidated");
                log("APKARCHY_PRESENT_DROPPED seq=" + frame.frameSequence
                        + " generation=" + generation + " reason=" + reason);
                return;
            }
            if (!pending.offer(next)) {
                StagedFrame stale = pending.poll();
                if (stale != null) {
                    outstandingStagedFrames.decrementAndGet();
                    metrics.dropped(stale.sequence, "latest-frame-wins");
                    recycle(stale.pixels);
                    log("APKARCHY_PRESENT_DROPPED seq=" + stale.sequence
                            + " generation=" + stale.generation + " reason=latest-frame-wins");
                }
                if (!pending.offer(next)) {
                    metrics.dropped(frame.frameSequence, "queue-full");
                    recycle(staging);
                    log("APKARCHY_PRESENT_DROPPED seq=" + frame.frameSequence
                            + " generation=" + generation + " reason=queue-full");
                } else {
                    outstandingStagedFrames.incrementAndGet();
                }
            } else {
                outstandingStagedFrames.incrementAndGet();
            }
        }
    }

    /**
     * Reuses oversized buffers across dimension changes. At most three arrays may
     * exist across the free pool, pending queue, and active copy/post operation.
     * If all three are in flight, the incoming frame is dropped rather than
     * allocating a fourth array.
     */
    private byte[] acquire(int required) {
        synchronized (poolLock) {
            if (closed) return null;
            ArrayList<byte[]> undersized = new ArrayList<>();
            byte[] candidate;
            while ((candidate = pool.poll()) != null) {
                if (candidate.length >= required) {
                    metrics.stagingReused();
                    for (byte[] spare : undersized) {
                        if (!pool.offer(spare)) {
                            stagingBudget.discard();
                            metrics.stagingDiscarded();
                        }
                    }
                    return candidate;
                }
                undersized.add(candidate);
            }

            // Restore mismatched buffers before deciding whether to allocate/evict.
            for (byte[] spare : undersized) {
                if (!pool.offer(spare)) {
                            stagingBudget.discard();
                            metrics.stagingDiscarded();
                        }
            }
            if (stagingBudget.tryAllocate()) {
                metrics.stagingAllocated();
                return new byte[required];
            }

            // All three allocations exist; replace one idle undersized buffer.
            candidate = pool.poll();
            if (candidate != null) {
                // Allocation count stays constant: one idle array is replaced.
                stagingBudget.replaceIdle();
                metrics.stagingDiscarded();
                metrics.stagingAllocated();
                return new byte[required];
            }
            return null;
        }
    }

    private void recycle(byte[] pixels) {
        if (pixels == null) return;
        synchronized (poolLock) {
            if (closed) return;
            if (!pool.offer(pixels)) {
                metrics.stagingDiscarded();
                // Defensive accounting: never retain more than the fixed pool size.
                stagingBudget.discard();
                log("APKARCHY_PRESENT_POOL_ACCOUNTING_ERROR");
            } else {
                metrics.stagingRecycled();
            }
        }
    }

    private void runPresentation() {
        try {
            while (!closed) {
                StagedFrame frame;
                try {
                    frame = pending.poll(250, TimeUnit.MILLISECONDS);
                } catch (InterruptedException e) {
                    if (closed) break;
                    continue;
                }
                if (frame == null) continue;
                try {
                    int status;
                    long presentDurationNanos;
                    synchronized (presentationLock) {
                        if (closed || !guestFramesEnabled || frame.generation != presenterGeneration) {
                            String reason = closed ? closeDropReason
                                    : (!guestFramesEnabled ? "uml-guest-stopped"
                                    : "presenter-invalidated-before-post");
                            metrics.dropped(frame.sequence, reason);
                            log("APKARCHY_PRESENT_DROPPED seq=" + frame.sequence
                                    + " generation=" + frame.generation + " reason=" + reason);
                            continue;
                        }
                        long presentStartedNanos = System.nanoTime();
                        status = nativePresent(nativeHandle, frame.pixels,
                                frame.width, frame.height, frame.stride);
                        presentDurationNanos = System.nanoTime() - presentStartedNanos;
                    }
                    if (status == 0) {
                        metrics.presentedClean(frame.sequence, frame.generation, presentDurationNanos);
                        long nowMs = android.os.SystemClock.uptimeMillis();
                        lastSubmittedSeq = frame.sequence;
                        lastSubmittedGeneration = frame.generation;
                        lastSubmittedUptimeMs = nowMs;
                        submittedCount++;
                        if (firstSubmittedUptimeMs < 0) firstSubmittedUptimeMs = nowMs;
                        long elapsed = nowMs - firstSubmittedUptimeMs;
                        log("APKARCHY_PRESENT_POSTED seq=" + frame.sequence
                                + " generation=" + frame.generation
                                + " evidence=ANativeWindow_unlockAndPost");
                        log("APKARCHY_GUEST_FRAME_SUBMITTED_ONLY seq=" + frame.sequence
                                + " generation=" + frame.generation
                                + " evidence=ANativeWindow_unlockAndPost"
                                + " display_confirmation=unavailable_no_display_fence_callback"
                                + " not_claimed=frame_displayed_on_screen"
                                + " submitted_count=" + submittedCount
                                + " elapsed_since_first_ms=" + elapsed);
                    } else if (status == -10001) {
                        metrics.presentedFallback(frame.sequence, frame.generation, presentDurationNanos);
                        log("APKARCHY_PRESENT_FALLBACK_POSTED seq=" + frame.sequence
                                + " generation=" + frame.generation
                                + " status=invalid-buffer fallback=opaque-black-posted");
                    } else if (status == -10002) {
                        metrics.postFailed(frame.sequence, frame.generation, presentDurationNanos);
                        log("APKARCHY_PRESENT_POST_FAILED seq=" + frame.sequence
                                + " generation=" + frame.generation
                                + " status=invalid-buffer fallback=opaque-black-unlock-failed");
                    } else if (status == -10003) {
                        metrics.presentedFallback(frame.sequence, frame.generation, presentDurationNanos);
                        log("APKARCHY_PRESENT_FALLBACK_POSTED seq=" + frame.sequence
                                + " generation=" + frame.generation
                                + " status=invalid-buffer fallback=unwritable-buffer-posted"
                                + " contents=previous-or-undefined");
                    } else if (status == -10004) {
                        metrics.postFailed(frame.sequence, frame.generation, presentDurationNanos);
                        log("APKARCHY_PRESENT_POST_FAILED seq=" + frame.sequence
                                + " generation=" + frame.generation
                                + " status=invalid-buffer fallback=unwritable-buffer-unlock-failed"
                                + " contents=previous-or-undefined");
                    } else {
                        metrics.postFailed(frame.sequence, frame.generation, presentDurationNanos);
                        log("APKARCHY_PRESENT_POST_FAILED seq=" + frame.sequence
                                + " generation=" + frame.generation + " status=" + status
                                + " fallback=post-not-confirmed");
                    }
                } finally {
                    recycle(frame.pixels);
                    outstandingStagedFrames.decrementAndGet();
                }
            }
        } finally {
            StagedFrame frame;
            while ((frame = pending.poll()) != null) {
                outstandingStagedFrames.decrementAndGet();
                metrics.dropped(frame.sequence, closeDropReason);
                log("APKARCHY_PRESENT_DROPPED seq=" + frame.sequence
                        + " generation=" + frame.generation + " reason=" + closeDropReason);
                recycle(frame.pixels);
            }
            try {
                nativeDestroy(nativeHandle);
            } finally {
                List<Runnable> callbacks;
                synchronized (closeCallbackLock) {
                    destroyComplete = true;
                    callbacks = new ArrayList<>(closeCallbacks);
                    closeCallbacks.clear();
                }
                log("APKARCHY_PRESENTER_DESTROYED generation=" + presenterGeneration);
                for (Runnable callback : callbacks) {
                    try { callback.run(); } catch (RuntimeException e) {
                        log("APKARCHY_PRESENTER_CLOSE_CALLBACK_FAILED error=" + e);
                    }
                }
            }
        }
    }

    /**
     * Stops guest-frame presentation without retiring the Surface Presenter.
     * Acquiring presentationLock waits for any already-entered native post to
     * finish; queued and polled-but-not-posted frames are then rejected.
     */
    void pauseGuestFrames() {
        synchronized (presentationLock) {
            guestFramesEnabled = false;
        }
        synchronized (queueLock) {
            StagedFrame frame;
            while ((frame = pending.poll()) != null) {
                outstandingStagedFrames.decrementAndGet();
                metrics.dropped(frame.sequence, "uml-guest-stopped");
                log("APKARCHY_PRESENT_DROPPED seq=" + frame.sequence
                        + " generation=" + frame.generation + " reason=uml-guest-stopped");
                recycle(frame.pixels);
            }
        }
        log("APKARCHY_PRESENTER_GUEST_PAUSED generation=" + presenterGeneration);
    }

    /** Re-enables the same Presenter for a subsequent UML guest session. */
    void resumeGuestFrames() {
        synchronized (presentationLock) {
            if (!closed) guestFramesEnabled = true;
        }
        log("APKARCHY_PRESENTER_GUEST_RESUMED generation=" + presenterGeneration
                + " enabled=" + (!closed && guestFramesEnabled));
    }

    boolean isDrained() {
        return outstandingStagedFrames.get() == 0 && pending.isEmpty();
    }

    void beginP4Campaign(String campaignId, long guestSessionEpoch) {
        synchronized (poolLock) {
            metrics.beginCampaign(campaignId, guestSessionEpoch);
            metrics.stagingBaseline(stagingBudget.allocated());
        }
    }

    private void log(String line) {
        if (logger != null) logger.log(line);
    }

    /**
     * Invalidates immediately and returns without waiting for nativePresent().
     * Completion is reported only after the presentation worker has executed
     * nativeDestroy(). The callback may run on the presentation thread.
     */
    @Override public void closeAsync(Runnable completion, String dropReason) {
        boolean initiate = false;
        boolean completeNow = false;
        synchronized (closeCallbackLock) {
            if (destroyComplete) {
                completeNow = true;
            } else {
                if (completion != null) closeCallbacks.add(completion);
                if (!closed) {
                    closeDropReason = (dropReason == null || dropReason.isEmpty())
                            ? "presenter-closed" : dropReason;
                    closed = true;
                    initiate = true;
                }
            }
        }
        if (completeNow) {
            if (completion != null) completion.run();
            return;
        }
        if (!initiate) return;
        synchronized (queueLock) {
            StagedFrame frame;
            while ((frame = pending.poll()) != null) {
                outstandingStagedFrames.decrementAndGet();
                metrics.dropped(frame.sequence, closeDropReason);
                log("APKARCHY_PRESENT_DROPPED seq=" + frame.sequence
                        + " generation=" + frame.generation + " reason=" + closeDropReason);
                recycle(frame.pixels);
            }
        }
        synchronized (poolLock) {
            pool.clear();
            for (int i = 0; i < stagingBudget.allocated(); i++) metrics.stagingDiscarded();
            stagingBudget.clear();
        }
        presentationThread.interrupt();
    }

    @Override public void close() {
        closeAsync(null, "presenter-closed");
    }

    private static native long nativeCreate(Surface surface, int width, int height);
    private static native int nativeCopyFrame(long pixelsAddress, byte[] destination,
                                              int width, int height, int sourceStride);
    private static native int nativePresent(long handle, byte[] pixels,
                                            int width, int height, int sourceStride);
    private static native void nativeDestroy(long handle);
}
