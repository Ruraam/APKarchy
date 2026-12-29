#define _GNU_SOURCE
#include <errno.h>
#include <fcntl.h>
#include <poll.h>
#include <signal.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/inotify.h>
#include <sys/wait.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <time.h>
#include <unistd.h>
#include <wayland-client.h>
#include "wlr-screencopy-client-protocol.h"

#define OUTPUT_BUFFER_COUNT 2
#define MAX_OUTPUTS 16
#define MAX_FRAME_BYTES (64u * 1024u * 1024u)
#define MAX_DIMENSION 8192u
/* 30 fps is a 33.3 ms presentation interval: half a 60 Hz display cadence.
 * Damage capture remains event-driven; this cap bounds host-facing copies. */
#define DEFAULT_FPS_CAP 30u
#define METRICS_INTERVAL_NS 5000000000LL

static volatile sig_atomic_t stop_signal;
static void on_signal(int sig) { (void)sig; stop_signal = 1; }

struct app;
struct output_slot {
    struct app *app;
    struct wl_output *proxy;
    char name[256];
};
struct present_slot {
    struct app *app;
    struct wl_buffer *buffer;
    uint8_t *pixels;
    int busy;
};
struct app {
    struct wl_display *capture_display;
    struct wl_registry *capture_registry;
    struct wl_shm *capture_shm;
    struct zwlr_screencopy_manager_v1 *screencopy;
    uint32_t manager_version;
    struct output_slot outputs[MAX_OUTPUTS];
    unsigned output_count;
    struct wl_output *output;
    char requested_output[256];

    struct wl_display *agent_display;
    struct wl_registry *agent_registry;
    struct wl_shm *agent_shm;
    struct wl_compositor *compositor;
    struct wl_surface *surface;

    struct wl_buffer *capture_buffer;
    void *capture_mapping;
    size_t capture_mapping_size;
    int capture_fd;
    int capture_released;
    uint32_t width, height, source_stride, source_format;
    size_t frame_bytes;
    struct zwlr_screencopy_frame_v1 *frame;
    int frame_buffer_seen, frame_buffer_complete, frame_ready, frame_failed, waiting_for_release;
    int first_capture;

    struct wl_shm_pool *agent_pool;
    void *agent_mapping;
    size_t agent_mapping_size;
    int agent_fd;
    struct present_slot present[OUTPUT_BUFFER_COUNT];
    uint8_t *latest;
    int latest_pending;
    uint64_t latest_sequence;
    uint64_t capture_count, present_count, drops, releases_total;
    uint64_t interval_capture, interval_present;
    uint64_t damage_events;
    unsigned fps_cap;
    int64_t next_present_ns;
    int inotify_fd;
    int stop_watch;
    char stop_file[512];
    char refresh_file[512];
    char measure_request_file[512];
    char measure_running_file[512];
    char generator_path[512];
    char last_refresh_id[128];
    char measure_id[128];
    char last_measurement_request_id[128];
    int refresh_requested;
    int measurement_requested;
    pid_t measurement_pid;
    unsigned measurement_cap;
    unsigned measurement_cap_max;
    int force_capture;
    pid_t hyprland_pid;
    int fatal;
};

static int64_t monotonic_ns(void) {
    struct timespec ts;
    if (clock_gettime(CLOCK_MONOTONIC, &ts) != 0) return 0;
    return (int64_t)ts.tv_sec * 1000000000LL + ts.tv_nsec;
}

static const char *shared_file_directory(int *runtime_dir_valid) {
    const char *runtime_dir = getenv("XDG_RUNTIME_DIR");
    struct stat st;
    *runtime_dir_valid = 0;
    if (runtime_dir && runtime_dir[0] == '/' && runtime_dir[1] != '\0' &&
            lstat(runtime_dir, &st) == 0 && S_ISDIR(st.st_mode) &&
            st.st_uid == geteuid() && (st.st_mode & 0777) == 0700 &&
            access(runtime_dir, W_OK | X_OK) == 0) {
        *runtime_dir_valid = 1;
        return runtime_dir;
    }
    return "/tmp";
}

static int create_shared_file(size_t bytes, int *fd_out, void **map_out) {
    int runtime_dir_valid = 0;
    const char *directory = shared_file_directory(&runtime_dir_valid);
    char path[4096];
    int length = snprintf(path, sizeof(path), "%s/apkarchy-frame-shm-XXXXXX", directory);
    if (length < 0 || (size_t)length >= sizeof(path)) {
        errno = 0;
        return -1;
    }
    int fd = mkstemp(path);
    if (fd < 0) return -1;
    fprintf(stderr, "APKARCHY_FRAME_STREAM_SHM_STORAGE directory=%s source=%s\n",
            directory, runtime_dir_valid ? "xdg-runtime-dir" : "tmp-fallback");
    if (unlink(path) != 0 || ftruncate(fd, (off_t)bytes) != 0) {
        int saved = errno; close(fd); errno = saved; return -1;
    }
    void *mapping = mmap(NULL, bytes, PROT_READ | PROT_WRITE, MAP_SHARED, fd, 0);
    if (mapping == MAP_FAILED) {
        int saved = errno; close(fd); errno = saved; return -1;
    }
    *fd_out = fd;
    *map_out = mapping;
    return 0;
}

static void output_geometry(void *data, struct wl_output *output, int32_t x, int32_t y,
                            int32_t physical_width, int32_t physical_height,
                            int32_t subpixel, const char *make, const char *model,
                            int32_t transform) {
    (void)data; (void)output; (void)x; (void)y; (void)physical_width; (void)physical_height;
    (void)subpixel; (void)make; (void)model; (void)transform;
}
static void output_mode(void *data, struct wl_output *output, uint32_t flags,
                        int32_t width, int32_t height, int32_t refresh) {
    (void)data; (void)output; (void)flags; (void)width; (void)height; (void)refresh;
}
static void output_done(void *data, struct wl_output *output) { (void)data; (void)output; }
static void output_scale(void *data, struct wl_output *output, int32_t factor) { (void)data; (void)output; (void)factor; }
static void output_name(void *data, struct wl_output *output, const char *name) {
    (void)output;
    struct output_slot *slot = data;
    snprintf(slot->name, sizeof(slot->name), "%s", name ? name : "");
}
static void output_description(void *data, struct wl_output *output, const char *description) {
    (void)data; (void)output; (void)description;
}
static const struct wl_output_listener output_listener = {
    .geometry = output_geometry, .mode = output_mode, .done = output_done,
    .scale = output_scale, .name = output_name, .description = output_description
};

static void capture_shm_format(void *data, struct wl_shm *shm, uint32_t format) {
    (void)data; (void)shm; (void)format;
}
static const struct wl_shm_listener shm_listener = { .format = capture_shm_format };

