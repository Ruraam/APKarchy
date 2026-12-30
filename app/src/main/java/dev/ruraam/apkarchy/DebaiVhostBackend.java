package dev.ruraam.apkarchy;

import android.net.LocalSocket;
import android.net.LocalSocketAddress;
import android.os.ParcelFileDescriptor;
import android.system.Os;

import java.io.File;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.TimeUnit;

/**
 * Owns the experimental DebAI vhost-user backend process and its control channel.
 *
 * This class deliberately does not start UML. The caller selects K5 or experimental M1
 * explicitly and must not treat backend readiness as guest-device readiness.
 */
final class DebaiVhostBackend {
    static final long DEFAULT_START_TIMEOUT_MS = 8_000L;
    private static final int MAX_CONTROL_BUFFER = 64 * 1024;
    private static final int MAX_PENDING_FDS = 64;
    private static final long MAX_SLOTS = 64L;
    private final Object controlWriteLock = new Object();

    interface Listener {
        /** Ownership of descriptor transfers to the listener. Close it when no longer needed. */
        void onMemoryRegion(ParcelFileDescriptor descriptor, long guestPhysicalStart,
                           long length, long fileOffset, long expectedDev,
                           long expectedIno, long expectedSize);
        void onSlot(long id, long guestPhysicalAddress, long size, boolean contiguous,
                    long hash, long flags, long frameSequence);
        void onFailure(String reason);
    }

    static final class ControlMessage {
        static final int MEMORY = 1;
        static final int SLOT = 2;

        final int type;
        final long a;
        final long b;
        final long c;
        final boolean contiguous;
        final long hash;
        final long flags;
        final long frameSequence;
        final long fdDev;
        final long fdIno;
        final long fdSize;

        private ControlMessage(int type, long a, long b, long c,
                               boolean contiguous, long hash, long flags, long frameSequence,
                               long fdDev, long fdIno, long fdSize) {
            this.type = type;
            this.a = a;
            this.b = b;
            this.c = c;
            this.contiguous = contiguous;
            this.hash = hash;
            this.flags = flags;
            this.frameSequence = frameSequence;
            this.fdDev = fdDev;
            this.fdIno = fdIno;
            this.fdSize = fdSize;
        }
    }

    private final Object lock = new Object();
    private final File nativeDir;
    private final File runtimeDir;
    private final File logFile;
    private final Listener listener;
    private volatile Process process;
    private volatile LocalSocket controlSocket;
    private volatile boolean stopping;
    private Thread controlThread;
    private Thread watcherThread;

    DebaiVhostBackend(File nativeDir, File runtimeDir, File logFile, Listener listener) {
        if (nativeDir == null || runtimeDir == null || logFile == null) {
            throw new IllegalArgumentException("Native, runtime and log paths are required");
        }
        this.nativeDir = nativeDir;
        this.runtimeDir = runtimeDir;
        this.logFile = logFile;
        this.listener = listener;
    }

    static File[] socketPaths(File runtimeDir) {
        if (runtimeDir == null || !runtimeDir.isAbsolute()) {
            throw new IllegalArgumentException("Runtime directory must be absolute");
        }
        File vhost = new File(runtimeDir, "vhost.sock");
        File control = new File(runtimeDir, "vhost-ctl.sock");
        validateSocketPath(vhost);
        validateSocketPath(control);
        return new File[]{vhost, control};
    }

    private static void validateSocketPath(File socket) {
        byte[] path = socket.getAbsolutePath().getBytes(StandardCharsets.UTF_8);
        // Linux sockaddr_un.sun_path is 108 bytes including the trailing NUL.
        if (path.length == 0 || path.length >= 108) {
            throw new IllegalArgumentException("Unix socket path exceeds sun_path limit: " + socket);
        }
        if (socket.getAbsolutePath().indexOf('\n') >= 0
                || socket.getAbsolutePath().indexOf('\r') >= 0) {
            throw new IllegalArgumentException("Unix socket path contains a line break");
        }
    }

