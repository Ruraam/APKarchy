package dev.ruraam.apkarchy;

import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;

/**
 * Serialized, last-request-wins lifecycle for a single Surface Presenter.
 * All logging and listener callbacks occur outside the internal monitor.
 */
final class PresenterLifecycleCoordinator<S, P extends PresenterLifecycleCoordinator.Presenter> {
    interface Presenter { void closeAsync(Runnable completion, String dropReason); }
    interface Factory<S, P> {
        P create(S surface, int width, int height, long generation, long presenterId);
    }
    interface Listener<S> {
        void onReady(S surface, int width, int height, long generation);
        void onFailed(S surface, String reason);
    }
    interface Logger { void log(String message); }
    interface Validator<S> { boolean isValid(S surface); }

    enum State { IDLE, CREATING, ACTIVE, RETIRING, STOPPED }

    static final class Snapshot<P> {
        final P presenter;
        final long generation;
        Snapshot(P presenter, long generation) {
            this.presenter = presenter;
            this.generation = generation;
        }
    }

    private static final class Request<S> {
        final long id;
        final S surface;
        final int width;
        final int height;
        final Listener<S> listener;
        Request(long id, S surface, int width, int height, Listener<S> listener) {
            this.id = id; this.surface = surface; this.width = width;
            this.height = height; this.listener = listener;
        }
    }

    private final Object lock = new Object();
    private final Executor executor;
    private final ExecutorService ownedExecutor;
    private final Factory<S, P> factory;
    private final Validator<S> validator;
    private final Logger logger;
    private final Runnable onStopped;
    private Request<S> pending;
    private P active;
    private State state = State.IDLE;
    private long requestSequence;
    private long presenterSequence;
    private long publishedGeneration;
    private boolean stopped;
    private boolean terminalNotified;

    PresenterLifecycleCoordinator(Executor executor, ExecutorService ownedExecutor,
                                   Factory<S, P> factory, Validator<S> validator,
                                   Logger logger, Runnable onStopped) {
        this.executor = executor;
        this.ownedExecutor = ownedExecutor;
        this.factory = factory;
        this.validator = validator;
        this.logger = logger;
        this.onStopped = onStopped;
    }

    void request(S surface, int width, int height, Listener<S> listener) {
        P retire = null;
        long retireId = -1;
        String event;
        synchronized (lock) {
            if (stopped) return;
            long id = ++requestSequence;
            Request<S> replaced = pending;
            pending = surface == null ? null : new Request<>(id, surface, width, height, listener);
            if (active != null) {
                retire = active;
                active = null;
                retireId = presenterSequence;
                state = State.RETIRING;
                event = "APKARCHY_PRESENTER_RETIRING presenter_id=" + retireId
                        + " request=" + id;
            } else {
                event = "APKARCHY_PRESENTER_REQUEST request=" + id
                        + " replaced=" + (replaced == null ? "none" : replaced.id)
                        + " state=" + state;
            }
            if (surface == null) {
                event += " action=detach";
            }
        }
        log(event);
        if (retire != null) {
            final long id = retireId;
            retire.closeAsync(() -> retired(id),
                    surface == null ? "surface-detached" : "surface-replaced");
        } else {
            scheduleCreation();
        }
    }

    Snapshot<P> snapshot() {
        synchronized (lock) {
            return active == null ? null : new Snapshot<>(active, publishedGeneration);
        }
    }

    long publishedGeneration() {
        synchronized (lock) { return publishedGeneration; }
    }

    State state() {
        synchronized (lock) { return state; }
    }

    void shutdown() {
        P retire = null;
        long retireId = -1;
        boolean shutdownNow = false;
        synchronized (lock) {
            if (stopped) return;
            stopped = true;
            pending = null;
            if (active != null) {
                retire = active;
                active = null;
                retireId = presenterSequence;
                state = State.RETIRING;
            } else if (state != State.CREATING && state != State.RETIRING) {
                state = State.STOPPED;
                shutdownNow = true;
            }
        }
        log("APKARCHY_PRESENTER_SERVICE_STOP state=" + state());
        if (retire != null) {
            final long id = retireId;
            retire.closeAsync(() -> retired(id), "uml-guest-stopped");
        } else if (shutdownNow) {
            shutdownExecutor();
        }
    }

