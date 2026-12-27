package dev.ruraam.apkarchy;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.concurrent.atomic.LongAdder;

/**
 * Optional, observational P4 metrics. It never owns or controls presentation resources.
 * Campaign boundaries are host-side transport sequence windows.
 */
final class P4MetricsCollector {
    private static final int HISTOGRAM_BUCKETS = 64;
    private static final P4MetricsCollector DISABLED = new P4MetricsCollector(false);

    static P4MetricsCollector disabled() { return DISABLED; }

    private final boolean enabled;
    private final Object campaignLock = new Object();
    private volatile Campaign campaign;
    private volatile boolean collecting;
    private final AtomicLong lastTransportSequence = new AtomicLong(-1L);
    private final LongAdder bridgeSlotsReceived = new LongAdder();
    private final LongAdder bridgeValidated = new LongAdder();
    private final LongAdder bridgePresenterReceived = new LongAdder();
    private final LongAdder bridgeReleasedWithoutSurface = new LongAdder();
    private final LongAdder bridgeInvalid = new LongAdder();
    private final LongAdder guestSlotsAcquired = new LongAdder();
    private final LongAdder guestSlotsReleased = new LongAdder();
    private final LongAdder guestSlotReleaseFailures = new LongAdder();
    private final LongAdder presenterCopied = new LongAdder();
    private final LongAdder copyFailed = new LongAdder();
    private final LongAdder presentedClean = new LongAdder();
    private final LongAdder presentedFallback = new LongAdder();
    private final LongAdder postFailed = new LongAdder();
    private final LongAdder dropped = new LongAdder();
    private final ConcurrentHashMap<String, LongAdder> droppedByReason = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, String> terminalOutcomes = new ConcurrentHashMap<>();
    private final LongAdder terminalDuplicates = new LongAdder();
    private static final int MAX_TERMINAL_FRAMES = 4096;
    private final LongAdder stagingAllocations = new LongAdder();
    private final LongAdder stagingReuses = new LongAdder();
    private final LongAdder stagingRecycled = new LongAdder();
    private final LongAdder stagingDiscarded = new LongAdder();
    private final AtomicLong stagingActive = new AtomicLong();
    private final AtomicLong stagingPeak = new AtomicLong();
    private final AtomicLong guestSlotsInFlight = new AtomicLong();
    private final AtomicLong guestSlotsPeak = new AtomicLong();
    private final long[] copyHistogram = new long[HISTOGRAM_BUCKETS];
    private final long[] presentHistogram = new long[HISTOGRAM_BUCKETS];
    private long copySamples, copyMinNanos = Long.MAX_VALUE, copyMaxNanos;
    private long presentSamples, presentMinNanos = Long.MAX_VALUE, presentMaxNanos;
    private static final int MAX_GENERATION_BUCKETS = 32;
    private static final class GenerationHistogram {
        final long[] copy = new long[HISTOGRAM_BUCKETS];
        final long[] present = new long[HISTOGRAM_BUCKETS];
        long copySamples, copyMinNanos = Long.MAX_VALUE, copyMaxNanos;
        long presentSamples, presentMinNanos = Long.MAX_VALUE, presentMaxNanos;
    }
    private final LinkedHashMap<Long, GenerationHistogram> generationHistograms = new LinkedHashMap<>();

    private static final class Campaign {
        final String id;
        final long guestSessionEpoch;
        final long firstTransportSequence;
        volatile long lastTransportSequence;
        volatile boolean windowClosed;
        Campaign(String id, long epoch, long firstSequence) {
            this.id = id;
            this.guestSessionEpoch = epoch;
            this.firstTransportSequence = firstSequence;
            this.lastTransportSequence = Long.MAX_VALUE;
        }
    }

    P4MetricsCollector(boolean enabled) { this.enabled = enabled; }

    boolean enabled() { return enabled; }
    boolean collecting() { return enabled && collecting; }

    void beginCampaign(String id, long guestSessionEpoch) {
        beginCampaign(id, guestSessionEpoch, nextTransportSequence());
    }