static void capture_global(void *data, struct wl_registry *registry, uint32_t name,
                           const char *interface, uint32_t version) {
    struct app *a = data;
    if (!strcmp(interface, wl_shm_interface.name) && !a->capture_shm) {
        a->capture_shm = wl_registry_bind(registry, name, &wl_shm_interface, 1);
        wl_shm_add_listener(a->capture_shm, &shm_listener, a);
    } else if (!strcmp(interface, zwlr_screencopy_manager_v1_interface.name) && !a->screencopy) {
        uint32_t v = version < 3 ? version : 3;
        if (v >= 3) {
            a->manager_version = v;
            a->screencopy = wl_registry_bind(registry, name,
                    &zwlr_screencopy_manager_v1_interface, v);
        }
    } else if (!strcmp(interface, wl_output_interface.name) && a->output_count < MAX_OUTPUTS) {
        struct output_slot *slot = &a->outputs[a->output_count++];
        slot->app = a;
        uint32_t v = version < 4 ? version : 4;
        slot->proxy = wl_registry_bind(registry, name, &wl_output_interface, v);
        if (slot->proxy) wl_output_add_listener(slot->proxy, &output_listener, slot);
    }
}
static void capture_global_remove(void *data, struct wl_registry *registry, uint32_t name) {
    (void)data; (void)registry; (void)name;
}
static const struct wl_registry_listener capture_registry_listener = {
    .global = capture_global, .global_remove = capture_global_remove
};

static void agent_global(void *data, struct wl_registry *registry, uint32_t name,
                         const char *interface, uint32_t version) {
    (void)version;
    struct app *a = data;
    if (!strcmp(interface, wl_compositor_interface.name) && !a->compositor) {
        uint32_t v = version < 4 ? version : 4;
        a->compositor = wl_registry_bind(registry, name, &wl_compositor_interface, v);
    } else if (!strcmp(interface, wl_shm_interface.name) && !a->agent_shm) {
        a->agent_shm = wl_registry_bind(registry, name, &wl_shm_interface, 1);
    }
}
static void agent_global_remove(void *data, struct wl_registry *registry, uint32_t name) {
    (void)data; (void)registry; (void)name;
}
static const struct wl_registry_listener agent_registry_listener = {
    .global = agent_global, .global_remove = agent_global_remove
};

static void capture_buffer_release(void *data, struct wl_buffer *buffer) {
    (void)buffer;
    struct app *a = data;
    a->capture_released = 1;
}
static const struct wl_buffer_listener capture_buffer_listener = {
    .release = capture_buffer_release
};

static void present_buffer_release(void *data, struct wl_buffer *buffer) {
    (void)buffer;
    struct present_slot *slot = data;
    slot->busy = 0;
    slot->app->releases_total++;
}
static const struct wl_buffer_listener present_buffer_listener = {
    .release = present_buffer_release
};

static void frame_buffer(void *data, struct zwlr_screencopy_frame_v1 *frame,
                         uint32_t format, uint32_t width, uint32_t height, uint32_t stride) {
    (void)frame;
    struct app *a = data;
    a->frame_buffer_seen = 1;
    if (width == 0 || height == 0 || width > MAX_DIMENSION || height > MAX_DIMENSION ||
            stride < width * 4u || (uint64_t)stride * height > MAX_FRAME_BYTES) {
        a->fatal = 1;
        fprintf(stderr, "APKARCHY_FRAME_STREAM_FAIL reason=invalid-capture-buffer width=%u height=%u stride=%u\n",
                width, height, stride);
        return;
    }
    if (a->width && (a->width != width || a->height != height ||
            a->source_stride != stride || a->source_format != format)) {
        a->fatal = 1;
        fprintf(stderr, "APKARCHY_FRAME_STREAM_FAIL reason=output-geometry-or-format-changed\n");
        return;
    }
    a->width = width;
    a->height = height;
    a->source_stride = stride;
    a->source_format = format;
    a->frame_bytes = (size_t)width * height * 4u;
    if (format != WL_SHM_FORMAT_XRGB8888 && format != WL_SHM_FORMAT_ARGB8888) {
        a->fatal = 1;
        fprintf(stderr, "APKARCHY_FRAME_STREAM_FAIL reason=unsupported-shm-format format=%u\n", format);
    }
}
static void frame_flags(void *data, struct zwlr_screencopy_frame_v1 *frame, uint32_t flags) {
    (void)data; (void)frame; (void)flags;
}
static void frame_ready(void *data, struct zwlr_screencopy_frame_v1 *frame,
                        uint32_t sec_hi, uint32_t sec_lo, uint32_t nsec) {
    (void)frame; (void)sec_hi; (void)sec_lo; (void)nsec;
    ((struct app *)data)->frame_ready = 1;
}
static void frame_failed(void *data, struct zwlr_screencopy_frame_v1 *frame) {
    (void)frame;
    ((struct app *)data)->frame_failed = 1;
}
static void frame_damage(void *data, struct zwlr_screencopy_frame_v1 *frame,
                         uint32_t x, uint32_t y, uint32_t width, uint32_t height) {
    (void)frame; (void)x; (void)y; (void)width; (void)height;
    ((struct app *)data)->damage_events++;
}
static void frame_linux_dmabuf(void *data, struct zwlr_screencopy_frame_v1 *frame,
                               uint32_t format, uint32_t width, uint32_t height) {
    (void)data; (void)frame; (void)format; (void)width; (void)height;
}
static void frame_buffer_done(void *data, struct zwlr_screencopy_frame_v1 *frame) {
    (void)frame;
    ((struct app *)data)->frame_buffer_complete = 1;
}
static const struct zwlr_screencopy_frame_v1_listener frame_listener = {
    .buffer = frame_buffer, .flags = frame_flags, .ready = frame_ready,
    .failed = frame_failed, .damage = frame_damage,
    .linux_dmabuf = frame_linux_dmabuf, .buffer_done = frame_buffer_done
};

static int flush_and_roundtrip(struct wl_display *display, const char *label) {
    int flush_result = wl_display_flush(display);
    if (flush_result < 0 && errno != EAGAIN) {
        int saved_errno = errno;
        fprintf(stderr, "APKARCHY_FRAME_STREAM_FAIL reason=%s-flush errno=%d\n", label, saved_errno);
        errno = saved_errno;
        return -1;
    }
    if (wl_display_roundtrip(display) < 0) {
        int saved_errno = errno;
        fprintf(stderr, "APKARCHY_FRAME_STREAM_FAIL reason=%s-roundtrip errno=%d\n", label, saved_errno);
        errno = saved_errno;
        return -1;
    }
    fprintf(stderr, "APKARCHY_FRAME_STREAM_SHM_POOL_READY pool=%s\n", label);
    return 0;
}

static int make_capture_buffer(struct app *a, int *system_errno_out) {
    size_t bytes = (size_t)a->source_stride * a->height;
    int fd = -1;
    void *mapping = NULL;
    *system_errno_out = 0;
    if (create_shared_file(bytes, &fd, &mapping) < 0) {
        *system_errno_out = errno;
        return -1;
    }
    struct wl_shm_pool *pool = wl_shm_create_pool(a->capture_shm, fd, (int)bytes);
    if (!pool) { munmap(mapping, bytes); close(fd); return -1; }
    a->capture_buffer = wl_shm_pool_create_buffer(pool, 0, (int)a->width, (int)a->height,
            (int)a->source_stride, a->source_format);
    wl_shm_pool_destroy(pool);
    if (!a->capture_buffer) { munmap(mapping, bytes); close(fd); return -1; }
    wl_buffer_add_listener(a->capture_buffer, &capture_buffer_listener, a);
    if (flush_and_roundtrip(a->capture_display, "capture-shm-pool") < 0) {
        int saved_errno = errno;
        wl_buffer_destroy(a->capture_buffer);
        a->capture_buffer = NULL;
        munmap(mapping, bytes);
        close(fd);
        errno = saved_errno;
        *system_errno_out = saved_errno;
        return -1;
    }
    a->capture_mapping = mapping;
    a->capture_mapping_size = bytes;
    a->capture_fd = -1;
    close(fd);
    return 0;
}

