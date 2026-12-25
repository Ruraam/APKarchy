package dev.ruraam.apkarchy;

import android.view.Surface;
import java.io.IOException;

/**
 * Synchronous one-copy presenter for a validated DebAI XRGB8888 frame.
 * The guest-memory lease and slot are released only after ANativeWindow_unlockAndPost returns.
 * This interim component is not zero-copy and is not yet wired into UmlService.
 */
final class DebaiSurfacePresenter implements AutoCloseable {
    static { System.loadLibrary("debaipresenter"); }

    private long nativeHandle;

    DebaiSurfacePresenter(Surface surface, int width, int height) {
        if (surface == null || !surface.isValid()) {
            throw new IllegalArgumentException("A valid Android Surface is required");
        }
        if (width <= 0 || height <= 0 || width > 16384 || height > 16384) {
            throw new IllegalArgumentException("Unsupported DebAI Surface dimensions");
        }
        nativeHandle = nativeCreate(surface, width, height);
        if (nativeHandle == 0) {
            throw new IllegalStateException("Could not create the DebAI Android Surface presenter");
        }
    }

    /** Consumes frame ownership; the slot is returned even if Surface presentation fails. */
    synchronized void present(DebaiMemoryBridge.Frame frame) throws IOException {
        if (frame == null) throw new IllegalArgumentException("DebAI frame is required");
        try {
            if (nativeHandle == 0) throw new IllegalStateException("Surface presenter is closed");
            DebaiSlotLayout.Frame layout = frame.layout;
            DebaiSurfaceLayout.validate(layout.width, layout.height, layout.stride, layout.size);
            int status = nativePresent(nativeHandle, frame.mappedAddress(),
                    layout.width, layout.height, layout.stride);
            if (status != 0) throw new IOException("ANativeWindow presentation failed: " + status);
        } finally {
            frame.close();
        }
    }

    @Override public synchronized void close() {
        long handle = nativeHandle;
        nativeHandle = 0;
        if (handle != 0) nativeDestroy(handle);
    }

    private static native long nativeCreate(Surface surface, int width, int height);
    private static native int nativePresent(long handle, long pixelsAddress,
                                            int width, int height, int sourceStride);
    private static native void nativeDestroy(long handle);
}