    private void beginCampaign(String id, long guestSessionEpoch, long firstTransportSequence) {
        if (!enabled) return;
        if (id == null || id.trim().isEmpty()) throw new IllegalArgumentException("campaign id required");
        synchronized (campaignLock) {
            if (collecting) throw new IllegalStateException("A P4 campaign is already active");
            campaign = new Campaign(id, guestSessionEpoch, firstTransportSequence);
            resetCounters();
            collecting = true;
        }
    }

    void closeCampaignWindow(long lastTransportSequence) {
        if (!enabled) return;
        Campaign current = campaign;
        if (current != null && !current.windowClosed) {
            current.lastTransportSequence = lastTransportSequence;
            current.windowClosed = true;
        }
    }

    void finishCampaign() {
        if (!enabled) return;
        collecting = false;
    }

    String campaignTag(long sequence, long guestSessionEpoch) {
        Campaign current = campaign;
        if (!enabled || current == null || current.guestSessionEpoch != guestSessionEpoch
                || sequence < current.firstTransportSequence || sequence > current.lastTransportSequence) {
            return "campaign=none";
        }
        return "campaign=" + current.id;
    }

    boolean tracksSequence(long sequence) {
        Campaign current = campaign;
        return collecting && current != null
                && sequence >= current.firstTransportSequence
                && sequence <= current.lastTransportSequence;
    }

    void bridgeSlotReceived(long sequence) {
        long previous;
        do { previous = lastTransportSequence.get(); if (sequence <= previous) break; }
        while (!lastTransportSequence.compareAndSet(previous, sequence));
        if (tracksSequence(sequence)) bridgeSlotsReceived.increment();
    }
    String campaignId() { Campaign c = campaign; return !enabled || c == null ? "none" : c.id; }
    long nextTransportSequence() { return lastTransportSequence.get() + 1L; }
    void resetTransportSequenceForNewGuest() {
        if (collecting) throw new IllegalStateException("End the active P4 campaign before starting another guest session");
        lastTransportSequence.set(-1L);
    }
    long lastTransportSequence() { return lastTransportSequence.get(); }
    long guestSlotsInFlight() { return guestSlotsInFlight.get(); }
    void bridgeValidated(long sequence) { if (tracksSequence(sequence)) bridgeValidated.increment(); }
    void bridgePresenterReceived(long sequence) { if (tracksSequence(sequence)) bridgePresenterReceived.increment(); }
    void bridgeReleasedWithoutSurface(long sequence) {
        if (!tracksSequence(sequence)) return;
        bridgeReleasedWithoutSurface.increment();
        recordTerminal(sequence, "released-without-surface");
    }
    void bridgeInvalid(long sequence) {
        if (!tracksSequence(sequence)) return;
        bridgeInvalid.increment();
        recordTerminal(sequence, "bridge-invalid");
    }

    void guestSlotAcquired(long sequence) {
        if (!tracksSequence(sequence)) return;
        guestSlotsAcquired.increment();
        long now = guestSlotsInFlight.incrementAndGet();
        updatePeak(guestSlotsPeak, now);
    }

    void guestSlotReleased(long sequence, boolean success) {
        if (!tracksSequence(sequence)) return;
        if (success) {
            guestSlotsReleased.increment();
            long now = guestSlotsInFlight.decrementAndGet();
            if (now < 0) guestSlotsInFlight.set(0);
        } else {
            guestSlotReleaseFailures.increment();
        }
    }

