package dev.ruraam.apkarchy;

/** The FNV-1a variant used by the pinned DebAI DirectImage implementation. */
final class DebaiFnv {
    static final long OFFSET_BASIS = 1469598103934665603L;
    static final long PRIME = 1099511628211L;

    private DebaiFnv() {}

    static long update(long hash, byte value) {
        return (hash ^ (value & 0xffL)) * PRIME;
    }

    static long hash(byte[] bytes) {
        long hash = OFFSET_BASIS;
        for (byte value : bytes) hash = update(hash, value);
        return hash;
    }
}