    private void scheduleCreation() {
        boolean submit = false;
        long requestId = -1;
        synchronized (lock) {
            if (!stopped && state != State.CREATING && state != State.RETIRING
                    && active == null && pending != null) {
                state = State.CREATING;
                requestId = pending.id;
                submit = true;
            }
        }
        if (!submit) return;
        log("APKARCHY_PRESENTER_STATE state=CREATING request=" + requestId);
        try {
            executor.execute(this::createPending);
        } catch (RejectedExecutionException e) {
            boolean shutdownAfterReject;
            synchronized (lock) {
                if (state == State.CREATING) state = stopped ? State.STOPPED : State.IDLE;
                shutdownAfterReject = stopped;
            }
            log("APKARCHY_PRESENTER_CREATE_REJECTED error=" + e);
            if (shutdownAfterReject) shutdownExecutor();
        }
    }

    private void createPending() {
        final Request<S> request;
        final long candidateGeneration;
        final long presenterId;
        boolean stopBeforeCreate;
        boolean shutdownBeforeCreate;
        synchronized (lock) {
            request = pending;
            shutdownBeforeCreate = stopped;
            stopBeforeCreate = stopped || request == null;
            if (stopBeforeCreate) {
                state = stopped ? State.STOPPED : State.IDLE;
                candidateGeneration = -1;
                presenterId = -1;
            } else {
                candidateGeneration = publishedGeneration + 1;
                presenterId = ++presenterSequence;
            }
        }
        if (stopBeforeCreate) {
            if (shutdownBeforeCreate) shutdownExecutor();
            return;
        }

        P created;
        try {
            created = factory.create(request.surface, request.width, request.height,
                    candidateGeneration, presenterId);
        } catch (RuntimeException e) {
            boolean notify;
            boolean shutdownAfterFailure;
            synchronized (lock) {
                notify = !stopped && pending != null && pending.id == request.id;
                if (notify) pending = null;
                state = stopped ? State.STOPPED : State.IDLE;
                shutdownAfterFailure = stopped;
            }
            log("APKARCHY_PRESENTER_CREATE_FAILED presenter_id=" + presenterId
                    + " request=" + request.id + " error=" + e);
            if (notify && request.listener != null) request.listener.onFailed(request.surface, e.toString());
            if (shutdownAfterFailure) shutdownExecutor(); else scheduleCreation();
            return;
        }

        boolean surfaceValid;
        try {
            surfaceValid = validator.isValid(request.surface);
        } catch (RuntimeException e) {
            surfaceValid = false;
            log("APKARCHY_PRESENTER_SURFACE_VALIDATION_FAILED presenter_id="
                    + presenterId + " error=" + e);
        }
        boolean publish;
        boolean serviceStopped;
        synchronized (lock) {
            serviceStopped = stopped;
            publish = !stopped && pending != null && pending.id == request.id
                    && surfaceValid;
            if (publish) {
                active = created;
                pending = null;
                publishedGeneration = candidateGeneration;
                state = State.ACTIVE;
            } else {
                state = State.RETIRING;
            }
        }
        if (publish) {
            log("APKARCHY_PRESENTER_CREATED presenter_id=" + presenterId
                    + " generation=" + candidateGeneration + " request=" + request.id);
            if (request.listener != null) {
                request.listener.onReady(request.surface, request.width, request.height,
                        candidateGeneration);
            }
        } else {
            log("APKARCHY_PRESENTER_CREATE_ABANDONED presenter_id=" + presenterId
                    + " request=" + request.id + " reason=stale-or-service-stopped");
            created.closeAsync(() -> retired(presenterId),
                    serviceStopped ? "uml-guest-stopped" : "request-superseded");
        }
    }

    private void retired(long presenterId) {
        boolean stopNow;
        synchronized (lock) {
            state = stopped ? State.STOPPED : State.IDLE;
            stopNow = stopped;
        }
        log("APKARCHY_PRESENTER_DESTROY_CONFIRMED presenter_id=" + presenterId);
        if (stopNow) shutdownExecutor(); else scheduleCreation();
    }

    private void shutdownExecutor() {
        synchronized (lock) {
            if (terminalNotified) return;
            terminalNotified = true;
        }
        if (ownedExecutor != null) ownedExecutor.shutdown();
        if (onStopped != null) onStopped.run();
    }

    private void log(String message) {
        if (logger != null) logger.log(message);
    }
}