static int make_agent_buffers(struct app *a) {
    size_t stride = (size_t)a->width * 4u;
    size_t one = stride * a->height;
    if (one > MAX_FRAME_BYTES || one * OUTPUT_BUFFER_COUNT > (size_t)INT32_MAX) return -1;
    a->agent_mapping_size = one * OUTPUT_BUFFER_COUNT;
    if (create_shared_file(a->agent_mapping_size, &a->agent_fd, &a->agent_mapping) < 0) return -1;
    a->agent_pool = wl_shm_create_pool(a->agent_shm, a->agent_fd, (int)a->agent_mapping_size);
    if (!a->agent_pool) return -1;
    for (unsigned i = 0; i < OUTPUT_BUFFER_COUNT; i++) {
        struct present_slot *slot = &a->present[i];
        slot->app = a;
        slot->pixels = (uint8_t *)a->agent_mapping + one * i;
        slot->buffer = wl_shm_pool_create_buffer(a->agent_pool, (int)(one * i),
                (int)a->width, (int)a->height, (int)stride, WL_SHM_FORMAT_XRGB8888);
        if (!slot->buffer) return -1;
        wl_buffer_add_listener(slot->buffer, &present_buffer_listener, slot);
    }
    if (flush_and_roundtrip(a->agent_display, "agent-shm-pool") < 0)
        return -1;
    close(a->agent_fd);
    a->agent_fd = -1;
    a->latest = malloc(one);
    if (!a->latest) return -1;
    fprintf(stderr, "APKARCHY_FRAME_STREAM_BUFFERS count=%u format=XRGB8888 width=%u height=%u stride=%zu bytes_each=%zu total_bytes=%zu\n",
            OUTPUT_BUFFER_COUNT, a->width, a->height, stride, one,
            one * (OUTPUT_BUFFER_COUNT + 2u));
    return 0;
}

static int report_capture_failure(const char *reason, int system_errno) {
    if (system_errno)
        fprintf(stderr, "APKARCHY_FRAME_STREAM_FAIL reason=%s errno=%d\n", reason, system_errno);
    else
        fprintf(stderr, "APKARCHY_FRAME_STREAM_FAIL reason=%s\n", reason);
    return -1;
}

static int start_capture(struct app *a, int with_damage) {
    if (a->fatal || a->frame || !a->capture_released)
        return report_capture_failure("capture-state-invalid", 0);
    a->frame_buffer_seen = 0;
    a->frame_buffer_complete = 0;
    a->frame_ready = 0;
    a->frame_failed = 0;
    a->frame = zwlr_screencopy_manager_v1_capture_output(a->screencopy, 0, a->output);
    if (!a->frame) return report_capture_failure("screencopy-frame-create", 0);
    zwlr_screencopy_frame_v1_add_listener(a->frame, &frame_listener, a);
    if (wl_display_roundtrip(a->capture_display) < 0) {
        int saved_errno = errno;
        return report_capture_failure("capture-roundtrip", saved_errno);
    }
    if (a->frame_failed) return report_capture_failure("screencopy-frame-failed", 0);
    if (a->fatal) return report_capture_failure("capture-buffer-invalid", 0);
    if (!a->frame_buffer_seen) return report_capture_failure("capture-buffer-not-seen", 0);
    if (!a->frame_buffer_complete) return report_capture_failure("capture-buffer-incomplete", 0);
    if (!a->capture_buffer) {
        int allocation_errno = 0;
        if (make_capture_buffer(a, &allocation_errno) < 0)
            return report_capture_failure("capture-buffer-allocation", allocation_errno);
    }
    if (with_damage)
        zwlr_screencopy_frame_v1_copy_with_damage(a->frame, a->capture_buffer);
    else
        zwlr_screencopy_frame_v1_copy(a->frame, a->capture_buffer);
    a->capture_released = 0;
    int flush_result = wl_display_flush(a->capture_display);
    if (flush_result < 0 && errno != EAGAIN) {
        int saved_errno = errno;
        return report_capture_failure("capture-flush", saved_errno);
    }
    return 0;
}

static int free_present_slot(struct app *a) {
    for (int i = 0; i < OUTPUT_BUFFER_COUNT; i++) if (!a->present[i].busy) return i;
    return -1;
}

static unsigned occupied_present_slots(const struct app *a) {
    unsigned occupied = 0;
    for (int i = 0; i < OUTPUT_BUFFER_COUNT; i++)
        if (a->present[i].busy) occupied++;
    return occupied;
}

static void copy_to_latest(struct app *a) {
    const uint8_t *src = a->capture_mapping;
    size_t dst_stride = (size_t)a->width * 4u;
    for (uint32_t y = 0; y < a->height; y++) {
        const uint8_t *source_row = src + (size_t)y * a->source_stride;
        uint8_t *destination_row = a->latest + (size_t)y * dst_stride;
        if (a->source_format == WL_SHM_FORMAT_XRGB8888) {
            memcpy(destination_row, source_row, dst_stride);
        } else {
            for (uint32_t x = 0; x < a->width; x++) {
                size_t pixel = (size_t)x * 4u;
                destination_row[pixel] = source_row[pixel];
                destination_row[pixel + 1u] = source_row[pixel + 1u];
                destination_row[pixel + 2u] = source_row[pixel + 2u];
                destination_row[pixel + 3u] = 0;
            }
        }
    }
}

static int64_t frame_interval_ns(const struct app *a) {
    return 1000000000LL / (int64_t)a->fps_cap;
}

static void present_latest(struct app *a, int64_t now) {
    if (!a->latest_pending || now < a->next_present_ns) return;
    int slot_index = free_present_slot(a);
    if (slot_index < 0) return;
    struct present_slot *slot = &a->present[slot_index];
    size_t bytes = a->frame_bytes;
    memcpy(slot->pixels, a->latest, bytes);
    slot->busy = 1;
    wl_surface_attach(a->surface, slot->buffer, 0, 0);
    wl_surface_damage(a->surface, 0, 0, (int32_t)a->width, (int32_t)a->height);
    wl_surface_commit(a->surface);
    a->latest_pending = 0;
    a->present_count++;
    a->interval_present++;
    a->next_present_ns = now + frame_interval_ns(a);
    int flush_result = wl_display_flush(a->agent_display);
    if (flush_result < 0 && errno != EAGAIN) {
        int saved_errno = errno;
        fprintf(stderr, "APKARCHY_FRAME_STREAM_FAIL reason=present-flush errno=%d\n", saved_errno);
        a->fatal = 1;
        errno = saved_errno;
    }
}

static void accept_capture(struct app *a) {
    copy_to_latest(a);
    a->capture_count++;
    a->interval_capture++;
    if (a->latest_pending) a->drops++;
    a->latest_pending = 1;
    a->latest_sequence = a->capture_count;
}

