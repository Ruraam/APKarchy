#include <jni.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>
#include <errno.h>
#include <stdint.h>
#include <stdlib.h>

#define MAX_DIMENSION 16384
#define MAX_FRAME_BYTES (64u * 1024u * 1024u)

typedef struct {
    ANativeWindow *window;
    int width;
    int height;
} DebaiPresenter;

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
Java_dev_ruraam_apkarchy_DebaiSurfacePresenter_nativePresent(
        JNIEnv *env, jclass clazz, jlong handle, jlong pixelsAddress,
        jint width, jint height, jint sourceStride) {
    (void) env;
    (void) clazz;
    DebaiPresenter *presenter = (DebaiPresenter *) (intptr_t) handle;
    const uint8_t *source = (const uint8_t *) (intptr_t) pixelsAddress;
    if (presenter == NULL || presenter->window == NULL || source == NULL
            || width != presenter->width || height != presenter->height
            || width <= 0 || height <= 0 || sourceStride < width * 4
            || (sourceStride & 3) != 0
            || (uint64_t) sourceStride * (uint64_t) height > MAX_FRAME_BYTES) return -EINVAL;

    ANativeWindow_Buffer buffer = {0};
    ARect dirty = {0, 0, width, height};
    int status = ANativeWindow_lock(presenter->window, &buffer, &dirty);
    if (status != 0) return status;

    int result = 0;
    if (buffer.bits == NULL || buffer.width < width || buffer.height < height
            || buffer.stride < width || buffer.format != WINDOW_FORMAT_RGBA_8888) {
        result = -EINVAL;
    } else {
        /* Guest XRGB8888 bytes B,G,R,X -> Android RGBA8888 bytes R,G,B,A. */
        for (int y = 0; y < height; y++) {
            const uint32_t *src = (const uint32_t *)
                    (source + (size_t) y * (size_t) sourceStride);
            uint32_t *dst = (uint32_t *) buffer.bits + (size_t) y * (size_t) buffer.stride;
            for (int x = 0; x < width; x++) {
                uint32_t pixel = src[x];
                dst[x] = 0xff000000u | (pixel & 0x0000ff00u)
                        | ((pixel & 0x00ff0000u) >> 16)
                        | ((pixel & 0x000000ffu) << 16);
            }
        }
    }
    int postStatus = ANativeWindow_unlockAndPost(presenter->window);
    return result != 0 ? result : postStatus;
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
