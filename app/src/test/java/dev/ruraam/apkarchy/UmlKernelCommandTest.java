package dev.ruraam.apkarchy;

import org.junit.Test;

import java.io.File;
import java.nio.file.Files;

import static org.junit.Assert.*;

public final class UmlKernelCommandTest {
    private static File executable(File dir, String name) throws Exception {
        File file = new File(dir, name);
        assertTrue(file.createNewFile());
        assertTrue(file.setExecutable(true));
        return file;
    }

    private static UmlKernelCommand.Config config(File root, String variant, String socket) throws Exception {
        File nativeDir = new File(root, "native");
        File runtimeDir = new File(root, "runtime");
        assertTrue(nativeDir.mkdirs());
        File image = new File(root, "guest.btrfs");
        assertTrue(image.createNewFile());
        executable(nativeDir, "libuml-k5.so");
        executable(nativeDir, "libumlstub-k5.so");
        return new UmlKernelCommand.Config(nativeDir, runtimeDir, image, 512, 4,
                true, "/init", null, variant, socket);
    }

    @Test
    public void nullVariantDefaultsToK5() throws Exception {
        File root = Files.createTempDirectory("apkarchy-k5-default").toFile();
        UmlKernelCommand.Config config = new UmlKernelCommand.Config(
                new File(root, "native"), new File(root, "runtime"),
                new File(root, "guest.btrfs"), 512, 4, true, "/init", null, null, null);
        assertEquals(UmlKernelCommand.KERNEL_K5, config.kernelVariant);
    }

    @Test
    public void k5SelectsOnlyK5BinariesAndAddsDebaiDeviceWithoutControlConsole() throws Exception {
        File root = Files.createTempDirectory("apkarchy-k5").toFile();
        String socket = new File(root, "vhost.sock").getAbsolutePath();
        UmlKernelCommand.Config config = config(root, UmlKernelCommand.KERNEL_K5, socket);

        UmlKernelCommand.Result result = UmlKernelCommand.create(config);

        assertEquals("3736735745", UmlKernelCommand.DEBAI_WL_VIRTIO_ID);
        assertEquals(new File(config.nativeDir, "libuml-k5.so").getAbsolutePath(), result.command.get(0));
        assertTrue(result.command.contains("stub_exe=" + new File(config.nativeDir, "libumlstub-k5.so").getAbsolutePath()));
        assertTrue(result.command.contains("virtio_uml.device=" + socket + ":" + UmlKernelCommand.DEBAI_WL_VIRTIO_ID));
        assertTrue(result.command.contains("con1=fd:0,fd:1"));
        assertFalse(result.command.contains("con1=pts"));
        assertEquals(ProcessBuilder.Redirect.PIPE, result.builder.redirectOutput());
        assertFalse(result.command.contains("con2=pts"));
    }

    @Test
    public void k5SupportsOfflineMaintenanceWithoutDebaiDevice() throws Exception {
        File root = Files.createTempDirectory("apkarchy-k5-maintenance").toFile();
        UmlKernelCommand.Config config = config(root, UmlKernelCommand.KERNEL_K5, null);

        UmlKernelCommand.Result result = UmlKernelCommand.create(config);

        assertEquals(new File(config.nativeDir, "libuml-k5.so").getAbsolutePath(), result.command.get(0));
        assertTrue(result.command.contains("seccomp=on"));
        assertFalse(result.command.stream().anyMatch(arg -> arg.startsWith("virtio_uml.device=")));
    }

