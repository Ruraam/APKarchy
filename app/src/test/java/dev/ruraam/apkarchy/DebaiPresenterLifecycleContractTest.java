package dev.ruraam.apkarchy;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

import static org.junit.Assert.*;

/**
 * Source-level guards for the asynchronous Presenter lifecycle contract.
 * These are source-level guards only. They do not replace deterministic
 * blocked-native-post tests or runtime qualification.
 */
public final class DebaiPresenterLifecycleContractTest {
    private static String source(String path) throws Exception {
        return new String(Files.readAllBytes(Paths.get(path)), StandardCharsets.UTF_8);
    }

    @Test public void closeAsyncNeverWaitsForPresentationWorker() throws Exception {
        String presenter = source("src/main/java/dev/ruraam/apkarchy/DebaiSurfacePresenter.java");
        int close = presenter.indexOf("void closeAsync(Runnable completion, String dropReason)");
        int closeEnd = presenter.indexOf("@Override public void close()", close);
        String block = presenter.substring(close, closeEnd);
        assertTrue(close >= 0);
        assertTrue(block.contains("presentationThread.interrupt()"));
        assertTrue("shutdown reason must be attached to queued-frame drops",
                presenter.contains("reason=\" + closeDropReason"));
        assertFalse("closeAsync must not join the native presentation worker",
                block.contains("presentationThread.join()"));
        assertTrue("nativeDestroy must precede completion notification",
                presenter.indexOf("nativeDestroy(nativeHandle)")
                        < presenter.indexOf("for (Runnable callback : callbacks)"));
    }

    @Test public void generationAndPresenterIdentityAreAllocatedSeparately() throws Exception {
        String coordinator = source("src/main/java/dev/ruraam/apkarchy/PresenterLifecycleCoordinator.java");
        assertTrue(coordinator.contains("candidateGeneration = publishedGeneration + 1"));
        assertTrue(coordinator.contains("presenterId = ++presenterSequence"));
        assertTrue(coordinator.contains("publishedGeneration = candidateGeneration"));
        assertTrue(coordinator.contains("APKARCHY_PRESENTER_CREATED presenter_id="));
        assertTrue(coordinator.contains("APKARCHY_PRESENTER_CREATE_ABANDONED presenter_id="));
    }

    @Test public void serviceDelegatesLifecycleWithoutFileIoUnderTransitionMonitor() throws Exception {
        String service = source("src/main/java/dev/ruraam/apkarchy/UmlService.java");
        assertTrue(service.contains("presenterLifecycle.request(surface, width, height"));
        assertTrue(service.contains("presenterLifecycle.snapshot()"));
        assertTrue(service.contains("presenterLifecycle.shutdown()"));
        assertFalse(service.contains("synchronized (presentationLock)"));
        assertFalse(service.contains("appendLogLine(logFile(), \"APKARCHY_PRESENTER"));
        assertTrue(service.contains("presentationLogWriter.execute"));
        assertTrue(service.contains("this::logPresentation, presentationLogWriter::shutdown"));
    }

    @Test public void creatingRequestCanBeSupersededAndServiceStopIsTerminal() throws Exception {
        String coordinator = source("src/main/java/dev/ruraam/apkarchy/PresenterLifecycleCoordinator.java");
        assertTrue(coordinator.contains("pending = surface == null ? null"));
        assertTrue(coordinator.contains("pending.id == request.id"));
        assertTrue(coordinator.contains("reason=stale-or-service-stopped"));
        assertTrue(coordinator.contains("stopped = true"));
        assertTrue(coordinator.contains("pending = null"));
        assertTrue(coordinator.contains("if (!stopped"));
    }


    @Test public void guestStopPausesFramesWithoutRetiringPresenter() throws Exception {
        String presenter = source("src/main/java/dev/ruraam/apkarchy/DebaiSurfacePresenter.java");
        String service = source("src/main/java/dev/ruraam/apkarchy/UmlService.java");
        assertTrue(presenter.contains("void pauseGuestFrames()"));
        assertTrue(presenter.contains("void resumeGuestFrames()"));
        assertTrue(presenter.contains("!guestFramesEnabled"));
        assertTrue(presenter.contains("reason=uml-guest-stopped"));
        assertTrue(service.contains("snapshot.presenter.pauseGuestFrames()"));
        assertTrue(service.contains("presenterSnapshot.presenter.resumeGuestFrames()"));
        assertTrue("guest transport teardown must not terminally stop the Presenter lifecycle",
                service.substring(service.indexOf("private void closeDebaiTransport()"),
                        service.indexOf("private static long mirrorDebaiAgentLog"))
                        .contains("presenterLifecycle.shutdown()") == false);
        assertTrue("service destruction remains terminal",
                service.substring(service.indexOf("public void onDestroy()"))
                        .contains("presenterLifecycle.shutdown()"));
    }

