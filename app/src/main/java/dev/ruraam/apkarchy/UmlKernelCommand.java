package dev.ruraam.apkarchy;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Builds the Android/Bionic UML process command.
 *
 * The argument and environment contract follows the MIT-licensed
 * DebAI-Launcher UML integration at:
 * https://github.com/Ruraam/DebAI-Launcher/tree/feat/linux-runtime-experimental
 *
 * Keep this host-side launcher separate from guest distribution setup:
 * Debian, Arch Linux ARM and Omarchy must not change the UML invocation.
 */
final class UmlKernelCommand {
    private UmlKernelCommand() {}

    static ProcessBuilder create(
            File nativeDir,
            File runtimeDir,
            File rootfs,
            int memoryMib,
            String init
    ) {
        if (memoryMib < 128 || memoryMib > 8192) {
            throw new IllegalArgumentException("Unsupported UML memory size: " + memoryMib);
        }
        if (init == null || !init.startsWith("/") || init.indexOf('\n') >= 0) {
            throw new IllegalArgumentException("Guest init must be an absolute path");
        }

        File kernel = new File(nativeDir, "libuml.so");
        File stub = new File(nativeDir, "libumlstub.so");
        requireExecutable(kernel, "UML kernel missing or not executable");
        requireExecutable(stub, "UML stub missing or not executable");
        if (!rootfs.isFile() || !rootfs.canRead()) {
            throw new IllegalStateException("UML root image missing or unreadable: " + rootfs);
        }

        File hostfs = new File(runtimeDir, "hostfs");
        File tmp = new File(runtimeDir, "tmp");
        makeDirectory(runtimeDir);
        makeDirectory(hostfs);
        makeDirectory(tmp);
        String[] hostEntries = hostfs.list();
        if (hostEntries == null || hostEntries.length != 0) {
            throw new IllegalStateException("UML hostfs directory must be empty");
        }

        List<String> command = new ArrayList<>();
        command.add(kernel.getAbsolutePath());
        command.add("mem=" + memoryMib + "M");
        command.add("stub_exe=" + stub.getAbsolutePath());
        command.add("ubd0=" + rootfs.getAbsolutePath());
        command.add("root=/dev/ubda");
        command.add("rw");
        command.add("init=" + init);
        command.add("con=null");
        command.add("con0=fd:0,fd:1");
        command.add("hostfs=" + hostfs.getAbsolutePath());

        ProcessBuilder builder = new ProcessBuilder(command);
        builder.environment().clear();
        builder.environment().put("PATH", "/system/bin");
        builder.environment().put("TMPDIR", tmp.getAbsolutePath());
        builder.environment().put("HOME", runtimeDir.getAbsolutePath());
        return builder.redirectErrorStream(true);
    }

    private static void makeDirectory(File directory) {
        if (!directory.mkdirs() && !directory.isDirectory()) {
            throw new IllegalStateException("Cannot create UML runtime directory: " + directory);
        }
    }

    private static void requireExecutable(File file, String message) {
        if (!file.isFile() || !file.canRead() || !file.canExecute()) {
            throw new IllegalStateException(message + ": " + file);
        }
    }
}