static double process_cpu_percent(pid_t pid, uint64_t *previous_ticks,
                                  int64_t *previous_wall, int64_t now) {
    if (pid <= 0) return -1.0;
    char path[64];
    snprintf(path, sizeof(path), "/proc/%ld/stat", (long)pid);
    FILE *f = fopen(path, "r");
    if (!f) return -1.0;
    char line[4096];
    if (!fgets(line, sizeof(line), f)) { fclose(f); return -1.0; }
    fclose(f);
    char *end = strrchr(line, ')');
    if (!end) return -1.0;
    char *save = NULL;
    char *token = strtok_r(end + 1, " ", &save);
    uint64_t utime = 0, stime = 0;
    int field = 3;
    while (token) {
        if (field == 14) utime = strtoull(token, NULL, 10);
        if (field == 15) { stime = strtoull(token, NULL, 10); break; }
        token = strtok_r(NULL, " ", &save);
        field++;
    }
    uint64_t ticks = utime + stime;
    long hz = sysconf(_SC_CLK_TCK);
    if (hz <= 0) return -1.0;
    double result = -1.0;
    if (*previous_wall > 0 && now > *previous_wall && ticks >= *previous_ticks) {
        double cpu_ns = (double)(ticks - *previous_ticks) * 1000000000.0 / (double)hz;
        result = cpu_ns * 100.0 / (double)(now - *previous_wall);
    }
    *previous_ticks = ticks;
    *previous_wall = now;
    return result;
}

static void emit_metrics(struct app *a, int64_t *last_sample,
                         uint64_t *last_capture, uint64_t *last_present,
                         uint64_t *hypr_ticks, int64_t *hypr_wall,
                         double *self_cpu_previous, int64_t *self_wall_previous) {
    int64_t now = monotonic_ns();
    if (now - *last_sample < METRICS_INTERVAL_NS) return;
    double seconds = (double)(now - *last_sample) / 1000000000.0;
    double capture_fps = (double)(a->capture_count - *last_capture) / seconds;
    double present_fps = (double)(a->present_count - *last_present) / seconds;
    struct timespec cpu;
    double self_cpu = -1.0;
    if (clock_gettime(CLOCK_PROCESS_CPUTIME_ID, &cpu) == 0) {
        double total = (double)cpu.tv_sec + (double)cpu.tv_nsec / 1e9;
        if (*self_wall_previous > 0) {
            double delta_wall = (double)(now - *self_wall_previous) / 1e9;
            self_cpu = (total - *self_cpu_previous) * 100.0 / delta_wall;
        }
        *self_cpu_previous = total;
        *self_wall_previous = now;
    }
    double hypr_cpu = process_cpu_percent(a->hyprland_pid, hypr_ticks, hypr_wall, now);
    fprintf(stderr, "APKARCHY_FRAME_STREAM_METRICS interval_s=%.2f capture_fps=%.2f present_fps=%.2f forwarder_cpu_pct=%.2f hyprland_cpu_pct=%.2f drops_total=%llu capture_total=%llu present_total=%llu releases_total=%llu slots_occupied=%u/%u damage_events=%llu frame_bytes=%zu cap_fps=%u\n",
            seconds, capture_fps, present_fps, self_cpu, hypr_cpu,
            (unsigned long long)a->drops, (unsigned long long)a->capture_count,
            (unsigned long long)a->present_count, (unsigned long long)a->releases_total,
            occupied_present_slots(a), OUTPUT_BUFFER_COUNT,
            (unsigned long long)a->damage_events, a->frame_bytes, a->fps_cap);
    *last_sample = now;
    *last_capture = a->capture_count;
    *last_present = a->present_count;
}

static int dispatch_pair(struct app *a, int timeout_ms) {
    while (wl_display_prepare_read(a->capture_display) != 0)
        if (wl_display_dispatch_pending(a->capture_display) < 0) return -1;
    while (wl_display_prepare_read(a->agent_display) != 0)
        if (wl_display_dispatch_pending(a->agent_display) < 0) {
            wl_display_cancel_read(a->capture_display);
            return -1;
        }
    int capture_flush = wl_display_flush(a->capture_display);
    int capture_flush_errno = errno;
    int agent_flush = wl_display_flush(a->agent_display);
    int agent_flush_errno = errno;
    if ((capture_flush < 0 && capture_flush_errno != EAGAIN) ||
            (agent_flush < 0 && agent_flush_errno != EAGAIN)) {
        wl_display_cancel_read(a->capture_display);
        wl_display_cancel_read(a->agent_display);
        return -1;
    }
    struct pollfd fds[3] = {
        { .fd = wl_display_get_fd(a->capture_display),
          .events = (short)(POLLIN | (capture_flush < 0 ? POLLOUT : 0)) },
        { .fd = wl_display_get_fd(a->agent_display),
          .events = (short)(POLLIN | (agent_flush < 0 ? POLLOUT : 0)) },
        { .fd = a->inotify_fd, .events = POLLIN }
    };
    int rc;
    do { rc = poll(fds, 3, timeout_ms); } while (rc < 0 && errno == EINTR && !stop_signal);
    if (rc < 0 && errno == EINTR && stop_signal) {
        wl_display_cancel_read(a->capture_display);
        wl_display_cancel_read(a->agent_display);
        return 0;
    }
    if (rc < 0) {
        wl_display_cancel_read(a->capture_display);
        wl_display_cancel_read(a->agent_display);
        return -1;
    }
    if (fds[0].revents & POLLIN) {
        if (wl_display_read_events(a->capture_display) < 0) {
            wl_display_cancel_read(a->agent_display);
            return -1;
        }
    } else wl_display_cancel_read(a->capture_display);
    if (fds[1].revents & POLLIN) {
        if (wl_display_read_events(a->agent_display) < 0) return -1;
    } else wl_display_cancel_read(a->agent_display);
    if (fds[0].revents & POLLOUT) {
        int flush_result = wl_display_flush(a->capture_display);
        if (flush_result < 0 && errno != EAGAIN) return -1;
    }
    if (fds[1].revents & POLLOUT) {
        int flush_result = wl_display_flush(a->agent_display);
        if (flush_result < 0 && errno != EAGAIN) return -1;
    }
    if (fds[0].revents & (POLLERR | POLLHUP | POLLNVAL) ||
            fds[1].revents & (POLLERR | POLLHUP | POLLNVAL)) return -1;
    if (fds[2].revents & POLLIN) {
        union { struct inotify_event align; char bytes[4096]; } events;
        ssize_t count;
        while ((count = read(a->inotify_fd, events.bytes, sizeof(events.bytes))) > 0) {
            size_t offset = 0;
            while (offset + sizeof(struct inotify_event) <= (size_t)count) {
                struct inotify_event *event = (struct inotify_event *)(events.bytes + offset);
                if (event->len && !strcmp(event->name, "apkarchy-hyprland.stop")) {
                    fprintf(stderr, "APKARCHY_FRAME_STREAM_STOP_REQUESTED source=ui\n");
                    stop_signal = 1;
                } else if (event->len && !strcmp(event->name, "apkarchy-hyprland.refresh")) {
                    a->refresh_requested = 1;
                } else if (event->len && !strcmp(event->name, "apkarchy-fps-measure.request")) {
                    a->measurement_requested = 1;
                }
                offset += sizeof(struct inotify_event) + event->len;
            }
        }
        if (access(a->stop_file, F_OK) == 0) stop_signal = 1;
    }
    if (wl_display_dispatch_pending(a->capture_display) < 0 ||
            wl_display_dispatch_pending(a->agent_display) < 0) return -1;
    return 0;
}