    void copied(long sequence, long generation, long nanos) {
        if (!tracksSequence(sequence)) return;
        presenterCopied.increment();
        recordCopy(generation, nanos);
    }
    void copyFailed(long sequence, long generation, long nanos) {
        if (!tracksSequence(sequence)) return;
        copyFailed.increment();
        recordTerminal(sequence, "copy-failed");
        recordCopy(generation, nanos);
    }
    void presentedClean(long sequence, long generation, long nanos) {
        if (!tracksSequence(sequence)) return;
        presentedClean.increment();
        recordTerminal(sequence, "presented-clean");
        recordPresent(generation, nanos);
    }
    void presentedFallback(long sequence, long generation, long nanos) {
        if (!tracksSequence(sequence)) return;
        presentedFallback.increment();
        recordTerminal(sequence, "presented-fallback");
        recordPresent(generation, nanos);
    }
    void postFailed(long sequence, long generation, long nanos) {
        if (!tracksSequence(sequence)) return;
        postFailed.increment();
        recordTerminal(sequence, "post-failed");
        record(presentHistogram, nanos);
        synchronized (this) { generationHistogram(generation).present[bucket(nanos)]++; }
    }
    void dropped(long sequence, String reason) {
        if (!tracksSequence(sequence)) return;
        dropped.increment();
        recordTerminal(sequence, "dropped");
        String key = reason == null ? "unknown" : reason;
        droppedByReason.computeIfAbsent(key, ignored -> new LongAdder()).increment();
    }

    void stagingBaseline(long count) {
        if (!collecting) return;
        stagingActive.set(Math.max(0L, count));
        stagingPeak.set(Math.max(0L, count));
    }
    void stagingAllocated() { if (collecting) { stagingAllocations.increment(); stagingChanged(1); } }
    void stagingReused() { if (collecting) stagingReuses.increment(); }
    void stagingRecycled() { if (collecting) stagingRecycled.increment(); }
    void stagingDiscarded() { if (collecting) { stagingDiscarded.increment(); stagingChanged(-1); } }

    private void stagingChanged(long delta) {
        long now = stagingActive.addAndGet(delta);
        updatePeak(stagingPeak, now);
    }

    private static void updatePeak(AtomicLong peak, long value) {
        long old;
        do { old = peak.get(); if (value <= old) return; }
        while (!peak.compareAndSet(old, value));
    }

    private synchronized void recordCopy(long generation, long nanos) {
        if (nanos < 0) return;
        int index = bucket(nanos);
        copyHistogram[index]++;
        copySamples++;
        copyMinNanos = Math.min(copyMinNanos, nanos);
        copyMaxNanos = Math.max(copyMaxNanos, nanos);
        GenerationHistogram g = generationHistogram(generation);
        g.copy[index]++;
        g.copySamples++;
        g.copyMinNanos = Math.min(g.copyMinNanos, nanos);
        g.copyMaxNanos = Math.max(g.copyMaxNanos, nanos);
    }

    private synchronized void recordPresent(long generation, long nanos) {
        if (nanos < 0) return;
        int index = bucket(nanos);
        presentHistogram[index]++;
        presentSamples++;
        presentMinNanos = Math.min(presentMinNanos, nanos);
        presentMaxNanos = Math.max(presentMaxNanos, nanos);
        GenerationHistogram g = generationHistogram(generation);
        g.present[index]++;
        g.presentSamples++;
        g.presentMinNanos = Math.min(g.presentMinNanos, nanos);
        g.presentMaxNanos = Math.max(g.presentMaxNanos, nanos);
    }

    private static int bucket(long nanos) {
        if (nanos < 0) return 0;
        int value = nanos == 0 ? 0 : 64 - Long.numberOfLeadingZeros(nanos);
        return Math.min(HISTOGRAM_BUCKETS - 1, value);
    }

    private GenerationHistogram generationHistogram(long generation) {
        GenerationHistogram found = generationHistograms.get(generation);
        if (found != null) return found;
        long key = generation;
        if (generationHistograms.size() >= MAX_GENERATION_BUCKETS) key = -1L;
        found = generationHistograms.get(key);
        if (found == null) {
            found = new GenerationHistogram();
            generationHistograms.put(key, found);
        }
        return found;
    }

