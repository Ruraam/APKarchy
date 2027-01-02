package dev.ruraam.apkarchy;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.ServiceConnection;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.graphics.PixelFormat;
import android.os.IBinder;
import android.view.FrameMetrics;
import android.view.Window;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.io.RandomAccessFile;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public final class MainActivity extends Activity {
    private static final long REFRESH_MS = 2000L;

    private TextView status;
    private TextView logView;
    private ScrollView logScroll;
    private SurfaceView graphicsSurface;
    private UmlService umlService;
    private boolean serviceBound;
    private long surfaceGeneration = -1L;
    private long presentationRequestId;
    private Surface requestedSurface;
    private boolean presentationRequestPending;
    private int surfaceWidth;
    private int surfaceHeight;
    private Window.OnFrameMetricsAvailableListener frameMetricsListener;
    private final java.util.concurrent.atomic.AtomicLong displayedFrameCount = new java.util.concurrent.atomic.AtomicLong();
    private final java.util.concurrent.atomic.AtomicLong lastLoggedGuestSubmittedSeq = new java.util.concurrent.atomic.AtomicLong(-1L);
    private final ServiceConnection serviceConnection = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder service) {
            umlService = ((UmlService.LocalBinder) service).getService();
            serviceBound = true;
            attachCurrentSurface();
        }
        @Override public void onServiceDisconnected(ComponentName name) {
            umlService = null;
            serviceBound = false;
            surfaceGeneration = -1L;
            requestedSurface = null;
            presentationRequestPending = false;
        }
    };
    private final SurfaceHolder.Callback surfaceCallback = new SurfaceHolder.Callback() {
        @Override public void surfaceCreated(SurfaceHolder holder) { attachCurrentSurface(); }
        @Override public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
            if (umlService == null || !holder.getSurface().isValid()) return;
            if (surfaceGeneration < 0) {
                attachCurrentSurface();
            } else if (width != surfaceWidth || height != surfaceHeight) {
                requestCurrentSurface();
            }
        }
        @Override public void surfaceDestroyed(SurfaceHolder holder) { detachCurrentSurface(); }
    };
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean followTail = true;
    private final ExecutorService logReader = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "apkarchy-log-reader");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean logReadPending = new AtomicBoolean(false);
    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            refresh();
            handler.postDelayed(this, REFRESH_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 24, 24, 24);

        TextView title = new TextView(this);
        title.setText("APKarchy — UML Android");
        title.setTextSize(22);
        root.addView(title);

        Button installHyprlandWatcher = new Button(this);
        installHyprlandWatcher.setText("Installer le watcher Hyprland");
        installHyprlandWatcher.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Maintenance du watcher Hyprland")
                .setMessage("Installe le watcher dans le rootfs existant via le canal K5 de maintenance, avec sauvegarde et retour arrière. Le système invité doit être arrêté. Cette action est distincte du lancement de Hyprland.")
                .setNegativeButton("Annuler", null)
                .setPositiveButton("Installer", (dialog, which) -> {
                    Intent intent = new Intent(this, UmlService.class).setAction(UmlService.ACTION_INSTALL_HYPRLAND_WATCHER);
                    startForegroundService(intent); followTail = true; refresh();
                }).show());
        root.addView(installHyprlandWatcher);

        Button launchHyprland = new Button(this);
        launchHyprland.setText("Lancer Hyprland");
        launchHyprland.setOnClickListener(v -> {
            if (umlService == null) { Toast.makeText(this, "Service UML indisponible", Toast.LENGTH_SHORT).show(); return; }
            try {
                String request = umlService.requestHyprlandLaunch();
                Toast.makeText(this, "Demande Hyprland " + request + " envoyée", Toast.LENGTH_LONG).show();
                followTail = true; refresh();
            } catch (RuntimeException e) { Toast.makeText(this, "Hyprland : " + e.getMessage(), Toast.LENGTH_LONG).show(); }
        });
        root.addView(launchHyprland);

        Button stopHyprland = new Button(this);
        stopHyprland.setText("Arrêter Hyprland");
        stopHyprland.setOnClickListener(v -> {
            if (umlService == null) { Toast.makeText(this, "Service UML indisponible", Toast.LENGTH_SHORT).show(); return; }
            try {
                String request = umlService.requestHyprlandStop();
                Toast.makeText(this, "Arrêt Hyprland " + request + " demandé", Toast.LENGTH_LONG).show();
                followTail = true; refresh();
            } catch (RuntimeException e) { Toast.makeText(this, "Hyprland : " + e.getMessage(), Toast.LENGTH_LONG).show(); }
        });
        root.addView(stopHyprland);

        Button fpsMeasure = new Button(this);
        fpsMeasure.setText("Mesure FPS");
        fpsMeasure.setOnClickListener(v -> {
            if (umlService == null) {
                Toast.makeText(this, "Service UML indisponible", Toast.LENGTH_SHORT).show();
                return;
            }
            String[] runs = {
                    "Run 1 — plafond 30 FPS (60 s, Hyprland/guest actifs)",
                    "Run 2 — plafond 60 FPS (60 s, Hyprland/guest actifs)"
            };
            int[] caps = {30, 60};
            new AlertDialog.Builder(this)
                    .setTitle("Mesure FPS — damage plein écran")
                    .setItems(runs, (dialog, which) -> {
                        try {
                            String request = umlService.requestFpsMeasurement(caps[which]);
                            Toast.makeText(this, "Mesure " + caps[which] + " FPS " + request + " demandée", Toast.LENGTH_LONG).show();
                            followTail = true;
                            refresh();
                        } catch (RuntimeException e) {
                            Toast.makeText(this, "Mesure FPS : " + e.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    })
                    .setNegativeButton("Annuler", null)
                    .show();
        });
        root.addView(fpsMeasure);

        graphicsSurface = new SurfaceView(this);
        graphicsSurface.getHolder().setFormat(PixelFormat.RGBA_8888);
        graphicsSurface.getHolder().addCallback(surfaceCallback);
        root.addView(graphicsSurface, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(220)));
        if (Build.VERSION.SDK_INT >= 24) {
            frameMetricsListener = (window, frameMetrics, dropCountSinceLastInvocation) -> {
                FrameMetrics m = new FrameMetrics(frameMetrics);
                long totalNs = m.getMetric(FrameMetrics.TOTAL_DURATION);
                long intendedNs = m.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP);
                long vsyncNs = m.getMetric(FrameMetrics.VSYNC_TIMESTAMP);
                long gpuNs = m.getMetric(FrameMetrics.GPU_DURATION);
                long n = displayedFrameCount.incrementAndGet();
                long lastSeq = DebaiSurfacePresenter.lastSubmittedSeq;
                long lastGen = DebaiSurfacePresenter.lastSubmittedGeneration;
                long lastPostMs = DebaiSurfacePresenter.lastSubmittedUptimeMs;
                boolean guestChanged = lastSeq != lastLoggedGuestSubmittedSeq.get();
                if (n <= 10 || n % 60 == 0 || guestChanged) {
                    if (guestChanged) lastLoggedGuestSubmittedSeq.set(lastSeq);
                    android.util.Log.i("APKarchy-M1", "APKARCHY_UI_FRAME_METRICS count=" + n
                            + " total_ns=" + totalNs
                            + " intended_vsync_ns=" + intendedNs
                            + " vsync_ns=" + vsyncNs
                            + " gpu_ns=" + gpuNs
                            + " drop_count=" + dropCountSinceLastInvocation
                            + " scope=window_ui_not_guest_proof"
                            + " last_guest_submitted_seq=" + lastSeq
                            + " last_guest_submitted_generation=" + lastGen
                            + " last_guest_submitted_uptime_ms=" + lastPostMs
                            + " guest_seq_changed=" + guestChanged);
                }
            };
            getWindow().addOnFrameMetricsAvailableListener(frameMetricsListener, new Handler(Looper.getMainLooper()));
        }

        status = new TextView(this);
        status.setTextSize(13);
        status.setPadding(0, 16, 0, 16);
        status.setTextIsSelectable(true);
        root.addView(status);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(buttons);

        Button start = new Button(this);
        start.setText("Démarrer");
        start.setOnClickListener(v -> {
            Intent intent = new Intent(this, UmlService.class).setAction(UmlService.ACTION_START);
            startForegroundService(intent);
            followTail = true;
            refresh();
        });
        buttons.addView(start);

        if (BuildConfig.DEBUG) {
            Button m1Test = new Button(this);
            m1Test.setText("M1 — test physmem");
            m1Test.setOnClickListener(v -> new AlertDialog.Builder(this)
                    .setTitle("Prototype M1 — physmem réservée")
                    .setMessage("Arrêter toute session en cours. M1 démarre un noyau expérimental distinct de K5. Après le démarrage, lancer ahb-probe avec APKARCHY_M0_SOCKET=@apkarchy-m1-physmem. Le rootfs et K5 ne sont pas modifiés.")
                    .setNegativeButton("Annuler", null)
                    .setPositiveButton("Démarrer M1", (dialog, which) -> {
                        Intent intent = new Intent(this, UmlService.class)
                                .setAction(UmlService.ACTION_START)
                                .putExtra(UmlService.EXTRA_KERNEL_VARIANT, UmlKernelCommand.KERNEL_M1);
                        startForegroundService(intent);
                        followTail = true;
                        refresh();
                    }).show());
            root.addView(m1Test);

            Button v0Hostlink = new Button(this);
            v0Hostlink.setText("V0 — test hostlink (expérimental)");
            v0Hostlink.setOnClickListener(v -> new AlertDialog.Builder(this)
                    .setTitle("Prototype V0 — hostlink/Venus spike")
                    .setMessage("Expérimental, désactivé par défaut. Arrêter toute session en cours. V0 démarre un noyau candidat distinct de K5/M1 (hostlink, base 32e5e10b) sur le même rootfs sans le modifier. Aucun X11. K5 et M1 restent inchangés.")
                    .setNegativeButton("Annuler", null)
                    .setPositiveButton("Démarrer V0", (dialog, which) -> {
                        Intent intent = new Intent(this, UmlService.class)
                                .setAction(UmlService.ACTION_START)
                                .putExtra(UmlService.EXTRA_KERNEL_VARIANT, UmlKernelCommand.KERNEL_V0_HOSTLINK);
                        startForegroundService(intent);
                        followTail = true;
                        refresh();
                    }).show());
            root.addView(v0Hostlink);

            Button v1Venus = new Button(this);
            v1Venus.setText("V1 — Venus/Vulkan (expérimental)");
            v1Venus.setOnClickListener(v -> new AlertDialog.Builder(this)
                    .setTitle("Prototype V1 — Venus/Vulkan (hostlink)")
                    .setMessage("Expérimental, désactivé par défaut. Arrêter toute session en cours. V1 démarre le noyau candidat hostlink (même base V0) et un serveur virglrenderer Venus hôte (nativeLibraryDir). Aucun X11, aucun Hyprland. ICD Venus stagé sur hostfs (hors rootfs, aucun /usr). Preuve V1 = vulkaninfo + rendu offscreen checksum (Xclipse/Venus, pas llvmpipe).")
                    .setNegativeButton("Annuler", null)
                    .setPositiveButton("Démarrer V1", (dialog, which) -> {
                        Intent intent = new Intent(this, UmlService.class)
                                .setAction(UmlService.ACTION_START)
                                .putExtra(UmlService.EXTRA_KERNEL_VARIANT, UmlKernelCommand.KERNEL_V1_VENUS);
                        startForegroundService(intent);
                        followTail = true;
                        refresh();
                    }).show());
            root.addView(v1Venus);

            Button mconsoleProbe = new Button(this);
            mconsoleProbe.setText("Probe mconsole (version+printk+cmdline)");
            mconsoleProbe.setOnClickListener(v -> {
                Intent intent = new Intent(this, UmlService.class)
                        .setAction(UmlService.ACTION_MCONSOLE_PROBE)
                        .putExtra(UmlService.EXTRA_MCONSOLE_CMD, "all");
                startService(intent);
                Toast.makeText(this, "Probe mconsole lancée (voir uml.log / cache/mconsole-probe)", Toast.LENGTH_LONG).show();
                followTail = true;
                refresh();
            });
            root.addView(mconsoleProbe);
        }



        Button stop = new Button(this);
        stop.setText("Arrêter");
        stop.setOnClickListener(v -> {
            Intent intent = new Intent(this, UmlService.class).setAction(UmlService.ACTION_STOP);
            startService(intent);
            refresh();
        });
        buttons.addView(stop);

        Button refresh = new Button(this);
        refresh.setText("Rafraîchir");
        refresh.setOnClickListener(v -> refresh());
        buttons.addView(refresh);

        Button copy = new Button(this);
        copy.setText("Copier log");
        copy.setOnClickListener(v -> copyLog());
        buttons.addView(copy);

        LinearLayout p4Buttons = new LinearLayout(this);
        p4Buttons.setOrientation(LinearLayout.VERTICAL);
        p4Buttons.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout p4Row1 = new LinearLayout(this);
        p4Row1.setOrientation(LinearLayout.HORIZONTAL);
        p4Row1.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout p4Row2 = new LinearLayout(this);
        p4Row2.setOrientation(LinearLayout.HORIZONTAL);
        p4Row2.setGravity(Gravity.CENTER_VERTICAL);
        p4Buttons.addView(p4Row1, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        p4Buttons.addView(p4Row2, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        if (BuildConfig.DEBUG) root.addView(p4Buttons);

        Button p4Start = new Button(this);
        p4Start.setText("P4 début");
        p4Start.setOnClickListener(v -> {
            if (umlService == null) {
                Toast.makeText(this, "Service UML indisponible", Toast.LENGTH_SHORT).show();
                return;
            }
            try {
                String campaign = umlService.beginP4Campaign();
                Toast.makeText(this, "Campagne " + campaign, Toast.LENGTH_SHORT).show();
            } catch (RuntimeException e) {
                Toast.makeText(this, "P4 : " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
        p4Row1.addView(p4Start, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button p4Marker = new Button(this);
        p4Marker.setText("Marqueur P4");
        p4Marker.setOnClickListener(v -> {
            if (umlService == null) return;
            android.widget.EditText marker = new android.widget.EditText(this);
            marker.setSingleLine(true);
            marker.setHint("resize / detach / attach / guest-stop");
            new AlertDialog.Builder(this).setTitle("Marqueur de transition P4")
                    .setView(marker).setNegativeButton("Annuler", null)
                    .setPositiveButton("Journaliser", (dialog, which) -> {
                        try {
                            umlService.markP4Transition(marker.getText().toString().trim());
                        } catch (RuntimeException e) {
                            Toast.makeText(this, "P4 : " + e.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    }).show();
        });
        p4Row1.addView(p4Marker, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button p4End = new Button(this);
        p4End.setText("P4 fin");
        p4End.setOnClickListener(v -> {
            if (umlService == null) return;
            try {
                umlService.endP4Campaign();
                Toast.makeText(this, "Clôture P4 demandée ; résultat dans le journal", Toast.LENGTH_SHORT).show();
            } catch (RuntimeException e) {
                Toast.makeText(this, "P4 : " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
        p4Row1.addView(p4End, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button p4Probe = new Button(this);
        p4Probe.setText("Probe P4");
        p4Probe.setOnClickListener(v -> {
            if (umlService == null) {
                Toast.makeText(this, "Service UML indisponible", Toast.LENGTH_SHORT).show();
                return;
            }
            String[] choices = {"8 frames", "1000 frames", "10000 frames"};
            int[] frameCounts = {8, 1000, 10000};
            new AlertDialog.Builder(this).setTitle("Lancer le probe Wayland")
                    .setItems(choices, (dialog, which) -> {
                        try {
                            String request = umlService.requestP4Probe(frameCounts[which]);
                            Toast.makeText(this, "Probe " + request + " demandé", Toast.LENGTH_SHORT).show();
                        } catch (RuntimeException e) {
                            Toast.makeText(this, "Probe P4 : " + e.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    }).setNegativeButton("Annuler", null).show();
        });
        p4Row2.addView(p4Probe, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button installP4Watcher = new Button(this);
        installP4Watcher.setText("Installer\nwatcher P4");
        installP4Watcher.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Installer le watcher P4 debug")
                .setMessage("Maintenance K5 explicite du rootfs Btrfs existant : sauvegarde des éventuels fichiers précédents, installation du service HostFS et activation au prochain démarrage. Aucun téléchargement ni rebuild. Action réservée aux builds debug.")
                .setNegativeButton("Annuler", null)
                .setPositiveButton("Installer", (dialog, which) -> {
                    Intent intent = new Intent(this, UmlService.class)
                            .setAction(UmlService.ACTION_INSTALL_P4_PROBE_SUPPORT);
                    startForegroundService(intent);
                    followTail = true;
                    refresh();
                }).show());
        p4Row2.addView(installP4Watcher, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button rollbackP4Watcher = new Button(this);
        rollbackP4Watcher.setText("Retirer\nwatcher P4");
        rollbackP4Watcher.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Retirer le watcher P4 debug")
                .setMessage("Maintenance K5 : désactivation du service et restauration des fichiers sauvegardés, ou suppression des fichiers créés par l'installation. Le rootfs existant est modifié sur place.")
                .setNegativeButton("Annuler", null)
                .setPositiveButton("Restaurer", (dialog, which) -> {
                    Intent intent = new Intent(this, UmlService.class)
                            .setAction(UmlService.ACTION_ROLLBACK_P4_PROBE_SUPPORT);
                    startForegroundService(intent);
                    followTail = true;
                    refresh();
                }).show());
        p4Row2.addView(rollbackP4Watcher, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button patchRootfs = new Button(this);
        patchRootfs.setText("Réparer le rootfs (sans téléchargement)");
        patchRootfs.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Réparer le rootfs installé")
                .setMessage("APKarchy va arrêter le système invité si nécessaire, démarrer une maintenance UML, retirer le garde de démarrage redondant de debai-wl-agent et vérifier le fichier. Le rootfs Btrfs existant sera modifié sur place. Aucun téléchargement ni remplacement de l’image.")
                .setNegativeButton("Annuler", null)
                .setPositiveButton("Réparer", (dialog, which) -> {
                    Intent intent = new Intent(this, UmlService.class).setAction(UmlService.ACTION_PATCH_ROOTFS);
                    startForegroundService(intent);
                    followTail = true;
                    refresh();
                })
                .show());
        root.addView(patchRootfs);

        Button deployAgent = new Button(this);
        deployAgent.setText("Déployer l’agent corrigé (maintenance)");
        deployAgent.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Déployer l’agent Wayland corrigé")
                .setMessage("Action manuelle distincte : vérification du rootfs Btrfs existant, maintenance K5 avec le service agent masqué, sauvegarde de l’agent et de ses deux métadonnées, puis remplacement atomique. Aucun téléchargement, rebuild ou démarrage automatique. L’instance UML doit être arrêtée. La sauvegarde sera conservée jusqu’à qualification matérielle.")
                .setNegativeButton("Annuler", null)
                .setPositiveButton("Déployer", (dialog, which) -> {
                    Intent intent = new Intent(this, UmlService.class).setAction(UmlService.ACTION_DEPLOY_AGENT);
                    startForegroundService(intent); followTail = true; refresh();
                }).show());
        root.addView(deployAgent);

        Button rollbackAgent = new Button(this);
        rollbackAgent.setText("Restaurer la sauvegarde de l’agent");
        rollbackAgent.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Retour arrière de l’agent")
                .setMessage("Restauration explicite de la dernière sauvegarde conservée via maintenance K5. L’instance UML doit être arrêtée.")
                .setNegativeButton("Annuler", null)
                .setPositiveButton("Restaurer", (dialog, which) -> {
                    Intent intent = new Intent(this, UmlService.class).setAction(UmlService.ACTION_ROLLBACK_AGENT);
                    startForegroundService(intent); followTail = true; refresh();
                }).show());
        root.addView(rollbackAgent);

        Button terminal = new Button(this);
        terminal.setText("Terminal invité");
        terminal.setOnClickListener(v -> startActivity(new Intent(this, TerminalActivity.class)));
        root.addView(terminal);

        TextView logLabel = new TextView(this);
        logLabel.setText("Journal UML (suivi automatique) :");
        logLabel.setPadding(0, 16, 0, 8);
        root.addView(logLabel);

        logView = new TextView(this);
        logView.setTextSize(11);
        logView.setTextIsSelectable(true);
        logView.setTypeface(android.graphics.Typeface.MONOSPACE);

        logScroll = new ScrollView(this);
        LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(220));
        logScroll.setLayoutParams(scrollParams);
        logScroll.addView(logView);
        logScroll.getViewTreeObserver().addOnScrollChangedListener(() -> {
            View child = logScroll.getChildAt(0);
            if (child == null) return;
            int maxScroll = child.getHeight() - logScroll.getHeight();
            followTail = maxScroll <= 0 || logScroll.getScrollY() >= (maxScroll - 80);
        });
        root.addView(logScroll);

        ScrollView pageScroll = new ScrollView(this);
        pageScroll.setFillViewport(true);
        pageScroll.addView(root, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
        setContentView(pageScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT));
        refresh();
    }

    @Override protected void onResume() {
        super.onResume();
        bindService(new Intent(this, UmlService.class), serviceConnection, Context.BIND_AUTO_CREATE);
        refresh();
        handler.removeCallbacks(ticker);
        handler.postDelayed(ticker, REFRESH_MS);
    }

    @Override protected void onPause() {
        handler.removeCallbacks(ticker);
        detachCurrentSurface();
        if (serviceBound) {
            unbindService(serviceConnection);
            serviceBound = false;
            umlService = null;
        }
        super.onPause();
    }

    private void attachCurrentSurface() {
        requestCurrentSurface();
    }

    private void requestCurrentSurface() {
        if (umlService == null || graphicsSurface == null) return;
        SurfaceHolder holder = graphicsSurface.getHolder();
        Surface surface = holder.getSurface();
        if (surface == null || !surface.isValid()) return;
        android.graphics.Rect frame = holder.getSurfaceFrame();
        int width = frame.width();
        int height = frame.height();
        if (width <= 0 || height <= 0) return;
        if (surface == requestedSurface && width == surfaceWidth && height == surfaceHeight
                && (surfaceGeneration >= 0 || presentationRequestPending)) return;

        final UmlService service = umlService;
        final long requestId = ++presentationRequestId;
        requestedSurface = surface;
        presentationRequestPending = true;
        surfaceGeneration = -1L;
        surfaceWidth = width;
        surfaceHeight = height;
        service.requestPresentationSurface(surface, width, height, PixelFormat.RGBA_8888,
                new UmlService.PresentationListener() {
                    @Override public void onPresentationReady(
                            Surface readySurface, int readyWidth, int readyHeight, long generation) {
                        handler.post(() -> {
                            if (isFinishing() || isDestroyed() || umlService != service
                                    || requestId != presentationRequestId
                                    || requestedSurface != readySurface
                                    || graphicsSurface == null
                                    || graphicsSurface.getHolder().getSurface() != readySurface
                                    || surfaceWidth != readyWidth || surfaceHeight != readyHeight) {
                                return;
                            }
                            presentationRequestPending = false;
                            surfaceGeneration = generation;
                            try { service.requestHyprlandRefresh(); }
                            catch (RuntimeException e) {
                                android.util.Log.w("APKarchy", "Hyprland refresh request failed after Surface attach", e);
                            }
                        });
                    }

                    @Override public void onPresentationFailed(Surface failedSurface, String reason) {
                        handler.post(() -> {
                            if (isFinishing() || isDestroyed() || umlService != service
                                    || requestId != presentationRequestId
                                    || requestedSurface != failedSurface) return;
                            presentationRequestPending = false;
                            requestedSurface = null;
                            surfaceGeneration = -1L;
                            Toast.makeText(MainActivity.this,
                                    "Surface APKarchy indisponible : " + reason,
                                    Toast.LENGTH_LONG).show();
                        });
                    }
                });
    }

    private void detachCurrentSurface() {
        ++presentationRequestId;
        Surface previous = requestedSurface;
        requestedSurface = null;
        presentationRequestPending = false;
        if (umlService != null && previous != null) {
            umlService.requestPresentationSurface(null, 0, 0, PixelFormat.RGBA_8888, null);
        }
        surfaceGeneration = -1L;
        surfaceWidth = 0;
        surfaceHeight = 0;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void refresh() {
        SharedPreferences prefs = getSharedPreferences(UmlService.PREFS, MODE_PRIVATE);
        File nativeDir = new File(getApplicationInfo().nativeLibraryDir);
        File kernelK5 = new File(nativeDir, "libuml-k5.so");
        File stubK5 = new File(nativeDir, "libumlstub-k5.so");
        File log = new File(getFilesDir(), "logs/uml.log");
        String state = prefs.getString("state", "stopped");
        String pid = prefs.getString("pid", "-");
        String exit = prefs.getString("exitCode", "");

        StringBuilder s = new StringBuilder();
        s.append("ABI : ").append(Build.SUPPORTED_ABIS[0]).append('\n');
        s.append("Noyau UML K5 : ").append(kernelK5.canExecute() ? "présent" : "absent").append('\n');
        s.append("Stub UML K5 : ").append(stubK5.canExecute() ? "présent" : "absent").append('\n');
        s.append("État : ").append(state).append('\n');
        s.append("PID : ").append(pid).append('\n');
        s.append("Code de sortie : ").append(exit.isEmpty() ? "(aucun)" : exit).append('\n');
        s.append("Journal : ").append(log.getAbsolutePath()).append('\n');
        s.append("Taille journal : ").append(log.isFile() ? log.length() + " o" : "absent").append('\n');
        s.append("Système guest : Btrfs uniquement");
        status.setText(s.toString());

        if (logReadPending.compareAndSet(false, true)) {
            logReader.execute(() -> {
                String text = readLog(log);
                handler.post(() -> {
                    logReadPending.set(false);
                    if (isFinishing() || isDestroyed() || logView == null) return;
                    if (!text.equals(logView.getText().toString())) {
                        logView.setText(text.isEmpty() ? "Aucun journal UML." : text);
                        if (followTail && logScroll != null) {
                            logScroll.post(() -> logScroll.fullScroll(ScrollView.FOCUS_DOWN));
                        }
                    }
                });
            });
        }
    }

    private void copyLog() {
        File log = new File(getFilesDir(), "logs/uml.log");
        String text = readLog(log);
        String streamText = readLog(new File(getFilesDir(), "uml-runtime/hostfs/apkarchy-hyprland.output"));
        if (!streamText.isEmpty()) text += (text.isEmpty() ? "" : "\n\n")
                + "=== Hyprland frame stream (HostFS) ===\n" + streamText;
        if (text.isEmpty()) {
            Toast.makeText(this, "Aucun journal à copier", Toast.LENGTH_SHORT).show();
            return;
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null) {
            Toast.makeText(this, "Presse-papiers indisponible", Toast.LENGTH_SHORT).show();
            return;
        }
        // Clipboard has size limits; copy tail if huge.
        String clip = text.length() > 60000 ? text.substring(text.length() - 60000) : text;
        cm.setPrimaryClip(ClipData.newPlainText("apkarchy-uml-log", clip));
        Toast.makeText(this, "Journal copié (" + clip.length() + " caractères)", Toast.LENGTH_SHORT).show();
    }

    private static String readLog(File file) {
        final int max = 64 * 1024;
        try {
            if (!file.isFile()) return "";
            try (RandomAccessFile input = new RandomAccessFile(file, "r")) {
                long length = input.length();
                long start = Math.max(0L, length - max);
                int count = (int) (length - start);
                byte[] bytes = new byte[count];
                input.seek(start);
                input.readFully(bytes);
                String text = new String(bytes, StandardCharsets.UTF_8);
                return start > 0 ? "[... tronqué, " + start + " octets omis ...]\n" + text : text;
            }
        } catch (Exception e) {
            return "Lecture du journal impossible : " + e;
        }
    }

    @Override protected void onDestroy() {
        logReader.shutdownNow();
        super.onDestroy();
    }
}