    static ControlMessage parseControlLine(String line) throws IOException {
        if (line == null || line.length() > 4096) {
            throw new IOException("Invalid DebAI control line length");
        }
        String[] p = line.trim().split(" +");
        try {
            if ((p.length == 4 || p.length == 7) && "mem".equals(p[0])) {
                long gpa = Long.parseUnsignedLong(p[1]);
                long length = Long.parseUnsignedLong(p[2]);
                long offset = Long.parseUnsignedLong(p[3]);
                long fdDev = -1;
                long fdIno = -1;
                long fdSize = -1;
                if (p.length == 7) {
                    fdDev = Long.parseUnsignedLong(p[4]);
                    fdIno = Long.parseUnsignedLong(p[5]);
                    fdSize = Long.parseUnsignedLong(p[6]);
                    if (fdDev < 0 || fdIno < 0 || fdSize <= 0) {
                        throw new IOException("Invalid DebAI memory fd identity");
                    }
                }
                if (gpa < 0 || length <= 0 || offset < 0
                        || gpa > Long.MAX_VALUE - length || offset > Long.MAX_VALUE - length) {
                    throw new IOException("Invalid DebAI memory region bounds");
                }
                return new ControlMessage(ControlMessage.MEMORY, gpa, length, offset,
                        false, 0, 0, 0, fdDev, fdIno, fdSize);
            }
            if (p.length == 8 && "slot2".equals(p[0])) {
                long id = Long.parseUnsignedLong(p[1]);
                long gpa = Long.parseUnsignedLong(p[2]);
                long size = Long.parseUnsignedLong(p[3]);
                if (id < 0 || id >= MAX_SLOTS || gpa < 0 || size <= 0
                        || gpa > Long.MAX_VALUE - size
                        || !("0".equals(p[4]) || "1".equals(p[4]))) {
                    throw new IOException("Invalid DebAI slot bounds or flags");
                }
                long hash = Long.parseUnsignedLong(p[5]);
                long flags = Long.parseUnsignedLong(p[6]);
                long frameSequence = Long.parseUnsignedLong(p[7]);
                if (frameSequence <= 0) throw new IOException("Invalid DebAI frame sequence");
                return new ControlMessage(ControlMessage.SLOT, id, gpa, size,
                        "1".equals(p[4]), hash, flags, frameSequence, -1, -1, -1);
            }
        } catch (NumberFormatException e) {
            throw new IOException("Malformed DebAI control number", e);
        }
        throw new IOException("Unknown or malformed DebAI control message");
    }

    void start() throws IOException {
        start(false);
    }

    void start(boolean m1Enabled) throws IOException {
        synchronized (lock) {
            if (process != null) throw new IllegalStateException("DebAI backend already started");
            stopping = false;
        }
        File[] paths = socketPaths(runtimeDir);
        File vhostPath = paths[0];
        File controlPath = paths[1];
        if (!runtimeDir.exists() && !runtimeDir.mkdirs() && !runtimeDir.isDirectory()) {
            throw new IOException("Cannot create DebAI runtime directory: " + runtimeDir);
        }
        if (vhostPath.exists() && !vhostPath.delete()) {
            throw new IOException("Cannot remove stale vhost socket: " + vhostPath);
        }
        if (controlPath.exists() && !controlPath.delete()) {
            throw new IOException("Cannot remove stale control socket: " + controlPath);
        }

        File binary = new File(nativeDir, "libdebaivhost.so");
        if (!binary.isFile() || !binary.canRead() || !binary.canExecute()) {
            throw new IOException("Missing or non-executable DebAI backend: " + binary);
        }

        Process started;
        try {
            ProcessBuilder builder = new ProcessBuilder(binary.getAbsolutePath(),
                    vhostPath.getAbsolutePath(), controlPath.getAbsolutePath());
            builder.environment().remove("APKARCHY_M1_PHYSMEM");
            if (m1Enabled) {
                builder.environment().put("APKARCHY_M1_PHYSMEM", "1");
            }
            started = builder.redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.appendTo(logFile))
                    .start();
        } catch (IOException e) {
            throw new IOException("Cannot launch DebAI vhost-user backend", e);
        }
        synchronized (lock) { process = started; }

        long deadline = android.os.SystemClock.elapsedRealtime() + DEFAULT_START_TIMEOUT_MS;
        LocalSocket control = null;
        try {
            while (android.os.SystemClock.elapsedRealtime() < deadline) {
                if (!started.isAlive()) {
                    throw new IOException("DebAI backend exited during startup: " + exitDescription(started));
                }
                if (control == null && controlPath.exists()) {
                    LocalSocket candidate = new LocalSocket();
                    try {
                        candidate.connect(new LocalSocketAddress(controlPath.getAbsolutePath(),
                                LocalSocketAddress.Namespace.FILESYSTEM));
                        control = candidate;
                        controlSocket = candidate;
                    } catch (IOException e) {
                        try { candidate.close(); } catch (IOException ignored) {}
                    }
                }
                // Do not connect-probe vhost.sock: the backend accepts the first peer as UML.
                if (control != null && vhostPath.exists() && started.isAlive()) {
                    startControlReader(control);
                    startProcessWatcher(started);
                    return;
                }
                try {
                    Thread.sleep(50L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException("Interrupted while waiting for DebAI backend sockets", e);
                }
            }
            throw new IOException("Timed out waiting for DebAI vhost/control sockets");
        } catch (IOException e) {
            stop();
            throw e;
        }
    }


    static String releaseControlLine(long slotId, long frameSequence) {
        if (slotId < 0 || slotId >= MAX_SLOTS || frameSequence <= 0) {
            throw new IllegalArgumentException("Invalid DebAI slot release identity");
        }
        return "release2 " + slotId + " " + frameSequence + "\n";
    }

