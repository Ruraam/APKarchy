package dev.ruraam.apkarchy;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.junit.Assert.*;

public final class UmlOutputDrainerTest {
    @Test
    public void drainsMergedStderrAfterProcessHasAlreadyExited() throws Exception {
        Process process = new ProcessBuilder("sh", "-c",
                "printf 'M1_INIT stage=main-enter\\nM1_SIGSYS signal=31 si_syscall=222\\n' >&2; exit 159")
                .redirectErrorStream(true)
                .start();

        assertEquals(159, process.waitFor());

        File log = Files.createTempFile("apkarchy-uml-exited-", ".log").toFile();
        StringBuilder terminal = new StringBuilder();
        long bytes = UmlOutputDrainer.drain(process.getInputStream(), log, terminal::append);
        String captured = new String(Files.readAllBytes(log.toPath()), StandardCharsets.UTF_8);

        assertTrue(bytes > 0);
        assertTrue(captured.contains("M1_INIT stage=main-enter"));
        assertTrue(captured.contains("M1_SIGSYS signal=31 si_syscall=222"));
        assertEquals(captured, terminal.toString());
    }
}