static int choose_output(struct app *a) {
    if (a->output_count == 0) return -1;
    if (a->requested_output[0]) {
        for (unsigned i = 0; i < a->output_count; i++) {
            if (!strcmp(a->outputs[i].name, a->requested_output)) {
                a->output = a->outputs[i].proxy;
                return 0;
            }
        }
        if (a->output_count == 1 && !a->outputs[0].name[0]) {
            a->output = a->outputs[0].proxy;
            return 0;
        }
        return -1;
    }
    a->output = a->outputs[0].proxy;
    return 0;
}

static int setup_capture(struct app *a, const char *socket_path) {
    a->capture_display = wl_display_connect(socket_path);
    if (!a->capture_display) return -1;
    a->capture_registry = wl_display_get_registry(a->capture_display);
    wl_registry_add_listener(a->capture_registry, &capture_registry_listener, a);
    if (wl_display_roundtrip(a->capture_display) < 0 ||
            wl_display_roundtrip(a->capture_display) < 0) return -1;
    if (!a->capture_shm || !a->screencopy || a->manager_version < 3 || choose_output(a) < 0) return -1;
    const char *selected_name = "single-headless-output";
    for (unsigned i = 0; i < a->output_count; i++)
        if (a->outputs[i].proxy == a->output && a->outputs[i].name[0])
            selected_name = a->outputs[i].name;
    fprintf(stderr, "APKARCHY_FRAME_STREAM_PROTOCOL protocol=zwlr_screencopy_manager_v1 manager_version=%u damage_request=copy_with_damage minimum_version=2 output=%s\n",
            a->manager_version, selected_name);
    return 0;
}

static int setup_agent(struct app *a, const char *socket_path) {
    a->agent_display = wl_display_connect(socket_path);
    if (!a->agent_display) return -1;
    a->agent_registry = wl_display_get_registry(a->agent_display);
    wl_registry_add_listener(a->agent_registry, &agent_registry_listener, a);
    if (wl_display_roundtrip(a->agent_display) < 0) return -1;
    if (!a->agent_shm || !a->compositor) return -1;
    a->surface = wl_compositor_create_surface(a->compositor);
    if (!a->surface) return -1;
    return wl_display_roundtrip(a->agent_display);
}

static int setup_stop_watch(struct app *a) {
    a->inotify_fd = inotify_init1(IN_CLOEXEC | IN_NONBLOCK);
    if (a->inotify_fd < 0) return -1;
    char directory[512];
    size_t stop_length = strnlen(a->stop_file, sizeof(a->stop_file));
    if (!stop_length || stop_length >= sizeof(directory)) return -1;
    memcpy(directory, a->stop_file, stop_length + 1);
    char *slash = strrchr(directory, '/');
    if (!slash) return -1;
    *slash = '\0';
    static const char refresh_suffix[] = "/apkarchy-hyprland.refresh";
    static const char measure_suffix[] = "/apkarchy-fps-measure.request";
    size_t directory_length = strlen(directory);
    if (directory_length + sizeof(refresh_suffix) > sizeof(a->refresh_file) ||
            directory_length + sizeof(measure_suffix) > sizeof(a->measure_request_file))
        return -1;
    memcpy(a->refresh_file, directory, directory_length);
    memcpy(a->refresh_file + directory_length, refresh_suffix, sizeof(refresh_suffix));
    memcpy(a->measure_request_file, directory, directory_length);
    memcpy(a->measure_request_file + directory_length, measure_suffix, sizeof(measure_suffix));
    int runtime_dir_valid = 0;
    const char *runtime_directory = shared_file_directory(&runtime_dir_valid);
    if (!runtime_dir_valid) { errno = EACCES; return -1; }
    int running_length = snprintf(a->measure_running_file, sizeof(a->measure_running_file),
            "%s/apkarchy-fps-measure.running", runtime_directory);
    if (running_length < 0 || (size_t)running_length >= sizeof(a->measure_running_file)) {
        errno = ENAMETOOLONG;
        return -1;
    }
    /* A prior streamer may have exited before removing its volatile marker. */
    unlink(a->measure_running_file);
    a->stop_watch = inotify_add_watch(a->inotify_fd, directory, IN_CREATE | IN_MOVED_TO | IN_CLOSE_WRITE);
    return a->stop_watch < 0 ? -1 : 0;
}

/* UML hostfs does not forward host-side fsnotify events. Keep inotify as a
 * fast path, but reconcile control files on a blocking 250 ms poll timeout. */
static void check_hostfs_requests(struct app *a) {
    if (access(a->stop_file, F_OK) == 0) stop_signal = 1;
    FILE *file = fopen(a->refresh_file, "r");
    if (file) {
        char line[256], format[128] = {0}, id[128] = {0};
        while (fgets(line, sizeof(line), file)) {
            if (!strncmp(line, "format=", 7)) {
                line[strcspn(line, "\r\n")] = '\0';
                size_t length = strlen(line + 7);
                if (length < sizeof(format)) memcpy(format, line + 7, length + 1);
            } else if (!strncmp(line, "id=", 3)) {
                line[strcspn(line, "\r\n")] = '\0';
                size_t length = strlen(line + 3);
                if (length < sizeof(id)) memcpy(id, line + 3, length + 1);
            }
        }
        fclose(file);
        if (!strcmp(format, "apkarchy-hyprland-refresh-v1") && id[0] &&
                strcmp(id, a->last_refresh_id)) {
            memcpy(a->last_refresh_id, id, strlen(id) + 1);
            a->refresh_requested = 1;
        }
    }
    if (access(a->measure_request_file, F_OK) == 0)
        a->measurement_requested = 1;
}

static int read_measurement_request(struct app *a, unsigned *cap_out, unsigned *duration_out,
        char *id_out, size_t id_size) {
    FILE *file = fopen(a->measure_request_file, "r");
    if (!file) return -1;
    char line[256], format[128] = {0}, id[128] = {0};
    unsigned cap = 0, duration = 0;
    while (fgets(line, sizeof(line), file)) {
        line[strcspn(line, "\r\n")] = '\0';
        if (!strncmp(line, "format=", 7)) {
            size_t length = strlen(line + 7);
            if (length < sizeof(format)) memcpy(format, line + 7, length + 1);
        } else if (!strncmp(line, "id=", 3)) {
            size_t length = strlen(line + 3);
            if (length < sizeof(id)) memcpy(id, line + 3, length + 1);
        }
        else if (!strncmp(line, "fps_cap=", 8))
            cap = (unsigned)strtoul(line + 8, NULL, 10);
        else if (!strncmp(line, "duration_seconds=", 17))
            duration = (unsigned)strtoul(line + 17, NULL, 10);
    }
    fclose(file);
    if (id[0] && strlen(id) < id_size) memcpy(id_out, id, strlen(id) + 1);
    if (strcmp(format, "apkarchy-fps-measure-v1") || !id[0] ||
            (cap != 30u && cap != 60u) || cap > a->measurement_cap_max || duration != 60u ||
            strlen(id) >= id_size) return -1;
    memcpy(id_out, id, strlen(id) + 1);
    *cap_out = cap;
    *duration_out = duration;
    return 0;
}