    @Test
    public void systemdRunUsesNormalSystemdBootAndKernelArgsBeforeSeparator() throws Exception {
        File root = Files.createTempDirectory("apkarchy-systemd-run").toFile();
        UmlKernelCommand.Config base = config(root, UmlKernelCommand.KERNEL_K5, null);
        UmlKernelCommand.Config withRun = new UmlKernelCommand.Config(
                base.nativeDir, base.runtimeDir, base.rootfs, 512, 4, true, "/init", null,
                UmlKernelCommand.KERNEL_K5, null, java.util.Collections.emptyList(),
                java.util.Arrays.asList(
                        "systemd.mask=apkarchy-debai-agent.service",
                        "systemd.unit=kernel-command-line.target",
"systemd.run=\"/bin/sh -c 'mkdir -p /mnt/apkarchy-hostfs && /usr/bin/mount -t hostfs hostfs /mnt/apkarchy-hostfs && exec /bin/sh /mnt/apkarchy-hostfs/apkarchy-maintenance.sh'\"",
                        "systemd.run_success_action=poweroff",
                        "systemd.run_failure_action=poweroff"));
        UmlKernelCommand.Result result = UmlKernelCommand.create(withRun);
        assertTrue(result.command.contains("init=/init"));
        assertTrue(result.command.contains("mem=512M"));
        assertTrue(result.command.contains("ncpus=4"));
        assertTrue(result.command.contains("seccomp=on"));
        assertTrue(result.command.contains("systemd.mask=apkarchy-debai-agent.service"));
        assertTrue(result.command.contains("systemd.unit=kernel-command-line.target"));
        assertTrue(result.command.contains("systemd.run_success_action=poweroff"));
        assertTrue(result.command.contains("systemd.run_failure_action=poweroff"));
        assertTrue(result.command.stream().anyMatch(arg -> arg.contains("mount -t hostfs hostfs /mnt/apkarchy-hostfs")));
        assertFalse(result.command.contains("--"));
        assertFalse(result.command.stream().anyMatch(arg -> arg.startsWith("init=/bin/sh")));
        assertFalse(result.command.stream().anyMatch(arg -> arg.contains("con1=pts")));
    }

    @Test
    public void defaultEnvironmentOmitsPhysmemOverrideAndPreservesBaseVariables() throws Exception {
        File root = Files.createTempDirectory("apkarchy-physmem-default").toFile();
        UmlKernelCommand.Config config = config(root, UmlKernelCommand.KERNEL_K5, null);

        UmlKernelCommand.Result result = UmlKernelCommand.create(config);

        java.util.Map<String, String> environment = result.builder.environment();
        assertEquals(3, environment.size());
        assertFalse(environment.containsKey("UML_PHYSMEM_FILE"));
        assertEquals("/system/bin", environment.get("PATH"));
        assertEquals(result.tmpDir.getAbsolutePath(), environment.get("TMPDIR"));
        assertEquals(config.runtimeDir.getAbsolutePath(), environment.get("HOME"));
    }

    @Test
    public void tempfileOverrideSetsPhysmemVariableAndPreservesBaseVariables() throws Exception {
        File root = Files.createTempDirectory("apkarchy-physmem-tempfile").toFile();
        UmlKernelCommand.Config base = config(root, UmlKernelCommand.KERNEL_K5, null);
        UmlKernelCommand.Config config = new UmlKernelCommand.Config(
                base.nativeDir, base.runtimeDir, base.rootfs, base.memoryMib, base.cpus,
                base.seccomp, base.init, base.logFile, base.kernelVariant, base.vhostUserSocket,
                java.util.Collections.emptyList(), java.util.Collections.emptyList(), true);

        UmlKernelCommand.Result result = UmlKernelCommand.create(config);

        java.util.Map<String, String> environment = result.builder.environment();
        assertEquals(4, environment.size());
        assertEquals("1", environment.get("UML_PHYSMEM_FILE"));
        assertEquals("/system/bin", environment.get("PATH"));
        assertEquals(result.tmpDir.getAbsolutePath(), environment.get("TMPDIR"));
        assertEquals(config.runtimeDir.getAbsolutePath(), environment.get("HOME"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void k5RequiresAnAbsoluteVhostSocket() throws Exception {
        File root = Files.createTempDirectory("apkarchy-k5-invalid").toFile();
        UmlKernelCommand.create(config(root, UmlKernelCommand.KERNEL_K5, "relative.sock"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsUnknownKernelVariant() throws Exception {
        File root = Files.createTempDirectory("apkarchy-unknown-kernel").toFile();
        UmlKernelCommand.create(config(root, "legacy-removed", null));
    }
}
