package dev.ruraam.apkarchy;

/** Pure-Java allocation budget shared by the Presenter and deterministic JVM tests. */
final class P4StagingPoolAccounting {
    static final int MAX_BUFFERS = 3;
    private int allocated;

    boolean tryAllocate() {
        if (allocated >= MAX_BUFFERS) return false;
        allocated++;
        return true;
    }

    /** Replacing one idle undersized array preserves the allocation count. */
    void replaceIdle() {
        if (allocated <= 0) throw new IllegalStateException("No staging allocation to replace");
    }

    void discard() {
        if (allocated <= 0) throw new IllegalStateException("Staging allocation underflow");
        allocated--;
    }

    int allocated() { return allocated; }

    void clear() { allocated = 0; }
}