static void finish_measurement(struct app *a) {
    if (a->measurement_pid <= 0) return;
    int status = 0;
    pid_t result = waitpid(a->measurement_pid, &status, WNOHANG);
    if (result == 0) return;
    if (result < 0 && errno != ECHILD) return;
    int exit_code = result < 0 ? 255 : (WIFEXITED(status) ? WEXITSTATUS(status) : 128 + WTERMSIG(status));
    fprintf(stderr, "APKARCHY_FPS_MEASURE_STOP id=%s exit_code=%d cap_fps=%u\n",
            a->measure_id, exit_code, a->measurement_cap);
    a->measurement_pid = 0;
    a->measurement_cap = 0;
    a->fps_cap = DEFAULT_FPS_CAP;
    a->next_present_ns = monotonic_ns();
    unlink(a->measure_running_file);
}

static int measurement_request_is_new(struct app *a, const char *id) {
    const char *key = id && id[0] ? id : "<invalid-request>";
    if (!strcmp(a->last_measurement_request_id, key)) return 0;
    snprintf(a->last_measurement_request_id, sizeof(a->last_measurement_request_id), "%s", key);
    return 1;
}
static const char *measurement_marker_error_reason(int error_number) {
    return error_number == EEXIST ? "already-running" : "marker-create-failed";
}
static int create_measurement_marker(const char *path, const char *id, unsigned cap) {
    int marker = open(path, O_WRONLY | O_CREAT | O_EXCL | O_CLOEXEC, 0600);
    if (marker < 0) return -1;
    int result = dprintf(marker, "format=apkarchy-fps-measure-running-v1\nid=%s\nfps_cap=%u\n", id, cap);
    int saved_errno = errno;
    if (result >= 0 && fsync(marker) != 0) { result = -1; saved_errno = errno; }
    if (close(marker) != 0 && result >= 0) { result = -1; saved_errno = errno; }
    if (result < 0) { unlink(path); errno = saved_errno; return -1; }
    return 0;
}

static void start_measurement_if_requested(struct app *a, const char *capture_socket) {
    if (!a->measurement_requested || a->measurement_pid > 0) return;
    a->measurement_requested = 0;
    unsigned cap = 0, duration = 0;
    char id[128] = {0};
    int request_valid = read_measurement_request(a, &cap, &duration, id, sizeof(id)) == 0;
    if (!measurement_request_is_new(a, id)) return;
    if (!request_valid) {
        fprintf(stderr, "APKARCHY_FPS_MEASURE_REJECTED id=%s reason=invalid-request\n", id[0] ? id : "unknown");
        return;
    }
    if (create_measurement_marker(a->measure_running_file, id, cap) < 0) {
        int saved_errno = errno;
        fprintf(stderr, "APKARCHY_FPS_MEASURE_REJECTED id=%s reason=%s errno=%d\n",
                id, measurement_marker_error_reason(saved_errno), saved_errno);
        return;
    }
    char cap_text[16], duration_text[16];
    snprintf(cap_text, sizeof(cap_text), "%u", 60u);
    snprintf(duration_text, sizeof(duration_text), "%u", duration);
    pid_t child = fork();
    if (child == 0) {
        execl(a->generator_path, a->generator_path,
                "--wayland-socket", capture_socket,
                "--output", a->requested_output,
                "--fps", cap_text,
                "--duration", duration_text,
                (char *)NULL);
        _exit(127);
    }
    if (child < 0) {
        int saved_errno = errno;
        unlink(a->measure_running_file);
        fprintf(stderr, "APKARCHY_FPS_MEASURE_FAIL reason=fork errno=%d\n", saved_errno);
        return;
    }
    a->measurement_pid = child;
    a->measurement_cap = cap;
    snprintf(a->measure_id, sizeof(a->measure_id), "%s", id);
    a->fps_cap = cap;
    a->next_present_ns = monotonic_ns();
    fprintf(stderr, "APKARCHY_FPS_MEASURE_START id=%s cap_fps=%u generator_target_fps=60 duration_s=%u\n",
            id, cap, duration);
}

static void stop_measurement(struct app *a) {
    if (a->measurement_pid <= 0) return;
    kill(a->measurement_pid, SIGTERM);
    for (unsigned i = 0; i < 20; i++) {
        int status = 0;
        pid_t result = waitpid(a->measurement_pid, &status, WNOHANG);
        if (result == a->measurement_pid || (result < 0 && errno == ECHILD)) break;
        usleep(100000);
    }
    if (waitpid(a->measurement_pid, NULL, WNOHANG) == 0) {
        kill(a->measurement_pid, SIGKILL);
        waitpid(a->measurement_pid, NULL, 0);
    }
    a->measurement_pid = 0;
    a->fps_cap = DEFAULT_FPS_CAP;
    unlink(a->measure_running_file);
}

static int self_test_measurement_requests(void) {
    char path30[] = "/tmp/apkarchy-fps-measure-selftest-30-XXXXXX";
    char path60_rejected[] = "/tmp/apkarchy-fps-measure-selftest-reject-XXXXXX";
    char path60_allowed[] = "/tmp/apkarchy-fps-measure-selftest-60-XXXXXX";
    struct app test;
    memset(&test, 0, sizeof(test));
    unsigned cap = 0, duration = 0;
    char id[128] = {0};

    int fd = mkstemp(path30);
    if (fd < 0) return -1;
    if (dprintf(fd, "format=apkarchy-fps-measure-v1\nid=selftest-30\nfps_cap=30\nduration_seconds=60\n") < 0) {
        close(fd); unlink(path30); return -1;
    }
    close(fd);
    snprintf(test.measure_request_file, sizeof(test.measure_request_file), "%s", path30);
    test.measurement_cap_max = 30;
    if (read_measurement_request(&test, &cap, &duration, id, sizeof(id)) < 0 ||
            cap != 30u || duration != 60u || strcmp(id, "selftest-30")) return -1;

    fd = mkstemp(path60_rejected);
    if (fd < 0) return -1;
    if (dprintf(fd, "format=apkarchy-fps-measure-v1\nid=selftest-reject\nfps_cap=60\nduration_seconds=60\n") < 0) {
        close(fd); unlink(path60_rejected); return -1;
    }
    close(fd);
    snprintf(test.measure_request_file, sizeof(test.measure_request_file), "%s", path60_rejected);
    if (read_measurement_request(&test, &cap, &duration, id, sizeof(id)) == 0) return -1;

    fd = mkstemp(path60_allowed);
    if (fd < 0) return -1;
    if (dprintf(fd, "format=apkarchy-fps-measure-v1\nid=selftest-60\nfps_cap=60\nduration_seconds=60\n") < 0) {
        close(fd); unlink(path60_allowed); return -1;
    }
    close(fd);
    snprintf(test.measure_request_file, sizeof(test.measure_request_file), "%s", path60_allowed);
    test.measurement_cap_max = 60;
    if (read_measurement_request(&test, &cap, &duration, id, sizeof(id)) < 0 ||
            cap != 60u || duration != 60u || strcmp(id, "selftest-60")) return -1;
    char hostfs_template[] = "/tmp/apkarchy-fps-hostfs-selftest-XXXXXX";
    char runtime_template[] = "/tmp/apkarchy-fps-runtime-selftest-XXXXXX";
    char *hostfs_dir = mkdtemp(hostfs_template), *runtime_dir = mkdtemp(runtime_template);
    if (!hostfs_dir || !runtime_dir) return -1;
    char request_path[512], marker_path[512];
    snprintf(request_path, sizeof(request_path), "%s/apkarchy-fps-measure.request", hostfs_dir);
    snprintf(marker_path, sizeof(marker_path), "%s/apkarchy-fps-measure.running", runtime_dir);
    fd = open(request_path, O_WRONLY | O_CREAT | O_EXCL | O_CLOEXEC, 0600);
    if (fd < 0) return -1;
    if (dprintf(fd, "format=apkarchy-fps-measure-v1\nid=selftest-readonly\nfps_cap=30\nduration_seconds=60\n") < 0) {
        close(fd); unlink(request_path); rmdir(hostfs_dir); rmdir(runtime_dir); return -1;
    }
    close(fd);
    if (chmod(hostfs_dir, 0500) || chmod(runtime_dir, 0700) || setenv("XDG_RUNTIME_DIR", runtime_dir, 1)) return -1;
    struct stat hostfs_stat;
    int runtime_dir_valid = 0;
    const char *selected_runtime_dir = shared_file_directory(&runtime_dir_valid);
    if (stat(hostfs_dir, &hostfs_stat) || (hostfs_stat.st_mode & 0777) != 0500 ||
            !runtime_dir_valid || strcmp(selected_runtime_dir, runtime_dir)) return -1;
    snprintf(test.measure_request_file, sizeof(test.measure_request_file), "%s", request_path);
    test.measurement_cap_max = 60;
    memset(id, 0, sizeof(id));
    if (read_measurement_request(&test, &cap, &duration, id, sizeof(id)) < 0 ||
            strcmp(id, "selftest-readonly") || cap != 30u || duration != 60u ||
            !measurement_request_is_new(&test, id) || measurement_request_is_new(&test, id) ||
            create_measurement_marker(marker_path, id, cap) ||
            create_measurement_marker(marker_path, id, cap) == 0 || errno != EEXIST ||
            strcmp(measurement_marker_error_reason(errno), "already-running") ||
            access(request_path, F_OK) || access(marker_path, F_OK) ||
            strncmp(marker_path, runtime_dir, strlen(runtime_dir)) ||
            strcmp(measurement_marker_error_reason(EACCES), "marker-create-failed")) {
        chmod(hostfs_dir, 0700); unlink(request_path); unlink(marker_path);
        rmdir(hostfs_dir); rmdir(runtime_dir); unsetenv("XDG_RUNTIME_DIR"); return -1;
    }
    chmod(hostfs_dir, 0700); unlink(request_path); unlink(marker_path);
    rmdir(hostfs_dir); rmdir(runtime_dir); unsetenv("XDG_RUNTIME_DIR");
    return 0;
}

