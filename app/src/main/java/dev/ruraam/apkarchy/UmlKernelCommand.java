package dev.ruraam.apkarchy;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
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
    static final int DEFAULT_MEMORY_MIB = 256;
    static final int DEFAULT_CPUS = 4;

    static final class Config {
        final File nativeDir;
        final File runtimeDir;
        final File rootfs;
        final int memoryMib;
        final int cpus;
        final boolean seccomp;
        final String init;
        final File logFile;

        Config(File nativeDir, File runtimeDir, File rootfs, int memoryMib, int cpus,
               boolean seccomp, String init, File logFile) {
            this.nativeDir = nativeDir;
            this.runtimeDir = runtimeDir;
            this.rootfs = rootfs;
            this.memoryMib = memoryMib;
            this.cpus = cpus;
            this.seccomp = seccomp;
            this.init = init;
            this.logFile = logFile;
        }
    }

    static final class Result {
        final ProcessBuilder builder;
        final List<String> command;
        final String requestedMode;
        final File tmpDir;
        final File hostfsDir;

        Result(ProcessBuilder builder, List<String> command, String requestedMode,
               File tmpDir, File hostfsDir) {
            this.builder = builder;
            this.command = Collections.unmodifiableList(new ArrayList<>(command));
            this.requestedMode = requestedMode;
            this.tmpDir = tmpDir;
            this.hostfsDir = hostfsDir;
        }
    }

    private UmlKernelCommand() {}

    static Result create(Config config) {
        if (config.memoryMib < 128 || config.memoryMib > 8192) {
            throw new IllegalArgumentException("Unsupported UML memory size: " + config.memoryMib);
        }
        if (config.cpus < 1 || config.cpus > 8) {
            throw new IllegalArgumentException("Unsupported UML CPU count: " + config.cpus);
        }
        if (config.init == null || !config.init.startsWith("/") || config.init.indexOf('\n') >= 0) {
            throw new IllegalArgumentException("Guest init must be an absolute path");
        }

        File kernel = new File(config.nativeDir, "libuml.so");
        File stub = new File(config.nativeDir, "libumlstub.so");
        requireExecutable(kernel, "UML kernel missing or not executable");
        requireExecutable(stub, "UML stub missing or not executable");
        if (!config.rootfs.isFile() || !config.rootfs.canRead()) {
            throw new IllegalStateException("UML root image missing or unreadable: " + config.rootfs);
        }

        File hostfs = new File(config.runtimeDir, "hostfs");
        File tmp = new File(config.runtimeDir, "tmp");
        makeDirectory(config.runtimeDir);
        makeDirectory(hostfs);
        makeDirectory(tmp);
        String[] hostEntries = hostfs.list();
        if (hostEntries == null) {
            throw new IllegalStateException("Cannot read UML hostfs directory: " + hostfs);
        }
        if (hostEntries.length != 0) {
            throw new IllegalStateException("UML hostfs directory must be empty: " + hostfs);
        }

        List<String> command = new ArrayList<>();
        command.add(kernel.getAbsolutePath());
        command.add("mem=" + config.memoryMib + "M");
        command.add("stub_exe=" + stub.getAbsolutePath());
        command.add("ubd0=" + config.rootfs.getAbsolutePath());
        command.add("root=/dev/ubda");
        command.add("rw");
        command.add("init=" + config.init);
        command.add("con=null");
        command.add("con0=fd:0,fd:1");
        // Attach UML console 1 (guest tty1/getty) to a host PTY for the Android guest console.
        command.add("con1=pts");
        command.add("hostfs=" + hostfs.getAbsolutePath());
        if (config.cpus > 1) {
            command.add("ncpus=" + config.cpus);
        }
        // DebAI-Launcher reference (same K3/zalexdev kernel family) enables
        // seccomp userspace with the kernel cmdline "seccomp=on". We request it
        // explicitly and never silently fall back to ptrace.
        if (config.seccomp) {
            command.add("seccomp=on");
        }

        ProcessBuilder builder = new ProcessBuilder(command);
        builder.directory(config.runtimeDir);
        builder.environment().clear();
        builder.environment().put("PATH", "/system/bin");
        builder.environment().put("TMPDIR", tmp.getAbsolutePath());
        builder.environment().put("HOME", config.runtimeDir.getAbsolutePath());
        builder.redirectErrorStream(true);
        if (config.logFile != null) {
            builder.redirectOutput(ProcessBuilder.Redirect.appendTo(config.logFile));
        }

        String requestedMode = config.seccomp ? "seccomp" : "ptrace";
        return new Result(builder, command, requestedMode, tmp, hostfs);
    }

    static void makeDirectory(File directory) {
        if (!directory.mkdirs() && !directory.isDirectory()) {
            throw new IllegalStateException("Cannot create UML runtime directory: " + directory);
        }
    }

    static void requireExecutable(File file, String message) {
        if (!file.isFile() || !file.canRead() || !file.canExecute()) {
            throw new IllegalStateException(message + ": " + file);
        }
    }
}
