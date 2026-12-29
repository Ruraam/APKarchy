#define _GNU_SOURCE
#include <errno.h>
#include <fcntl.h>
#include <poll.h>
#include <signal.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>
#include <time.h>
#include <unistd.h>
#include <wayland-client.h>
#include "xdg-shell-client-protocol.h"

#define BUFFER_COUNT 3u
#define MAX_FRAME_BYTES (64u * 1024u * 1024u)

static volatile sig_atomic_t stop_requested;
static void on_signal(int sig) { (void)sig; stop_requested = 1; }

struct generator;
struct frame_buffer {
    struct generator *owner;
    struct wl_buffer *proxy;
    uint32_t *pixels;
    int busy;
};
struct output_info {
    struct generator *owner;
    struct wl_output *proxy;
    char name[256];
    int width;
    int height;
};
struct generator {
    struct wl_display *display;
    struct wl_registry *registry;
    struct wl_compositor *compositor;
    struct wl_shm *shm;
    struct xdg_wm_base *wm_base;
    struct output_info outputs[16];
    unsigned output_count;
    struct output_info *output;
    struct wl_surface *surface;
    struct xdg_surface *xdg_surface;
    struct xdg_toplevel *toplevel;
    struct wl_shm_pool *pool;
    struct frame_buffer buffers[BUFFER_COUNT];
    void *mapping;
    size_t mapping_size;
    int fd;
    uint32_t width;
    uint32_t height;
    size_t frame_bytes;
    int configured;
    int failed;
    int xrgb_supported;
};

static int64_t monotonic_ns(void) {
    struct timespec value;
    if (clock_gettime(CLOCK_MONOTONIC, &value) != 0) return 0;
    return (int64_t)value.tv_sec * 1000000000LL + value.tv_nsec;
}

static void wm_ping(void *data, struct xdg_wm_base *wm_base, uint32_t serial) {
    (void)data;
    xdg_wm_base_pong(wm_base, serial);
}
static const struct xdg_wm_base_listener wm_listener = { .ping = wm_ping };

static void output_geometry(void *data, struct wl_output *output, int32_t x, int32_t y,
        int32_t physical_width, int32_t physical_height, int32_t subpixel,
        const char *make, const char *model, int32_t transform) {
    (void)data; (void)output; (void)x; (void)y; (void)physical_width;
    (void)physical_height; (void)subpixel; (void)make; (void)model; (void)transform;
}
static void output_mode(void *data, struct wl_output *output, uint32_t flags,
        int32_t width, int32_t height, int32_t refresh) {
    (void)output; (void)refresh;
    struct output_info *info = data;
    if (flags & WL_OUTPUT_MODE_CURRENT) {
        info->width = width;
        info->height = height;
    }
}
static void output_done(void *data, struct wl_output *output) { (void)data; (void)output; }
static void output_scale(void *data, struct wl_output *output, int32_t factor) {
    (void)data; (void)output; (void)factor;
}
static void output_name(void *data, struct wl_output *output, const char *name) {
    (void)output;
    struct output_info *info = data;
    snprintf(info->name, sizeof(info->name), "%s", name);
}
static void output_description(void *data, struct wl_output *output, const char *description) {
    (void)data; (void)output; (void)description;
}
static const struct wl_output_listener output_listener = {
    .geometry = output_geometry,
    .mode = output_mode,
    .done = output_done,
    .scale = output_scale,
    .name = output_name,
    .description = output_description
};

static void shm_format(void *data, struct wl_shm *shm, uint32_t format) {
    (void)shm;
    struct generator *g = data;
    if (format == WL_SHM_FORMAT_XRGB8888) g->xrgb_supported = 1;
}
static const struct wl_shm_listener shm_listener = { .format = shm_format };