    private void resetCounters() {
        // Campaigns are sequential; LongAdder reset is safe at the host-side boundary.
        bridgeSlotsReceived.reset(); bridgeValidated.reset(); bridgePresenterReceived.reset();
        bridgeReleasedWithoutSurface.reset(); bridgeInvalid.reset();
        guestSlotsAcquired.reset(); guestSlotsReleased.reset(); guestSlotReleaseFailures.reset();
        presenterCopied.reset(); copyFailed.reset(); presentedClean.reset();
        presentedFallback.reset(); postFailed.reset(); dropped.reset();
        stagingAllocations.reset(); stagingReuses.reset(); stagingRecycled.reset();
        stagingDiscarded.reset(); droppedByReason.clear(); terminalOutcomes.clear(); terminalDuplicates.reset(); stagingActive.set(0); stagingPeak.set(0);
        guestSlotsInFlight.set(0); guestSlotsPeak.set(0);
        synchronized (this) {
            java.util.Arrays.fill(copyHistogram, 0L);
            java.util.Arrays.fill(presentHistogram, 0L);
            copySamples = 0; copyMinNanos = Long.MAX_VALUE; copyMaxNanos = 0;
            presentSamples = 0; presentMinNanos = Long.MAX_VALUE; presentMaxNanos = 0;
            generationHistograms.clear();
        }
    }

    String snapshot(String reason) {
        if (!enabled) return "APKARCHY_P4_METRICS disabled=true";
        Campaign c = campaign;
        long[] copy, present;
        String byGeneration, copyDistribution, presentDistribution;
        synchronized (this) {
            copy = copyHistogram.clone(); present = presentHistogram.clone();
            copyDistribution = distribution(copy, copySamples, copyMinNanos, copyMaxNanos);
            presentDistribution = distribution(present, presentSamples, presentMinNanos, presentMaxNanos);
            StringBuilder generations = new StringBuilder();
            for (Map.Entry<Long, GenerationHistogram> entry : generationHistograms.entrySet()) {
                if (generations.length() != 0) generations.append(';');
                generations.append(entry.getKey()).append("{copy=")
                        .append(distribution(entry.getValue().copy, entry.getValue().copySamples,
                                entry.getValue().copyMinNanos, entry.getValue().copyMaxNanos))
                        .append(";present=")
                        .append(distribution(entry.getValue().present, entry.getValue().presentSamples,
                                entry.getValue().presentMinNanos, entry.getValue().presentMaxNanos))
                        .append('}');
            }
            byGeneration = generations.length() == 0 ? "empty" : generations.toString();
        }
        long fd = countFileDescriptors();
        long javaBytes = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
        long[] memory = readProcessMemory();
        return "APKARCHY_P4_METRICS reason=" + reason
                + " campaign=" + (c == null ? "none" : c.id)
                + " guest_epoch=" + (c == null ? -1 : c.guestSessionEpoch)
                + " transport_first=" + (c == null ? -1 : c.firstTransportSequence)
                + " transport_last=" + (c == null ? -1 : c.lastTransportSequence)
                + " bridge_slots_received=" + bridgeSlotsReceived.sum()
                + " bridge_validated=" + bridgeValidated.sum()
                + " presenter_received=" + bridgePresenterReceived.sum()
                + " released_without_surface=" + bridgeReleasedWithoutSurface.sum()
                + " bridge_invalid=" + bridgeInvalid.sum()
                + " bridge_validation_unresolved=" + Math.max(0L, bridgeSlotsReceived.sum() - bridgeValidated.sum() - bridgeInvalid.sum())
                + " validated_disposition_unresolved=" + Math.max(0L, bridgeValidated.sum() - bridgePresenterReceived.sum() - bridgeReleasedWithoutSurface.sum())
                + " guest_slots_acquired=" + guestSlotsAcquired.sum()
                + " guest_slots_released=" + guestSlotsReleased.sum()
                + " guest_slot_release_failures=" + guestSlotReleaseFailures.sum()
                + " guest_slots_in_flight=" + guestSlotsInFlight.get()
                + " guest_slots_peak=" + guestSlotsPeak.get()
                + " copied=" + presenterCopied.sum()
                + " copy_failed=" + copyFailed.sum()
                + " presented_clean=" + presentedClean.sum()
                + " presented_fallback=" + presentedFallback.sum()
                + " post_failed=" + postFailed.sum()
                + " dropped=" + dropped.sum() + " dropped_by_reason=" + encodeReasons()
                + " terminal_count=" + terminalOutcomes.size()
                + " terminal_duplicates=" + terminalDuplicates.sum()
                + " terminal_missing=" + Math.max(0L, bridgeSlotsReceived.sum() - terminalOutcomes.size())
                + " staging_allocations=" + stagingAllocations.sum()
                + " staging_reuses=" + stagingReuses.sum()
                + " staging_recycled=" + stagingRecycled.sum()
                + " staging_discarded=" + stagingDiscarded.sum()
                + " staging_buffers_allocated_current=" + stagingActive.get()
                + " staging_buffers_allocated_peak=" + stagingPeak.get()
                + " fd_count=" + fd + " java_heap_used_bytes=" + javaBytes
                + " process_rss_bytes=" + memory[0] + " process_data_bytes=" + memory[1]
                + " process_vmsize_bytes=" + memory[2]
                + " copy_distribution=" + copyDistribution
                + " present_distribution=" + presentDistribution
                + " copy_hist=" + encode(copy) + " present_hist=" + encode(present)
                + " generation_histograms=" + byGeneration;
    }