static int self_test(void) {
    struct app a;
    memset(&a, 0, sizeof(a));
    uint8_t capture[4] = {11, 22, 33, 0};
    uint8_t latest[4] = {0};
    a.capture_mapping = capture;
    a.latest = latest;
    a.width = 1;
    a.height = 1;
    a.source_stride = 4;
    a.source_format = WL_SHM_FORMAT_XRGB8888;
    a.frame_bytes = 4;
    a.fps_cap = DEFAULT_FPS_CAP;
    accept_capture(&a);
    capture[0] = 12;
    accept_capture(&a);
    capture[0] = 13;
    accept_capture(&a);
    if (!a.latest_pending || latest[0] != 13 || a.drops != 2 ||
            frame_interval_ns(&a) != 33333333LL) return 1;
    char runtime_template[] = "/tmp/apkarchy-shm-selftest-XXXXXX";
    char *runtime_dir = mkdtemp(runtime_template);
    a.fps_cap = 60;
    if (frame_interval_ns(&a) != 16666666LL || self_test_measurement_requests() < 0) return 1;
    a.fps_cap = DEFAULT_FPS_CAP;
    if (!runtime_dir || chmod(runtime_dir, 0700) != 0 || setenv("XDG_RUNTIME_DIR", runtime_dir, 1) != 0)
        return 1;
    int runtime_dir_valid = 0;
    const char *selected_runtime_dir = shared_file_directory(&runtime_dir_valid);
    if (!runtime_dir_valid || strcmp(selected_runtime_dir, runtime_dir) != 0) {
        rmdir(runtime_dir);
        return 1;
    }
    int shm_fd = -1;
    void *shm_mapping = NULL;
    if (create_shared_file(4096, &shm_fd, &shm_mapping) < 0) {
        fprintf(stderr, "APKARCHY_FRAME_STREAM_SELF_TEST_FAIL reason=runtime-shm-create errno=%d\n", errno);
        rmdir(runtime_dir);
        return 1;
    }
    struct stat shm_stat;
    int shm_ok = fstat(shm_fd, &shm_stat) == 0 && shm_stat.st_size == 4096;
    munmap(shm_mapping, 4096);
    close(shm_fd);
    rmdir(runtime_dir);
    unsetenv("XDG_RUNTIME_DIR");
    if (!shm_ok) return 1;
    fprintf(stdout, "APKARCHY_FRAME_STREAM_SELF_TEST_PASS latest_frame_wins=1 pending_bound=1 drops=%llu cap_fps=%u shm_storage=xdg-runtime-dir measurement_request=1 cap_gate=30..60 readonly_request=1 dedupe=1 marker=xdg-runtime errno_classification=1\n",
            (unsigned long long)a.drops, DEFAULT_FPS_CAP);
    return 0;
}