static void registry_global(void *data, struct wl_registry *registry, uint32_t name,
        const char *interface, uint32_t version) {
    struct generator *g = data;
    if (!strcmp(interface, wl_compositor_interface.name) && !g->compositor) {
        uint32_t bind_version = version < 4 ? version : 4;
        g->compositor = wl_registry_bind(registry, name, &wl_compositor_interface, bind_version);
    } else if (!strcmp(interface, wl_shm_interface.name) && !g->shm) {
        g->shm = wl_registry_bind(registry, name, &wl_shm_interface, 1);
        wl_shm_add_listener(g->shm, &shm_listener, g);
    } else if (!strcmp(interface, xdg_wm_base_interface.name) && !g->wm_base) {
        g->wm_base = wl_registry_bind(registry, name, &xdg_wm_base_interface, 1);
        xdg_wm_base_add_listener(g->wm_base, &wm_listener, g);
    } else if (!strcmp(interface, wl_output_interface.name) && g->output_count < 16) {
        struct output_info *info = &g->outputs[g->output_count++];
        memset(info, 0, sizeof(*info));
        info->owner = g;
        uint32_t bind_version = version < 4 ? version : 4;
        info->proxy = wl_registry_bind(registry, name, &wl_output_interface, bind_version);
        wl_output_add_listener(info->proxy, &output_listener, info);
    }
}
static void registry_remove(void *data, struct wl_registry *registry, uint32_t name) {
    (void)data; (void)registry; (void)name;
}
static const struct wl_registry_listener registry_listener = {
    .global = registry_global,
    .global_remove = registry_remove
};

static void xdg_surface_configure(void *data, struct xdg_surface *surface, uint32_t serial) {
    struct generator *g = data;
    xdg_surface_ack_configure(surface, serial);
    g->configured = 1;
}
static const struct xdg_surface_listener xdg_surface_listener = {
    .configure = xdg_surface_configure
};

static void toplevel_configure(void *data, struct xdg_toplevel *toplevel,
        int32_t width, int32_t height, struct wl_array *states) {
    struct generator *g = data;
    (void)toplevel; (void)states;
    if (width > 0) g->width = (uint32_t)width;
    if (height > 0) g->height = (uint32_t)height;
}
static void toplevel_close(void *data, struct xdg_toplevel *toplevel) {
    (void)toplevel;
    struct generator *g = data;
    g->failed = 1;
}
static const struct xdg_toplevel_listener toplevel_listener = {
    .configure = toplevel_configure,
    .close = toplevel_close
};

static void buffer_release(void *data, struct wl_buffer *buffer) {
    (void)buffer;
    struct frame_buffer *slot = data;
    slot->busy = 0;
}
static const struct wl_buffer_listener buffer_listener = { .release = buffer_release };

static struct output_info *find_output(struct generator *g, const char *wanted) {
    if (wanted && wanted[0]) {
        for (unsigned i = 0; i < g->output_count; i++)
            if (!strcmp(g->outputs[i].name, wanted)) return &g->outputs[i];
        if (g->output_count == 1 && !g->outputs[0].name[0]) return &g->outputs[0];
        return NULL;
    }
    return g->output_count ? &g->outputs[0] : NULL;
}

