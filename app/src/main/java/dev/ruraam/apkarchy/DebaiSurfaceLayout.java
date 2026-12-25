package dev.ruraam.apkarchy;

/** Host-side constraints for copying one validated DebAI XRGB8888 frame to an Android Surface. */
final class DebaiSurfaceLayout {
    static final long MAX_FRAME_BYTES = 64L * 1024L * 1024L;

    private DebaiSurfaceLayout() {}

    static void validate(int width, int height, int stride, long size) {
        if (width <= 0 || height <= 0 || width > 16384 || height > 16384) {
            throw new IllegalArgumentException("Unsupported DebAI Surface dimensions");
        }
        long minimumStride = (long) width * 4L;
        if (stride <= 0 || (stride & 3) != 0 || stride < minimumStride) {
            throw new IllegalArgumentException("Invalid DebAI XRGB8888 stride");
        }
        long expected = (long) stride * height;
        if (expected > MAX_FRAME_BYTES || size != expected) {
            throw new IllegalArgumentException("DebAI frame size is outside the Surface presenter limit");
        }
    }
}
