#include <jni.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>
#include <errno.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>

#define MAX_DIMENSION 16384
#define MAX_FRAME_BYTES (64u * 1024u * 1024u)

typedef struct {
    ANativeWindow *window;
    int width;
    int height;
} DebaiPresenter;

/* Clear a locked buffer when its actual pixel layout is known. */
static int clear_opaque_black(ANativeWindow_Buffer *buffer) {
    if (buffer == NULL || buffer->bits == NULL || buffer->width <= 0
            || buffer->height <= 0 || buffer->stride < buffer->width) return -EINVAL;
    uint8_t *base = (uint8_t *) buffer->bits;
    if (buffer->format == WINDOW_FORMAT_RGBA_8888
            || buffer->format == WINDOW_FORMAT_RGBX_8888) {
        for (int y = 0; y < buffer->height; y++) {
            uint8_t *row = base + (size_t) y * (size_t) buffer->stride * 4u;
            for (int x = 0; x < buffer->stride; x++) {
                row[(size_t) x * 4u + 0u] = 0;
                row[(size_t) x * 4u + 1u] = 0;
                row[(size_t) x * 4u + 2u] = 0;
                row[(size_t) x * 4u + 3u] = 0xff;
            }
        }
        return 0;
    }
    if (buffer->format == WINDOW_FORMAT_RGB_565) {
        for (int y = 0; y < buffer->height; y++) {
            memset(base + (size_t) y * (size_t) buffer->stride * 2u,
                    0, (size_t) buffer->stride * 2u);
        }
        return 0;
    }
    return -ENOTSUP;
}

JNIEXPORT jlong JNICALL
Java_dev_ruraam_apkarchy_DebaiSurfacePresenter_nativeCreate(
        JNIEnv *env, jclass clazz, jobject surface, jint width, jint height) {
    (void) clazz;
    if (surface == NULL || width <= 0 || height <= 0
            || width > MAX_DIMENSION || height > MAX_DIMENSION) return 0;
    ANativeWindow *window = ANativeWindow_fromSurface(env, surface);
    if (window == NULL) return 0;
    int status = ANativeWindow_setBuffersGeometry(window, width, height, WINDOW_FORMAT_RGBA_8888);
    if (status != 0) {
        ANativeWindow_release(window);
        return 0;
    }
    DebaiPresenter *presenter = calloc(1, sizeof(*presenter));
    if (presenter == NULL) {
        ANativeWindow_release(window);
        return 0;
    }
    presenter->window = window;
    presenter->width = width;
    presenter->height = height;
    return (jlong) (intptr_t) presenter;
}

JNIEXPORT jint JNICALL
Java_dev_ruraam_apkarchy_DebaiSurfacePresenter_nativeCopyFrame(
        JNIEnv *env, jclass clazz, jlong pixelsAddress, jbyteArray destination,
        jint width, jint height, jint sourceStride) {
    (void) clazz;
    const uint8_t *source = (const uint8_t *) (intptr_t) pixelsAddress;
    if (source == NULL || destination == NULL || width <= 0 || height <= 0
            || width > MAX_DIMENSION || height > MAX_DIMENSION
            || sourceStride < width * 4 || (sourceStride & 3) != 0
            || (uint64_t) sourceStride * (uint64_t) height > MAX_FRAME_BYTES) return -EINVAL;
    jsize required = (jsize) ((uint64_t) sourceStride * (uint64_t) height);
    if ((*env)->GetArrayLength(env, destination) < required) return -EINVAL;
    jbyte *target = (*env)->GetByteArrayElements(env, destination, NULL);
    if (target == NULL) return -ENOMEM;
    memcpy(target, source, (size_t) required);
    (*env)->ReleaseByteArrayElements(env, destination, target, 0);
    return 0;
}

