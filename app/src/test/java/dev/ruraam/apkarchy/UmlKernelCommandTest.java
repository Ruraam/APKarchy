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
        if (UmlKernelCommand.KERNEL_K3.equals(variant)) {
            executable(nativeDir, "libuml.so");
            executable(nativeDir, "libumlstub.so");
        } else {
            executable(nativeDir, "libuml-k5.so");
            executable(nativeDir, "libumlstub-k5.so");
        }
        return new UmlKernelCommand.Config(nativeDir, runtimeDir, image, 512, 4,
                true, "/init", null, variant, socket);
    }

    @Test
    public void k3RemainsStableDefaultWithoutVirtioArgument() throws Exception {
        File root = Files.createTempDirectory("apkarchy-k3").toFile();
        UmlKernelCommand.Config config = config(root, UmlKernelCommand.KERNEL_K3, null);

        UmlKernelCommand.Result result = UmlKernelCommand.create(config);

        assertEquals(new File(config.nativeDir, "libuml.so").getAbsolutePath(), result.command.get(0));
        assertTrue(result.command.contains("con1=fd:0,fd:1"));
        assertFalse(result.command.contains("con1=pts"));
        assertEquals(ProcessBuilder.Redirect.PIPE, result.builder.redirectOutput());
        assertTrue(result.command.contains("stub_exe=" + new File(config.nativeDir, "libumlstub.so").getAbsolutePath()));
        assertFalse(result.command.stream().anyMatch(arg -> arg.startsWith("virtio_uml.device=")));
    }

    @Test
    public void k5SelectsSeparateBinariesAndAddsDebaiDeviceWithoutControlConsole() throws Exception {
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

    @Test(expected = IllegalArgumentException.class)
    public void k5RequiresAnAbsoluteVhostSocket() throws Exception {
        File root = Files.createTempDirectory("apkarchy-k5-invalid").toFile();
        UmlKernelCommand.create(config(root, UmlKernelCommand.KERNEL_K5, "relative.sock"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void k3RejectsDebaiVhostSocket() throws Exception {
        File root = Files.createTempDirectory("apkarchy-k3-invalid").toFile();
        UmlKernelCommand.create(config(root, UmlKernelCommand.KERNEL_K3, "/tmp/vhost.sock"));
    }
}
