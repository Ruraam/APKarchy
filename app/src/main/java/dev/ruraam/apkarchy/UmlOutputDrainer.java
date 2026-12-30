package dev.ruraam.apkarchy;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

/** Drains UML's merged stdout/stderr pipe through EOF, including after process exit. */
final class UmlOutputDrainer {
    private static final Object LOG_LOCK = new Object();

    private UmlOutputDrainer() {}

    static long drain(InputStream input, File log, Consumer<String> terminalSink) throws IOException {
        long totalBytes = 0;
        char[] chars = new char[4096];
        try (InputStreamReader reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
            int count;
            while ((count = reader.read(chars)) != -1) {
                if (count == 0) continue;
                String chunk = new String(chars, 0, count);
                byte[] encoded = chunk.getBytes(StandardCharsets.UTF_8);
                synchronized (LOG_LOCK) {
                    File parent = log.getParentFile();
                    if (parent != null && !parent.isDirectory() && !parent.mkdirs() && !parent.isDirectory()) {
                        throw new IOException("Cannot create UML log directory: " + parent);
                    }
                    try (FileOutputStream output = new FileOutputStream(log, true)) {
                        output.write(encoded);
                        output.flush();
                    }
                }
                totalBytes += encoded.length;
                terminalSink.accept(chunk);
            }
        }
        return totalBytes;
    }
}