int main(int argc, char **argv) {
    if (argc == 2 && !strcmp(argv[1], "--self-test")) return self_test();
    const char *capture_socket = NULL, *agent_socket = NULL, *output_name = NULL;
    unsigned fps_cap = DEFAULT_FPS_CAP;
    struct app a;
    memset(&a, 0, sizeof(a));
    a.capture_fd = a.agent_fd = a.inotify_fd = -1;
    a.capture_released = 1;
    for (int i = 1; i < argc; i++) {
        if (!strcmp(argv[i], "--hyprland-socket") && i + 1 < argc) capture_socket = argv[++i];
        else if (!strcmp(argv[i], "--agent-socket") && i + 1 < argc) agent_socket = argv[++i];
        else if (!strcmp(argv[i], "--output") && i + 1 < argc) output_name = argv[++i];
        else if (!strcmp(argv[i], "--stop-file") && i + 1 < argc) snprintf(a.stop_file, sizeof(a.stop_file), "%s", argv[++i]);
        else if (!strcmp(argv[i], "--hyprland-pid") && i + 1 < argc) a.hyprland_pid = (pid_t)strtol(argv[++i], NULL, 10);
        else if (!strcmp(argv[i], "--damage-generator") && i + 1 < argc) snprintf(a.generator_path, sizeof(a.generator_path), "%s", argv[++i]);
        else if (!strcmp(argv[i], "--measurement-cap-max") && i + 1 < argc) a.measurement_cap_max = (unsigned)strtoul(argv[++i], NULL, 10);
        else if (!strcmp(argv[i], "--fps-cap") && i + 1 < argc) fps_cap = (unsigned)strtoul(argv[++i], NULL, 10);
        else {
            fprintf(stderr, "usage: %s --hyprland-socket PATH --agent-socket PATH --output NAME --stop-file PATH --hyprland-pid PID [--fps-cap 1..30] --damage-generator PATH [--measurement-cap-max 30..60]\n", argv[0]);
            return 2;
        }
    }
    if (!a.measurement_cap_max) a.measurement_cap_max = DEFAULT_FPS_CAP;
    if (!capture_socket || !agent_socket || !a.stop_file[0] || !a.generator_path[0] || access(a.generator_path, X_OK) != 0 || fps_cap == 0 || fps_cap > DEFAULT_FPS_CAP || a.measurement_cap_max < DEFAULT_FPS_CAP || a.measurement_cap_max > 60u)
        return 2;
    if (output_name) snprintf(a.requested_output, sizeof(a.requested_output), "%s", output_name);
    a.fps_cap = fps_cap;
    signal(SIGTERM, on_signal);
    signal(SIGINT, on_signal);
    if (access(a.stop_file, F_OK) == 0) {
        fprintf(stderr, "APKARCHY_FRAME_STREAM_STOP_REQUESTED source=ui-before-start\n");
        return 0;
    }
    if (setup_stop_watch(&a) < 0) {
        fprintf(stderr, "APKARCHY_FRAME_STREAM_FAIL reason=stop-watch-setup errno=%d\n", errno);
        return 1;
    }
    if (access(a.stop_file, F_OK) == 0) {
        fprintf(stderr, "APKARCHY_FRAME_STREAM_STOP_REQUESTED source=ui-during-startup\n");
        close(a.inotify_fd);
        return 0;
    }
    check_hostfs_requests(&a);
    if (stop_signal) { close(a.inotify_fd); return 0; }
    if (setup_capture(&a, capture_socket) < 0 || setup_agent(&a, agent_socket) < 0) {
        fprintf(stderr, "APKARCHY_FRAME_STREAM_FAIL reason=wayland-setup errno=%d\n", errno);
        return 1;
    }
    if (start_capture(&a, 0) < 0) return 1;
    if (make_agent_buffers(&a) < 0) {
        fprintf(stderr, "APKARCHY_FRAME_STREAM_FAIL reason=agent-buffer-allocation errno=%d\n", errno);
        return 1;
    }
    fprintf(stderr, "APKARCHY_FRAME_STREAM_STARTED protocol=zwlr_screencopy_manager_v1 copy_with_damage=enabled cap_fps=%u output=%s width=%u height=%u format=XRGB8888 frame_bytes=%zu output_buffers=%u latest_pending_bound=1\n",
            a.fps_cap, a.requested_output[0] ? a.requested_output : "headless", a.width, a.height,
            a.frame_bytes, OUTPUT_BUFFER_COUNT);

    start_measurement_if_requested(&a, capture_socket);
    int64_t stream_started = monotonic_ns();
    int64_t last_sample = stream_started;
    uint64_t last_capture = 0, last_present = 0, hypr_ticks = 0;
    int64_t hypr_wall = 0, self_wall = 0;
    double self_cpu = 0.0;
    while (!stop_signal && !a.fatal) {
        if (a.refresh_requested) {
            a.refresh_requested = 0;
            a.force_capture = 1;
            fprintf(stderr, "APKARCHY_FRAME_STREAM_REFRESH_REQUESTED source=android-surface-ready\n");
            if (a.frame && !a.frame_ready) {
                zwlr_screencopy_frame_v1_destroy(a.frame);
                a.frame = NULL;
                a.frame_failed = 0;
                a.waiting_for_release = 1;
            } else if (!a.frame && a.capture_released) {
                a.waiting_for_release = 1;
            }
        }
        if (a.frame_ready) {
            accept_capture(&a);
            zwlr_screencopy_frame_v1_destroy(a.frame);
            a.frame = NULL;
            a.frame_ready = 0;
            a.waiting_for_release = 1;
        }
        if (a.frame_failed) {
            fprintf(stderr, "APKARCHY_FRAME_STREAM_FAIL reason=screencopy-frame-failed\n");
            a.fatal = 1;
            break;
        }
        if (a.capture_released && a.waiting_for_release) {
            a.waiting_for_release = 0;
            int force_full_capture = a.force_capture;
            a.force_capture = 0;
            if (start_capture(&a, force_full_capture ? 0 : 1) < 0) {
                a.fatal = 1;
                break;
            }
        }
        int64_t now = monotonic_ns();
        present_latest(&a, now);
        int timeout = 5000;
        if (a.latest_pending && free_present_slot(&a) >= 0) {
            int64_t remaining = a.next_present_ns - now;
            int due_ms = remaining <= 0 ? 0 : (int)(remaining / 1000000LL);
            if (due_ms < timeout) timeout = due_ms;
        }
        if (timeout > 250) timeout = 250;
        if (dispatch_pair(&a, timeout) < 0) {
            fprintf(stderr, "APKARCHY_FRAME_STREAM_FAIL reason=wayland-dispatch errno=%d\n", errno);
            a.fatal = 1;
            break;
        }
        check_hostfs_requests(&a);
        start_measurement_if_requested(&a, capture_socket);
        finish_measurement(&a);
        emit_metrics(&a, &last_sample, &last_capture, &last_present,
                &hypr_ticks, &hypr_wall, &self_cpu, &self_wall);
    }
    double total_seconds = (double)(monotonic_ns() - stream_started) / 1000000000.0;
    if (total_seconds < 0.001) total_seconds = 0.001;
    fprintf(stderr, "APKARCHY_FRAME_STREAM_STOPPED reason=%s elapsed_s=%.2f capture_fps=%.2f present_fps=%.2f captures=%llu presents=%llu drops=%llu releases_total=%llu slots_occupied=%u/%u\n",
            a.fatal ? "error" : "ui-request-or-signal", total_seconds,
            (double)a.capture_count / total_seconds, (double)a.present_count / total_seconds,
            (unsigned long long)a.capture_count, (unsigned long long)a.present_count,
            (unsigned long long)a.drops, (unsigned long long)a.releases_total,
            occupied_present_slots(&a), OUTPUT_BUFFER_COUNT);
    stop_measurement(&a);
    if (a.frame) zwlr_screencopy_frame_v1_destroy(a.frame);
    if (a.capture_buffer) wl_buffer_destroy(a.capture_buffer);
    if (a.surface) wl_surface_destroy(a.surface);
    for (int i = 0; i < OUTPUT_BUFFER_COUNT; i++) if (a.present[i].buffer) wl_buffer_destroy(a.present[i].buffer);
    if (a.agent_pool) wl_shm_pool_destroy(a.agent_pool);
    if (a.capture_shm) wl_shm_destroy(a.capture_shm);
    if (a.agent_shm) wl_shm_destroy(a.agent_shm);
    if (a.screencopy) zwlr_screencopy_manager_v1_destroy(a.screencopy);
    if (a.capture_registry) wl_registry_destroy(a.capture_registry);
    if (a.agent_registry) wl_registry_destroy(a.agent_registry);
    for (unsigned i = 0; i < a.output_count; i++) if (a.outputs[i].proxy) wl_output_destroy(a.outputs[i].proxy);
    if (a.compositor) wl_compositor_destroy(a.compositor);
    if (a.capture_display) wl_display_disconnect(a.capture_display);
    if (a.agent_display) wl_display_disconnect(a.agent_display);
    if (a.capture_mapping) munmap(a.capture_mapping, a.capture_mapping_size);
    if (a.agent_mapping) munmap(a.agent_mapping, a.agent_mapping_size);
    if (a.latest) free(a.latest);
    if (a.capture_fd >= 0) close(a.capture_fd);
    if (a.agent_fd >= 0) close(a.agent_fd);
    if (a.inotify_fd >= 0) close(a.inotify_fd);
    return a.fatal ? 1 : 0;
}
