package dev.ruraam.apkarchy;

/** Thread-safe lifecycle for an asynchronous P4 campaign close request. */
final class P4CampaignCloseController {
    enum State { IDLE, OPEN, CLOSING, FINISHED, FAILED }

    private State state = State.IDLE;
    private String campaignId = "none";

    synchronized void begin(String id) {
        if (id == null || id.trim().isEmpty()) throw new IllegalArgumentException("campaign id required");
        if (state == State.OPEN || state == State.CLOSING) {
            throw new IllegalStateException("A P4 campaign is already open");
        }
        campaignId = id;
        state = State.OPEN;
    }

    synchronized boolean requestClose() {
        if (state == State.CLOSING) return false;
        if (state != State.OPEN && state != State.FAILED) {
            throw new IllegalStateException("No P4 campaign can be closed from state " + state);
        }
        state = State.CLOSING;
        return true;
    }

    synchronized void finished() {
        requireClosing();
        state = State.FINISHED;
    }

    synchronized void failed() {
        requireClosing();
        state = State.FAILED;
    }

    synchronized State state() { return state; }
    synchronized String campaignId() { return campaignId; }

    private void requireClosing() {
        if (state != State.CLOSING) throw new IllegalStateException("P4 close is not pending");
    }
}
