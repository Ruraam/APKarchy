package dev.ruraam.apkarchy;

import org.junit.Test;

import static org.junit.Assert.*;

public final class P4MetricsCollectorTest {
    @Test public void disabledCollectorIsObservationalNoOp() {
        P4MetricsCollector metrics = P4MetricsCollector.disabled();
        metrics.beginCampaign("ignored", 1L);
        metrics.bridgeSlotReceived(1L);
        metrics.guestSlotAcquired(1L);
        metrics.guestSlotReleased(1L, true);
        metrics.closeCampaignWindow(1L);
        assertEquals("APKARCHY_P4_METRICS disabled=true", metrics.snapshot("test"));
    }

    @Test public void campaignAccountsBridgePresenterAndSlotOutcomesBySequenceWindow() {
        P4MetricsCollector metrics = new P4MetricsCollector(true);
        metrics.bridgeSlotReceived(40L);
        metrics.beginCampaign("p4-test-1", 7L);

        metrics.bridgeSlotReceived(41L);
        metrics.bridgeValidated(41L);
        metrics.bridgePresenterReceived(41L);
        metrics.guestSlotAcquired(41L);
        metrics.copied(41L, 3L, 1_000_000L);
        metrics.presentedClean(41L, 3L, 2_000_000L);
        metrics.dropped(41L, "latest-frame-wins"); // Deliberate duplicate terminal outcome.
        metrics.guestSlotReleased(41L, true);

        metrics.bridgeSlotReceived(42L);
        metrics.bridgeInvalid(42L);
        metrics.closeCampaignWindow(42L);
        metrics.finishCampaign();
        String report = metrics.snapshot("campaign-end");

        assertTrue(report.contains("campaign=p4-test-1"));
        assertTrue(report.contains("guest_epoch=7"));
        assertTrue(report.contains("transport_first=41"));
        assertTrue(report.contains("transport_last=42"));
        assertTrue(report.contains("bridge_slots_received=2"));
        assertTrue(report.contains("bridge_validated=1"));
        assertTrue(report.contains("presenter_received=1"));
        assertTrue(report.contains("bridge_invalid=1"));
        assertTrue(report.contains("bridge_validation_unresolved=0"));
        assertTrue(report.contains("validated_disposition_unresolved=0"));
        assertTrue(report.contains("guest_slots_acquired=1"));
        assertTrue(report.contains("guest_slots_released=1"));
        assertTrue(report.contains("guest_slots_in_flight=0"));
        assertTrue(report.contains("copied=1"));
        assertTrue(report.contains("presented_clean=1"));
        assertTrue(report.contains("terminal_count=2"));
        assertTrue(report.contains("terminal_duplicates=1"));
        assertTrue(report.contains("terminal_missing=0"));
        assertTrue(report.contains("generation_histograms=3{"));
        assertTrue(report.contains("copy_distribution=n=1;min_ns=1000000;"));
        assertTrue(report.contains("present_distribution=n=1;min_ns=2000000;"));
    }

    @Test public void validatedFrameReleasedWithoutSurfaceHasExactlyOneBridgeDisposition() {
        P4MetricsCollector metrics = new P4MetricsCollector(true);
        metrics.beginCampaign("p4-no-surface", 11L);
        metrics.bridgeSlotReceived(1L);
        metrics.bridgeValidated(1L);
        metrics.bridgeReleasedWithoutSurface(1L);
        metrics.closeCampaignWindow(1L);
        metrics.finishCampaign();

        String report = metrics.snapshot("campaign-end");
        assertTrue(report.contains("bridge_slots_received=1"));
        assertTrue(report.contains("bridge_validated=1"));
        assertTrue(report.contains("presenter_received=0"));
        assertTrue(report.contains("released_without_surface=1"));
        assertTrue(report.contains("validated_disposition_unresolved=0"));
        assertTrue(report.contains("terminal_count=1"));
        assertTrue(report.contains("terminal_duplicates=0"));
        assertTrue(report.contains("terminal_missing=0"));
    }

