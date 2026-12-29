package dev.ruraam.apkarchy;

/** Validated HostFS request format for the debug-only guest Wayland probe. */
final class P4ProbeRequest {
    static final int DEFAULT_TIMEOUT_MS = 5000;

    final String id;
    final int frames;
    final int timeoutMs;

    private P4ProbeRequest(String id, int frames, int timeoutMs) {
        this.id = id;
        this.frames = frames;
        this.timeoutMs = timeoutMs;
    }

    static P4ProbeRequest create(String id, int frames, int timeoutMs) {
        if (id == null || !id.matches("[A-Za-z0-9._-]{1,80}")) {
            throw new IllegalArgumentException("Invalid P4 probe request id");
        }
        if (frames != 8 && frames != 1000 && frames != 10000) {
            throw new IllegalArgumentException("P4 probe frames must be 8, 1000 or 10000");
        }
        if (timeoutMs < 100 || timeoutMs > 30000) {
            throw new IllegalArgumentException("P4 probe timeout must be between 100 and 30000 ms");
        }
        return new P4ProbeRequest(id, frames, timeoutMs);
    }

    String serialize() {
        return "format=apkarchy-p4-probe-v1\nid=" + id + "\nframes=" + frames
                + "\ntimeout_ms=" + timeoutMs + "\n";
    }
}
