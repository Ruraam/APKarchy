package dev.ruraam.apkarchy;

import org.junit.Test;

import static org.junit.Assert.*;

public final class P4StagingPoolAccountingTest {
    @Test public void allocationBudgetNeverExceedsThreeAndSupportsIdleReplacement() {
        P4StagingPoolAccounting budget = new P4StagingPoolAccounting();
        assertTrue(budget.tryAllocate());
        assertTrue(budget.tryAllocate());
        assertTrue(budget.tryAllocate());
        assertEquals(3, budget.allocated());
        assertFalse(budget.tryAllocate());

        budget.replaceIdle();
        assertEquals(3, budget.allocated());

        budget.discard();
        assertEquals(2, budget.allocated());
        assertTrue(budget.tryAllocate());
        assertEquals(3, budget.allocated());
        assertFalse(budget.tryAllocate());
    }

    @Test public void clearingBudgetReleasesAllTrackedAllocations() {
        P4StagingPoolAccounting budget = new P4StagingPoolAccounting();
        for (int i = 0; i < P4StagingPoolAccounting.MAX_BUFFERS; i++) {
            assertTrue(budget.tryAllocate());
        }
        budget.clear();
        assertEquals(0, budget.allocated());
        assertTrue(budget.tryAllocate());
    }

    @Test(expected = IllegalStateException.class)
    public void allocationUnderflowIsRejected() {
        new P4StagingPoolAccounting().discard();
    }
}