static int create_shm_buffers(struct generator *g) {
    const char *runtime = getenv("XDG_RUNTIME_DIR");
    if (!runtime || runtime[0] != '/') runtime = "/tmp";
    char path[4096];
    int length = snprintf(path, sizeof(path), "%s/apkarchy-fps-damage-XXXXXX", runtime);
    if (length < 0 || (size_t)length >= sizeof(path)) { errno = ENAMETOOLONG; return -1; }
    g->fd = mkstemp(path);
    if (g->fd < 0) return -1;
    if (unlink(path) != 0) return -1;
    g->frame_bytes = (size_t)g->width * (size_t)g->height * 4u;
    if (!g->frame_bytes || g->frame_bytes > MAX_FRAME_BYTES ||
            g->frame_bytes > SIZE_MAX / BUFFER_COUNT ||
            g->frame_bytes * BUFFER_COUNT > (size_t)INT32_MAX) {
        errno = EOVERFLOW;
        return -1;
    }
    g->mapping_size = g->frame_bytes * BUFFER_COUNT;
    if (ftruncate(g->fd, (off_t)g->mapping_size) != 0) return -1;
    g->mapping = mmap(NULL, g->mapping_size, PROT_READ | PROT_WRITE, MAP_SHARED, g->fd, 0);
    if (g->mapping == MAP_FAILED) { g->mapping = NULL; return -1; }
    g->pool = wl_shm_create_pool(g->shm, g->fd, (int)g->mapping_size);
    if (!g->pool) return -1;
    for (unsigned i = 0; i < BUFFER_COUNT; i++) {
        struct frame_buffer *slot = &g->buffers[i];
        slot->owner = g;
        slot->pixels = (uint32_t *)((uint8_t *)g->mapping + g->frame_bytes * i);
        slot->proxy = wl_shm_pool_create_buffer(g->pool, (int)(g->frame_bytes * i),
                (int)g->width, (int)g->height, (int)(g->width * 4u), WL_SHM_FORMAT_XRGB8888);
        if (!slot->proxy) return -1;
        if (wl_buffer_add_listener(slot->proxy, &buffer_listener, slot) < 0)
            return -1;
    }
    if (wl_display_roundtrip(g->display) < 0) return -1;
    close(g->fd);
    g->fd = -1;
    return 0;
}

static int dispatch_until_configure(struct generator *g) {
    for (unsigned i = 0; i < 40 && !g->configured && !g->failed; i++) {
        if (wl_display_roundtrip(g->display) < 0) return -1;
    }
    return g->configured && !g->failed ? 0 : -1;
}

static int dispatch_events(struct generator *g, int timeout_ms) {
    while (wl_display_prepare_read(g->display) != 0) {
        if (wl_display_dispatch_pending(g->display) < 0) return -1;
    }
    int flush = wl_display_flush(g->display);
    short events = POLLIN;
    if (flush < 0 && errno == EAGAIN) events |= POLLOUT;
    else if (flush < 0) { wl_display_cancel_read(g->display); return -1; }
    struct pollfd fd = { .fd = wl_display_get_fd(g->display), .events = events };
    int result;
    do { result = poll(&fd, 1, timeout_ms); } while (result < 0 && errno == EINTR && !stop_requested);
    if (result < 0 && errno == EINTR && stop_requested) {
        wl_display_cancel_read(g->display);
        return 0;
    }
    if (result > 0 && (fd.revents & POLLIN)) {
        if (wl_display_read_events(g->display) < 0) return -1;
    } else {
        wl_display_cancel_read(g->display);
    }
    if (result > 0 && (fd.revents & POLLOUT)) {
        if (wl_display_flush(g->display) < 0 && errno != EAGAIN) return -1;
    }
    if (result < 0) return -1;
    if (fd.revents & (POLLERR | POLLHUP | POLLNVAL)) return -1;
    return wl_display_dispatch_pending(g->display) < 0 ? -1 : 0;
}

