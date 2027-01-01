package dev.ruraam.apkarchy;

import android.net.LocalSocket;
import android.net.LocalSocketAddress;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

final class UmlMconsoleProbe {
    static final int MCONSOLE_MAGIC = 0xcafebabe;
    static final int MCONSOLE_VERSION = 2;
    static final int MCONSOLE_MAX_DATA = 512;
    static final int REQUEST_SIZE = 4 + 4 + 4 + MCONSOLE_MAX_DATA;
    static final int REPLY_HEADER_SIZE = 4 + 4 + 4;
    static final int REPLY_SIZE = REPLY_HEADER_SIZE + MCONSOLE_MAX_DATA;
    static final int READ_TIMEOUT_MS = 2000;
    static final int GLOBAL_TIMEOUT_MS = 5000;
    static final int DISCOVERY_TIMEOUT_MS = 1500;
    static final int MAX_PACKETS = 128;

    private static final Set<String> ALLOWED = new LinkedHashSet<String>(
            Arrays.asList("version", "proc sys/kernel/printk", "proc cmdline"));

    static final class Result {
        final boolean ok;
        final String text;
        Result(boolean ok, String text) { this.ok = ok; this.text = text; }
    }

    static final class SocketCandidate {
        final File socket;
        final File dir;
        final long mtime;
        final String pidFileValue;
        final boolean pidMatchesActive;
        SocketCandidate(File socket, File dir, long mtime, String pidFileValue, boolean pidMatchesActive) {
            this.socket = socket; this.dir = dir; this.mtime = mtime;
            this.pidFileValue = pidFileValue; this.pidMatchesActive = pidMatchesActive;
        }
    }

    private UmlMconsoleProbe() {}

    static boolean isAllowedCommand(String command) {
        return command != null && ALLOWED.contains(command);
    }

    static String allowedCommands() {
        return ALLOWED.toString();
    }

    static Result query(String socketPath, String command, File clientDir) {
        return query(socketPath, command, clientDir, READ_TIMEOUT_MS, GLOBAL_TIMEOUT_MS);
    }