    @Test public void activityMarshalsCallbacksToUiAndRejectsLateActivityCallbacks() throws Exception {
        String activity = source("src/main/java/dev/ruraam/apkarchy/MainActivity.java");
        assertTrue(activity.contains("handler.post(() ->"));
        assertTrue(activity.contains("isFinishing() || isDestroyed()"));
        assertTrue(activity.contains("requestId != presentationRequestId"));
        assertTrue(activity.contains("umlService != service"));
    }

    @Test public void p4MetricsObserveBridgeLeaseOwnershipAndRemainOptional() throws Exception {
        String bridge = source("src/main/java/dev/ruraam/apkarchy/DebaiMemoryBridge.java");
        String metrics = source("src/main/java/dev/ruraam/apkarchy/P4MetricsCollector.java");
        assertTrue(bridge.contains("metrics.guestSlotAcquired(frameSequence)"));
        assertTrue(bridge.contains("metrics.guestSlotReleased(frameSequence, releasedSuccessfully)"));
        assertTrue(bridge.contains("metrics.bridgeSlotReceived(frameSequence)"));
        assertTrue(metrics.contains("static P4MetricsCollector disabled()"));
        assertTrue(metrics.contains("terminal_missing="));
        assertTrue(metrics.contains("terminal_duplicates="));
        assertTrue(metrics.contains("MAX_TERMINAL_FRAMES = 4096"));
    }

    @Test public void p4BridgeDispositionIsCountedAtExclusivePresenterOrNoSurfaceBranch() throws Exception {
        String bridge = source("src/main/java/dev/ruraam/apkarchy/DebaiMemoryBridge.java");
        String service = source("src/main/java/dev/ruraam/apkarchy/UmlService.java");
        String metrics = source("src/main/java/dev/ruraam/apkarchy/P4MetricsCollector.java");
        assertFalse("bridge listener delivery is not proof of Presenter receipt",
                bridge.contains("metrics.bridgePresenterReceived(frameSequence)"));
        int presenterCount = service.indexOf("p4Metrics.bridgePresenterReceived(frame.frameSequence)");
        int presenterCall = service.indexOf("presenter.present(frame, generation)");
        int noSurface = service.indexOf("p4Metrics.bridgeReleasedWithoutSurface(frame.frameSequence)");
        assertTrue(presenterCount >= 0 && presenterCall > presenterCount);
        assertTrue(noSurface >= 0 && noSurface < presenterCount);
        assertTrue(metrics.contains("bridgeValidated.sum() - bridgePresenterReceived.sum() - bridgeReleasedWithoutSurface.sum()"));
        assertFalse(metrics.contains("Math.max(0L, bridgeValidated.sum()"));
    }

    @Test public void p4PresenterSeparatesCopyFailureAndPostedFallback() throws Exception {
        String presenter = source("src/main/java/dev/ruraam/apkarchy/DebaiSurfacePresenter.java");
        assertTrue(presenter.contains("APKARCHY_PRESENT_COPY_FAILED"));
        assertTrue(presenter.contains("APKARCHY_PRESENT_FALLBACK_POSTED"));
        assertTrue(presenter.contains("reason=staging-pool-exhausted"));
        assertTrue(presenter.contains("metrics.presentedFallback(frame.sequence, frame.generation, presentDurationNanos)"));
        assertFalse(presenter.contains("metrics.postFailed(frame.sequence);"));
    }

    @Test public void p4PresenterUsesTheTestedThreeAllocationBudgetAndDrainLedger() throws Exception {
        String presenter = source("src/main/java/dev/ruraam/apkarchy/DebaiSurfacePresenter.java");
        String budget = source("src/main/java/dev/ruraam/apkarchy/P4StagingPoolAccounting.java");
        assertTrue(presenter.contains("new ArrayBlockingQueue<>(STAGING_BUFFERS)"));
        assertTrue(presenter.contains("stagingBudget.tryAllocate()"));
        assertTrue(presenter.contains("stagingBudget.replaceIdle()"));
        assertTrue(presenter.contains("stagingBudget.allocated()"));
        assertTrue(presenter.contains("outstandingStagedFrames.incrementAndGet()"));
        assertTrue(presenter.contains("outstandingStagedFrames.decrementAndGet()"));
        assertTrue(presenter.contains("boolean isDrained()"));
        assertTrue(budget.contains("static final int MAX_BUFFERS = 3"));
    }

    @Test public void p4ProbeUsesThreeRotatingBuffersAndSequencePatterns() throws Exception {
        String probe = source("../scripts/wayland-probe.c");
        assertTrue(probe.contains("#define PROBE_BUFFERS 3u"));
        assertTrue(probe.contains("fill_pattern(pixels, frame)"));
        assertTrue(probe.contains("APKARCHY_P4_PROBE_FRAME seq="));
        assertTrue(probe.contains("buffer_ids[slot]"));
        assertTrue(probe.contains("wait_frame_events(fd, buffer_ids, callback_ids"));
    }

}