static int setup(struct generator *g, const char *socket_path, const char *output_name) {
    g->display = wl_display_connect(socket_path);
    if (!g->display) return -1;
    g->registry = wl_display_get_registry(g->display);
    if (!g->registry) return -1;
    wl_registry_add_listener(g->registry, &registry_listener, g);
    if (wl_display_roundtrip(g->display) < 0) return -1;
    /* wl_shm.format events are emitted after the bind, so they only
     * arrive on the following roundtrip. */
    if (wl_display_roundtrip(g->display) < 0) return -1;
    if (!g->compositor || !g->shm || !g->wm_base || !g->xrgb_supported) {
        fprintf(stderr, "APKARCHY_FPS_DAMAGE_MISSING compositor=%d shm=%d wm_base=%d xrgb8888=%d\n",
                !!g->compositor, !!g->shm, !!g->wm_base, !!g->xrgb_supported);
        errno = ENOTSUP;
        return -1;
    }
    g->output = find_output(g, output_name);
    if (!g->output || !g->output->proxy) { errno = ENODEV; return -1; }

    g->surface = wl_compositor_create_surface(g->compositor);
    if (!g->surface) return -1;
    g->xdg_surface = xdg_wm_base_get_xdg_surface(g->wm_base, g->surface);
    if (!g->xdg_surface) return -1;
    xdg_surface_add_listener(g->xdg_surface, &xdg_surface_listener, g);
    g->toplevel = xdg_surface_get_toplevel(g->xdg_surface);
    if (!g->toplevel) return -1;
    xdg_toplevel_add_listener(g->toplevel, &toplevel_listener, g);
    xdg_toplevel_set_title(g->toplevel, "APKarchy FPS damage measurement");
    xdg_toplevel_set_app_id(g->toplevel, "dev.ruraam.apkarchy.fps-measure");
    xdg_toplevel_set_fullscreen(g->toplevel, g->output->proxy);
    wl_surface_commit(g->surface);
    if (wl_display_roundtrip(g->display) < 0 || dispatch_until_configure(g) < 0) return -1;
    if (!g->width) g->width = (uint32_t)g->output->width;
    if (!g->height) g->height = (uint32_t)g->output->height;
    if (!g->width || !g->height || g->width > 8192u || g->height > 8192u) {
        errno = EINVAL;
        return -1;
    }
    return create_shm_buffers(g);
}

static struct frame_buffer *free_buffer(struct generator *g) {
    for (unsigned i = 0; i < BUFFER_COUNT; i++)
        if (!g->buffers[i].busy) return &g->buffers[i];
    return NULL;
}

static int run_measurement(struct generator *g, unsigned target_fps, unsigned duration_seconds) {
    const int64_t period = 1000000000LL / (int64_t)target_fps;
    uint64_t attempted = 0, committed = 0, missed = 0;
    int64_t started = monotonic_ns();
    int64_t next_frame = started;
    fprintf(stderr, "APKARCHY_FPS_DAMAGE_START output=%s width=%u height=%u format=XRGB8888"
            " surface=xdg-toplevel-fullscreen damage=full-output target_fps=%u duration_s=%u"
            " frame_bytes=%zu buffers=%u owner_uid=%lu\n",
            g->output->name[0] ? g->output->name : "selected-output",
            g->width, g->height, target_fps, duration_seconds, g->frame_bytes, BUFFER_COUNT,
            (unsigned long)geteuid());
    while (!stop_requested && !g->failed) {
        int64_t now = monotonic_ns();
        if (now - started >= (int64_t)duration_seconds * 1000000000LL) break;
        if (now >= next_frame) {
            uint64_t late_periods = (uint64_t)((now - next_frame) / period);
            attempted++;
            missed += late_periods;
            next_frame += (int64_t)(late_periods + 1u) * period;
            struct frame_buffer *slot = free_buffer(g);
            if (slot) {
                uint32_t color = (committed & 1u) ? 0x00ffffffu : 0x00000000u;
                size_t pixels = g->frame_bytes / sizeof(uint32_t);
                for (size_t i = 0; i < pixels; i++) slot->pixels[i] = color;
                slot->busy = 1;
                wl_surface_attach(g->surface, slot->proxy, 0, 0);
                wl_surface_damage(g->surface, 0, 0, (int32_t)g->width, (int32_t)g->height);
                wl_surface_commit(g->surface);
                if (wl_display_flush(g->display) < 0 && errno != EAGAIN) {
                    slot->busy = 0;
                    g->failed = 1;
                    break;
                }
                committed++;
            } else {
                missed++;
            }
        }
        now = monotonic_ns();
        int64_t remaining = next_frame - now;
        int timeout = remaining <= 0 ? 0 : (int)((remaining + 999999LL) / 1000000LL);
        if (timeout > 50) timeout = 50;
        if (dispatch_events(g, timeout) < 0) { g->failed = 1; break; }
    }
    int64_t elapsed = monotonic_ns() - started;
    if (elapsed < 1) elapsed = 1;
    double seconds = (double)elapsed / 1000000000.0;
    fprintf(stderr, "APKARCHY_FPS_DAMAGE_STOP reason=%s output=%s width=%u height=%u"
            " attempted_frames=%llu committed_frames=%llu missed_frames=%llu"
            " elapsed_s=%.3f attempted_fps=%.2f committed_fps=%.2f"
            " damage_rect=0,0,%u,%u\n",
            g->failed ? "error" : (stop_requested ? "signal" : "duration-complete"),
            g->output->name[0] ? g->output->name : "selected-output",
            g->width, g->height, (unsigned long long)attempted,
            (unsigned long long)committed, (unsigned long long)missed,
            seconds, (double)attempted / seconds, (double)committed / seconds,
            g->width, g->height);
    return g->failed ? -1 : 0;
}

