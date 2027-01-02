package dev.ruraam.apkarchy;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Binder;
import android.os.IBinder;
import android.os.SystemClock;
import android.view.Surface;
import android.graphics.PixelFormat;
import android.system.Os;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.ByteArrayOutputStream;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicBoolean;

public final class UmlService extends Service {
    public static final String ACTION_START = "dev.ruraam.apkarchy.action.START";
    public static final String EXTRA_KERNEL_VARIANT = "kernelVariant";
    public static final String ACTION_STOP = "dev.ruraam.apkarchy.action.STOP";
    public static final String ACTION_PATCH_ROOTFS = "dev.ruraam.apkarchy.action.PATCH_ROOTFS";
    public static final String ACTION_DEPLOY_AGENT = "dev.ruraam.apkarchy.action.DEPLOY_AGENT";
    public static final String ACTION_ROLLBACK_AGENT = "dev.ruraam.apkarchy.action.ROLLBACK_AGENT";
    public static final String ACTION_INSTALL_P4_PROBE_SUPPORT = "dev.ruraam.apkarchy.action.INSTALL_P4_PROBE_SUPPORT";
    public static final String ACTION_ROLLBACK_P4_PROBE_SUPPORT = "dev.ruraam.apkarchy.action.ROLLBACK_P4_PROBE_SUPPORT";
    public static final String ACTION_INSTALL_HYPRLAND_WATCHER = "dev.ruraam.apkarchy.action.INSTALL_HYPRLAND_WATCHER";
    public static final String ACTION_MCONSOLE_PROBE = "dev.ruraam.apkarchy.action.MCONSOLE_PROBE";
    public static final String EXTRA_MCONSOLE_CMD = "mconsoleCmd";
    public static final String EXTRA_MCONSOLE_SOCKET = "mconsoleSocket";
    private static final long REQUIRED_ROOTFS_BYTES = 19793969152L;
    static final String PREFS = "uml-runtime";
    private static final String TAG = "APKarchy-UML";
    static final long AGENT_MAINTENANCE_TIMEOUT_SECONDS = 240L;
    private static final String CHANNEL = "apkarchy-uml";

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService probeWorker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "apkarchy-mconsole-probe");
        t.setDaemon(true);
        return t;
    });
    private volatile Process process;
    private volatile boolean guestStartPending;
    private volatile boolean agentMaintenancePending;
    private volatile boolean maintenanceProcessProtected;
    private volatile DebaiVhostBackend debaiBackend;
    private volatile DebaiMemoryBridge debaiBridge;
    private final P4MetricsCollector p4Metrics = new P4MetricsCollector(BuildConfig.DEBUG);
    private final P4CampaignCloseController p4CampaignClose = new P4CampaignCloseController();
    private final ScheduledExecutorService p4ProbeExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "apkarchy-p4-probe-monitor");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean p4ProbeRunning = new AtomicBoolean(false);
    private final AtomicLong p4ProbeSequence = new AtomicLong();
    private final ScheduledExecutorService p4CloseExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "apkarchy-p4-campaign-close");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicLong guestSessionEpochSequence = new AtomicLong();
    private final AtomicLong p4CampaignSequence = new AtomicLong();
    private volatile long activeGuestSessionEpoch;
    private volatile boolean stopRequested;
    private final ExecutorService presentationLifecycle =
            Executors.newSingleThreadExecutor(r -> new Thread(r, "apkarchy-presenter-lifecycle"));
    private final ExecutorService presentationLogWriter =
            Executors.newSingleThreadExecutor(r -> {
                Thread thread = new Thread(r, "apkarchy-presenter-log");
                thread.setDaemon(true);
                return thread;
            });
    private final PresenterLifecycleCoordinator<Surface, DebaiSurfacePresenter> presenterLifecycle =
            new PresenterLifecycleCoordinator<>(presentationLifecycle, presentationLifecycle,
                    (surface, width, height, generation, presenterId) -> {
                        if (surface == null || !surface.isValid()) {
                            throw new IllegalStateException("Requested Surface is no longer valid");
                        }
                        return new DebaiSurfacePresenter(surface, width, height, generation,
                                line -> logPresentation("presenter_id=" + presenterId + " " + line), p4Metrics);
                    }, Surface::isValid, this::logPresentation, presentationLogWriter::shutdown);

    private void logPresentation(String line) {
        try {
            presentationLogWriter.execute(() -> appendLogLine(logFile(), line));
        } catch (java.util.concurrent.RejectedExecutionException e) {
            Log.w(TAG, "Presenter log writer already stopped: " + line);
        }
    }

    public String beginP4Campaign() {
        if (!BuildConfig.DEBUG || debaiBridge == null) {
            throw new IllegalStateException("P4 campaign requires a running debug K5 guest");
        }
        long epoch = activeGuestSessionEpoch;
        DebaiMemoryBridge bridge = debaiBridge;
        if (bridge == null || bridge.inFlightSlots() != 0) {
            throw new IllegalStateException("Start P4 only at a bridge slot boundary with no guest lease in flight");
        }
        PresenterLifecycleCoordinator.Snapshot<DebaiSurfacePresenter> snapshot =
                presenterLifecycle.snapshot();
        if (snapshot != null && !snapshot.presenter.isDrained()) {
            throw new IllegalStateException("Start P4 only after the Presenter queue and native post have drained");
        }
        String id = "p4-" + epoch + "-" + SystemClock.elapsedRealtime()
                + "-" + p4CampaignSequence.incrementAndGet();
        if (snapshot != null) snapshot.presenter.beginP4Campaign(id, epoch);
        else p4Metrics.beginCampaign(id, epoch);
        p4CampaignClose.begin(id);
        logPresentation("APKARCHY_P4_CAMPAIGN_STATE campaign=" + id + " state=open");
        logPresentation(p4Metrics.snapshot("campaign-begin"));
        return id;
    }

    /** Records a marker only; the user performs the Android transition separately. */
    public void markP4Transition(String marker) {
        if (!BuildConfig.DEBUG || !p4Metrics.collecting() || marker == null || !marker.matches("[a-z0-9-]{1,48}")) {
            throw new IllegalArgumentException("Invalid P4 transition marker");
        }
        logPresentation("APKARCHY_P4_TRANSITION_MARKER campaign=" + p4Metrics.campaignId()
                + " guest_epoch=" + activeGuestSessionEpoch
                + " transport_seq=" + p4Metrics.lastTransportSequence()
                + " marker=" + marker);
    }

    public void endP4Campaign() {
        if (!BuildConfig.DEBUG) throw new IllegalStateException("P4 campaigns are debug-only");
        if (!p4Metrics.collecting()) throw new IllegalStateException("No active P4 campaign");
        if (!p4CampaignClose.requestClose()) {
            throw new IllegalStateException("P4 campaign close is already pending");
        }
        p4Metrics.closeCampaignWindow(p4Metrics.lastTransportSequence());
        final String campaign = p4CampaignClose.campaignId();
        final long requestedAt = SystemClock.elapsedRealtime();
        logPresentation("APKARCHY_P4_CAMPAIGN_CLOSE_REQUESTED campaign=" + campaign
                + " transport_last=" + p4Metrics.lastTransportSequence());
        p4CloseExecutor.execute(() -> pollP4CampaignClose(campaign, requestedAt));
    }

    private synchronized void pollP4CampaignClose(String campaign, long requestedAt) {
        try {
            if (!p4Metrics.collecting() || !campaign.equals(p4CampaignClose.campaignId())) return;
            PresenterLifecycleCoordinator.Snapshot<DebaiSurfacePresenter> snapshot =
                    presenterLifecycle.snapshot();
            boolean presenterDrained = snapshot == null || snapshot.presenter.isDrained();
            long inFlight = p4Metrics.guestSlotsInFlight();
            if (inFlight == 0L && presenterDrained) {
                p4Metrics.finishCampaign();
                p4CampaignClose.finished();
                logPresentation("APKARCHY_P4_CAMPAIGN_END campaign=" + campaign + " state=finished");
                logPresentation(p4Metrics.snapshot("campaign-end"));
                return;
            }
            long elapsed = SystemClock.elapsedRealtime() - requestedAt;
            if (elapsed >= 30000L) {
                p4CampaignClose.failed();
                logPresentation("APKARCHY_P4_CAMPAIGN_END_ERROR campaign=" + campaign
                        + " state=failed reason=drain-timeout elapsed_ms=" + elapsed
                        + " guest_slots_in_flight=" + inFlight
                        + " presenter_drained=" + presenterDrained);
                return;
            }
            p4CloseExecutor.schedule(() -> pollP4CampaignClose(campaign, requestedAt),
                    100L, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (RuntimeException e) {
            try { p4CampaignClose.failed(); } catch (RuntimeException ignored) {}
            logPresentation("APKARCHY_P4_CAMPAIGN_END_ERROR campaign=" + campaign
                    + " state=failed reason=exception detail=" + e);
        }
    }

    private synchronized void failOpenP4Campaign(String reason) {
        if (!p4Metrics.collecting()) return;
        String campaign = p4CampaignClose.campaignId();
        p4Metrics.closeCampaignWindow(p4Metrics.lastTransportSequence());
        try {
            if (p4CampaignClose.state() == P4CampaignCloseController.State.OPEN) {
                p4CampaignClose.requestClose();
            }
            if (p4CampaignClose.state() == P4CampaignCloseController.State.CLOSING) {
                p4CampaignClose.failed();
            }
        } catch (RuntimeException ignored) { }
        logPresentation("APKARCHY_P4_CAMPAIGN_END_ERROR campaign=" + campaign
                + " state=failed reason=" + reason
                + " guest_slots_in_flight=" + p4Metrics.guestSlotsInFlight());
        p4Metrics.finishCampaign();
        logPresentation(p4Metrics.snapshot("campaign-end-error"));
    }

    /** Queues a validated request for the root-owned watcher to launch Hyprland as alarm (UID 1000). */
    public String requestHyprlandLaunch() {
        Process active = process;
        if (active == null || !active.isAlive()) throw new IllegalStateException("Start the UML guest first");
        File hostfs = new File(new File(getFilesDir(), "uml-runtime"), "hostfs");
        if (!new File(hostfs, "apkarchy-hyprland-service-ready").isFile()) throw new IllegalStateException("Hyprland watcher is not installed");
        File request = new File(hostfs, "apkarchy-hyprland.request");
        File running = new File(hostfs, "apkarchy-hyprland.running");
        File stop = new File(hostfs, "apkarchy-hyprland.stop");
        File refresh = new File(hostfs, "apkarchy-hyprland.refresh");
        if (request.exists() || running.exists()) throw new IllegalStateException("A Hyprland request is already pending");
        if (stop.exists() && !stop.delete()) throw new IllegalStateException("Cannot clear the previous Hyprland stop request");
        if (refresh.exists() && !refresh.delete()) throw new IllegalStateException("Cannot clear the previous Hyprland refresh request");
        String id = "hyprland-" + activeGuestSessionEpoch + "-" + SystemClock.elapsedRealtime();
        File temporary = new File(hostfs, request.getName() + ".tmp");
        try (FileOutputStream output = new FileOutputStream(temporary, false)) {
            output.write(("format=apkarchy-hyprland-launch-v1\nid=" + id + "\n").getBytes(StandardCharsets.UTF_8));
            output.getFD().sync();
        } catch (IOException e) { throw new IllegalStateException("Cannot prepare Hyprland request", e); }
        if (!temporary.renameTo(request)) { temporary.delete(); throw new IllegalStateException("Cannot atomically publish Hyprland request"); }
        appendLogLine(logFile(), "APKARCHY_HYPRLAND_LAUNCH_REQUESTED id=" + id + " requested_uid=1000");
        return id;
    }

    /** Requests a graceful compositor stop; the streamer's inotify watch wakes without polling. */
    public String requestHyprlandStop() {
        Process active = process;
        if (active == null || !active.isAlive()) throw new IllegalStateException("The UML guest is not running");
        File hostfs = new File(new File(getFilesDir(), "uml-runtime"), "hostfs");
        if (!new File(hostfs, "apkarchy-hyprland-service-ready").isFile())
            throw new IllegalStateException("Hyprland watcher is not installed");
        if (!new File(hostfs, "apkarchy-hyprland.running").isFile())
            throw new IllegalStateException("No Hyprland session is running");
        File stop = new File(hostfs, "apkarchy-hyprland.stop");
        if (stop.exists()) throw new IllegalStateException("A Hyprland stop request is already pending");
        String id = "hyprland-stop-" + activeGuestSessionEpoch + "-" + SystemClock.elapsedRealtime();
        File temporary = new File(hostfs, stop.getName() + ".tmp");
        try (FileOutputStream output = new FileOutputStream(temporary, false)) {
            output.write(("format=apkarchy-hyprland-stop-v1\nid=" + id + "\n").getBytes(StandardCharsets.UTF_8));
            output.getFD().sync();
            setHostfsMode(temporary, false);
        } catch (IOException e) { throw new IllegalStateException("Cannot prepare Hyprland stop request", e); }
        if (!temporary.renameTo(stop)) { temporary.delete(); throw new IllegalStateException("Cannot publish Hyprland stop request atomically"); }
        appendLogLine(logFile(), "APKARCHY_HYPRLAND_STOP_REQUESTED id=" + id + " guest_kept_running=true");
        return id;
    }

    /** Queues one bounded 60-second full-screen damage measurement while Hyprland stays running. */
    public String requestFpsMeasurement(int fpsCap) {
        if (fpsCap != 30 && fpsCap != 60)
            throw new IllegalArgumentException("FPS measurement cap must be 30 or 60");
        Process active = process;
        if (active == null || !active.isAlive())
            throw new IllegalStateException("The UML guest is not running");
        File hostfs = new File(new File(getFilesDir(), "uml-runtime"), "hostfs");
        if (!new File(hostfs, "apkarchy-hyprland-service-ready").isFile()
                || !new File(hostfs, "apkarchy-hyprland.running").isFile())
            throw new IllegalStateException("Start the Hyprland session before measuring FPS");
        if (new File(hostfs, "apkarchy-hyprland.stop").exists())
            throw new IllegalStateException("Hyprland is stopping; FPS measurement is unavailable");
        File request = new File(hostfs, "apkarchy-fps-measure.request");
        File running = new File(hostfs, "apkarchy-fps-measure.running");
        if (running.exists())
            throw new IllegalStateException("An FPS measurement is already running");
        if (request.exists() && !request.delete())
            throw new IllegalStateException("Cannot replace the previously consumed FPS request");
        String id = "fps-" + activeGuestSessionEpoch + "-" + SystemClock.elapsedRealtime();
        File temporary = new File(hostfs, request.getName() + ".tmp");
        String payload = "format=apkarchy-fps-measure-v1\nid=" + id
                + "\nfps_cap=" + fpsCap + "\nduration_seconds=60\n";
        try (FileOutputStream output = new FileOutputStream(temporary, false)) {
            output.write(payload.getBytes(StandardCharsets.UTF_8));
            output.getFD().sync();
            setHostfsMode(temporary, false);
            Os.rename(temporary.getAbsolutePath(), request.getAbsolutePath());
        } catch (IOException | android.system.ErrnoException e) {
            temporary.delete();
            throw new IllegalStateException("Cannot publish FPS measurement request", e);
        }
        appendLogLine(logFile(), "APKARCHY_FPS_MEASURE_REQUESTED id=" + id
                + " cap_fps=" + fpsCap + " generator_target_fps=60 duration_s=60 guest_kept_running=true");
        return id;
    }

    /** Requests one forced screencopy after the Android Surface/Presenter is ready again. */
    public void requestHyprlandRefresh() {
        Process active = process;
        if (active == null || !active.isAlive()) return;
        File hostfs = new File(new File(getFilesDir(), "uml-runtime"), "hostfs");
        if (!new File(hostfs, "apkarchy-hyprland-service-ready").isFile()
                || !new File(hostfs, "apkarchy-hyprland.running").isFile()) return;
        File refresh = new File(hostfs, "apkarchy-hyprland.refresh");
        String id = "hyprland-refresh-" + activeGuestSessionEpoch + "-" + SystemClock.elapsedRealtime();
        File temporary = new File(hostfs, refresh.getName() + ".tmp");
        try (FileOutputStream output = new FileOutputStream(temporary, false)) {
            output.write(("format=apkarchy-hyprland-refresh-v1\nid=" + id + "\n").getBytes(StandardCharsets.UTF_8));
            output.getFD().sync();
            setHostfsMode(temporary, false);
            Os.rename(temporary.getAbsolutePath(), refresh.getAbsolutePath());
        } catch (IOException | android.system.ErrnoException e) {
            temporary.delete();
            appendLogLine(logFile(), "APKARCHY_HYPRLAND_REFRESH_REQUEST_FAILED id=" + id + " error=" + e);
            return;
        }
        appendLogLine(logFile(), "APKARCHY_HYPRLAND_REFRESH_REQUESTED id=" + id + " reason=android-surface-ready");
    }

    public String requestP4Probe(int frames) {
        if (!BuildConfig.DEBUG) throw new IllegalStateException("P4 probe is debug-only");
        Process active = process;
        if (active == null || !active.isAlive() || debaiBackend == null || debaiBridge == null) {
            throw new IllegalStateException("K5 UML guest is not ready");
        }
        File hostfs = new File(new File(getFilesDir(), "uml-runtime"), "hostfs");
        File ready = new File(hostfs, "apkarchy-p4-probe-service-ready");
        if (!ready.isFile()) {
            throw new IllegalStateException("P4 guest watcher is not installed; no probe request was queued");
        }
        String id = "p4-probe-" + activeGuestSessionEpoch + "-" + (p4ProbeSequence.get() + 1L);
        P4ProbeRequest request = P4ProbeRequest.create(id, frames, P4ProbeRequest.DEFAULT_TIMEOUT_MS);
        if (!p4ProbeRunning.compareAndSet(false, true)) {
            throw new IllegalStateException("A P4 probe is already running or has an unconfirmed timeout");
        }
        p4ProbeSequence.incrementAndGet();
        File requestFile = new File(hostfs, "apkarchy-p4-probe.request");
        File runningFile = new File(hostfs, "apkarchy-p4-probe.running");
        File resultFile = new File(hostfs, "apkarchy-p4-probe.result");
        if (requestFile.exists() || runningFile.exists()) {
            p4ProbeRunning.set(false);
            throw new IllegalStateException("Guest watcher already has a queued or running probe");
        }
        try {
            if (resultFile.exists() && !resultFile.delete()) {
                throw new IOException("Cannot clear previous P4 probe result");
            }
            File temporary = new File(hostfs, requestFile.getName() + ".tmp");
            try (FileOutputStream output = new FileOutputStream(temporary, false)) {
                output.write(request.serialize().getBytes(StandardCharsets.UTF_8));
                output.getFD().sync();
            }
            if (!temporary.renameTo(requestFile)) throw new IOException("Cannot publish P4 probe request atomically");
        } catch (IOException e) {
            p4ProbeRunning.set(false);
            throw new IllegalStateException("Cannot queue P4 probe: " + e.getMessage(), e);
        }
        appendLogLine(logFile(), "APKARCHY_P4_PROBE_REQUESTED id=" + id
                + " frames=" + frames + " socket=/run/apkarchy/wayland-0 timeout_ms="
                + P4ProbeRequest.DEFAULT_TIMEOUT_MS);
        p4ProbeExecutor.execute(() -> pollP4Probe(id, frames, hostfs, SystemClock.elapsedRealtime()));
        return id;
    }

    private void pollP4Probe(String id, int frames, File hostfs, long startedAt) {
        File resultFile = new File(hostfs, "apkarchy-p4-probe.result");
        if (!processAliveForProbe()) {
            appendLogLine(logFile(), "APKARCHY_P4_PROBE_RESULT id=" + id
                    + " outcome=FAIL reason=guest-stopped exit_code=unknown");
            p4ProbeRunning.set(false);
            return;
        }
        if (resultFile.isFile()) {
            try {
                String result = new String(Files.readAllBytes(resultFile.toPath()), StandardCharsets.UTF_8);
                String resultId = valueAfterLine(result, "id=");
                if (id.equals(resultId)) {
                    String outcome = valueAfterLine(result, "outcome=");
                    String exitCode = valueAfterLine(result, "exit_code=");
                    String reportedFrames = valueAfterLine(result, "frames=");
                    appendLogLine(logFile(), "APKARCHY_P4_PROBE_RESULT id=" + id
                            + " outcome=" + outcome + " exit_code=" + exitCode
                            + " frames=" + reportedFrames);
                    File output = new File(hostfs, "apkarchy-p4-probe.output");
                    if (output.isFile()) {
                        long length = output.length();
                        try (RandomAccessFile input = new RandomAccessFile(output, "r")) {
                            long offset = Math.max(0L, length - 262144L);
                            byte[] bytes = new byte[(int) (length - offset)];
                            input.seek(offset);
                            input.readFully(bytes);
                            appendLogBlock(logFile(), "APKARCHY_P4_PROBE_OUTPUT_BEGIN id=" + id
                                    + " omitted_bytes=" + offset + "\n"
                                    + new String(bytes, StandardCharsets.UTF_8)
                                    + "\nAPKARCHY_P4_PROBE_OUTPUT_END id=" + id);
                        }
                    }
                    p4ProbeRunning.set(false);
                    return;
                }
            } catch (Exception e) {
                appendLogLine(logFile(), "APKARCHY_P4_PROBE_RESULT_READ_FAILED id=" + id + " error=" + e);
                p4ProbeRunning.set(false);
                return;
            }
        }
        long elapsed = SystemClock.elapsedRealtime() - startedAt;
        if (elapsed >= 600000L) {
            appendLogLine(logFile(), "APKARCHY_P4_PROBE_RESULT id=" + id
                    + " outcome=UNKNOWN reason=watcher-timeout elapsed_ms=" + elapsed
                    + " probe_guard=retained-until-guest-restart");
            return; // Do not release the single-run guard while the guest may still be executing.
        }
        p4ProbeExecutor.schedule(() -> pollP4Probe(id, frames, hostfs, startedAt),
                250L, java.util.concurrent.TimeUnit.MILLISECONDS);
    }

    private boolean processAliveForProbe() {
        Process active = process;
        return active != null && active.isAlive();
    }

    private static String valueAfterLine(String text, String prefix) {
        for (String line : text.split("\\r?\n")) {
            if (line.startsWith(prefix)) return line.substring(prefix.length()).trim();
        }
        return "";
    }

    public interface PresentationListener {
        void onPresentationReady(Surface surface, int width, int height, long generation);
        void onPresentationFailed(Surface surface, String reason);
    }

    private volatile long stopRequestedAtMs;
    private final IBinder binder = new LocalBinder();
    private final Object terminalLock = new Object();
    private final CopyOnWriteArrayList<TerminalListener> terminalListeners = new CopyOnWriteArrayList<>();
    private final StringBuilder terminalBuffer = new StringBuilder();
    private volatile InputStream guestConsoleInput;
    private volatile OutputStream guestConsoleOutput;
    private volatile String terminalStatus = "waiting-for-guest";

    public interface TerminalListener {
        void onTerminalData(String text);
        void onTerminalStatus(String status);
    }

    public final class LocalBinder extends Binder {
        public UmlService getService() { return UmlService.this; }
    }

    @Override public IBinder onBind(Intent intent) { return binder; }

    /** A generation is returned only after the Presenter has been created and published. */
    public void requestPresentationSurface(Surface surface, int width, int height,
                                           int format, PresentationListener listener) {
        if (surface != null && (!surface.isValid() || width <= 0 || height <= 0)) {
            throw new IllegalArgumentException("A valid Surface and positive dimensions are required");
        }
        if (surface != null && format != PixelFormat.RGBA_8888) {
            throw new IllegalArgumentException("APKarchy presenter requires RGBA_8888 Surface buffers");
        }
        presenterLifecycle.request(surface, width, height, listener == null ? null
                : new PresenterLifecycleCoordinator.Listener<Surface>() {
                    @Override public void onReady(Surface ready, int w, int h, long generation) {
                        listener.onPresentationReady(ready, w, h, generation);
                    }
                    @Override public void onFailed(Surface failed, String reason) {
                        listener.onPresentationFailed(failed, reason);
                    }
                });
    }

    public void detachPresentationSurface(long generation) {
        PresenterLifecycleCoordinator.Snapshot<DebaiSurfacePresenter> snapshot =
                presenterLifecycle.snapshot();
        if (snapshot == null || snapshot.generation != generation) return;
        presenterLifecycle.request(null, 0, 0, null);
    }

    public void addTerminalListener(TerminalListener listener) {
        if (listener == null) return;
        terminalListeners.addIfAbsent(listener);
        String snapshot;
        synchronized (terminalLock) { snapshot = terminalBuffer.toString(); }
        listener.onTerminalStatus(terminalStatus);
        if (!snapshot.isEmpty()) listener.onTerminalData(snapshot);
    }

    public void removeTerminalListener(TerminalListener listener) {
        terminalListeners.remove(listener);
    }

    public boolean sendTerminalInput(String text) {
        if (text == null) return false;
        synchronized (terminalLock) {
            if (guestConsoleOutput == null) return false;
            try {
                guestConsoleOutput.write(text.getBytes(StandardCharsets.UTF_8));
                guestConsoleOutput.flush();
                return true;
            } catch (IOException e) {
                appendLogLine(logFile(), "APKARCHY_TERMINAL_WRITE_FAILED=" + e);
                setTerminalStatus("terminal-write-error");
                return false;
            }
        }
    }

    public boolean sendTerminalInterrupt() {
        return sendTerminalInput(String.valueOf((char) 3));
    }

    private void setTerminalStatus(String value) {
        terminalStatus = value;
        for (TerminalListener listener : terminalListeners) {
            listener.onTerminalStatus(value);
        }
    }

    private void publishTerminalData(String value) {
        synchronized (terminalLock) {
            terminalBuffer.append(value);
            if (terminalBuffer.length() > 262144) {
                terminalBuffer.delete(0, terminalBuffer.length() - 262144);
            }
        }
        for (TerminalListener listener : terminalListeners) {
            listener.onTerminalData(value);
        }
    }

    private void closeGuestConsole(String reason) {
        InputStream input;
        OutputStream output;
        synchronized (terminalLock) {
            input = guestConsoleInput;
            output = guestConsoleOutput;
            guestConsoleInput = null;
            guestConsoleOutput = null;
        }
        try { if (input != null) input.close(); } catch (IOException ignored) {}
        try { if (output != null) output.close(); } catch (IOException ignored) {}
        setTerminalStatus(reason);
    }

    private void startGuestConsole(File log, Process owner) {
        setTerminalStatus("connecting-stdio-console1");
        Thread connector = new Thread(() -> {
            InputStream input = owner.getInputStream();
            OutputStream output = owner.getOutputStream();
            synchronized (terminalLock) {
                if (process != owner) {
                    try { input.close(); } catch (IOException ignored) {}
                    try { output.close(); } catch (IOException ignored) {}
                    return;
                }
                guestConsoleInput = input;
                guestConsoleOutput = output;
                terminalBuffer.setLength(0);
            }
            appendLogLine(log, "APKARCHY_TERMINAL_TRANSPORT=stdio-console1");
            appendLogLine(log, "APKARCHY_STDIO_DRAIN_STARTED=1 process_alive=" + owner.isAlive());
            setTerminalStatus("connected stdio-console1");
            try {
                long drainedBytes = UmlOutputDrainer.drain(input, log, this::publishTerminalData);
                appendLogLine(log, "APKARCHY_STDIO_DRAIN_EOF bytes=" + drainedBytes);
            } catch (IOException e) {
                appendLogLine(log, "APKARCHY_TERMINAL_PIPE_READ_FAILED=" + e);
                setTerminalStatus("terminal-pipe-read-error");
            } finally {
                closeGuestConsole("guest-console-closed");
            }
        }, "apkarchy-guest-console1");
        connector.setDaemon(true);
        connector.start();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            requestStop(startId);
            return START_NOT_STICKY;
        }
        if (ACTION_MCONSOLE_PROBE.equals(action)) {
            final String probeCmd = intent == null ? null : intent.getStringExtra(EXTRA_MCONSOLE_CMD);
            final String probeSocket = intent == null ? null : intent.getStringExtra(EXTRA_MCONSOLE_SOCKET);
            appendLogLine(logFile(), "APKARCHY_MCONSOLE_PROBE_INTENT_RECEIVED ts_ms=" + System.currentTimeMillis()
                    + " action=" + action
                    + " cmd=" + (probeCmd == null ? "<null>" : probeCmd)
                    + " socket_extra=" + (probeSocket == null ? "<null>" : probeSocket)
                    + " caller=" + (intent == null ? "<null-intent>" : "intent"));
            if (!BuildConfig.DEBUG) {
                appendLogLine(logFile(), "APKARCHY_MCONSOLE_PROBE_REJECTED reason=debug-only");
                return START_NOT_STICKY;
            }
            final Intent probeIntent = intent;
            appendLogLine(logFile(), "APKARCHY_MCONSOLE_PROBE_ENQUEUED ts_ms=" + System.currentTimeMillis() + " executor=probeWorker");
            probeWorker.execute(() -> {
                appendLogLine(logFile(), "APKARCHY_MCONSOLE_PROBE_EXECUTOR_ENTER ts_ms=" + System.currentTimeMillis()
                        + " thread=" + Thread.currentThread().getName());
                runMconsoleProbe(probeIntent);
            });
            return START_NOT_STICKY;
        }
        if (ACTION_DEPLOY_AGENT.equals(action) || ACTION_ROLLBACK_AGENT.equals(action)) {
            Process current = process;
            if (agentMaintenancePending || guestStartPending || (current != null && current.isAlive())) {
                appendLogLine(logFile(), "APKARCHY_AGENT_MAINTENANCE_REFUSED=guest-or-maintenance-active");
                return START_NOT_STICKY;
            }
            agentMaintenancePending = true;
            startForegroundCompat();
            worker.execute(() -> maintainAgent(startId, ACTION_ROLLBACK_AGENT.equals(action)));
            return START_NOT_STICKY;
        }
        if (ACTION_INSTALL_P4_PROBE_SUPPORT.equals(action)
                || ACTION_ROLLBACK_P4_PROBE_SUPPORT.equals(action)) {
            Process current = process;
            if (agentMaintenancePending || guestStartPending
                    || (current != null && current.isAlive())) {
                appendLogLine(logFile(), "APKARCHY_P4_PROBE_MAINTENANCE_REFUSED=guest-or-maintenance-active");
                return START_NOT_STICKY;
            }
            agentMaintenancePending = true;
            startForegroundCompat();
            worker.execute(() -> maintainP4ProbeSupport(startId,
                    ACTION_ROLLBACK_P4_PROBE_SUPPORT.equals(action)));
            return START_NOT_STICKY;
        }
        if (ACTION_INSTALL_HYPRLAND_WATCHER.equals(action)) {
            Process current = process;
            if (agentMaintenancePending || guestStartPending
                    || (current != null && current.isAlive())) {
                appendLogLine(logFile(), "APKARCHY_HYPRLAND_WATCHER_MAINTENANCE_REFUSED=guest-or-maintenance-active");
                return START_NOT_STICKY;
            }
            agentMaintenancePending = true;
            startForegroundCompat();
            worker.execute(() -> maintainHyprlandWatcher(startId, false));
            return START_NOT_STICKY;
        }
        if (ACTION_PATCH_ROOTFS.equals(action)) {
            if (agentMaintenancePending) {
                appendLogLine(logFile(), "APKARCHY_ROOTFS_PATCH_REFUSED=agent-maintenance-active");
                return START_NOT_STICKY;
            }
            Process current = process;
            if (current != null && current.isAlive()) {
                stopRequested = true;
                stopRequestedAtMs = SystemClock.elapsedRealtime();
                File request = new File(new File(new File(getFilesDir(), "uml-runtime"), "hostfs"),
                        "apkarchy-shutdown.request");
                try (FileOutputStream out = new FileOutputStream(request, false)) {
                    out.write("poweroff\n".getBytes(StandardCharsets.UTF_8));
                    out.getFD().sync();
                    appendLogLine(logFile(), "APKARCHY_PATCH_WAITING_FOR_GUEST_SHUTDOWN=1");
                } catch (IOException e) {
                    appendLogLine(logFile(), "APKARCHY_PATCH_SHUTDOWN_REQUEST_FAILED=" + e);
                    current.destroy();
                }
            }
            startForegroundCompat();
            worker.execute(() -> patchGuestRootfs(startId));
            return START_NOT_STICKY;
        }
        Process current = process;
        if (agentMaintenancePending || guestStartPending || (current != null && current.isAlive())) {
            appendLogLine(logFile(), "APKARCHY_START_REFUSED=guest-or-maintenance-active");
            return START_NOT_STICKY;
        }
        stopRequested = false;
        String requestedKernelVariant = intent == null ? null : intent.getStringExtra(EXTRA_KERNEL_VARIANT);
        final String kernelVariant = resolveKernelVariant(requestedKernelVariant);
        startForegroundCompat();
        setState("starting");
        guestStartPending = true;
        worker.execute(() -> startGuest(startId, kernelVariant));
        return START_NOT_STICKY;
    }

    static String resolveKernelVariant(String requestedKernelVariant) {
        if (UmlKernelCommand.KERNEL_M1.equals(requestedKernelVariant)) return UmlKernelCommand.KERNEL_M1;
        if (UmlKernelCommand.KERNEL_V0_HOSTLINK.equals(requestedKernelVariant)) return UmlKernelCommand.KERNEL_V0_HOSTLINK;
        if (UmlKernelCommand.KERNEL_V1_VENUS.equals(requestedKernelVariant)) return UmlKernelCommand.KERNEL_V1_VENUS;
        return UmlKernelCommand.KERNEL_K5;
    }

    private static boolean isDebaiVariant(String kernelVariant) {
        return UmlKernelCommand.KERNEL_K5.equals(kernelVariant)
                || UmlKernelCommand.KERNEL_M1.equals(kernelVariant)
                || UmlKernelCommand.KERNEL_V0_HOSTLINK.equals(kernelVariant)
                || UmlKernelCommand.KERNEL_V1_VENUS.equals(kernelVariant);
    }

    private static boolean isHostlinkVariant(String kernelVariant) {
        return UmlKernelCommand.KERNEL_V0_HOSTLINK.equals(kernelVariant)
                || UmlKernelCommand.KERNEL_V1_VENUS.equals(kernelVariant);
    }

    private File v0HostlinkDir() {
        return new File(new File(getFilesDir(), "uml-runtime"), "v0-hostlink");
    }

    private void stageV0HostlinkAssets(File hostfsDir, File log) {
        File dir = v0HostlinkDir();
        if (!dir.exists() && !dir.mkdirs()) throw new IllegalStateException("Cannot create V0 hostlink dir: " + dir);
        // Clean stale sockets/files but keep dir.
        File[] children = dir.listFiles();
        if (children != null) {
            for (File c : children) {
                if (!c.delete()) appendLogLine(log, "APKARCHY_V0_CLEANUP_WARN=" + c.getName());
            }
        }
        // Stage guest test binary + sources outside rootfs (hostfs/app runtime dir).
        // Host server is executed from nativeLibraryDir (jniLib), never from filesDir (W^X).
        copyAssetToFile("v0-hostlink/hostlink_v0_guest_test", new File(dir, "hostlink_v0_guest_test"), log);
        copyAssetToFile("v0-hostlink/hostlink_v0_test.c", new File(dir, "hostlink_v0_test.c"), log);
        copyAssetToFile("v0-hostlink/hostlink_v0_host.c", new File(dir, "hostlink_v0_host.c"), log);
        // Guest binary staged into hostfs (mounted in guest) - outside rootfs image.
        File guestBin = new File(hostfsDir, "hostlink_v0_guest_test");
        copyAssetToFile("v0-hostlink/hostlink_v0_guest_test", guestBin, log);
        makeExecutable(guestBin);
        appendLogLine(log, "APKARCHY_V0_HOSTLINK_STAGED=1 dir=" + dir.getAbsolutePath()
                + " guest_bin=" + guestBin.getAbsolutePath() + " host_server=nativeLibraryDir/libv0hostlink_server.so");
    }

    private void copyAssetToFile(String assetName, File out, File log) {
        try (java.io.InputStream in = getAssets().open(assetName);
             java.io.OutputStream os = new java.io.FileOutputStream(out)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) >= 0) os.write(buf, 0, n);
        } catch (Exception e) {
            appendLogLine(log, "APKARCHY_V0_ASSET_STAGE_FAILED asset=" + assetName + " err=" + e);
            throw new IllegalStateException("Missing V0 asset: " + assetName, e);
        }
    }

    private void makeExecutable(File f) {
        if (!f.setExecutable(true, false)) {
            // best effort; will fail clearly when exec'd
        }
    }

    private Process v0HostTestProcess;
    private void startV0HostTestServer(File log) {
        stopV0HostTestServer(log);
        File dir = v0HostlinkDir();
        // Execute from nativeLibraryDir (APK jniLib) - never from filesDir (Android W^X blocks exec).
        File bin = new File(getApplicationInfo().nativeLibraryDir, "libv0hostlink_server.so");
        if (!bin.canExecute()) {
            appendLogLine(log, "APKARCHY_V0_HOST_TEST_START_FAILED err=missing_or_not_executable path=" + bin.getAbsolutePath());
            return;
        }
        try {
            ProcessBuilder pb = new ProcessBuilder(bin.getAbsolutePath(), dir.getAbsolutePath(), "v0-hostlink-test");
            pb.redirectErrorStream(true);
            pb.directory(dir);
            v0HostTestProcess = pb.start();
            appendLogLine(log, "APKARCHY_V0_HOST_TEST_STARTED pid=" + v0HostTestProcess.hashCode()
                    + " bin=" + bin.getAbsolutePath()
                    + " socket=" + new File(dir, "v0-hostlink-test").getAbsolutePath());
            final Process p = v0HostTestProcess;
            worker.execute(() -> {
                try (java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream()))) {
                    String line;
                    while ((line = br.readLine()) != null) appendLogLine(log, "APKARCHY_V0_HOST_TEST " + line);
                } catch (Exception ignored) {}
                try { int rc = p.waitFor(); appendLogLine(log, "APKARCHY_V0_HOST_TEST_EXIT rc=" + rc); }
                catch (Exception ignored) {}
            });
        } catch (Exception e) {
            appendLogLine(log, "APKARCHY_V0_HOST_TEST_START_FAILED err=" + e);
        }
    }

    private void stopV0HostTestServer(File log) {
        Process p = v0HostTestProcess;
        v0HostTestProcess = null;
        if (p != null) {
            p.destroy();
            appendLogLine(log, "APKARCHY_V0_HOST_TEST_STOPPED");
        }
    }

    // V1 Venus (hostlink transport) - separate experimental mode. No X11. No rootfs mutation.
    private Process v1VenusProcess;
    private void stageV1VenusAssets(File hostfsDir, File log) {
        File dir = v0HostlinkDir(); // same dedicated hostlink dir (passed to kernel)
        if (!dir.exists() && !dir.mkdirs()) throw new IllegalStateException("Cannot create V1 hostlink dir: " + dir);
        File v1 = new File(hostfsDir, "v1-venus");
        if (!v1.exists() && !v1.mkdirs()) throw new IllegalStateException("Cannot create V1 hostfs dir: " + v1);
        String[] assets = {
                "v1-venus/virtio_icd.aarch64.json",
                "v1-venus/libvulkan_virtio.so",
                "v1-venus/venus_v1_guest_test.sh",
                "v1-venus/SHA256SUMS",
                "v1-venus/SOURCES.txt"
        };
        int staged = 0;
        for (String a : assets) {
            File out = new File(v1, a.substring(a.indexOf('/') + 1));
            try {
                copyAssetToFile(a, out, log);
                if (out.getName().endsWith(".so") || out.getName().endsWith(".sh")) makeExecutable(out);
                staged++;
            } catch (Exception e) {
                if (a.endsWith("SOURCES.txt") || a.endsWith("SHA256SUMS")) {
                    appendLogLine(log, "APKARCHY_V1_ASSET_OPTIONAL_MISSING asset=" + a);
                } else {
                    throw e;
                }
            }
        }
        appendLogLine(log, "APKARCHY_V1_VENUS_STAGED=1 hostfs=" + v1.getAbsolutePath() + " staged=" + staged
                + " server=nativeLibraryDir/libvirgl_render_server.so socket=v1-venus");
    }

    private void startV1VenusServer(File log) {
        stopV1VenusServer(log);
        File dir = v0HostlinkDir();
        File bin = new File(getApplicationInfo().nativeLibraryDir, "libvirgl_render_server.so");
        if (!bin.canExecute()) {
            appendLogLine(log, "APKARCHY_V1_VENUS_START_FAILED err=missing_or_not_executable path=" + bin.getAbsolutePath());
            return;
        }
        try {
            // virglrenderer render server (Venus). Socket created in app-private hostlink dir.
            ProcessBuilder pb = new ProcessBuilder(
                    bin.getAbsolutePath(),
                    "--no-virgl", "--venus",
                    "--socket-path", dir.getAbsolutePath(),
                    "--socket-name", "v1-venus");
            pb.redirectErrorStream(true);
            pb.directory(dir);
            pb.environment().put("VIRGL_LOG_LEVEL", "info");
            v1VenusProcess = pb.start();
            appendLogLine(log, "APKARCHY_V1_VENUS_STARTED pid=" + v1VenusProcess.hashCode()
                    + " bin=" + bin.getAbsolutePath()
                    + " socket=" + new File(dir, "v1-venus").getAbsolutePath());
            final Process p = v1VenusProcess;
            worker.execute(() -> {
                try (java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream()))) {
                    String line;
                    while ((line = br.readLine()) != null) appendLogLine(log, "APKARCHY_V1_VENUS " + line);
                } catch (Exception ignored) {}
                try { int rc = p.waitFor(); appendLogLine(log, "APKARCHY_V1_VENUS_EXIT rc=" + rc); }
                catch (Exception ignored) {}
            });
        } catch (Exception e) {
            appendLogLine(log, "APKARCHY_V1_VENUS_START_FAILED err=" + e);
        }
    }

    private void stopV1VenusServer(File log) {
        Process p = v1VenusProcess;
        v1VenusProcess = null;
        if (p != null) {
            p.destroy();
            appendLogLine(log, "APKARCHY_V1_VENUS_STOPPED");
        }
    }

    private void requestStop(int startId) {
        stopRequested = true;
        stopRequestedAtMs = SystemClock.elapsedRealtime();
        setState("stopping");
        Process current = process;
        if (current != null && current.isAlive()) {
            appendLogLine(logFile(), "STOP_REQUESTED pid=" + safePid(current) + " method=hostfs-systemd-poweroff");
            File request = new File(new File(new File(getFilesDir(), "uml-runtime"), "hostfs"),
                    "apkarchy-shutdown.request");
            try (FileOutputStream out = new FileOutputStream(request, false)) {
                out.write("poweroff\n".getBytes(StandardCharsets.UTF_8));
                out.getFD().sync();
            } catch (IOException e) {
                appendLogLine(logFile(), "APKARCHY_SHUTDOWN_REQUEST_FAILED=" + e);
            }
        } else {
            appendLogLine(logFile(), "STOP_REQUESTED no-live-process");
            setState("stopped");
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelfResult(startId);
        }
    }

    private void startForegroundCompat() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.createNotificationChannel(
                    new NotificationChannel(CHANNEL, "APKarchy UML", NotificationManager.IMPORTANCE_LOW));
        }
        Notification notification = new Notification.Builder(this, CHANNEL)
                .setContentTitle("APKarchy")
                .setContentText("UML guest en cours d'exécution")
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(1, notification);
        }
    }

    private void startGuest(int startId, String kernelVariant) {
        File logs = new File(getFilesDir(), "logs");
        File log = logFile();
        long startedAt = SystemClock.elapsedRealtime();
        try {
            makeDirectory(logs);
            appendSessionHeader(log);

            Process stale = process;
            if (stale != null && stale.isAlive()) {
                appendLogLine(log, "APKARCHY_STALE_PROCESS pid=" + safePid(stale) + " destroying");
                stale.destroy();
                try { stale.waitFor(3, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
                if (stale.isAlive()) {
                    stale.destroyForcibly();
                }
            }

            File nativeDir = new File(getApplicationInfo().nativeLibraryDir);
            File guest = ensureGuestImage();
            File runtime = new File(getFilesDir(), "uml-runtime");
            resetHostfs(runtime);
            requireBtrfs(guest);

            String vhostSocket = null;
            if (isDebaiVariant(kernelVariant)) {
                final DebaiVhostBackend[] backendHolder = new DebaiVhostBackend[1];
                p4Metrics.resetTransportSequenceForNewGuest();
                activeGuestSessionEpoch = guestSessionEpochSequence.incrementAndGet();
                DebaiMemoryBridge bridge = new DebaiMemoryBridge((slotId, frameSequence) -> {
                    DebaiVhostBackend active = backendHolder[0];
                    if (active == null) throw new IllegalStateException("DebAI backend is not initialized");
                    active.releaseSlot(slotId, frameSequence);
                }, new DebaiMemoryBridge.FrameListener() {
                    @Override public void onFrame(DebaiMemoryBridge.Frame frame) {
                        PresenterLifecycleCoordinator.Snapshot<DebaiSurfacePresenter> snapshot =
                                presenterLifecycle.snapshot();
                        DebaiSurfacePresenter presenter = snapshot == null ? null : snapshot.presenter;
                        long generation = snapshot == null
                                ? presenterLifecycle.publishedGeneration() : snapshot.generation;
                        if (presenter == null) {
                            p4Metrics.bridgeReleasedWithoutSurface(frame.frameSequence);
                            appendLogLine(log, "APKARCHY_DEBAI_FRAME_VALIDATED slot="
                                    + frame.layout.slotId + " seq=" + frame.frameSequence
                                    + " size=" + frame.layout.size
                                    + " action=release-without-surface");
                            try {
                                frame.close();
                                appendLogLine(log, "APKARCHY_BUFFER_RELEASED seq=" + frame.frameSequence
                                        + " generation=" + generation
                                        + " action=slot-return reason=no-surface");
                            } catch (RuntimeException e) {
                                appendLogLine(log, "APKARCHY_DEBAI_RELEASE_FAILED slot="
                                        + frame.layout.slotId + " seq=" + frame.frameSequence
                                        + " error=" + e.getMessage());
                            }
                            return;
                        }
                        appendLogLine(log, "APKARCHY_DEBAI_FRAME_VALIDATED slot="
                                + frame.layout.slotId + " seq=" + frame.frameSequence
                                + " size=" + frame.layout.size + " action=surface-copy");
                        p4Metrics.bridgePresenterReceived(frame.frameSequence);
                        presenter.present(frame, generation);
                    }

                    @Override public void onRejected(long slotId, long frameSequence, String reason) {
                        appendLogLine(log, "APKARCHY_DEBAI_FRAME_REJECTED slot=" + slotId
                                + " seq=" + frameSequence + " reason=" + reason);
                    }

                    @Override public void onFailure(String reason) {
                        appendLogLine(log, "APKARCHY_DEBAI_BRIDGE_FAILED=" + reason);
                    }
                }, p4Metrics);
                DebaiVhostBackend backend = new DebaiVhostBackend(nativeDir, runtime, log, bridge);
                backendHolder[0] = backend;
                debaiBridge = bridge;
                debaiBackend = backend;
                PresenterLifecycleCoordinator.Snapshot<DebaiSurfacePresenter> presenterSnapshot =
                        presenterLifecycle.snapshot();
                if (presenterSnapshot != null) {
                    presenterSnapshot.presenter.resumeGuestFrames();
                }
                backend.start(UmlKernelCommand.KERNEL_M1.equals(kernelVariant));
                vhostSocket = DebaiVhostBackend.socketPaths(runtime)[0].getAbsolutePath();
                appendLogLine(log, "APKARCHY_DEBAI_BACKEND_READY=1 socket=" + vhostSocket);
                if (UmlKernelCommand.KERNEL_M1.equals(kernelVariant)) {
                    appendLogLine(log, "APKARCHY_M1_PRODUCER_SCHEDULED session_epoch=" + activeGuestSessionEpoch
                            + " session_start_uptime_ms=" + startedAt);
                    M1PhysmemProducer.startAsync(startedAt, activeGuestSessionEpoch);
                }
            }

            int memoryMib = UmlKernelCommand.DEFAULT_MEMORY_MIB; // 2 GiB for compositor first-frame headroom.
            int cpus = UmlKernelCommand.DEFAULT_CPUS;
            boolean seccompRequested = true;
            String v0HostlinkDir = UmlKernelCommand.KERNEL_V0_HOSTLINK.equals(kernelVariant)
                    ? v0HostlinkDir().getAbsolutePath() : null;
            if (v0HostlinkDir != null) {
                File d = new File(v0HostlinkDir);
                if (!d.exists() && !d.mkdirs()) throw new IllegalStateException("Cannot create V0 hostlink dir");
            }
            UmlKernelCommand.Result command = UmlKernelCommand.create(new UmlKernelCommand.Config(
                    nativeDir, runtime, guest, memoryMib, cpus, seccompRequested, "/init", log,
                    kernelVariant, vhostSocket, java.util.Collections.emptyList(), java.util.Collections.emptyList(),
                    v0HostlinkDir));

            // UmlKernelCommand.create() deliberately requires an empty hostfs. Stage
            // optional tools only after that contract has been checked, but before UML starts.
            if (UmlKernelCommand.KERNEL_K5.equals(kernelVariant) || UmlKernelCommand.KERNEL_M1.equals(kernelVariant) || UmlKernelCommand.KERNEL_V0_HOSTLINK.equals(kernelVariant)) {
                stageWaylandProbe(command.hostfsDir, log);
                stageHyprlandFirstFrame(command.hostfsDir, log);
                stageP4ProbeSupport(command.hostfsDir, log);
                if (UmlKernelCommand.KERNEL_M1.equals(kernelVariant)) {
                    appendLogLine(log, "APKARCHY_M1_FRAME_RUNTIME_STAGED=1 hostfs=" + command.hostfsDir.getAbsolutePath()
                            + " note=see_APKARCHY_HYPRLAND_SOFTWARE_SUPPORT_STAGED_for_missing_assets");
                }
                if (UmlKernelCommand.KERNEL_V0_HOSTLINK.equals(kernelVariant)) {
                    stageV0HostlinkAssets(command.hostfsDir, log);
                    startV0HostTestServer(log);
                }
            }

            StringBuilder prelude = new StringBuilder();
            prelude.append("APKARCHY_SESSION_START utc=").append(utcNow()).append('\n');
            prelude.append("APKARCHY_PACKAGE=").append(getPackageName())
                    .append(" version=").append(BuildConfig.VERSION_NAME)
                    .append(" versionCode=").append(BuildConfig.VERSION_CODE).append('\n');
            prelude.append("APKARCHY_ANDROID sdk=").append(Build.VERSION.SDK_INT)
                    .append(" device=").append(Build.MANUFACTURER).append('/').append(Build.MODEL)
                    .append(" abi=").append(Build.SUPPORTED_ABIS[0]).append('\n');
            prelude.append("APKARCHY_MEMORY_REQUESTED_MIB=").append(memoryMib).append('\n');
            prelude.append("APKARCHY_CPUS_REQUESTED=").append(cpus).append('\n');
            prelude.append("APKARCHY_SECCOMP_REQUESTED=").append(seccompRequested).append('\n');
            prelude.append("APKARCHY_MODE_REQUESTED=").append(command.requestedMode).append('\n');
            prelude.append("APKARCHY_KERNEL_VARIANT=").append(kernelVariant).append('\n');
            prelude.append("APKARCHY_DEBAI_BACKEND=").append(isDebaiVariant(kernelVariant)).append('\n');
            if (UmlKernelCommand.KERNEL_V0_HOSTLINK.equals(kernelVariant)) {
                prelude.append("APKARCHY_V0_HOSTLINK_DIR=").append(v0HostlinkDir().getAbsolutePath()).append('\n');
                prelude.append("APKARCHY_V0_HOSTLINK_SOCKET=").append(new File(v0HostlinkDir(),"v0-hostlink-test").getAbsolutePath()).append('\n');
                prelude.append("APKARCHY_V0_MODE=experimental_disabled_by_default_explicit_only\n");
            }
            boolean tmpIsTmpfs = isTmpfs(command.tmpDir);
            prelude.append("APKARCHY_TMPDIR=").append(command.tmpDir.getAbsolutePath()).append('\n');
            prelude.append("APKARCHY_TMPDIR_IS_TMPFS=").append(tmpIsTmpfs).append('\n');
            if (!tmpIsTmpfs) {
                prelude.append("APKARCHY_TMPDIR_NOTE=app-private dir is not tmpfs; no rootless Android tmpfs available, UML warning is documented\n");
            }
            prelude.append("APKARCHY_HOSTFS=").append(command.hostfsDir.getAbsolutePath()).append('\n');
            prelude.append("APKARCHY_ROOTFS=").append(guest.getAbsolutePath())
                    .append(" bytes=").append(guest.length()).append('\n');
            prelude.append("APKARCHY_CMD=").append(join(command.command)).append('\n');
            appendLogBlock(log, prelude.toString());
            Log.i(TAG, "Starting UML: mode=" + command.requestedMode + " cpus=" + cpus + " mem=" + memoryMib + "M");

            if (stopRequested) {
                setState("stopped");
                return;
            }

            appendHostMemorySnapshot(log, "before-uml-start");
            process = command.builder.start();
            startGuestConsole(log, process);
            appendHostMemorySnapshot(log, "after-uml-start");
            long pid = safePid(process);
            setState("uml-process-running");
            setPref("pid", String.valueOf(pid));
            setPref("exitCode", "");
            appendLogLine(log, "APKARCHY_PROCESS_PID=" + pid);

            boolean systemdReadyLogged = false;
            boolean debaiAgentReadyLogged = false;
            boolean debaiAgentUnitStartedLogged = false;
            boolean debaiDeviceReadyLogged = false;
            boolean debaiDeviceTimeoutLogged = false;
            boolean debaiAgentLaunchLogged = false;
            File debaiAgentLog = new File(command.hostfsDir, "debai-agent.log");
            File debaiAgentUnitStarted = new File(command.hostfsDir, "apkarchy-debai-agent-unit-started");
            File debaiDeviceReady = new File(command.hostfsDir, "apkarchy-debai-device-ready");
            File debaiDeviceTimeout = new File(command.hostfsDir, "apkarchy-debai-device-timeout");
            File debaiAgentLaunch = new File(command.hostfsDir, "apkarchy-debai-agent-launch-attempted");
            long debaiAgentLogOffset = 0L;
            boolean shutdownFallbackTriggered = false;
            int exit;
            long nextHostMemorySampleAt = SystemClock.elapsedRealtime() + 5000L;
            while (true) {
                if (process.waitFor(1, java.util.concurrent.TimeUnit.SECONDS)) {
                    exit = process.exitValue();
                    break;
                }
                if (SystemClock.elapsedRealtime() >= nextHostMemorySampleAt) {
                    appendHostMemorySnapshot(log, "uml-running");
                    nextHostMemorySampleAt = SystemClock.elapsedRealtime() + 5000L;
                }
                if (!systemdReadyLogged && readLog(log).contains("APKARCHY_SYSTEMD_READY")) {
                    systemdReadyLogged = true;
                    setState("guest-ready-systemd");
                    appendLogLine(log, "APKARCHY_HOST_SYSTEMD_READY=1 source=console");
                }
                if (!systemdReadyLogged) {
                    GuestMarkers liveMarkers = GuestMarkers.parse("", command.hostfsDir);
                    if (liveMarkers.guestReady && liveMarkers.btrfsMounted && liveMarkers.rootRw) {
                        systemdReadyLogged = true;
                        setState("guest-ready-systemd");
                        appendLogLine(log, "APKARCHY_HOST_SYSTEMD_READY=1 source=hostfs-witness");
                    }
                }
                if (isDebaiVariant(kernelVariant)) {
                    // HostFS witnesses distinguish a missing VirtIO device from an agent
                    // startup/runtime failure; no console or PTY is used as control transport.
                    if (!debaiAgentUnitStartedLogged && debaiAgentUnitStarted.isFile()) {
                        debaiAgentUnitStartedLogged = true;
                        appendLogLine(log, "APKARCHY_DEBAI_AGENT_UNIT_STARTED=1 source=hostfs-witness");
                    }
                    if (!debaiDeviceReadyLogged && debaiDeviceReady.isFile()) {
                        debaiDeviceReadyLogged = true;
                        appendLogLine(log, "APKARCHY_DEBAI_DEVICE_READY=1 node=/dev/debai-wl source=hostfs-witness");
                    }
                    if (!debaiDeviceTimeoutLogged && debaiDeviceTimeout.isFile()) {
                        debaiDeviceTimeoutLogged = true;
                        appendLogLine(log, "APKARCHY_DEBAI_DEVICE_TIMEOUT=1 node=/dev/debai-wl");
                    }
                    if (!debaiAgentLaunchLogged && debaiAgentLaunch.isFile()) {
                        debaiAgentLaunchLogged = true;
                        appendLogLine(log, "APKARCHY_DEBAI_AGENT_LAUNCH_ATTEMPTED=1 source=hostfs-witness");
                    }
                    if (debaiAgentLog.isFile()) {
                        // Mirror guest-agent transport diagnostics into the main log so the
                        // Android "Copier log" action captures both host and guest evidence.
                        debaiAgentLogOffset = mirrorDebaiAgentLog(debaiAgentLog, log, debaiAgentLogOffset);
                    }
                }
                if (isDebaiVariant(kernelVariant)
                        && !debaiAgentReadyLogged && debaiAgentLog.isFile()
                        && readLog(debaiAgentLog).contains("agent listening on ")) {
                    debaiAgentReadyLogged = true;
                    appendLogLine(log, "APKARCHY_DEBAI_AGENT_READY=1 endpoint=/run/apkarchy/wayland-0");
                }
                if (stopRequested && !shutdownFallbackTriggered
                        && SystemClock.elapsedRealtime() - stopRequestedAtMs > 30000L) {
                    shutdownFallbackTriggered = true;
                    appendLogLine(log, "APKARCHY_SHUTDOWN_TIMEOUT fallback=process-destroy");
                    process.destroy();
                    if (!process.waitFor(3, java.util.concurrent.TimeUnit.SECONDS)) {
                        process.destroyForcibly();
                    }
                }
            }
            long elapsedMs = SystemClock.elapsedRealtime() - startedAt;
            appendHostMemorySnapshot(log, "after-uml-exit");
            appendLmkDiagnostics(log);
            closeGuestConsole("guest-exited");
            process = null;
            setPref("exitCode", String.valueOf(exit));

            String output = readLog(log);
            GuestMarkers markers = GuestMarkers.parse(output, command.hostfsDir);
            ModeObservation mode = ModeObservation.observe(output, command.requestedMode, seccompRequested);

            StringBuilder summary = new StringBuilder();
            summary.append("APKARCHY_PROCESS_EXIT=").append(exit).append('\n');
            summary.append("APKARCHY_ELAPSED_MS=").append(elapsedMs).append('\n');
            summary.append("APKARCHY_MODE_EFFECTIVE=").append(mode.effective).append('\n');
            summary.append("APKARCHY_PTRACE_DETECTED=").append(mode.ptraceDetected).append('\n');
            summary.append("APKARCHY_SECCOMP_INDICATOR=").append(mode.seccompIndicator).append('\n');
            summary.append("APKARCHY_GUEST_INIT_STARTED=").append(markers.initStarted).append('\n');
            summary.append("APKARCHY_ROOTFS_BTRFS_MOUNTED=").append(markers.btrfsMounted).append('\n');
            summary.append("APKARCHY_ROOTFS_RW=").append(markers.rootRw).append('\n');
            summary.append("APKARCHY_GUEST_READY=").append(markers.guestReady).append('\n');
            summary.append("APKARCHY_WITNESS=").append(markers.witness).append('\n');
            summary.append("APKARCHY_GUEST_READINESS_SOURCE=").append("hostfs-ready".equals(markers.witness) ? "hostfs-witness" : "console").append('\n');
            summary.append("APKARCHY_GUEST_CPU_COUNT=").append(markers.cpuCount).append('\n');
            summary.append("APKARCHY_GUEST_MEM_TOTAL_KB=").append(markers.memTotalKb).append('\n');
            appendLogBlock(log, summary.toString());

            if (stopRequested) {
                setState("stopped-by-user");
                Log.i(TAG, "UML stopped by user, exit=" + exit);
            } else if (mode.ptraceDetected && seccompRequested) {
                setState("seccomp-fallback-ptrace");
                Log.e(TAG, "Seccomp requested but ptrace fallback detected; exit=" + exit);
            } else if (seccompRequested && !mode.seccompConfirmed()) {
                // No ptrace string, but no seccomp proof either: do not claim success.
                // Keep state explicit so SMP qualification is not silently accepted.
                if (markers.guestReady) {
                    setState("guest-ready-mode-unconfirmed");
                } else {
                    setState("guest-boot-failed-mode-unconfirmed");
                }
                Log.e(TAG, "Seccomp requested but not confirmed; ptrace=" + mode.ptraceDetected + " exit=" + exit);
            } else if (markers.guestReady && markers.btrfsMounted && markers.rootRw) {
                if (markers.cpuCount > 0 && markers.cpuCount < cpus) {
                    setState("guest-ready-cpu-mismatch");
                    Log.e(TAG, "Guest ready but CPU count mismatch: got=" + markers.cpuCount + " expected=" + cpus);
                } else if (exit != 0) {
                    setState("guest-exited-after-ready");
                    Log.e(TAG, "Guest exited after reaching readiness with exit=" + exit);
                } else {
                    setState("guest-exited-cleanly");
                    Log.i(TAG, "Guest exited cleanly after readiness: mode=" + mode.effective + " cpus=" + markers.cpuCount);
                }
            } else if (markers.initStarted) {
                setState("guest-boot-incomplete");
                Log.e(TAG, "Guest init started but readiness incomplete; exit=" + exit);
            } else {
                setState("guest-boot-failed");
                Log.e(TAG, "UML exited without guest init marker; exit=" + exit);
            }
        } catch (Exception e) {
            Log.e(TAG, "UML start failed", e);
            appendLogLine(log, "APKARCHY_START_FAILED=" + e);
            setState("error");
        } finally {
            closeGuestConsole("service-stopped");
            closeDebaiTransport();
            failOpenP4Campaign("guest-session-ended");
            Process current = process;
            if (current != null && current.isAlive()) {
                current.destroy();
            }
            process = null;
            guestStartPending = false;
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelfResult(startId);
        }
    }

    /**
     * Applies the G2 guest-unit fix to the already-installed Btrfs image.
     * This path is intentionally offline: it never calls ensureGuestImage(),
     * never downloads/replaces the image, and never starts the DebAI host backend.
     */
    /**
     * Applies the guest-unit fix through the normal K5 /init -> systemd boot.
     * The existing Btrfs image is mounted in place and is never downloaded or replaced.
     */
    private void patchGuestRootfs(int startId) {
        File log = logFile();
        Process maintenance = null;
        Thread reader = null;
        try {
            startForegroundCompat();
            appendSessionHeader(log);
            File guestDir = new File(getFilesDir(), "guest");
            File guest = new File(guestDir, "rootfs.btrfs");
            File digestFile = new File(guestDir, "rootfs.release.sha256");
            String expected = BuildConfig.GUEST_IMAGE_SHA256.toLowerCase(Locale.US);
            if (!guest.isFile() || guest.length() <= 0 || !digestFile.isFile()) {
                throw new IllegalStateException("Rootfs existant ou marqueur SHA-256 absent; aucun téléchargement ne sera lancé.");
            }
            String installed = new String(Files.readAllBytes(digestFile.toPath()), StandardCharsets.UTF_8)
                    .trim().toLowerCase(Locale.US);
            if (!expected.equals(installed)) {
                throw new IllegalStateException("SHA-256 installé différent du rootfs attendu; image conservée sans modification.");
            }
            requireBtrfs(guest);
            Process previous = process;
            if (previous != null && previous.isAlive()) {
                throw new IllegalStateException("Ancienne instance UML encore active; rootfs laissé intact pour éviter un montage concurrent.");
            }

            appendLogLine(log, "APKARCHY_ROOTFS_PATCH_TARGET=" + guest.getAbsolutePath()
                    + " bytes=" + guest.length() + " sha256_marker=" + installed);
            File runtime = new File(getFilesDir(), "uml-runtime");
            resetHostfs(runtime);
            File nativeDir = new File(getApplicationInfo().nativeLibraryDir);

            // systemd.run is ordered after basic.target, not multi-user.target.
            // Mount HostFS here because apkarchy-ready.service is only wanted by multi-user.target.
            String script = "#!/bin/sh\n"
                    + "set -eu\n"
                    + "HOST=/mnt/apkarchy-hostfs\n"
                    + "RESULT=$HOST/apkarchy-maintenance.result\n"
                    + "trap 'rc=$?; if [ \"$rc\" -ne 0 ]; then printf \"result=error code=%s\n\" \"$rc\" > \"$RESULT\"; sync; fi' EXIT\n"
                    + "UNIT=/etc/systemd/system/apkarchy-debai-agent.service\n"
                    + "[ -f \"$UNIT\" ] || exit 20\n"
                    + "grep -Fq '/usr/local/lib/apkarchy/debai-wl-agent' \"$UNIT\" || exit 21\n"
                    + "if grep -q '^ConditionKernelCommandLine=' \"$UNIT\"; then cp -an \"$UNIT\" \"$UNIT.apkarchy-backup\"; sed -i '/^ConditionKernelCommandLine=/d' \"$UNIT\"; fi\n"
                    + "! grep -q '^ConditionKernelCommandLine=' \"$UNIT\" || exit 22\n"
                    + "[ -L /etc/systemd/system/multi-user.target.wants/apkarchy-debai-agent.service ] || exit 23\n"
                    + "sync\n"
                    + "printf 'result=ok\n' > \"$RESULT\"\n"
                    + "sync\n"
                    + "echo APKARCHY_ROOTFS_PATCH_OK > /dev/console 2>/dev/null || true\n"
                    ;
            UmlKernelCommand.Result command = UmlKernelCommand.create(new UmlKernelCommand.Config(
                    nativeDir, runtime, guest, 512, UmlKernelCommand.DEFAULT_CPUS, true, "/init", log,
                    UmlKernelCommand.KERNEL_K5, null, java.util.Collections.emptyList(),
                    java.util.Arrays.asList(
                            "systemd.mask=apkarchy-debai-agent.service",
                            "systemd.unit=kernel-command-line.target",
                            "systemd.run=\"/bin/sh -c 'mkdir -p /mnt/apkarchy-hostfs && /usr/bin/mount -t hostfs hostfs /mnt/apkarchy-hostfs && exec /bin/sh /mnt/apkarchy-hostfs/apkarchy-maintenance.sh'\"",
                            "systemd.run_success_action=poweroff",
                            "systemd.run_failure_action=poweroff"
                    )));
            File hostfsScript = new File(command.hostfsDir, "apkarchy-maintenance.sh");
            try (FileOutputStream out = new FileOutputStream(hostfsScript, false)) {
                out.write(script.getBytes(StandardCharsets.UTF_8));
                out.getFD().sync();
            }
            appendLogLine(log, "APKARCHY_ROOTFS_PATCH_MODE=normal-systemd-boot");
            appendLogLine(log, "APKARCHY_ROOTFS_PATCH_CMD=" + join(command.command));
            maintenance = command.builder.start();
            process = maintenance;
            setState("rootfs-patching");

            final Process active = maintenance;
            reader = new Thread(() -> {
                try (InputStream input = active.getInputStream()) {
                    byte[] buffer = new byte[4096];
                    int count;
                    while ((count = input.read(buffer)) != -1) appendLogBytes(log, buffer, count);
                } catch (IOException e) {
                    if (active.isAlive()) appendLogLine(log, "APKARCHY_ROOTFS_PATCH_LOG_READ_FAILED=" + e);
                }
            }, "apkarchy-rootfs-patch-log");
            reader.setDaemon(true);
            reader.start();

            boolean exited = maintenance.waitFor(240, java.util.concurrent.TimeUnit.SECONDS);
            if (!exited) {
                appendLogLine(log, "APKARCHY_MAINTENANCE_GRACEFUL_SHUTDOWN_TIMEOUT=1");
                maintenance.destroy();
                if (!maintenance.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)) {
                    appendLogLine(log, "APKARCHY_MAINTENANCE_FORCED_TERMINATION=1");
                    maintenance.destroyForcibly();
                    maintenance.waitFor(5, java.util.concurrent.TimeUnit.SECONDS);
                }
                throw new IllegalStateException("Normal systemd maintenance boot did not power off cleanly.");
            }
            if (reader != null) reader.join(3000L);
            File resultFile = new File(command.hostfsDir, "apkarchy-maintenance.result");
            String result = resultFile.isFile()
                    ? new String(Files.readAllBytes(resultFile.toPath()), StandardCharsets.UTF_8) : "";
            if (!result.contains("result=ok")) {
                throw new IllegalStateException("Guest systemd maintenance did not confirm the patch. Exit="
                        + maintenance.exitValue() + " result=" + result.trim());
            }
            if (maintenance.exitValue() != 0) {
                throw new IllegalStateException("Maintenance UML exited with non-zero status " + maintenance.exitValue());
            }
            appendLogLine(log, "APKARCHY_MAINTENANCE_POWERED_OFF=1");
            appendLogLine(log, "APKARCHY_ROOTFS_PATCH_VERIFIED=1");
            appendLogLine(log, "APKARCHY_ROOTFS_PATCH_SHA256_MARKER_UNCHANGED=" + installed);
            setState("rootfs-patched");
        } catch (Exception e) {
            appendLogLine(log, "APKARCHY_ROOTFS_PATCH_FAILED=" + e);
            setState("rootfs-patch-failed");
            Log.e(TAG, "Rootfs maintenance patch failed", e);
        } finally {
            Process active = maintenance;
            if (active != null && active.isAlive()) {
                active.destroy();
                try {
                    if (!active.waitFor(3, java.util.concurrent.TimeUnit.SECONDS)) {
                        active.destroyForcibly();
                        active.waitFor(5, java.util.concurrent.TimeUnit.SECONDS);
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    active.destroyForcibly();
                }
            }
            try { if (active != null) active.getOutputStream().close(); }
            catch (IOException ignored) {}
            if (reader != null && reader.isAlive()) reader.interrupt();
            process = null;
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelfResult(startId);
        }
    }


    /** Installs or rolls back the shared Hyprland/P4 HostFS watcher through explicit K5 maintenance. */
    private void maintainHyprlandWatcher(int startId, boolean rollback) {
        File log = logFile();
        Process maintenance = null;
        Thread reader = null;
        boolean completed = false;
        try {
            appendSessionHeader(log);
            appendLogLine(log, "APKARCHY_HYPRLAND_WATCHER_MAINTENANCE_BEGIN mode=" + (rollback ? "rollback" : "install"));
            File guest = new File(new File(getFilesDir(), "guest"), "rootfs.btrfs");
            File digestFile = new File(guest.getParentFile(), "rootfs.release.sha256");
            String expected = BuildConfig.GUEST_IMAGE_SHA256.toLowerCase(Locale.US);
            if (!guest.isFile() || guest.length() <= 0 || !digestFile.isFile()) {
                throw new IllegalStateException("Existing rootfs or release marker missing; no download/rebuild allowed");
            }
            long rootfsBytesBefore = guest.length();
            if (rootfsBytesBefore != REQUIRED_ROOTFS_BYTES) throw new IllegalStateException("Rootfs size guard mismatch: expected " + REQUIRED_ROOTFS_BYTES + " got " + rootfsBytesBefore);
            String installed = new String(Files.readAllBytes(digestFile.toPath()), StandardCharsets.UTF_8)
                    .trim().toLowerCase(Locale.US);
            if (!expected.equals(installed)) throw new IllegalStateException("Rootfs release marker mismatch");
            requireBtrfs(guest);
            Process active = process;
            if (active != null && active.isAlive()) throw new IllegalStateException("UML guest is active");
            appendLogLine(log, "APKARCHY_HYPRLAND_WATCHER_ROOTFS_GUARD=passed bytes=" + rootfsBytesBefore
                    + " release_sha256=" + installed);
            File runtime = new File(getFilesDir(), "uml-runtime");
            resetHostfs(runtime);
            File nativeDir = new File(getApplicationInfo().nativeLibraryDir);
            UmlKernelCommand.Result command = UmlKernelCommand.create(new UmlKernelCommand.Config(
                    nativeDir, runtime, guest, 512, UmlKernelCommand.DEFAULT_CPUS, true, "/init", log,
                    UmlKernelCommand.KERNEL_K5, null, java.util.Collections.emptyList(),
                    java.util.Arrays.asList(
                            "systemd.mask=apkarchy-debai-agent.service",
                            "systemd.unit=kernel-command-line.target",
                            "systemd.run=\"/bin/sh -c 'mkdir -p /mnt/apkarchy-hostfs && /usr/bin/mount -t hostfs hostfs /mnt/apkarchy-hostfs && exec /bin/sh /mnt/apkarchy-hostfs/apkarchy-hyprland-watcher-maintenance.sh'\"",
                            "systemd.run_success_action=poweroff",
                            "systemd.run_failure_action=poweroff"
                    )));
            stageWaylandProbe(command.hostfsDir, log);
            stageHyprlandWatcherSupport(command.hostfsDir, log);
            File script = new File(command.hostfsDir, "apkarchy-hyprland-watcher-maintenance.sh");
            try (FileOutputStream out = new FileOutputStream(script, false)) {
                out.write(HyprlandWatcherDeployment.script(rollback ? "rollback" : "install")
                        .getBytes(StandardCharsets.UTF_8));
                out.getFD().sync();
            }
            appendLogLine(log, "APKARCHY_HYPRLAND_WATCHER_MAINTENANCE_CMD=" + join(command.command));
            maintenance = command.builder.start();
            process = maintenance;
            setState("hyprland-watcher-maintenance");
            final Process activeMaintenance = maintenance;
            reader = new Thread(() -> {
                try (InputStream input = activeMaintenance.getInputStream()) {
                    byte[] buffer = new byte[4096];
                    int count;
                    while ((count = input.read(buffer)) != -1) appendLogBytes(log, buffer, count);
                } catch (IOException e) {
                    if (activeMaintenance.isAlive()) appendLogLine(log, "APKARCHY_HYPRLAND_WATCHER_MAINTENANCE_LOG_FAILED=" + e);
                }
            }, "apkarchy-hyprland-watcher-maintenance-log");
            reader.setDaemon(true);
            reader.start();
            boolean exited = maintenance.waitFor(240, java.util.concurrent.TimeUnit.SECONDS);
            if (!exited) {
                appendLogLine(log, "APKARCHY_HYPRLAND_WATCHER_MAINTENANCE_TIMEOUT=240s");
                maintenance.destroyForcibly();
                throw new IllegalStateException("Hyprland watcher maintenance timeout");
            }
            int exitCode = maintenance.exitValue();
            if (reader != null) { reader.join(2000); }
            maintenance = null;
            process = null;
            String result = "not-found";
            File resultFile = new File(command.hostfsDir, "apkarchy-hyprland-watcher-maintenance.result");
            if (resultFile.isFile()) result = new String(Files.readAllBytes(resultFile.toPath()), StandardCharsets.UTF_8).trim();
            if (exitCode != 0) throw new IllegalStateException("Hyprland watcher maintenance failed exit=" + exitCode + " result=" + result);
            appendLogLine(log, "APKARCHY_HYPRLAND_WATCHER_MAINTENANCE_RESULT=" + result);
            String digestAfter = new String(Files.readAllBytes(digestFile.toPath()), StandardCharsets.UTF_8).trim().toLowerCase(Locale.US);
            long rootfsBytesAfter = guest.length();
            appendLogLine(log, "APKARCHY_HYPRLAND_WATCHER_ROOTFS_SIZE_UNCHANGED=" + rootfsBytesAfter);
            appendLogLine(log, "APKARCHY_HYPRLAND_WATCHER_ROOTFS_RELEASE_MARKER_UNCHANGED=" + digestAfter);
            if (rootfsBytesAfter != rootfsBytesBefore || !expected.equals(digestAfter)) {
                throw new IllegalStateException("Hyprland watcher maintenance unexpectedly changed rootfs image");
            }
            completed = true;
            appendLogLine(log, "APKARCHY_STATE=hyprland-watcher-" + (rollback ? "rolled-back" : "installed"));
            setState(rollback ? "hyprland-watcher-rolled-back" : "hyprland-watcher-installed");
        } catch (Exception e) {
            appendLogLine(log, "APKARCHY_HYPRLAND_WATCHER_MAINTENANCE_FAILED=" + e);
            setState("hyprland-watcher-maintenance-failed");
        } finally {
            if (maintenance != null && maintenance.isAlive()) {
                maintenance.destroyForcibly();
            }
            if (reader != null) {
                try { reader.join(3000L); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
            }
            process = null;
            maintenanceProcessProtected = false;
            agentMaintenancePending = false;
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelfResult(startId);
        }
    }

    private void maintainP4ProbeSupport(int startId, boolean rollback) {
        File log = logFile();
        Process maintenance = null;
        Thread reader = null;
        boolean completed = false;
        try {
            // Shared watcher deployment: Hyprland is production-visible; P4 requests remain debug-gated.
            appendSessionHeader(log);
            appendLogLine(log, "APKARCHY_P4_PROBE_MAINTENANCE_BEGIN mode=" + (rollback ? "rollback" : "install"));
            File guest = new File(new File(getFilesDir(), "guest"), "rootfs.btrfs");
            File digestFile = new File(guest.getParentFile(), "rootfs.release.sha256");
            String expected = BuildConfig.GUEST_IMAGE_SHA256.toLowerCase(Locale.US);
            if (!guest.isFile() || guest.length() <= 0 || !digestFile.isFile()) {
                throw new IllegalStateException("Existing rootfs or release marker missing; no download/rebuild allowed");
            }
            long rootfsBytesBefore = guest.length();
            if (rootfsBytesBefore != REQUIRED_ROOTFS_BYTES) throw new IllegalStateException("Rootfs size guard mismatch: expected " + REQUIRED_ROOTFS_BYTES + " got " + rootfsBytesBefore);
            String installed = new String(Files.readAllBytes(digestFile.toPath()), StandardCharsets.UTF_8)
                    .trim().toLowerCase(Locale.US);
            if (!expected.equals(installed)) throw new IllegalStateException("Rootfs release marker mismatch");
            requireBtrfs(guest);
            Process active = process;
            if (active != null && active.isAlive()) throw new IllegalStateException("UML guest is active");
            appendLogLine(log, "APKARCHY_P4_PROBE_ROOTFS_GUARD=passed bytes=" + rootfsBytesBefore
                    + " release_sha256=" + installed);
            File runtime = new File(getFilesDir(), "uml-runtime");
            resetHostfs(runtime);
            File nativeDir = new File(getApplicationInfo().nativeLibraryDir);
            UmlKernelCommand.Result command = UmlKernelCommand.create(new UmlKernelCommand.Config(
                    nativeDir, runtime, guest, 512, UmlKernelCommand.DEFAULT_CPUS, true, "/init", log,
                    UmlKernelCommand.KERNEL_K5, null, java.util.Collections.emptyList(),
                    java.util.Arrays.asList(
                            "systemd.mask=apkarchy-debai-agent.service",
                            "systemd.unit=kernel-command-line.target",
                            "systemd.run=\"/bin/sh -c 'mkdir -p /mnt/apkarchy-hostfs && /usr/bin/mount -t hostfs hostfs /mnt/apkarchy-hostfs && exec /bin/sh /mnt/apkarchy-hostfs/apkarchy-p4-probe-maintenance.sh'\"",
                            "systemd.run_success_action=poweroff",
                            "systemd.run_failure_action=poweroff"
                    )));
            stageWaylandProbe(command.hostfsDir, log);
            stageP4ProbeSupport(command.hostfsDir, log);
            File script = new File(command.hostfsDir, "apkarchy-p4-probe-maintenance.sh");
            try (FileOutputStream out = new FileOutputStream(script, false)) {
                out.write(P4ProbeSupportDeployment.script(rollback ? "rollback" : "install")
                        .getBytes(StandardCharsets.UTF_8));
                out.getFD().sync();
            }
            appendLogLine(log, "APKARCHY_P4_PROBE_MAINTENANCE_CMD=" + join(command.command));
            maintenance = command.builder.start();
            process = maintenance;
            setState("p4-probe-support-maintenance");
            final Process activeMaintenance = maintenance;
            reader = new Thread(() -> {
                try (InputStream input = activeMaintenance.getInputStream()) {
                    byte[] buffer = new byte[4096];
                    int count;
                    while ((count = input.read(buffer)) != -1) appendLogBytes(log, buffer, count);
                } catch (IOException e) {
                    if (activeMaintenance.isAlive()) appendLogLine(log, "APKARCHY_P4_PROBE_MAINTENANCE_LOG_FAILED=" + e);
                }
            }, "apkarchy-p4-probe-maintenance-log");
            reader.setDaemon(true);
            reader.start();
            boolean exited = maintenance.waitFor(240, java.util.concurrent.TimeUnit.SECONDS);
            if (!exited) {
                appendLogLine(log, "APKARCHY_P4_PROBE_MAINTENANCE_TIMEOUT=240s process_retained=true");
                setState("p4-probe-support-maintenance-unknown");
                maintenanceProcessProtected = true;
                final Process timedOutProcess = maintenance;
                final File timedOutGuest = guest;
                final File timedOutResult = new File(command.hostfsDir, "apkarchy-p4-probe-maintenance.result");
                final String wantedResult = rollback ? "result=rolled-back" : "result=installed";
                Thread monitor = new Thread(() -> {
                    try {
                        int exitCode = timedOutProcess.waitFor();
                        String finalResult = timedOutResult.isFile()
                                ? new String(Files.readAllBytes(timedOutResult.toPath()), StandardCharsets.UTF_8) : "";
                        String markerAfter = new String(Files.readAllBytes(digestFile.toPath()),
                                StandardCharsets.UTF_8).trim().toLowerCase(Locale.US);
                        if (exitCode == 0 && finalResult.contains(wantedResult)
                                && timedOutGuest.length() == rootfsBytesBefore
                                && installed.equals(markerAfter)) {
                            requireBtrfs(timedOutGuest);
                            appendLogLine(log, "APKARCHY_P4_PROBE_MAINTENANCE_RESULT=" + wantedResult
                                    + " observed_after_timeout=true");
                            appendLogLine(log, "APKARCHY_P4_PROBE_ROOTFS_SIZE_UNCHANGED=" + rootfsBytesBefore);
                            setState(rollback ? "p4-probe-support-rolled-back" : "p4-probe-support-installed");
                        } else {
                            appendLogLine(log, "APKARCHY_P4_PROBE_MAINTENANCE_UNCONFIRMED exit="
                                    + exitCode + " result=" + finalResult.trim()
                                    + " rootfs_bytes=" + timedOutGuest.length());
                            setState("p4-probe-support-maintenance-unconfirmed");
                        }
                    } catch (Exception monitorError) {
                        appendLogLine(log, "APKARCHY_P4_PROBE_MAINTENANCE_MONITOR_FAILED=" + monitorError);
                        setState("p4-probe-support-maintenance-unconfirmed");
                    } finally {
                        process = null;
                        maintenanceProcessProtected = false;
                        agentMaintenancePending = false;
                        stopForeground(STOP_FOREGROUND_REMOVE);
                        stopSelfResult(startId);
                    }
                }, "apkarchy-p4-probe-maintenance-monitor");
                monitor.setDaemon(true);
                monitor.start();
                return; // Never terminate a guest that may still be modifying the Btrfs image.
            }
            if (reader != null) reader.join(3000L);
            File resultFile = new File(command.hostfsDir, "apkarchy-p4-probe-maintenance.result");
            String result = resultFile.isFile()
                    ? new String(Files.readAllBytes(resultFile.toPath()), StandardCharsets.UTF_8) : "";
            String expectedResult = rollback ? "result=rolled-back" : "result=installed";
            if (!result.contains(expectedResult) || maintenance.exitValue() != 0) {
                throw new IllegalStateException("P4 probe maintenance not confirmed: exit="
                        + maintenance.exitValue() + " result=" + result.trim());
            }
            if (guest.length() != rootfsBytesBefore) {
                throw new IllegalStateException("Rootfs image size changed during P4 probe maintenance");
            }
            String markerAfter = new String(Files.readAllBytes(digestFile.toPath()),
                    StandardCharsets.UTF_8).trim().toLowerCase(Locale.US);
            if (!installed.equals(markerAfter)) {
                throw new IllegalStateException("Rootfs release marker changed during P4 probe maintenance");
            }
            requireBtrfs(guest);
            appendLogLine(log, "APKARCHY_P4_PROBE_MAINTENANCE_RESULT=" + expectedResult);
            appendLogLine(log, "APKARCHY_P4_PROBE_ROOTFS_SIZE_UNCHANGED=" + rootfsBytesBefore);
            appendLogLine(log, "APKARCHY_P4_PROBE_ROOTFS_RELEASE_MARKER_UNCHANGED=" + installed);
            setState(rollback ? "p4-probe-support-rolled-back" : "p4-probe-support-installed");
            completed = true;
        } catch (Exception e) {
            appendLogLine(log, "APKARCHY_P4_PROBE_MAINTENANCE_FAILED=" + e);
            Process pending = maintenance;
            if (pending != null && pending.isAlive()) {
                maintenanceProcessProtected = true;
                setState("p4-probe-support-maintenance-unknown");
                final Process pendingProcess = pending;
                Thread monitor = new Thread(() -> {
                    try {
                        int exitCode = pendingProcess.waitFor();
                        appendLogLine(log, "APKARCHY_P4_PROBE_MAINTENANCE_EXIT_AFTER_EXCEPTION=" + exitCode
                                + " result=unconfirmed");
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        appendLogLine(log, "APKARCHY_P4_PROBE_MAINTENANCE_MONITOR_INTERRUPTED=1");
                    } finally {
                        process = null;
                        maintenanceProcessProtected = false;
                        agentMaintenancePending = false;
                        stopForeground(STOP_FOREGROUND_REMOVE);
                        stopSelfResult(startId);
                    }
                }, "apkarchy-p4-probe-maintenance-recovery");
                monitor.setDaemon(true);
                monitor.start();
            } else {
                setState("p4-probe-support-maintenance-failed");
            }
            Log.e(TAG, "P4 probe support maintenance failed", e);
        } finally {
            Process active = maintenance;
            if (active == null || !active.isAlive()) {
                if (active != null) {
                    try { active.getOutputStream().close(); } catch (IOException ignored) {}
                }
                if (reader != null && reader.isAlive()) reader.interrupt();
                process = null;
                agentMaintenancePending = false;
                stopForeground(STOP_FOREGROUND_REMOVE);
                stopSelfResult(startId);
            } else if (completed) {
                agentMaintenancePending = true;
            }
        }
    }

    /** Explicit offline deployment/rollback. Never invoked by normal boot or APK update. */
    private void maintainAgent(int startId, boolean rollback) {
        File log = logFile();
        Process maintenance = null;
        Thread reader = null;
        try {
            appendSessionHeader(log);
            appendAgentMaintenanceLog(log, "APKARCHY_AGENT_MAINTENANCE_BEGIN mode=" + (rollback ? "rollback" : "deploy"));
            Process active = process;
            if (active != null && active.isAlive())
                throw new IllegalStateException("UML active; refusing agent maintenance without stopping the guest.");
            File guestDir = new File(getFilesDir(), "guest");
            File guest = new File(guestDir, "rootfs.btrfs");
            File digestFile = new File(guestDir, "rootfs.release.sha256");
            String expectedRootfs = BuildConfig.GUEST_IMAGE_SHA256.toLowerCase(Locale.US);
            if (!guest.isFile() || guest.length() <= 0 || !digestFile.isFile())
                throw new IllegalStateException("Existing rootfs or release marker missing; no download/rebuild allowed.");
            final long rootfsBytesBefore = guest.length();
            String installedRootfs = new String(Files.readAllBytes(digestFile.toPath()), StandardCharsets.UTF_8).trim().toLowerCase(Locale.US);
            if (!expectedRootfs.equals(installedRootfs))
                throw new IllegalStateException("Rootfs release marker mismatch; refusing maintenance.");
            requireBtrfs(guest);
            appendAgentMaintenanceLog(log, "APKARCHY_AGENT_ROOTFS_GUARD=passed bytes=" + guest.length() + " release_sha256=" + installedRootfs);

            String backupId;
            AgentDeploymentManifest manifest = null;
            if (rollback) {
                backupId = getSharedPreferences(PREFS, MODE_PRIVATE).getString("agent_backup_id", "");
                if (!AgentDeploymentManifest.validBackupId(backupId))
                    throw new IllegalStateException("No valid retained agent backup is recorded.");
            } else {
                manifest = AgentDeploymentManifest.read(getAssets().open(AgentDeploymentManifest.MANIFEST_ASSET),
                        getAssets().open(AgentDeploymentManifest.BINARY_ASSET));
                backupId = "agent-" + System.currentTimeMillis() + "-" + (SystemClock.elapsedRealtime() % 1000000L);
                appendAgentMaintenanceLog(log, "APKARCHY_AGENT_ASSET_VERIFIED=1 source_commit=" + manifest.sourceCommit + " sha256=" + manifest.sha256);
            }

            File runtime = new File(getFilesDir(), "uml-runtime");
            resetHostfs(runtime);
            File nativeDir = new File(getApplicationInfo().nativeLibraryDir);
            UmlKernelCommand.Result command = UmlKernelCommand.create(new UmlKernelCommand.Config(
                    nativeDir, runtime, guest, 512, UmlKernelCommand.DEFAULT_CPUS, true, "/init", log,
                    UmlKernelCommand.KERNEL_K5, null, java.util.Collections.emptyList(),
                    java.util.Arrays.asList(
                            "systemd.mask=apkarchy-debai-agent.service",
                            "systemd.unit=kernel-command-line.target",
                            "systemd.run=\"/bin/sh -c 'mkdir -p /mnt/apkarchy-hostfs && /usr/bin/mount -t hostfs hostfs /mnt/apkarchy-hostfs && exec /bin/sh /mnt/apkarchy-hostfs/apkarchy-agent-maintenance.sh'\"",
                            "systemd.run_success_action=poweroff", "systemd.run_failure_action=poweroff")));
            if (!rollback) {
                File stagedBinary = new File(command.hostfsDir, "apkarchy-debai-wl-agent");
                try (FileOutputStream out = new FileOutputStream(stagedBinary, false)) {
                    out.write(manifest.binaryBytes); out.getFD().sync();
                }
                if (!stagedBinary.setExecutable(true, false)) throw new IOException("Cannot mark staged agent executable.");
                File stagedManifest = new File(command.hostfsDir, "apkarchy-debai-wl-agent.manifest");
                try (FileOutputStream out = new FileOutputStream(stagedManifest, false)) {
                    out.write(manifest.manifestBytes); out.getFD().sync();
                }
                appendAgentMaintenanceLog(log, "APKARCHY_AGENT_STAGED=1 bytes=" + stagedBinary.length());
            }
            String script = AgentDeploymentManifest.maintenanceScript(rollback, backupId,
                    rollback ? null : manifest.sha256, rollback ? null : manifest.sourceCommit);
            File hostfsScript = new File(command.hostfsDir, "apkarchy-agent-maintenance.sh");
            try (FileOutputStream out = new FileOutputStream(hostfsScript, false)) {
                out.write(script.getBytes(StandardCharsets.UTF_8)); out.getFD().sync();
            }
            appendAgentMaintenanceLog(log, "APKARCHY_AGENT_MAINTENANCE_MODE=K5-systemd-mask");
            maintenance = command.builder.start();
            process = maintenance;
            setState(rollback ? "agent-rollback-running" : "agent-deploy-running");
            final Process running = maintenance;
            reader = new Thread(() -> {
                try (InputStream input = running.getInputStream()) {
                    byte[] buffer = new byte[4096]; int count;
                    while ((count = input.read(buffer)) != -1) appendLogBytes(log, buffer, count);
                } catch (IOException e) {
                    if (running.isAlive()) appendAgentMaintenanceLog(log, "APKARCHY_AGENT_MAINTENANCE_LOG_READ_FAILED=" + e);
                }
            }, "apkarchy-agent-maintenance-log");
            reader.setDaemon(true); reader.start();

            boolean exited = maintenance.waitFor(AGENT_MAINTENANCE_TIMEOUT_SECONDS, java.util.concurrent.TimeUnit.SECONDS);
            if (!exited) {
                File timeoutResultFile = new File(command.hostfsDir, "apkarchy-agent-maintenance.result");
                String timeoutResult = "";
                try {
                    if (timeoutResultFile.isFile())
                        timeoutResult = new String(Files.readAllBytes(timeoutResultFile.toPath()), StandardCharsets.UTF_8);
                } catch (IOException resultReadError) {
                    appendAgentMaintenanceLog(log, "APKARCHY_AGENT_MAINTENANCE_TIMEOUT_RESULT_READ_FAILED=" + resultReadError);
                }
                boolean resultPresent = hasAgentMaintenanceResult(timeoutResult);
                appendAgentMaintenanceLog(log, "APKARCHY_AGENT_MAINTENANCE_TIMEOUT=" + AGENT_MAINTENANCE_TIMEOUT_SECONDS + "s outcome="
                        + (resultPresent ? "result-present-poweroff-pending" : "unknown-no-result"));
                setState(resultPresent ? "agent-maintenance-timeout-result-present" : "agent-maintenance-timeout-unknown");
                final Process timedOutProcess = maintenance;
                final Thread outputReader = reader;
                final File timedOutResultFile = timeoutResultFile;
                Thread completion = new Thread(() -> monitorTimedOutAgentMaintenance(
                        timedOutProcess, outputReader, timedOutResultFile, guest, digestFile,
                        expectedRootfs, rootfsBytesBefore, rollback, backupId, startId),
                        "apkarchy-agent-maintenance-timeout-monitor");
                completion.setDaemon(true);
                completion.start();
                return;
            }
            int exit = maintenance.exitValue();
            if (reader != null) reader.join(3000L);
            File resultFile = new File(command.hostfsDir, "apkarchy-agent-maintenance.result");
            String result = resultFile.isFile() ? new String(Files.readAllBytes(resultFile.toPath()), StandardCharsets.UTF_8) : "";
            appendAgentMaintenanceLog(log, "APKARCHY_AGENT_MAINTENANCE_RESULT=" + result.trim().replace('\n', ';'));
            if (!rollback && (result.contains("rollback=restored") || result.contains("rollback=failed"))) setPref("agent_backup_id", backupId);
            if (!rollback && result.contains("result=deployed")) setPref("agent_backup_id", backupId);
            if (guest.length() != rootfsBytesBefore) throw new IllegalStateException("Rootfs image size changed during agent maintenance.");
            String markerAfter = new String(Files.readAllBytes(digestFile.toPath()), StandardCharsets.UTF_8).trim().toLowerCase(Locale.US);
            if (!expectedRootfs.equals(markerAfter)) throw new IllegalStateException("Rootfs release marker changed during agent maintenance.");
            if (exit != 0) throw new IllegalStateException("Maintenance guest exited " + exit + ".");
            if (!rollback && result.contains("result=deployed")) {
                setPref("agent_backup_id", backupId);
                setState("agent-deployed-awaiting-device-qualification");
            } else if (rollback && result.contains("result=rolled-back")) {
                setPref("agent_backup_id", "");
                setState("agent-rolled-back");
            } else if (!rollback && result.contains("result=already-current")) {
                setState("agent-already-current");
            } else throw new IllegalStateException("Guest did not confirm the requested agent operation.");
            appendAgentMaintenanceLog(log, "APKARCHY_AGENT_MAINTENANCE_VERIFIED=1");
        } catch (Exception e) {
            appendAgentMaintenanceLog(log, "APKARCHY_AGENT_MAINTENANCE_FAILED=" + e);
            setState("agent-maintenance-failed");
            Log.e(TAG, "Agent maintenance failed", e);
        } finally {
            if (reader != null && reader.isAlive()) reader.interrupt();
            Process active = maintenance;
            if (active != null && active.isAlive()) {
                appendAgentMaintenanceLog(log, "APKARCHY_AGENT_MAINTENANCE_STILL_RUNNING=1");
            } else {
                agentMaintenancePending = false;
                process = null;
                stopForeground(STOP_FOREGROUND_REMOVE);
                stopSelfResult(startId);
            }
        }
    }


    private static boolean hasAgentMaintenanceResult(String result) {
        for (String line : result.split("\\r?\n")) {
            if ("result=deployed".equals(line) || "result=already-current".equals(line)
                    || "result=rolled-back".equals(line) || "result=error".equals(line)) return true;
        }
        return false;
    }

    private void monitorTimedOutAgentMaintenance(Process timedOut, Thread reader, File resultFile,
            File guest, File digestFile, String expectedRootfs, long rootfsBytesBefore,
            boolean rollback, String backupId, int startId) {
        try {
            int exit = timedOut.waitFor();
            if (reader != null) reader.join(3000L);
            String result = resultFile.isFile()
                    ? new String(Files.readAllBytes(resultFile.toPath()), StandardCharsets.UTF_8) : "";
            String marker = digestFile.isFile()
                    ? new String(Files.readAllBytes(digestFile.toPath()), StandardCharsets.UTF_8).trim().toLowerCase(Locale.US) : "";
            boolean rootfsStable = guest.isFile() && guest.length() == rootfsBytesBefore
                    && expectedRootfs.equals(marker);
            appendAgentMaintenanceLog(logFile(), "APKARCHY_AGENT_MAINTENANCE_TIMEOUT_COMPLETED exit="
                    + exit + " result=" + result.trim().replace('\n', ';') + " rootfs_stable=" + rootfsStable);
            if (!rollback && (result.contains("rollback=restored") || result.contains("rollback=failed")))
                setPref("agent_backup_id", backupId);
            if (exit == 0 && rootfsStable && hasAgentMaintenanceResult(result)) {
                if (!rollback && result.contains("result=deployed")) {
                    setPref("agent_backup_id", backupId);
                    setState("agent-deployed-awaiting-device-qualification");
                } else if (!rollback && result.contains("result=already-current")) {
                    setState("agent-already-current");
                } else if (rollback && result.contains("result=rolled-back")) {
                    setPref("agent_backup_id", "");
                    setState("agent-rolled-back");
                } else {
                    setState("agent-maintenance-failed");
                }
            } else {
                setState("agent-maintenance-timeout-unconfirmed");
            }
        } catch (Exception e) {
            appendAgentMaintenanceLog(logFile(), "APKARCHY_AGENT_MAINTENANCE_TIMEOUT_MONITOR_FAILED=" + e);
            setState("agent-maintenance-timeout-unconfirmed");
        } finally {
            agentMaintenancePending = false;
            if (process == timedOut) process = null;
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelfResult(startId);
        }
    }

    private void closeDebaiTransport() {
        // Stop frame ingress, then pause presentation without retiring the
        // service-owned Presenter; a later UML guest session reuses it.
        if (p4Metrics.collecting()) {
            logPresentation("APKARCHY_P4_GUEST_STOP_BOUNDARY campaign=" + p4Metrics.campaignId()
                    + " guest_epoch=" + activeGuestSessionEpoch
                    + " transport_seq=" + p4Metrics.lastTransportSequence());
        }
        DebaiMemoryBridge bridge = debaiBridge;
        debaiBridge = null;
        if (bridge != null) bridge.close();
        PresenterLifecycleCoordinator.Snapshot<DebaiSurfacePresenter> snapshot =
                presenterLifecycle.snapshot();
        if (snapshot != null) {
            snapshot.presenter.pauseGuestFrames();
            if (p4Metrics.collecting()) {
                logPresentation("APKARCHY_P4_GUEST_PAUSE_COMPLETE campaign=" + p4Metrics.campaignId()
                        + " guest_epoch=" + activeGuestSessionEpoch
                        + " presenter_drained=" + snapshot.presenter.isDrained());
            }
        }
        DebaiVhostBackend backend = debaiBackend;
        debaiBackend = null;
        if (backend != null) backend.stop();
        stopV0HostTestServer(logFile());
        stopV1VenusServer(logFile());
    }

    private static long mirrorDebaiAgentLog(File source, File destination, long offset) {
        try (java.io.RandomAccessFile input = new java.io.RandomAccessFile(source, "r")) {
            long length = input.length();
            if (length < offset) offset = 0L; // Guest agent restarted and truncated its log.
            input.seek(offset);
            while (true) {
                long lineStart = input.getFilePointer();
                String line = input.readLine();
                if (line == null) break;
                long lineEnd = input.getFilePointer();
                if (lineEnd > lineStart) {
                    input.seek(lineEnd - 1);
                    if (input.read() != '\n') {
                        // Do not mirror a partially written final line; retry it next poll.
                        input.seek(lineStart);
                        break;
                    }
                }
                appendLogLine(destination, "DEBAI_AGENT: " + line);
            }
            return input.getFilePointer();
        } catch (IOException e) {
            appendLogLine(destination, "APKARCHY_DEBAI_AGENT_LOG_READ_FAILED=" + e);
            return offset;
        }
    }

    private void appendHostMemorySnapshot(File log, String phase) {
        StringBuilder snapshot = new StringBuilder("APKARCHY_HOST_MEMORY phase=").append(phase);
        try {
            for (String line : Files.readAllLines(new File("/proc/meminfo").toPath(), StandardCharsets.US_ASCII)) {
                if (line.startsWith("MemTotal:") || line.startsWith("MemAvailable:")
                        || line.startsWith("SwapTotal:") || line.startsWith("SwapFree:")) {
                    snapshot.append(" meminfo[").append(line.trim()).append(']');
                }
            }
        } catch (Exception e) {
            snapshot.append(" meminfo_error=").append(e.getClass().getSimpleName());
        }
        try {
            String pressure = new String(Files.readAllBytes(new File("/proc/pressure/memory").toPath()),
                    StandardCharsets.US_ASCII).trim();
            snapshot.append(" pressure_memory={").append(pressure.replace('\n', ';')).append('}');
        } catch (Exception e) {
            snapshot.append(" pressure_memory=unavailable:").append(e.getClass().getSimpleName());
        }
        appendLogLine(log, snapshot.toString());
    }

    private void appendLmkDiagnostics(File log) {
        Process reader = null;
        int matched = 0;
        try {
            reader = new ProcessBuilder("/system/bin/logcat", "-d", "-v", "threadtime",
                    "-b", "events", "-b", "system", "-b", "main", "-t", "2000")
                    .redirectErrorStream(true).start();
            try (java.io.BufferedReader lines = new java.io.BufferedReader(
                    new InputStreamReader(reader.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = lines.readLine()) != null) {
                    String lower = line.toLowerCase(Locale.US);
                    if (lower.contains("lmkd") || lower.contains("lowmemorykiller")
                            || lower.contains("am_kill") || lower.contains("oom")
                            || lower.contains("low memory") || lower.contains("killing")) {
                        appendLogLine(log, "APKARCHY_LMK_LOG_RAW " + line);
                        matched++;
                    }
                }
            }
            if (!reader.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)) {
                reader.destroyForcibly();
                appendLogLine(log, "APKARCHY_LMK_LOG_STATUS=logcat-timeout");
            } else {
                appendLogLine(log, "APKARCHY_LMK_LOG_STATUS=complete matching_lines=" + matched
                        + " exit=" + reader.exitValue());
            }
        } catch (Exception e) {
            if (reader != null) reader.destroyForcibly();
            appendLogLine(log, "APKARCHY_LMK_LOG_STATUS=unavailable error="
                    + e.getClass().getSimpleName() + ":" + String.valueOf(e.getMessage()));
        }
    }

    private void runMconsoleProbe(Intent intent) {
        long ts = System.currentTimeMillis();
        File log = logFile();
        String cmd = intent == null ? null : intent.getStringExtra(EXTRA_MCONSOLE_CMD);
        String socketExtra = intent == null ? null : intent.getStringExtra(EXTRA_MCONSOLE_SOCKET);
        String safeCmd = cmd == null ? "<null>" : cmd;
        Process live = process;
        long activePid = safePid(live);
        boolean processAlive = live != null && live.isAlive();
        appendLogLine(log, "APKARCHY_MCONSOLE_PROBE_BEGIN ts_ms=" + ts
                + " cmd=" + safeCmd
                + " socket_extra=" + (socketExtra == null ? "<null>" : socketExtra)
                + " app_pid=" + android.os.Process.myPid()
                + " app_uid=" + android.os.Process.myUid()
                + " uml_pid=" + activePid
                + " uml_alive=" + processAlive);

        String[] commands;
        if ("all".equals(cmd)) {
            commands = new String[] {"version", "proc sys/kernel/printk", "proc cmdline"};
        } else if (UmlMconsoleProbe.isAllowedCommand(cmd)) {
            commands = new String[] {cmd};
        } else {
            String msg = "APKARCHY_MCONSOLE_PROBE_REJECTED reason=forbidden-command cmd=" + safeCmd
                    + " allowed=" + UmlMconsoleProbe.allowedCommands() + " or all";
            appendLogLine(log, msg);
            writeMconsoleProbeResult(ts, safeCmd, socketExtra, false, msg + "\n");
            appendLogLine(log, "APKARCHY_MCONSOLE_PROBE_END ts_ms=" + ts + " ok=false reason=forbidden-command");
            return;
        }

        File clientDir = getCacheDir();
        if (clientDir == null) clientDir = getFilesDir();
        StringBuilder all = new StringBuilder();
        all.append("META probe_ts_ms=").append(ts).append('\n');
        all.append("META app_pid=").append(android.os.Process.myPid()).append('\n');
        all.append("META app_uid=").append(android.os.Process.myUid()).append('\n');
        all.append("META uml_pid=").append(activePid).append('\n');
        all.append("META uml_alive=").append(processAlive).append('\n');
        all.append("META requested_cmd=").append(safeCmd).append('\n');

        String selectedSocket = null;
        UmlMconsoleProbe.Result versionProbeResult = null;

        if (socketExtra != null && !socketExtra.trim().isEmpty()) {
            selectedSocket = socketExtra.trim();
            appendLogLine(log, "APKARCHY_MCONSOLE_PROBE_SOCKET_SELECTED source=explicit socket=" + selectedSocket);
            all.append("META socket_selection=explicit\n");
        } else {
            java.util.List<UmlMconsoleProbe.SocketCandidate> candidates =
                    UmlMconsoleProbe.listCandidates(getFilesDir(), activePid);
            appendLogLine(log, "APKARCHY_MCONSOLE_PROBE_CANDIDATES count=" + candidates.size() + " uml_pid=" + activePid);
            all.append("META candidate_count=").append(candidates.size()).append('\n');
            for (int i = 0; i < candidates.size(); i++) {
                UmlMconsoleProbe.SocketCandidate c = candidates.get(i);
                String line = "APKARCHY_MCONSOLE_PROBE_CANDIDATE index=" + i
                        + " socket=" + c.socket.getAbsolutePath()
                        + " dir=" + c.dir.getName()
                        + " mtime_ms=" + c.mtime
                        + " pid_file=" + (c.pidFileValue == null ? "<null>" : c.pidFileValue)
                        + " pid_matches_active=" + c.pidMatchesActive;
                appendLogLine(log, line);
                all.append(line).append('\n');
            }
            for (int i = 0; i < candidates.size(); i++) {
                UmlMconsoleProbe.SocketCandidate c = candidates.get(i);
                String path = c.socket.getAbsolutePath();
                UmlMconsoleProbe.Result r = UmlMconsoleProbe.query(path, "version", clientDir,
                        UmlMconsoleProbe.DISCOVERY_TIMEOUT_MS, UmlMconsoleProbe.DISCOVERY_TIMEOUT_MS);
                boolean usable = r.ok;
                String reason = usable ? "version-ok" : "version-probe-failed";
                appendLogLine(log, "APKARCHY_MCONSOLE_PROBE_CANDIDATE_TRY index=" + i
                        + " socket=" + path
                        + " pid_matches_active=" + c.pidMatchesActive
                        + " usable=" + usable
                        + " reason=" + reason);
                appendLogBlock(log, "APKARCHY_MCONSOLE_PROBE_CANDIDATE_RAW_BEGIN socket=" + path + "\n"
                        + r.text + (r.text.endsWith("\n") ? "" : "\n")
                        + "APKARCHY_MCONSOLE_PROBE_CANDIDATE_RAW_END\n");
                all.append("META candidate_try index=").append(i)
                        .append(" socket=").append(path)
                        .append(" usable=").append(usable)
                        .append(" reason=").append(reason).append('\n');
                all.append(r.text);
                if (!r.text.endsWith("\n")) all.append('\n');
                if (usable) {
                    selectedSocket = path;
                    versionProbeResult = r;
                    appendLogLine(log, "APKARCHY_MCONSOLE_PROBE_SOCKET_SELECTED source=probe index=" + i
                            + " socket=" + path
                            + " pid_matches_active=" + c.pidMatchesActive);
                    all.append("META socket_selection=probe index=").append(i).append('\n');
                    break;
                } else {
                    appendLogLine(log, "APKARCHY_MCONSOLE_PROBE_CANDIDATE_REJECTED index=" + i
                            + " socket=" + path + " reason=" + reason);
                }
            }
            if (selectedSocket == null) {
                String msg = "APKARCHY_MCONSOLE_PROBE_FAILED=no-active-mconsole-socket candidates=" + candidates.size();
                appendLogLine(log, msg);
                all.append(msg).append('\n');
                writeMconsoleProbeResult(ts, safeCmd, null, false, all.toString());
                appendLogLine(log, "APKARCHY_MCONSOLE_PROBE_END ts_ms=" + ts + " ok=false reason=no-active-mconsole-socket elapsed_ms=" + (System.currentTimeMillis() - ts));
                return;
            }
        }

        appendLogLine(log, "APKARCHY_MCONSOLE_PROBE_SOCKET " + UmlMconsoleProbe.socketInfo(selectedSocket));
        all.append("META selected_socket=").append(selectedSocket).append('\n');

        boolean allOk = true;
        for (String c : commands) {
            UmlMconsoleProbe.Result r;
            if ("version".equals(c) && versionProbeResult != null) {
                r = versionProbeResult;
                appendLogLine(log, "APKARCHY_MCONSOLE_PROBE_REUSE_VERSION_RESULT socket=" + selectedSocket);
                all.append("META reused_version_probe=true\n");
            } else {
                r = UmlMconsoleProbe.query(selectedSocket, c, clientDir);
            }
            String header = "APKARCHY_MCONSOLE_PROBE_RESULT ts_ms=" + System.currentTimeMillis()
                    + " cmd=" + c
                    + " socket=" + selectedSocket
                    + " ok=" + r.ok;
            appendLogLine(log, header);
            appendLogBlock(log, "APKARCHY_MCONSOLE_PROBE_RAW_BEGIN\n" + r.text
                    + (r.text.endsWith("\n") ? "" : "\n") + "APKARCHY_MCONSOLE_PROBE_RAW_END\n");
            all.append(header).append('\n').append(r.text);
            if (!r.text.endsWith("\n")) all.append('\n');
            if (!r.ok) allOk = false;
        }
        writeMconsoleProbeResult(ts, "all".equals(cmd) ? "all" : cmd, selectedSocket, allOk, all.toString());
        appendLogLine(log, "APKARCHY_MCONSOLE_PROBE_END ts_ms=" + ts
                + " cmd=" + safeCmd + " ok=" + allOk
                + " elapsed_ms=" + (System.currentTimeMillis() - ts));
    }

    private void writeMconsoleProbeResult(long ts, String cmd, String socketPath, boolean ok, String text) {
        try {
            File dir = new File(getCacheDir(), "mconsole-probe");
            makeDirectory(dir);
            String safe = cmd == null ? "null" : cmd.replaceAll("[^a-zA-Z0-9._-]+", "_");
            if (safe.length() > 48) safe = safe.substring(0, 48);
            File out = new File(dir, "probe-" + ts + "-" + safe + ".txt");
            try (FileOutputStream fos = new FileOutputStream(out, false)) {
                fos.write(text.getBytes(StandardCharsets.UTF_8));
                fos.getFD().sync();
            }
            appendLogLine(logFile(), "APKARCHY_MCONSOLE_PROBE_FILE=" + out.getAbsolutePath() + " ok=" + ok);
        } catch (Exception e) {
            appendLogLine(logFile(), "APKARCHY_MCONSOLE_PROBE_FILE_FAILED=" + e);
        }
    }

    private File logFile() {
        return new File(new File(getFilesDir(), "logs"), "uml.log");
    }

    private File ensureGuestImage() throws Exception {
        File guestDir = new File(getFilesDir(), "guest");
        makeDirectory(guestDir);
        File image = new File(guestDir, "rootfs.btrfs");
        File installedDigest = new File(guestDir, "rootfs.release.sha256");
        String expectedDigest = BuildConfig.GUEST_IMAGE_SHA256.toLowerCase(Locale.US);
        if (!expectedDigest.matches("[0-9a-f]{64}")) {
            throw new IllegalStateException("Pinned guest image SHA-256 is malformed");
        }

        if (image.isFile() && image.length() > 0) {
            if (!installedDigest.isFile()) {
                throw new IllegalStateException(
                        "Existing unversioned guest image found; refusing to overwrite persistent guest data");
            }
            String installed = new String(Files.readAllBytes(installedDigest.toPath()),
                    StandardCharsets.UTF_8).trim();
            GuestImageGuard.requireInstalledReleaseMatches(expectedDigest, installed);
            requireBtrfs(image);
            return image;
        }

        File compressed = new File(guestDir, "rootfs.btrfs.gz.part");
        File partial = new File(guestDir, "rootfs.btrfs.part");
        if (compressed.exists() && !compressed.delete()) {
            throw new IllegalStateException("Cannot remove stale compressed guest image");
        }
        if (partial.exists() && !partial.delete()) {
            throw new IllegalStateException("Cannot remove stale partial guest image");
        }

        try {
            String manifestUrl = BuildConfig.GUEST_IMAGE_URL;
            if (!manifestUrl.startsWith("https://") || !manifestUrl.endsWith("/manifest.json")) {
                throw new IllegalStateException("Guest manifest URL must be HTTPS and end in /manifest.json");
            }
            String manifestText = downloadHttpsText(manifestUrl);
            JSONObject manifest = new JSONObject(manifestText);
            if (!"gzip".equals(manifest.getString("format"))
                    || !"rootfs.btrfs.gz".equals(manifest.getString("archive"))) {
                throw new IOException("Unsupported Arch guest manifest format or archive name");
            }
            String manifestDigest = manifest.getString("archive_sha256").toLowerCase(Locale.US);
            if (!expectedDigest.equals(manifestDigest)) {
                throw new IOException("Pinned guest image digest does not match release manifest");
            }
            long expectedArchiveBytes = manifest.getLong("archive_size_bytes");
            JSONArray segments = manifest.getJSONArray("segments");
            if (segments.length() == 0 || expectedArchiveBytes <= 0) {
                throw new IOException("Guest release manifest contains no archive segments");
            }

            MessageDigest archiveDigest = MessageDigest.getInstance("SHA-256");
            long totalBytes = 0L;
            String assetBase = manifestUrl.substring(0, manifestUrl.lastIndexOf('/') + 1);
            try (FileOutputStream out = new FileOutputStream(compressed, false)) {
                for (int i = 0; i < segments.length(); i++) {
                    JSONObject segment = segments.getJSONObject(i);
                    String name = segment.getString("name");
                    long expectedBytes = segment.getLong("size_bytes");
                    String expectedPartDigest = segment.getString("sha256").toLowerCase(Locale.US);
                    if (!name.matches("rootfs\\.btrfs\\.gz\\.part-[0-9]{3}")
                            || expectedBytes <= 0
                            || !expectedPartDigest.matches("[0-9a-f]{64}")) {
                        throw new IOException("Invalid guest release segment metadata at index " + i);
                    }
                    totalBytes += downloadVerifiedSegment(assetBase + name, out, archiveDigest,
                            expectedPartDigest, expectedBytes);
                }
                out.getFD().sync();
            }
            if (totalBytes != expectedArchiveBytes) {
                throw new IOException("Reconstructed guest archive size mismatch");
            }
            String actualDigest = toHex(archiveDigest.digest());
            if (!expectedDigest.equals(actualDigest)) {
                throw new IOException("Reconstructed Arch guest release SHA-256 mismatch");
            }

            try (InputStream fileIn = new java.util.zip.GZIPInputStream(
                         new java.io.BufferedInputStream(new java.io.FileInputStream(compressed)));
                 FileOutputStream out = new FileOutputStream(partial)) {
                byte[] buffer = new byte[1024 * 1024];
                int count;
                while ((count = fileIn.read(buffer)) != -1) {
                    out.write(buffer, 0, count);
                }
                out.getFD().sync();
            }
            requireBtrfs(partial);
            if (!partial.renameTo(image)) {
                throw new IOException("Cannot atomically install downloaded Arch guest image");
            }
            try (FileOutputStream out = new FileOutputStream(installedDigest, false)) {
                out.write(expectedDigest.getBytes(StandardCharsets.US_ASCII));
                out.write('\n');
                out.getFD().sync();
            }
            return image;
        } catch (Exception e) {
            compressed.delete();
            partial.delete();
            throw e;
        }
    }

    private static String downloadHttpsText(String url) throws Exception {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new java.net.URL(url).openConnection();
            connection.setInstanceFollowRedirects(true);
            connection.setConnectTimeout(30000);
            connection.setReadTimeout(120000);
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("User-Agent", "APKarchy/" + BuildConfig.VERSION_NAME);
            int response = connection.getResponseCode();
            if (response != HttpURLConnection.HTTP_OK
                    || !"https".equalsIgnoreCase(connection.getURL().getProtocol())) {
                throw new IOException("Guest manifest request failed or redirected outside HTTPS");
            }
            try (InputStream in = connection.getInputStream();
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
                return out.toString("UTF-8");
            }
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private long downloadVerifiedSegment(String url, FileOutputStream destination,
                                         MessageDigest archiveDigest, String expectedDigest,
                                         long expectedBytes) throws Exception {
        HttpURLConnection connection = null;
        MessageDigest segmentDigest = MessageDigest.getInstance("SHA-256");
        long countTotal = 0L;
        try {
            connection = (HttpURLConnection) new java.net.URL(url).openConnection();
            connection.setInstanceFollowRedirects(true);
            connection.setConnectTimeout(30000);
            connection.setReadTimeout(120000);
            connection.setRequestProperty("Accept", "application/octet-stream");
            connection.setRequestProperty("User-Agent", "APKarchy/" + BuildConfig.VERSION_NAME);
            int response = connection.getResponseCode();
            if (response != HttpURLConnection.HTTP_OK
                    || !"https".equalsIgnoreCase(connection.getURL().getProtocol())) {
                throw new IOException("Guest segment download failed or redirected outside HTTPS: " + url);
            }
            try (InputStream in = connection.getInputStream()) {
                byte[] buffer = new byte[1024 * 1024];
                int count;
                while ((count = in.read(buffer)) != -1) {
                    countTotal += count;
                    if (countTotal > expectedBytes) {
                        throw new IOException("Guest segment exceeds its declared size: " + url);
                    }
                    segmentDigest.update(buffer, 0, count);
                    archiveDigest.update(buffer, 0, count);
                    destination.write(buffer, 0, count);
                }
            }
        } finally {
            if (connection != null) connection.disconnect();
        }
        if (countTotal != expectedBytes || !expectedDigest.equals(toHex(segmentDigest.digest()))) {
            throw new IOException("Guest segment size or SHA-256 mismatch: " + url);
        }
        return countTotal;
    }

    private static String toHex(byte[] bytes) {
        StringBuilder value = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) value.append(String.format(Locale.US, "%02x", b & 0xff));
        return value.toString();
    }

    private void stageWaylandProbe(File hostfsDir, File log) throws IOException {
        File probe = new File(hostfsDir, "apkarchy-wayland-probe");
        try (InputStream input = getAssets().open("debai-wl/wayland-probe");
             FileOutputStream output = new FileOutputStream(probe, false)) {
            byte[] buffer = new byte[32 * 1024];
            int count;
            while ((count = input.read(buffer)) != -1) {
                output.write(buffer, 0, count);
            }
            output.getFD().sync();
        }
        setHostfsMode(probe, true);
        setHostfsDirectoryMode(hostfsDir);
        appendLogLine(log, "APKARCHY_WL_PROBE_STAGED=1 path=/mnt/apkarchy-hostfs/apkarchy-wayland-probe bytes="
                + probe.length());
    }

    private void stageHyprlandFirstFrame(File hostfsDir, File log) throws IOException {
        int staged = 0;
        int missing = 0;
        String[] assets = {
                "debai-wl/apkarchy-wayland-frame-streamer|apkarchy-wayland-frame-streamer|1",
                "debai-wl/apkarchy-fps-damage-generator|apkarchy-fps-damage-generator|1",
                "debai-wl/hyprland-first-frame.sh|apkarchy-hyprland-first-frame.sh|1",
                "debai-wl/apkarchy-shm-runtime.tgz|apkarchy-shm-runtime.tar.gz|0",
                "debai-wl/shm-runtime.manifest|apkarchy-shm-runtime.manifest|0"
        };
        for (String spec : assets) {
            String[] p = spec.split("\\|");
            try {
                stageAsset(p[0], new File(hostfsDir, p[1]), "1".equals(p[2]));
                staged++;
                appendLogLine(log, "APKARCHY_FRAME_RUNTIME_ASSET_STAGED=1 asset=" + p[0] + " dest=" + p[1]);
            } catch (Exception e) {
                missing++;
                appendLogLine(log, "APKARCHY_FRAME_RUNTIME_ASSET_MISSING=1 asset=" + p[0] + " error=" + e.getMessage());
            }
        }
        setHostfsDirectoryMode(hostfsDir);
        appendLogLine(log, "APKARCHY_HYPRLAND_SOFTWARE_SUPPORT_STAGED=" + (missing == 0 ? "1" : "partial")
                + " staged=" + staged + " missing=" + missing
                + " launcher=/mnt/apkarchy-hostfs/apkarchy-hyprland-first-frame.sh"
                + " streamer=/mnt/apkarchy-hostfs/apkarchy-wayland-frame-streamer"
                + " fps_damage_generator=/mnt/apkarchy-hostfs/apkarchy-fps-damage-generator"
                + " capture=zwlr_screencopy_manager_v1 copy_with_damage=true cap_fps=30 measurement_cap=60 duration_s=60"
                + " runtime=/var/tmp/apkarchy-hyprland"
                + " manual=true rootfs_mutation=false device_test_pending=true");
    }

    private void stageHyprlandWatcherSupport(File hostfsDir, File log) throws IOException {
        File watch = new File(hostfsDir, "apkarchy-hyprland-watch.sh");
        try (FileOutputStream out = new FileOutputStream(watch, false)) {
            out.write(HyprlandWatcherDeployment.watchScript().getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        }
        setHostfsMode(watch, true);
        File svc = new File(hostfsDir, "apkarchy-hyprland-watch.service");
        try (FileOutputStream out = new FileOutputStream(svc, false)) {
            out.write(HyprlandWatcherDeployment.service().getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        }
        setHostfsMode(svc, false);
        setHostfsDirectoryMode(hostfsDir);
        appendLogLine(log, "APKARCHY_HYPRLAND_WATCHER_SUPPORT_STAGED=1 watcher=apkarchy-hyprland-watch.service script=apkarchy-hyprland-watch.sh");
    }

    private void stageP4ProbeSupport(File hostfsDir, File log) throws IOException {
        stageAsset("debai-wl/p4-probe-watch.sh", new File(hostfsDir, "apkarchy-p4-probe-watch.sh"), true);
        stageAsset("debai-wl/apkarchy-p4-probe-watch.service",
                new File(hostfsDir, "apkarchy-p4-probe-watch.service"), false);
        setHostfsDirectoryMode(hostfsDir);
        appendLogLine(log, "APKARCHY_P4_PROBE_SUPPORT_STAGED=1 shared_watcher=true p4_probe=debug-only"
                + " deployment=maintenance-required watcher=apkarchy-p4-probe-watch.service");
    }

    private void stageAsset(String asset, File destination, boolean executable) throws IOException {
        try (InputStream input = getAssets().open(asset);
             FileOutputStream output = new FileOutputStream(destination, false)) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            output.getFD().sync();
        }
        setHostfsMode(destination, executable);
    }

    private static void setHostfsMode(File file, boolean executable) throws IOException {
        try {
            Os.chmod(file.getAbsolutePath(), executable ? 0755 : 0644);
        } catch (android.system.ErrnoException e) {
            throw new IOException("Cannot set HostFS mode " + (executable ? "0755" : "0644") + ": " + file, e);
        }
    }

    private static void setHostfsDirectoryMode(File directory) throws IOException {
        try {
            Os.chmod(directory.getAbsolutePath(), 0755);
        } catch (android.system.ErrnoException e) {
            throw new IOException("Cannot set HostFS directory mode 0755: " + directory, e);
        }
    }

    private static void resetHostfs(File runtimeDir) throws IOException {
        File hostfs = new File(runtimeDir, "hostfs");
        makeDirectory(runtimeDir);
        if (hostfs.exists()) {
            deleteRecursively(hostfs);
        }
        makeDirectory(hostfs);
        setHostfsDirectoryMode(hostfs);
        String[] entries = hostfs.list();
        if (entries == null || entries.length != 0) {
            throw new IllegalStateException("UML hostfs directory must be empty: " + hostfs);
        }
    }

    private static void deleteRecursively(File file) throws IOException {
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursively(child);
                }
            }
        }
        if (file.exists() && !file.delete()) {
            throw new IOException("Cannot delete " + file);
        }
    }

    private static void makeDirectory(File dir) {
        if (!dir.mkdirs() && !dir.isDirectory()) {
            throw new IllegalStateException("Cannot create directory: " + dir);
        }
    }

    private static void requireExecutable(File file, String message) {
        if (!file.isFile() || !file.canRead() || !file.canExecute()) {
            throw new IllegalStateException(message + ": " + file);
        }
    }

    private static void requireBtrfs(File image) throws Exception {
        byte[] magic = new byte[8];
        try (RandomAccessFile file = new RandomAccessFile(image, "r")) {
            if (file.length() < 0x10048L) {
                throw new IllegalStateException("Guest image too small for Btrfs superblock");
            }
            file.seek(0x10040L);
            file.readFully(magic);
        }
        if (!"_BHRfS_M".equals(new String(magic, StandardCharsets.US_ASCII))) {
            throw new IllegalStateException("Guest image is not Btrfs; refusing ext4 or other filesystem");
        }
    }

    private void setState(String value) {
        setPref("state", value);
        appendLogLine(logFile(), "APKARCHY_STATE=" + value);
    }

    private void setPref(String key, String value) {
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        prefs.edit().putString(key, value).apply();
    }

    private static void appendSessionHeader(File log) {
        appendLogLine(log, "\n===== APKARCHY SESSION =====");
    }


    private static void appendAgentMaintenanceLog(File mainLog, String line) {
        File audit = new File(mainLog.getParentFile(), "agent-maintenance.log");
        synchronized (LOG_LOCK) {
            try {
                makeDirectory(audit.getParentFile());
                if (audit.isFile() && audit.length() > 65536L) {
                    byte[] previous = Files.readAllBytes(audit.toPath());
                    int start = Math.max(0, previous.length - 49152);
                    try (FileOutputStream out = new FileOutputStream(audit, false)) {
                        out.write(previous, start, previous.length - start);
                    }
                }
                try (FileOutputStream out = new FileOutputStream(audit, true)) {
                    out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
                    out.getFD().sync();
                }
            } catch (Exception e) {
                Log.e(TAG, "Could not append bounded agent-maintenance log", e);
            }
        }
        appendLogLine(mainLog, line);
    }

    private static final Object LOG_LOCK = new Object();

    private static void appendLogBlock(File log, String text) {
        synchronized (LOG_LOCK) {
            try {
                makeDirectory(log.getParentFile());
                try (FileOutputStream out = new FileOutputStream(log, true)) {
                    out.write(text.getBytes(StandardCharsets.UTF_8));
                    if (!text.endsWith("\n")) out.write('\n');
                    out.getFD().sync();
                }
            } catch (Exception e) {
                Log.e(TAG, "Could not append UML log", e);
            }
        }
    }

    private static void appendLogBytes(File log, byte[] bytes, int length) {
        synchronized (LOG_LOCK) {
            try {
                makeDirectory(log.getParentFile());
                try (FileOutputStream out = new FileOutputStream(log, true)) {
                    out.write(bytes, 0, length);
                }
            } catch (Exception e) {
                Log.e(TAG, "Could not mirror UML console output", e);
            }
        }
    }

    private static void appendLogLine(File log, String message) {
        appendLogBlock(log, message + "\n");
    }

    private static String readLog(File log) {
        try {
            if (!log.isFile()) return "";
            return new String(Files.readAllBytes(log.toPath()), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    private static String join(Iterable<String> parts) {
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (out.length() > 0) out.append(' ');
            out.append(part);
        }
        return out.toString();
    }

    private static String utcNow() {
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
        fmt.setTimeZone(TimeZone.getTimeZone("UTC"));
        return fmt.format(new Date());
    }

    private static long safePid(Process process) {
        if (process == null) return -1;
        try {
            Object value = process.getClass().getMethod("pid").invoke(process);
            if (value instanceof Long) return (Long) value;
            if (value instanceof Integer) return ((Integer) value).longValue();
        } catch (Throwable ignored) {
            // Java 8 / older Android compile stubs: fall through.
        }
        try {
            // Android runtime: java.lang.Process has pid field in some implementations.
            java.lang.reflect.Field field = process.getClass().getDeclaredField("pid");
            field.setAccessible(true);
            return field.getLong(process);
        } catch (Throwable ignored) {
            return -1;
        }
    }

    private static boolean isTmpfs(File dir) {
        // Android does not expose f_type via statvfs; inspect mountinfo for the path.
        try {
            File mountinfo = new File("/proc/self/mountinfo");
            if (!mountinfo.isFile()) return false;
            String target = dir.getCanonicalPath();
            String bestType = null;
            int bestLen = -1;
            for (String line : Files.readAllLines(mountinfo.toPath(), StandardCharsets.UTF_8)) {
                // mountinfo: ... - fstype source superopts
                String[] parts = line.split(" - ", 2);
                if (parts.length != 2) continue;
                String[] left = parts[0].split(" ");
                String[] right = parts[1].split(" ");
                if (left.length < 5 || right.length < 1) continue;
                String mountPoint = left[4].replace("\\040", " ");
                String fsType = right[0];
                if (target.equals(mountPoint) || target.startsWith(mountPoint + "/") || "/".equals(mountPoint)) {
                    int len = mountPoint.length();
                    if (len > bestLen) {
                        bestLen = len;
                        bestType = fsType;
                    }
                }
            }
            return "tmpfs".equals(bestType);
        } catch (Throwable ignored) {
            return false;
        }
    }

    static final class GuestMarkers {
        final boolean initStarted;
        final boolean btrfsMounted;
        final boolean rootRw;
        final boolean guestReady;
        final String witness;
        final int cpuCount;
        final long memTotalKb;

        GuestMarkers(boolean initStarted, boolean btrfsMounted, boolean rootRw,
                     boolean guestReady, String witness, int cpuCount, long memTotalKb) {
            this.initStarted = initStarted;
            this.btrfsMounted = btrfsMounted;
            this.rootRw = rootRw;
            this.guestReady = guestReady;
            this.witness = witness;
            this.cpuCount = cpuCount;
            this.memTotalKb = memTotalKb;
        }

        static GuestMarkers parse(String output) {
            return parse(output, null);
        }

        static GuestMarkers parse(String output, File hostfsDir) {
            String session = lastSession(output);
            String hostfsReady = readHostfsReady(hostfsDir);
            boolean hostfsReadyValid = hasLine(hostfsReady, "ready=1")
                    && hasLine(hostfsReady, "init=systemd")
                    && hasLine(hostfsReady, "root_fstype=btrfs")
                    && hasCsvToken(valueAfter(hostfsReady, "root_options="), "rw");
            boolean initStarted = session.contains("APKARCHY_GUEST_INIT_STARTED")
                    || hasLine(hostfsReady, "init=systemd");
            boolean btrfsMounted = session.contains("APKARCHY_ROOTFS_BTRFS_MOUNTED")
                    || hasLine(hostfsReady, "root_fstype=btrfs");
            boolean rootRw = session.contains("APKARCHY_ROOTFS_RW_OK")
                    || hasCsvToken(valueAfter(hostfsReady, "root_options="), "rw");
            boolean guestReady = session.contains("APKARCHY_GUEST_READY") || hostfsReadyValid;
            String witness = hostfsReadyValid ? "hostfs-ready" : "unknown";
            if (!hostfsReadyValid) {
                int created = session.lastIndexOf("APKARCHY_WITNESS_CREATED");
                int present = session.lastIndexOf("APKARCHY_WITNESS_PRESENT");
                if (present > created) witness = "present";
                else if (created >= 0) witness = "created";
            }
            int cpuCount = parseIntAfter(session, "APKARCHY_CPU_COUNT=");
            long memTotalKb = parseLongAfter(session, "APKARCHY_MEM_TOTAL_KB=");
            if (cpuCount < 0) cpuCount = parseIntAfter(hostfsReady, "cpu_count=");
            if (memTotalKb < 0) memTotalKb = parseLongAfter(hostfsReady, "mem_total_kb=");
            return new GuestMarkers(initStarted, btrfsMounted, rootRw, guestReady, witness, cpuCount, memTotalKb);
        }

        private static String readHostfsReady(File hostfsDir) {
            if (hostfsDir == null) return "";
            File ready = new File(hostfsDir, "guest-ready.txt");
            if (!ready.isFile()) return "";
            try {
                return new String(Files.readAllBytes(ready.toPath()), StandardCharsets.UTF_8);
            } catch (Exception ignored) {
                return "";
            }
        }

        private static boolean hasLine(String text, String expected) {
            for (String line : text.split("\\r?\n")) {
                if (expected.equals(line.trim())) return true;
            }
            return false;
        }

        private static String valueAfter(String text, String key) {
            for (String line : text.split("\\r?\n")) {
                if (line.startsWith(key)) return line.substring(key.length()).trim();
            }
            return "";
        }

        private static boolean hasCsvToken(String value, String expected) {
            for (String token : value.split(",")) {
                if (expected.equals(token.trim())) return true;
            }
            return false;
        }

        private static String lastSession(String output) {
            String marker = "APKARCHY_SESSION_START utc=";
            int idx = output.lastIndexOf(marker);
            return idx >= 0 ? output.substring(idx) : output;
        }

        private static int parseIntAfter(String text, String key) {
            String value = parseTokenAfter(text, key);
            if (value == null) return -1;
            try { return Integer.parseInt(value.trim()); } catch (NumberFormatException e) { return -1; }
        }

        private static long parseLongAfter(String text, String key) {
            String value = parseTokenAfter(text, key);
            if (value == null) return -1;
            try { return Long.parseLong(value.trim()); } catch (NumberFormatException e) { return -1; }
        }

        private static String parseTokenAfter(String text, String key) {
            int idx = text.lastIndexOf(key);
            if (idx < 0) return null;
            int start = idx + key.length();
            int end = start;
            while (end < text.length()) {
                char c = text.charAt(end);
                if ((c >= '0' && c <= '9') || c == '-') end++; else break;
            }
            if (end == start) return null;
            return text.substring(start, end);
        }
    }

    static final class ModeObservation {
        final String effective;
        final boolean ptraceDetected;
        final boolean seccompIndicator;

        ModeObservation(String effective, boolean ptraceDetected, boolean seccompIndicator) {
            this.effective = effective;
            this.ptraceDetected = ptraceDetected;
            this.seccompIndicator = seccompIndicator;
        }

        boolean seccompConfirmed() {
            return seccompIndicator && !ptraceDetected;
        }

        static ModeObservation observe(String output, String requested, boolean seccompRequested) {
            String session = GuestMarkers.lastSession(output);
            // Ignore our own APKARCHY_* lines: they contain "seccomp"/"ptrace" field names.
            StringBuilder kernelOnly = new StringBuilder();
            for (String line : session.split("\n")) {
                if (line.startsWith("APKARCHY_")) continue;
                kernelOnly.append(line).append('\n');
            }
            String lower = kernelOnly.toString().toLowerCase(Locale.US);
            boolean ptrace = lower.contains("ptrace");
            boolean seccomp = lower.contains("seccomp");
            String effective;
            if (ptrace && seccomp) {
                effective = "ambiguous-ptrace-and-seccomp-strings";
            } else if (ptrace) {
                effective = "ptrace";
            } else if (seccomp) {
                effective = "seccomp-indicator";
            } else {
                effective = seccompRequested ? "unconfirmed-no-ptrace-or-seccomp-string" : "ptrace-requested";
            }
            return new ModeObservation(effective, ptrace, seccomp);
        }
    }

    @Override
    public void onDestroy() {
        stopRequested = true;
        if (p4Metrics.collecting()) {
            appendLogLine(logFile(), "APKARCHY_P4_CAMPAIGN_STATE campaign="
                    + p4CampaignClose.campaignId() + " state="
                    + p4CampaignClose.state().name().toLowerCase(Locale.US)
                    + " reason=service-destroyed");
            if (p4CampaignClose.state() == P4CampaignCloseController.State.CLOSING) {
                appendLogLine(logFile(), "APKARCHY_P4_CAMPAIGN_END_ERROR campaign="
                        + p4CampaignClose.campaignId() + " state=failed reason=service-destroyed");
            }
        }
        presenterLifecycle.shutdown();
        closeGuestConsole("service-destroyed");
        closeDebaiTransport();
        Process current = process;
        if (current != null && current.isAlive() && !maintenanceProcessProtected) {
            appendLogLine(logFile(), "APKARCHY_SERVICE_DESTROY pid=" + safePid(current));
            current.destroy();
        }
        p4CloseExecutor.shutdownNow();
        p4ProbeExecutor.shutdownNow();
        worker.shutdownNow();
        super.onDestroy();
    }
}