    void sendRelease(long slotId, long frameSequence) throws IOException {
        LocalSocket socket = controlSocket;
        if (socket == null || stopping || !socket.isConnected()) {
            throw new IOException("DebAI control channel is not connected");
        }
        byte[] line = releaseControlLine(slotId, frameSequence).getBytes(StandardCharsets.US_ASCII);
        synchronized (controlWriteLock) {
            if (stopping || socket != controlSocket) throw new IOException("DebAI control channel is stopping");
            OutputStream output = socket.getOutputStream();
            output.write(line);
            output.flush();
        }
    }

    void releaseSlot(long slotId, long frameSequence) {
        try {
            sendRelease(slotId, frameSequence);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot submit DebAI slot release", e);
        }
    }

    private void startControlReader(LocalSocket socket) {
        controlThread = new Thread(() -> readControl(socket), "apkarchy-debai-control");
        controlThread.setDaemon(true);
        controlThread.start();
    }

    private void readControl(LocalSocket socket) {
        Queue<FileDescriptor> pendingFds = new ArrayDeque<>();
        StringBuilder pending = new StringBuilder();
        byte[] chunk = new byte[4096];
        try {
            InputStream input = socket.getInputStream();
            while (!stopping) {
                int count = input.read(chunk);
                if (count < 0) break;
                if (count == 0) continue;

                FileDescriptor[] received = socket.getAncillaryFileDescriptors();
                if (received != null) {
                    for (FileDescriptor fd : received) {
                        if (fd == null || pendingFds.size() >= MAX_PENDING_FDS) {
                            throw new IOException("Invalid or excessive SCM_RIGHTS descriptors");
                        }
                        pendingFds.add(fd);
                    }
                }
                pending.append(new String(chunk, 0, count, StandardCharsets.US_ASCII));
                if (pending.length() > MAX_CONTROL_BUFFER) {
                    throw new IOException("DebAI control stream exceeded buffer limit");
                }

                int newline;
                while ((newline = pending.indexOf("\n")) >= 0) {
                    String line = pending.substring(0, newline);
                    pending.delete(0, newline + 1);
                    ControlMessage message = parseControlLine(line);
                    if (message.type == ControlMessage.MEMORY) {
                        FileDescriptor raw = pendingFds.poll();
                        if (raw == null) throw new IOException("Memory region arrived without SCM_RIGHTS FD");
                        ParcelFileDescriptor duplicate = null;
                        try {
                            duplicate = ParcelFileDescriptor.dup(raw);
                        } finally {
                            try { Os.close(raw); } catch (Exception ignored) {}
                        }
                        if (listener != null) {
                            try {
                                listener.onMemoryRegion(duplicate, message.a, message.b, message.c,
                                        message.fdDev, message.fdIno, message.fdSize);
                                duplicate = null; // ownership transferred
                            } finally {
                                if (duplicate != null) try { duplicate.close(); } catch (IOException ignored) {}
                            }
                        } else {
                            duplicate.close();
                        }
                    } else if (listener != null) {
                        listener.onSlot(message.a, message.b, message.c,
                                message.contiguous, message.hash, message.flags, message.frameSequence);
                    }
                }
            }
            if (!stopping) notifyFailure("DebAI control socket closed");
        } catch (Exception e) {
            if (!stopping) notifyFailure("DebAI control channel failed: " + e.getMessage());
        } finally {
            for (FileDescriptor fd : pendingFds) {
                try { Os.close(fd); } catch (Exception ignored) {}
            }
        }
    }

    private void startProcessWatcher(Process owner) {
        watcherThread = new Thread(() -> {
            int code;
            try {
                code = owner.waitFor();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            if (!stopping && process == owner) {
                notifyFailure("DebAI backend exited unexpectedly: code=" + code);
            }
        }, "apkarchy-debai-watch");
        watcherThread.setDaemon(true);
        watcherThread.start();
    }

    private void notifyFailure(String reason) {
        if (stopping) return;
        stopping = true;
        try {
            if (listener != null) listener.onFailure(reason);
        } finally {
            stop();
        }
    }

    private static String exitDescription(Process process) {
        try { return "exit=" + process.exitValue(); }
        catch (IllegalThreadStateException ignored) { return "still-running"; }
    }

    void stop() {
        stopping = true;
        LocalSocket socket = controlSocket;
        controlSocket = null;
        if (socket != null) {
            try { socket.close(); } catch (IOException ignored) {}
        }
        Process current = process;
        process = null;
        if (current != null && current.isAlive()) {
            current.destroy();
            try {
                if (!current.waitFor(2, TimeUnit.SECONDS)) {
                    current.destroyForcibly();
                    current.waitFor(2, TimeUnit.SECONDS);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                current.destroyForcibly();
            }
        }
        File[] paths;
        try { paths = socketPaths(runtimeDir); }
        catch (IllegalArgumentException e) { return; }
        for (File path : paths) {
            if (path.exists()) path.delete();
        }
    }
}