    static Result query(String socketPath, String command, File clientDir, int readTimeoutMs, int globalTimeoutMs) {
        long start = System.currentTimeMillis();
        StringBuilder out = new StringBuilder();
        out.append("META ts_ms=").append(start).append('\n');
        out.append("META socket=").append(socketPath).append('\n');
        out.append("META cmd=").append(command).append('\n');
        if (!isAllowedCommand(command)) {
            out.append("ERR forbidden-command\n");
            return new Result(false, out.toString());
        }
        if (socketPath == null || socketPath.isEmpty()) {
            out.append("ERR missing-socket\n");
            return new Result(false, out.toString());
        }
        byte[] cmdBytes = command.getBytes(StandardCharsets.UTF_8);
        if (cmdBytes.length == 0 || cmdBytes.length >= MCONSOLE_MAX_DATA) {
            out.append("ERR invalid-command-length=").append(cmdBytes.length).append('\n');
            return new Result(false, out.toString());
        }
        File dir = clientDir != null ? clientDir : new File("/tmp");
        File clientSocket = new File(dir, "mconsole-probe." + android.os.Process.myPid()
                + "." + Thread.currentThread().getId() + "." + System.nanoTime() + ".sock");
        try { clientSocket.delete(); } catch (Exception ignored) {}

        LocalSocket socket = null;
        try {
            socket = new LocalSocket(LocalSocket.SOCKET_DGRAM);
            socket.bind(new LocalSocketAddress(clientSocket.getAbsolutePath(), LocalSocketAddress.Namespace.FILESYSTEM));
            socket.connect(new LocalSocketAddress(socketPath, LocalSocketAddress.Namespace.FILESYSTEM));
            socket.setSoTimeout(readTimeoutMs);

            byte[] req = new byte[REQUEST_SIZE];
            ByteBuffer bb = ByteBuffer.wrap(req).order(ByteOrder.LITTLE_ENDIAN);
            bb.putInt(MCONSOLE_MAGIC);
            bb.putInt(MCONSOLE_VERSION);
            bb.putInt(cmdBytes.length);
            bb.put(cmdBytes);
            OutputStream os = socket.getOutputStream();
            os.write(req);
            os.flush();
            out.append("META client_socket=").append(clientSocket.getAbsolutePath()).append('\n');
            out.append("META sent_bytes=").append(req.length).append('\n');

            InputStream is = socket.getInputStream();
            int packets = 0;
            boolean sawFinal = false;
            while (true) {
                long elapsed = System.currentTimeMillis() - start;
                if (elapsed > globalTimeoutMs) {
                    out.append("ERR global-timeout elapsed_ms=").append(elapsed)
                            .append(" packets=").append(packets).append('\n');
                    return new Result(false, out.toString());
                }
                byte[] rep = new byte[REPLY_SIZE];
                int n = is.read(rep);
                if (n < 0) {
                    out.append("ERR eof elapsed_ms=").append(System.currentTimeMillis() - start)
                            .append(" packets=").append(packets).append('\n');
                    return new Result(false, out.toString());
                }
                packets++;
                if (n < REPLY_HEADER_SIZE) {
                    out.append("ERR short-packet bytes=").append(n).append('\n');
                    return new Result(false, out.toString());
                }
                ByteBuffer rb = ByteBuffer.wrap(rep, 0, n).order(ByteOrder.LITTLE_ENDIAN);
                int err = rb.getInt(0);
                int more = rb.getInt(4);
                int len = rb.getInt(8);
                out.append("PKT n=").append(packets)
                        .append(" bytes=").append(n)
                        .append(" err=").append(err)
                        .append(" more=").append(more)
                        .append(" len=").append(len).append('\n');
                if (len < 0 || len > MCONSOLE_MAX_DATA) {
                    out.append("ERR invalid-reply-len=").append(len).append('\n');
                    return new Result(false, out.toString());
                }
                int payloadAvail = n - REPLY_HEADER_SIZE;
                if (len > payloadAvail) {
                    out.append("ERR reply-len-exceeds-datagram len=").append(len)
                            .append(" avail=").append(payloadAvail).append('\n');
                    return new Result(false, out.toString());
                }
                int textLen = len > 0 ? len - 1 : 0;
                if (textLen < 0) textLen = 0;
                String data = new String(rep, REPLY_HEADER_SIZE, Math.min(textLen, payloadAvail), StandardCharsets.UTF_8);
                out.append("DATA_BEGIN\n");
                out.append(data);
                out.append("\nDATA_END\n");
                if (err != 0) {
                    out.append("ERR reply-error err=").append(err).append('\n');
                    return new Result(false, out.toString());
                }
                if (more == 0) {
                    sawFinal = true;
                    break;
                }
                if (packets > MAX_PACKETS) {
                    out.append("ERR too-many-packets\n");
                    return new Result(false, out.toString());
                }
            }
            out.append("META ok=").append(sawFinal)
                    .append(" packets=").append(packets)
                    .append(" elapsed_ms=").append(System.currentTimeMillis() - start).append('\n');
            return new Result(sawFinal, out.toString());
        } catch (Exception e) {
            out.append("ERR exception=").append(e.getClass().getName())
                    .append(" msg=").append(String.valueOf(e.getMessage()))
                    .append(" elapsed_ms=").append(System.currentTimeMillis() - start).append('\n');
            return new Result(false, out.toString());
        } finally {
            if (socket != null) { try { socket.close(); } catch (Exception ignored) {} }
            try { clientSocket.delete(); } catch (Exception ignored) {}
        }
    }

    static List<SocketCandidate> listCandidates(File filesDir, long activeUmlPid) {
        File umlDir = new File(new File(filesDir, "uml-runtime"), ".uml");
        File[] dirs = umlDir.listFiles();
        List<SocketCandidate> out = new ArrayList<SocketCandidate>();
        if (dirs == null) return out;
        for (File d : dirs) {
            if (d == null || !d.isDirectory()) continue;
            File sock = new File(d, "mconsole");
            if (!sock.exists()) continue;
            String pidValue = readTrimmed(new File(d, "pid"));
            boolean pidMatches = false;
            if (activeUmlPid > 0 && pidValue != null) {
                try { pidMatches = Long.parseLong(pidValue.trim()) == activeUmlPid; } catch (Exception ignored) {}
            }
            out.add(new SocketCandidate(sock, d, sock.lastModified(), pidValue, pidMatches));
        }
        Collections.sort(out, new Comparator<SocketCandidate>() {
            @Override public int compare(SocketCandidate a, SocketCandidate b) {
                if (a.pidMatchesActive != b.pidMatchesActive) return a.pidMatchesActive ? -1 : 1;
                if (a.mtime != b.mtime) return a.mtime > b.mtime ? -1 : 1;
                return a.socket.getAbsolutePath().compareTo(b.socket.getAbsolutePath());
            }
        });
        return out;
    }

    static String readTrimmed(File f) {
        try {
            if (f == null || !f.isFile()) return null;
            byte[] b = java.nio.file.Files.readAllBytes(f.toPath());
            return new String(b, StandardCharsets.UTF_8).trim();
        } catch (Exception e) {
            return null;
        }
    }

    static String socketInfo(String socketPath) {
        if (socketPath == null) return "socket=null";
        File s = new File(socketPath);
        return "socket=" + socketPath
                + " exists=" + s.exists()
                + " canRead=" + s.canRead()
                + " canWrite=" + s.canWrite()
                + " len=" + s.length();
    }
}