JNIEXPORT jint JNICALL
Java_dev_ruraam_apkarchy_DebaiSurfacePresenter_nativePresent(
        JNIEnv *env, jclass clazz, jlong handle, jbyteArray pixels,
        jint width, jint height, jint sourceStride) {
    (void) clazz;
    DebaiPresenter *presenter = (DebaiPresenter *) (intptr_t) handle;
    if (presenter == NULL || presenter->window == NULL || pixels == NULL
            || width <= 0 || height <= 0 || width > MAX_DIMENSION || height > MAX_DIMENSION
            || sourceStride < width * 4 || (sourceStride & 3) != 0
            || (uint64_t) sourceStride * (uint64_t) height > MAX_FRAME_BYTES) return -EINVAL;
    jsize required = (jsize) ((uint64_t) sourceStride * (uint64_t) height);
    if ((*env)->GetArrayLength(env, pixels) < required) return -EINVAL;
    jbyte *sourceBytes = (*env)->GetByteArrayElements(env, pixels, NULL);
    if (sourceBytes == NULL) return -ENOMEM;

    ANativeWindow_Buffer buffer = {0};
    ARect dirty = {0, 0, presenter->width, presenter->height};
    int status = ANativeWindow_lock(presenter->window, &buffer, &dirty);
    if (status != 0) {
        (*env)->ReleaseByteArrayElements(env, pixels, sourceBytes, JNI_ABORT);
        return status;
    }

    int result = 0;
    if (buffer.bits == NULL || buffer.width <= 0 || buffer.height <= 0
            || buffer.width < presenter->width || buffer.height < presenter->height
            || buffer.stride < buffer.width || buffer.format != WINDOW_FORMAT_RGBA_8888) {
        /*
         * ANativeWindow has no cancel-unlock operation: after a successful lock,
         * unlockAndPost is required. If the returned layout is writable and known,
         * replace it with opaque black. If bits/layout are unavailable or unknown,
         * no safe pixel write is possible; unlockAndPost is still mandatory and
         * the prior/undefined buffer contents may be posted. Return an error either way.
         */
        result = clear_opaque_black(&buffer) == 0 ? -10001 : -EINVAL;
    } else {
        uint8_t *dst = (uint8_t *) buffer.bits;
        for (int y = 0; y < buffer.height; y++) {
            uint8_t *row = dst + (size_t) y * (size_t) buffer.stride * 4u;
            for (int x = 0; x < buffer.stride; x++) {
                row[(size_t) x * 4u + 0u] = 0;
                row[(size_t) x * 4u + 1u] = 0;
                row[(size_t) x * 4u + 2u] = 0;
                row[(size_t) x * 4u + 3u] = 0xff;
            }
        }

        /* Centered letterbox: uniform scale, no crop, opaque black bars. */
        double sx = (double) presenter->width / (double) width;
        double sy = (double) presenter->height / (double) height;
        double scale = sx < sy ? sx : sy;
        int targetWidth = (int) ((double) width * scale);
        int targetHeight = (int) ((double) height * scale);
        if (targetWidth < 1) targetWidth = 1;
        if (targetHeight < 1) targetHeight = 1;
        int left = (presenter->width - targetWidth) / 2;
        int top = (presenter->height - targetHeight) / 2;
        const uint8_t *src = (const uint8_t *) sourceBytes;
        for (int y = 0; y < targetHeight; y++) {
            int sourceY = (int) ((int64_t) y * height / targetHeight);
            const uint8_t *sourceRow = src + (size_t) sourceY * (size_t) sourceStride;
            uint8_t *destRow = dst + (size_t) (top + y) * (size_t) buffer.stride * 4u;
            for (int x = 0; x < targetWidth; x++) {
                int sourceX = (int) ((int64_t) x * width / targetWidth);
                const uint8_t *pixel = sourceRow + (size_t) sourceX * 4u;
                uint8_t *out = destRow + (size_t) (left + x) * 4u;
                /* Guest XRGB8888 bytes are B,G,R,X; Android RGBA bytes are R,G,B,A. */
                out[0] = pixel[2];
                out[1] = pixel[1];
                out[2] = pixel[0];
                out[3] = 0xff;
            }
        }
    }
    int postStatus = ANativeWindow_unlockAndPost(presenter->window);
    (*env)->ReleaseByteArrayElements(env, pixels, sourceBytes, JNI_ABORT);
    if (postStatus != 0) {
        if (result == -10001) return -10002; /* black fallback prepared, post failed */
        if (result == -EINVAL) return -10004; /* buffer unwritable, unlock/post failed */
        return postStatus;
    }
    if (result == -EINVAL) return -10003; /* unlock posted unchanged/undefined contents */
    return result;
}

JNIEXPORT void JNICALL
Java_dev_ruraam_apkarchy_DebaiSurfacePresenter_nativeDestroy(
        JNIEnv *env, jclass clazz, jlong handle) {
    (void) env;
    (void) clazz;
    DebaiPresenter *presenter = (DebaiPresenter *) (intptr_t) handle;
    if (presenter == NULL) return;
    if (presenter->window != NULL) ANativeWindow_release(presenter->window);
    free(presenter);
}
