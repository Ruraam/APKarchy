package dev.ruraam.apkarchy;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class UmlService extends Service {
    public static final String ACTION_START = "dev.ruraam.apkarchy.action.START";
    public static final String ACTION_STOP = "dev.ruraam.apkarchy.action.STOP";
    private static final String TAG = "APKarchy-UML";
    private static final String CHANNEL = "apkarchy-uml";
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private volatile Process process;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            worker.execute(this::stopGuest);
            return START_NOT_STICKY;
        }

        startForegroundCompat();
        worker.execute(() -> startGuest(startId));
        return START_NOT_STICKY;
    }

    private void startForegroundCompat() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(
                CHANNEL, "APKarchy UML", NotificationManager.IMPORTANCE_LOW));
        Notification notification = new Notification.Builder(this, CHANNEL)
                .setContentTitle("APKarchy")
                .setContentText("Gestion du moteur UML")
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(1, notification);
        }
    }

    private void startGuest(int startId) {
        if (process != null && process.isAlive()) {
            Log.i(TAG, "UML already running");
            return;
        }

        File nativeDir = new File(getApplicationInfo().nativeLibraryDir);
        File kernel = new File(nativeDir, "libuml.so");
        File stub = new File(nativeDir, "libumlstub.so");
        File guest = new File(getFilesDir(), "guest/rootfs.btrfs");
        File runtime = new File(getFilesDir(), "uml-runtime");
        File hostfs = new File(runtime, "hostfs");
        File tmp = new File(runtime, "tmp");
        File logs = new File(getFilesDir(), "logs");

        try {
            requireFile(kernel, "UML kernel missing from APK native libraries");
            requireFile(stub, "UML stub missing from APK native libraries");
            requireFile(guest, "Btrfs guest image missing");
            requireBtrfs(guest);
            if (!runtime.mkdirs() && !runtime.isDirectory()) throw new IllegalStateException("Cannot create UML runtime directory");
            if (!hostfs.mkdirs() && !hostfs.isDirectory()) throw new IllegalStateException("Cannot create hostfs");
            if (!tmp.mkdirs() && !tmp.isDirectory()) throw new IllegalStateException("Cannot create TMPDIR");
            if (!logs.mkdirs() && !logs.isDirectory()) throw new IllegalStateException("Cannot create log directory");

            ProcessBuilder builder = new ProcessBuilder(
                    kernel.getAbsolutePath(),
                    "mem=256M",
                    "stub_exe=" + stub.getAbsolutePath(),
                    "ubd0=" + guest.getAbsolutePath(),
                    "root=/dev/ubda",
                    "rw",
                    "init=/bin/sh",
                    "con=null",
                    "con0=fd:0,fd:1",
                    "hostfs=" + hostfs.getAbsolutePath()
            );
            builder.environment().clear();
            builder.environment().put("PATH", "/system/bin");
            builder.environment().put("TMPDIR", tmp.getAbsolutePath());
            builder.environment().put("HOME", runtime.getAbsolutePath());
            builder.redirectErrorStream(true);
            builder.redirectOutput(new File(logs, "uml.log"));
            Log.i(TAG, "Starting native UML process");
            process = builder.start();
            int exit = process.waitFor();
            Log.i(TAG, "UML exited with status " + exit);
        } catch (Exception e) {
            Log.e(TAG, "UML start failed", e);
            appendLog(logs, "START FAILED: " + e);
        } finally {
            process = null;
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf(startId);
        }
    }

    private static void requireFile(File file, String message) {
        if (!file.isFile() || !file.canRead()) throw new IllegalStateException(message + ": " + file);
    }

    private static void requireBtrfs(File image) throws Exception {
        byte[] magic = new byte[8];
        try (RandomAccessFile file = new RandomAccessFile(image, "r")) {
            if (file.length() < 0x10048L) throw new IllegalStateException("Guest image too small for Btrfs superblock");
            file.seek(0x10040L);
            file.readFully(magic);
        }
        if (!"_BHRfS_M".equals(new String(magic, StandardCharsets.US_ASCII))) {
            throw new IllegalStateException("Guest image is not Btrfs; refusing ext4 or other filesystem");
        }
    }

    private void stopGuest() {
        Process current = process;
        if (current != null && current.isAlive()) {
            current.destroy();
            try {
                if (!current.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)) current.destroyForcibly();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                current.destroyForcibly();
            }
        }
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private static void appendLog(File dir, String message) {
        try {
            if (!dir.exists()) dir.mkdirs();
            File log = new File(dir, "uml.log");
            try (FileOutputStream out = new FileOutputStream(log, true)) {
                out.write((message + "\n").getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {
            Log.e(TAG, "Could not append UML log", ignored);
        }
    }

    @Override
    public void onDestroy() {
        stopGuest();
        worker.shutdownNow();
        super.onDestroy();
    }
}
