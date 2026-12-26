package dev.ruraam.apkarchy;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

import static org.junit.Assert.*;

/**
 * Source-level guards for the asynchronous Presenter lifecycle contract.
 * Deterministic blocked-native-post behavior is exercised by the dedicated
 * lifecycle test seam before any runtime qualification; these assertions
 * prevent accidental reintroduction of synchronous UI teardown meanwhile.
 */
public final class DebaiPresenterLifecycleContractTest {
    private static String source(String path) throws Exception {
        return new String(Files.readAllBytes(Paths.get(path)), StandardCharsets.UTF_8);
    }

    @Test public void closeAsyncNeverWaitsForPresentationWorker() throws Exception {
        String presenter = source("src/main/java/dev/ruraam/apkarchy/DebaiSurfacePresenter.java");
        int close = presenter.indexOf("void closeAsync(Runnable completion)");
        int closeEnd = presenter.indexOf("@Override public void close()", close);
        String block = presenter.substring(close, closeEnd);
        assertTrue(close >= 0);
        assertTrue(block.contains("presentationThread.interrupt()"));
        assertFalse("closeAsync must not join the native presentation worker",
                block.contains("presentationThread.join()"));
        assertTrue("nativeDestroy must precede completion notification",
                presenter.indexOf("nativeDestroy(nativeHandle)")
                        < presenter.indexOf("for (Runnable callback : callbacks)"));
    }

    @Test public void generationIsPublishedOnlyAfterSuccessfulCreation() throws Exception {
        String service = source("src/main/java/dev/ruraam/apkarchy/UmlService.java");
        int create = service.indexOf("private void createRequestedPresenter()");
        int publish = service.indexOf("publishedGeneration = ++surfaceGeneration", create);
        int callback = service.indexOf("request.listener.onPresentationReady", publish);
        assertTrue(create >= 0);
        assertTrue("generation must be assigned at publication, not request time",
                publish > create);
        assertTrue("Activity callback must follow publication", callback > publish);
        assertTrue(service.contains("created.closeAsync(() -> onPresenterDestroyed"));
    }

    @Test public void creatingRequestCanBeSupersededAndServiceStopIsTerminal() throws Exception {
        String service = source("src/main/java/dev/ruraam/apkarchy/UmlService.java");
        assertTrue(service.contains("pendingPresentationRequest = surface == null ? null"));
        assertTrue(service.contains("pendingPresentationRequest.id == request.id"));
        assertTrue(service.contains("reason=stale-or-service-destroyed"));
        assertTrue(service.contains("presentationServiceDestroyed = true"));
        assertTrue(service.contains("pendingPresentationRequest = null"));
        assertTrue(service.contains("if (presentationServiceDestroyed)"));
    }

    @Test public void activityMarshalsCallbacksToUiAndRejectsLateActivityCallbacks() throws Exception {
        String activity = source("src/main/java/dev/ruraam/apkarchy/MainActivity.java");
        assertTrue(activity.contains("handler.post(() ->"));
        assertTrue(activity.contains("isFinishing() || isDestroyed()"));
        assertTrue(activity.contains("requestId != presentationRequestId"));
        assertTrue(activity.contains("umlService != service"));
    }
}
