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
    static final int DEFAULT_MEMORY_MIB = 2048;
    static final int DEFAULT_CPUS = 4;
    static final String KERNEL_K5 = "K5";
    static final String KERNEL_M1 = "M1-PHYSMEM";
    static final String KERNEL_V0_HOSTLINK = "V0-HOSTLINK";
    static final String KERNEL_V1_VENUS = "V1-VENUS-HOSTLINK";
    static final String DEBAI_WL_VIRTIO_ID = "3736735745";

    static final class Config {
        final File nativeDir;
        final File runtimeDir;
        final File rootfs;
        final int memoryMib;
        final int cpus;
        final boolean seccomp;
        final String init;
        final File logFile;
        final String kernelVariant;
        final String vhostUserSocket;
        final List<String> initArgs;
        final List<String> extraKernelArgs;
        final String hostlinkDir; // V0 spike only; null for K5/M1

        Config(File nativeDir, File runtimeDir, File rootfs, int memoryMib, int cpus,
               boolean seccomp, String init, File logFile, String kernelVariant,
               String vhostUserSocket) {
            this(nativeDir, runtimeDir, rootfs, memoryMib, cpus, seccomp, init,
                    logFile, kernelVariant, vhostUserSocket, Collections.emptyList(),
                    Collections.emptyList(), null);
        }

        Config(File nativeDir, File runtimeDir, File rootfs, int memoryMib, int cpus,
               boolean seccomp, String init, File logFile, String kernelVariant,
               String vhostUserSocket, List<String> initArgs) {
            this(nativeDir, runtimeDir, rootfs, memoryMib, cpus, seccomp, init,
                    logFile, kernelVariant, vhostUserSocket, initArgs, Collections.emptyList(), null);
        }

        Config(File nativeDir, File runtimeDir, File rootfs, int memoryMib, int cpus,
               boolean seccomp, String init, File logFile, String kernelVariant,
               String vhostUserSocket, List<String> initArgs, List<String> extraKernelArgs) {
            this(nativeDir, runtimeDir, rootfs, memoryMib, cpus, seccomp, init,
                    logFile, kernelVariant, vhostUserSocket, initArgs, extraKernelArgs, null);
        }

        Config(File nativeDir, File runtimeDir, File rootfs, int memoryMib, int cpus,
               boolean seccomp, String init, File logFile, String kernelVariant,
               String vhostUserSocket, List<String> initArgs, List<String> extraKernelArgs,
               String hostlinkDir) {
            this.nativeDir = nativeDir;
            this.runtimeDir = runtimeDir;
            this.rootfs = rootfs;
            this.memoryMib = memoryMib;
            this.cpus = cpus;
            this.seccomp = seccomp;
            this.init = init;
            this.logFile = logFile;
            this.kernelVariant = kernelVariant == null ? KERNEL_K5 : kernelVariant;
            this.vhostUserSocket = vhostUserSocket;
            this.initArgs = immutableArgs(initArgs, "guest init");
            this.extraKernelArgs = immutableArgs(extraKernelArgs, "kernel");
            this.hostlinkDir = hostlinkDir;
        }

        private static List<String> immutableArgs(List<String> args, String kind) {
            if (args == null || args.isEmpty()) return Collections.emptyList();
            List<String> copy = new ArrayList<>(args);
            for (String arg : copy) {
                if (arg == null || arg.indexOf(0) >= 0 || arg.indexOf('\n') >= 0 || arg.indexOf('\r') >= 0) {
                    throw new IllegalArgumentException("Invalid " + kind + " argument");
                }
            }
            return Collections.unmodifiableList(copy);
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

        boolean isK5 = KERNEL_K5.equals(config.kernelVariant);
        boolean isM1 = KERNEL_M1.equals(config.kernelVariant);
        boolean isHostlink = KERNEL_V0_HOSTLINK.equals(config.kernelVariant) || KERNEL_V1_VENUS.equals(config.kernelVariant);
        boolean isV0 = isHostlink;
        if (!isK5 && !isM1 && !isHostlink) {
            throw new IllegalArgumentException("Unsupported UML kernel variant: " + config.kernelVariant);
        }
        if (isM1 && config.vhostUserSocket == null) {
            throw new IllegalArgumentException("M1 requires the DebAI vhost-user backend");
        }
        if ((isK5 || isM1 || isV0) && config.vhostUserSocket != null
                && (!new File(config.vhostUserSocket).isAbsolute()
                || config.vhostUserSocket.indexOf('\n') >= 0
                || config.vhostUserSocket.indexOf(' ') >= 0)) {
            throw new IllegalArgumentException("vhost-user socket path must be absolute and contain no whitespace");
        }
        String kernelName = isM1 ? "libuml-m1-physmem.so" : (isV0 ? "libuml-v0-hostlink.so" : "libuml-k5.so");
        String stubName = isM1 ? "libumlstub-m1-physmem.so" : (isV0 ? "libumlstub-v0-hostlink.so" : "libumlstub-k5.so");
        File kernel = new File(config.nativeDir, kernelName);
        File stub = new File(config.nativeDir, stubName);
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
        command.add("con1=fd:0,fd:1");
        // Console 1 uses the Process stdin/stdout pipes. Do not allocate a host PTY.
        command.add("hostfs=" + hostfs.getAbsolutePath());
        if ((KERNEL_K5.equals(config.kernelVariant) || KERNEL_M1.equals(config.kernelVariant) || KERNEL_V0_HOSTLINK.equals(config.kernelVariant) || KERNEL_V1_VENUS.equals(config.kernelVariant)) && config.vhostUserSocket != null) {
            // The DebAI agent control path is a dedicated VirtIO protocol, not a UML console.
            // A null socket intentionally boots K5 without the optional device (offline maintenance).
            command.add("virtio_uml.device=" + config.vhostUserSocket + ":" + DEBAI_WL_VIRTIO_ID);
        }
        if ((KERNEL_V0_HOSTLINK.equals(config.kernelVariant) || KERNEL_V1_VENUS.equals(config.kernelVariant)) && config.hostlinkDir != null) {
            if (!new File(config.hostlinkDir).isAbsolute() || config.hostlinkDir.indexOf('\n') >= 0
                    || config.hostlinkDir.indexOf(' ') >= 0) {
                throw new IllegalArgumentException("V0 hostlink dir must be absolute and contain no whitespace");
            }
            command.add("hostlink=" + config.hostlinkDir);
        }
        if (config.cpus > 1) {
            command.add("ncpus=" + config.cpus);
        }
        // DebAI-Launcher reference for the pinned UML ARM64 kernel enables
        // seccomp userspace with the kernel cmdline "seccomp=on". We request it
        // explicitly and never silently fall back to ptrace.
        if (config.seccomp) {
            command.add("seccomp=on");
        }
        // Kernel parameters consumed by systemd generators must precede "--".
        command.addAll(config.extraKernelArgs);
        // Linux passes arguments after "--" to init. Kernel options above this
        // separator are parsed by the kernel/systemd, not by /init.
        if (!config.initArgs.isEmpty()) {
            command.add("--");
            command.addAll(config.initArgs);
        }

        ProcessBuilder builder = new ProcessBuilder(command);
        builder.directory(config.runtimeDir);
        builder.environment().clear();
        builder.environment().put("PATH", "/system/bin");
        builder.environment().put("TMPDIR", tmp.getAbsolutePath());
        builder.environment().put("HOME", config.runtimeDir.getAbsolutePath());
        builder.redirectErrorStream(true);
        // Keep UML stdout piped to the service: console1 is fd:0/fd:1.
        // UmlService mirrors this stream to the persistent log.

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
