package dev.ruraam.apkarchy;

import org.junit.Test;
import static org.junit.Assert.*;

public final class P4CampaignCloseControllerTest {
    @Test public void closeCanBeRetriedAfterExplicitFailure() {
        P4CampaignCloseController controller = new P4CampaignCloseController();
        controller.begin("p4-test");
        assertEquals("p4-test", controller.campaignId());
        assertTrue(controller.requestClose());
        assertFalse(controller.requestClose());
        controller.failed();
        assertEquals(P4CampaignCloseController.State.FAILED, controller.state());
        assertTrue(controller.requestClose());
        controller.finished();
        assertEquals(P4CampaignCloseController.State.FINISHED, controller.state());
    }

    @Test public void completedCampaignCannotBeClosedAgain() {
        P4CampaignCloseController controller = new P4CampaignCloseController();
        controller.begin("p4-complete");
        assertTrue(controller.requestClose());
        controller.finished();
        try {
            controller.requestClose();
            fail("finished campaign must not be closed again");
        } catch (IllegalStateException expected) {
            assertEquals(P4CampaignCloseController.State.FINISHED, controller.state());
        }
    }

    @Test public void beginRejectsConcurrentOpenCampaign() {
        P4CampaignCloseController controller = new P4CampaignCloseController();
        controller.begin("p4-one");
        try {
            controller.begin("p4-two");
            fail("second campaign must be rejected");
        } catch (IllegalStateException expected) {
            assertEquals("p4-one", controller.campaignId());
        }
    }
}
