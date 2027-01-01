package dev.ruraam.apkarchy;

import android.os.SystemClock;
import android.util.Log;

import java.util.concurrent.atomic.AtomicBoolean;

final class M1PhysmemProducer {
    private static final String TAG = "APKarchy-M1";
    private static final long DEFAULT_TIMEOUT_MS = 90_000L;
    private static final long RETRY_MS = 250L;

    static {
        System.loadLibrary("debaipresenter");
    }

    private M1PhysmemProducer() {}

    private static native String nativeProduceAndSend();

    static void startAsync(long startUptimeMs, long sessionId) {
        final AtomicBoolean done = new AtomicBoolean(false);
        Thread t = new Thread(() -> {
            if (!done.compareAndSet(false, true)) return;
            run(startUptimeMs, sessionId);
        }, "apkarchy-m1-physmem-producer");
        t.setDaemon(true);
        t.start();
    }

    private static void run(long startUptimeMs, long sessionId) {
        long deadline = SystemClock.elapsedRealtime() + DEFAULT_TIMEOUT_MS;
        int attempt = 0;
        Log.i(TAG, "APKARCHY_M1_PRODUCER_THREAD_START session=" + sessionId
                + " start_elapsedrealtime_ms=" + startUptimeMs
                + " now_elapsedrealtime_ms=" + SystemClock.elapsedRealtime()
                + " timeout_ms=" + DEFAULT_TIMEOUT_MS);
        while (SystemClock.uptimeMillis() < deadline) {
            attempt++;
            long now = SystemClock.elapsedRealtime();
            Log.i(TAG, "APKARCHY_M1_PRODUCER_ATTEMPT session=" + sessionId
                    + " attempt=" + attempt
                    + " elapsed_ms=" + (now - startUptimeMs));
            String result;
            try {
                result = nativeProduceAndSend();
            } catch (Throwable t) {
                result = "APKARCHY_M1_PRODUCER_FAIL stage=java_exception error=" + t;
            }
            Log.i(TAG, "APKARCHY_M1_PRODUCER_RESULT session=" + sessionId
                    + " attempt=" + attempt
                    + " elapsed_ms=" + (SystemClock.elapsedRealtime() - startUptimeMs)
                    + " result=" + String.valueOf(result));
            if (result != null && result.startsWith("APKARCHY_M1_PRODUCER_OK")) {
                return;
            }
            // If backend socket not ready yet or transient, retry. Hard identity/ack failures also retry? No - ack failure means backend consumed attempt.
            if (result != null && (result.contains("stage=ack_status") || result.contains("stage=ack "))) {
                Log.e(TAG, "APKARCHY_M1_PRODUCER_STOP session=" + sessionId + " reason=ack_failure attempt=" + attempt);
                return;
            }
            if (result != null && result.contains("stage=sendmsg")) {
                Log.e(TAG, "APKARCHY_M1_PRODUCER_STOP session=" + sessionId + " reason=send_failure attempt=" + attempt);
                return;
            }
            try {
                Thread.sleep(RETRY_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                Log.w(TAG, "APKARCHY_M1_PRODUCER_STOP session=" + sessionId + " reason=interrupted");
                return;
            }
        }
        Log.e(TAG, "APKARCHY_M1_PRODUCER_STOP session=" + sessionId + " reason=timeout attempts=" + attempt
                + " elapsed_ms=" + (SystemClock.elapsedRealtime() - startUptimeMs));
    }
}