    @Test public void bridgeReconciliationExposesNegativeDeltaInsteadOfClamping() {
        P4MetricsCollector metrics = new P4MetricsCollector(true);
        metrics.beginCampaign("p4-accounting-defect", 12L);
        metrics.bridgeSlotReceived(2L);
        metrics.bridgeValidated(2L);
        metrics.bridgePresenterReceived(2L);
        metrics.bridgeReleasedWithoutSurface(2L);
        metrics.closeCampaignWindow(2L);
        metrics.finishCampaign();

        String report = metrics.snapshot("campaign-end");
        assertTrue(report.contains("validated_disposition_unresolved=-1"));
    }

    @Test public void lifecycleTransitionDropsRemainDistinctTerminalOutcomes() {
        P4MetricsCollector metrics = new P4MetricsCollector(true);
        metrics.beginCampaign("p4-transitions", 3L);
        String[] reasons = {
                "surface-replaced",
                "surface-detached",
                "presenter-invalidated-before-post",
                "uml-guest-stopped"
        };
        for (int i = 0; i < reasons.length; i++) {
            long sequence = i + 1L;
            metrics.bridgeSlotReceived(sequence);
            metrics.bridgeValidated(sequence);
            metrics.bridgePresenterReceived(sequence);
            metrics.dropped(sequence, reasons[i]);
        }
        metrics.closeCampaignWindow(4L);
        metrics.finishCampaign();
        String report = metrics.snapshot("campaign-end");
        assertTrue(report.contains("terminal_count=4"));
        assertTrue(report.contains("terminal_duplicates=0"));
        assertTrue(report.contains("terminal_missing=0"));
        for (String reason : reasons) assertTrue(report.contains(reason + ":1"));
    }

    @Test public void transportSequenceWindowResetsBetweenGuestSessions() {
        P4MetricsCollector metrics = new P4MetricsCollector(true);
        metrics.bridgeSlotReceived(900L);
        metrics.resetTransportSequenceForNewGuest();
        metrics.beginCampaign("p4-next-guest", 2L);
        metrics.bridgeSlotReceived(1L);
        metrics.bridgeInvalid(1L);
        metrics.closeCampaignWindow(1L);
        metrics.finishCampaign();
        String report = metrics.snapshot("campaign-end");
        assertTrue(report.contains("transport_first=0"));
        assertTrue(report.contains("transport_last=1"));
        assertTrue(report.contains("bridge_slots_received=1"));
        assertTrue(report.contains("bridge_invalid=1"));
    }

    @Test public void saturatedThreeBufferPoolIsBoundedAndDropsHaveReasons() {
        P4MetricsCollector metrics = new P4MetricsCollector(true);
        metrics.beginCampaign("p4-saturation", 2L);
        for (long sequence = 1; sequence <= 4; sequence++) metrics.bridgeSlotReceived(sequence);
        metrics.stagingAllocated();
        metrics.stagingAllocated();
        metrics.stagingAllocated();
        metrics.stagingReused();
        metrics.dropped(4L, "staging-pool-exhausted");
        metrics.closeCampaignWindow(4L);
        metrics.finishCampaign();
        String report = metrics.snapshot("campaign-end");
        assertTrue(report.contains("staging_allocations=3"));
        assertTrue(report.contains("staging_buffers_allocated_peak=3"));
        assertTrue(report.contains("dropped_by_reason=staging-pool-exhausted:1"));
        assertTrue(report.contains("terminal_missing=3"));
    }

    @Test public void generationHistogramsRemainBounded() {
        P4MetricsCollector metrics = new P4MetricsCollector(true);
        metrics.beginCampaign("p4-test-bounded", 1L);
        for (long generation = 1; generation <= 100; generation++) {
            metrics.bridgeSlotReceived(generation);
            metrics.copied(generation, generation, generation * 1000L);
        }
        metrics.closeCampaignWindow(100L);
        metrics.finishCampaign();
        String report = metrics.snapshot("campaign-end");
        assertTrue(report.contains("generation_histograms="));
        assertTrue(report.contains("-1{"));
    }
}