    private static long countFileDescriptors() {
        Path path = Paths.get("/proc/self/fd");
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(path)) {
            long count = 0;
            for (Path ignored : entries) count++;
            // The directory stream itself contributes one descriptor while enumerating.
            return Math.max(0, count - 1);
        } catch (IOException | SecurityException e) {
            return -1;
        }
    }

    private static long[] readProcessMemory() {
        long rss = -1L, data = -1L, size = -1L;
        try {
            for (String line : Files.readAllLines(Paths.get("/proc/self/status"))) {
                String[] parts = line.trim().split("\\s+");
                if (parts.length < 2) continue;
                long bytes = Long.parseLong(parts[1]) * 1024L;
                if (line.startsWith("VmRSS:")) rss = bytes;
                else if (line.startsWith("VmData:")) data = bytes;
                else if (line.startsWith("VmSize:")) size = bytes;
            }
        } catch (Exception ignored) { }
        return new long[] { rss, data, size };
    }

    private void recordTerminal(long sequence, String outcome) {
        if (terminalOutcomes.size() >= MAX_TERMINAL_FRAMES && !terminalOutcomes.containsKey(sequence)) {
            terminalDuplicates.increment();
            return;
        }
        if (terminalOutcomes.putIfAbsent(sequence, outcome) != null) terminalDuplicates.increment();
    }

    private String encodeReasons() {
        if (droppedByReason.isEmpty()) return "empty";
        StringBuilder out = new StringBuilder();
        for (Map.Entry<String, LongAdder> entry : droppedByReason.entrySet()) {
            if (out.length() != 0) out.append(',');
            out.append(entry.getKey()).append(':').append(entry.getValue().sum());
        }
        return out.toString();
    }

    private static String distribution(long[] histogram, long count, long min, long max) {
        if (count == 0) return "n=0";
        return "n=" + count + ";min_ns=" + min
                + ";median_bucket=" + bucketRange(percentileBucket(histogram, count, 50))
                + ";p95_bucket=" + bucketRange(percentileBucket(histogram, count, 95))
                + ";max_ns=" + max;
    }

    private static int percentileBucket(long[] histogram, long count, int percentile) {
        long target = Math.max(1L, (count * percentile + 99L) / 100L);
        long cumulative = 0L;
        for (int i = 0; i < histogram.length; i++) {
            cumulative += histogram[i];
            if (cumulative >= target) return i;
        }
        return histogram.length - 1;
    }

    private static String bucketRange(int bucket) {
        if (bucket == 0) return "0..0";
        long lower = 1L << (bucket - 1);
        long upper = bucket >= 63 ? Long.MAX_VALUE : (1L << bucket) - 1L;
        return lower + ".." + upper;
    }

    private static String encode(long[] values) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < values.length; i++) {
            if (values[i] == 0) continue;
            if (out.length() != 0) out.append(',');
            out.append(i).append(':').append(values[i]);
        }
        return out.length() == 0 ? "empty" : out.toString();
    }
}