static void cleanup(struct generator *g) {
    if (g->surface) {
        wl_surface_attach(g->surface, NULL, 0, 0);
        wl_surface_commit(g->surface);
        wl_display_flush(g->display);
        wl_display_roundtrip(g->display);
    }
    if (g->toplevel) xdg_toplevel_destroy(g->toplevel);
    if (g->xdg_surface) xdg_surface_destroy(g->xdg_surface);
    if (g->surface) wl_surface_destroy(g->surface);
    for (unsigned i = 0; i < BUFFER_COUNT; i++)
        if (g->buffers[i].proxy) wl_buffer_destroy(g->buffers[i].proxy);
    if (g->pool) wl_shm_pool_destroy(g->pool);
    if (g->wm_base) xdg_wm_base_destroy(g->wm_base);
    if (g->shm) wl_shm_destroy(g->shm);
    if (g->registry) wl_registry_destroy(g->registry);
    for (unsigned i = 0; i < g->output_count; i++)
        if (g->outputs[i].proxy) wl_output_destroy(g->outputs[i].proxy);
    if (g->compositor) wl_compositor_destroy(g->compositor);
    if (g->display) wl_display_disconnect(g->display);
    if (g->mapping) munmap(g->mapping, g->mapping_size);
    if (g->fd >= 0) close(g->fd);
}

int main(int argc, char **argv) {
    const char *socket_path = NULL;
    const char *output_name = NULL;
    unsigned target_fps = 60;
    unsigned duration_seconds = 60;
    for (int i = 1; i < argc; i++) {
        if (!strcmp(argv[i], "--wayland-socket") && i + 1 < argc) socket_path = argv[++i];
        else if (!strcmp(argv[i], "--output") && i + 1 < argc) output_name = argv[++i];
        else if (!strcmp(argv[i], "--fps") && i + 1 < argc) target_fps = (unsigned)strtoul(argv[++i], NULL, 10);
        else if (!strcmp(argv[i], "--duration") && i + 1 < argc) duration_seconds = (unsigned)strtoul(argv[++i], NULL, 10);
        else {
            fprintf(stderr, "usage: %s --wayland-socket PATH --output NAME --fps 60 --duration 60\n", argv[0]);
            return 2;
        }
    }
    if (!socket_path || !output_name || target_fps != 60 || duration_seconds != 60) return 2;
    signal(SIGTERM, on_signal);
    signal(SIGINT, on_signal);
    struct generator g;
    memset(&g, 0, sizeof(g));
    g.fd = -1;
    if (setup(&g, socket_path, output_name) < 0) {
        fprintf(stderr, "APKARCHY_FPS_DAMAGE_FAIL phase=setup errno=%d\n", errno);
        cleanup(&g);
        return 1;
    }
    int result = run_measurement(&g, target_fps, duration_seconds);
    cleanup(&g);
    return result == 0 ? 0 : 1;
}
