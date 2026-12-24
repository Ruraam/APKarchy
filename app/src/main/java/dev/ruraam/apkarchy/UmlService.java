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
import java.io.InputStream;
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
    private volatile boolean stopRequested;

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            stopRequested = true;
            Process current = process;
            if (current != null && current.isAlive()) current.destroy();
            else {
                setState("stopped");
                stopForeground(STOP_FOREGROUND_REMOVE);
                stopSelfResult(startId);
            }
            return START_NOT_STICKY;
        }
        stopRequested = false;
        startForegroundCompat();
        setState("starting");
        worker.execute(() -> startGuest(startId));
        return START_NOT_STICKY;
    }

    private void startForegroundCompat() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL, "APKarchy UML", NotificationManager.IMPORTANCE_LOW));
        Notification notification = new Notification.Builder(this, CHANNEL)
                .setContentTitle("APKarchy")
                .setContentText("Smoke test du moteur UML")
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setOngoing(true).build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(1, notification);
    }

    private void startGuest(int startId) {
        File logs = new File(getFilesDir(), "logs");
        try {
            File nativeDir = new File(getApplicationInfo().nativeLibraryDir);
            File kernel = new File(nativeDir, "libuml.so");
            File stub = new File(nativeDir, "libumlstub.so");
            File guest = ensureGuestImage();
            File runtime = new File(getFilesDir(), "uml-runtime");
            File hostfs = new File(runtime, "hostfs");
            File tmp = new File(runtime, "tmp");
            requireExecutable(kernel, "UML kernel missing or not executable");
            requireExecutable(stub, "UML stub missing or not executable");
            requireBtrfs(guest);
            makeDirectory(runtime); makeDirectory(hostfs); makeDirectory(tmp); makeDirectory(logs);
            if (hostfs.list() == null || hostfs.list().length != 0) throw new IllegalStateException("UML hostfs must be empty");
            if (stopRequested) return;

            ProcessBuilder builder = new ProcessBuilder(
                    kernel.getAbsolutePath(), "mem=256M",
                    "stub_exe=" + stub.getAbsolutePath(),
                    "ubd0=" + guest.getAbsolutePath(), "root=/dev/ubda",
                    "rootfstype=btrfs", "rw", "init=/init",
                    "con=null", "con0=fd:0,fd:1", "hostfs=" + hostfs.getAbsolutePath());
            builder.environment().clear();
            builder.environment().put("PATH", "/system/bin");
            builder.environment().put("TMPDIR", tmp.getAbsolutePath());
            builder.environment().put("HOME", runtime.getAbsolutePath());
            builder.redirectErrorStream(true);
            File log = new File(logs, "uml.log");
            builder.redirectOutput(log);

            Log.i(TAG, "Starting Android-native UML kernel");
            process = builder.start();
            setState("uml-process-running");
            int exit = process.waitFor();
            process = null;
            String output = log.isFile()
                    ? new String(java.nio.file.Files.readAllBytes(log.toPath()), StandardCharsets.UTF_8) : "";
            boolean guestReady = output.contains("APKARCHY_GUEST_INIT_OK") && output.contains("APKARCHY_BTRFS_ROOT_OK");
            appendLog(logs, "UML_PROCESS_EXIT=" + exit);
            if (guestReady) {
                setState("guest-ready");
                Log.i(TAG, "Guest init and Btrfs root verified; UML exited with " + exit);
            } else if (stopRequested) setState("stopped");
            else {
                setState("guest-boot-failed");
                Log.e(TAG, "UML exited without guest init/Btrfs markers; status=" + exit);
            }
        } catch (Exception e) {
            Log.e(TAG, "UML start failed", e);
            appendLog(logs, "START FAILED: " + e);
            setState("error");
        } finally {
            process = null;
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelfResult(startId);
        }
    }

    private File ensureGuestImage() throws Exception {
        File guestDir = new File(getFilesDir(), "guest");
        makeDirectory(guestDir);
        File image = new File(guestDir, "rootfs.btrfs");
        if (image.isFile() && image.length() > 0) { requireBtrfs(image); return image; }
        File partial = new File(guestDir, "rootfs.btrfs.part");
        try (InputStream in = getAssets().open("uml/rootfs.btrfs"); FileOutputStream out = new FileOutputStream(partial)) {
            byte[] buffer = new byte[1024 * 1024];
            int count;
            while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
            out.getFD().sync();
        }
        requireBtrfs(partial);
        if (image.exists() && !image.delete()) throw new IllegalStateException("Cannot replace invalid guest image");
        if (!partial.renameTo(image)) throw new IllegalStateException("Cannot atomically install guest image");
        return image;
    }

    private static void makeDirectory(File dir) {
        if (!dir.mkdirs() && !dir.isDirectory()) throw new IllegalStateException("Cannot create directory: " + dir);
    }
    private static void requireExecutable(File file, String message) {
        if (!file.isFile() || !file.canRead() || !file.canExecute()) throw new IllegalStateException(message + ": " + file);
    }
    private static void requireBtrfs(File image) throws Exception {
        byte[] magic = new byte[8];
        try (RandomAccessFile file = new RandomAccessFile(image, "r")) {
            if (file.length() < 0x10048L) throw new IllegalStateException("Guest image too small for Btrfs superblock");
            file.seek(0x10040L); file.readFully(magic);
        }
        if (!"_BHRfS_M".equals(new String(magic, StandardCharsets.US_ASCII))) {
            throw new IllegalStateException("Guest image is not Btrfs; refusing ext4 or other filesystem");
        }
    }
    private void setState(String value) {
        getSharedPreferences("uml-runtime", MODE_PRIVATE).edit().putString("state", value).apply();
    }
    private static void appendLog(File dir, String message) {
        try {
            if (!dir.exists()) dir.mkdirs();
            try (FileOutputStream out = new FileOutputStream(new File(dir, "uml.log"), true)) {
                out.write((message + "\n").getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception e) { Log.e(TAG, "Could not append UML log", e); }
    }
    @Override public void onDestroy() {
        stopRequested = true;
        Process current = process;
        if (current != null && current.isAlive()) current.destroy();
        worker.shutdownNow();
        super.onDestroy();
    }
}
