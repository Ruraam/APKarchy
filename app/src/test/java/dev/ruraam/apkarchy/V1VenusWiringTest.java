package dev.ruraam.apkarchy;

import org.junit.Test;
import java.io.File;
import java.nio.file.Files;
import java.util.Collections;
import static org.junit.Assert.*;

public class V1VenusWiringTest {
    @Test
    public void v1ActionResolvesToV1NotK5() {
        assertEquals(UmlKernelCommand.KERNEL_V1_VENUS,
                UmlService.resolveKernelVariant(UmlKernelCommand.KERNEL_V1_VENUS));
        assertNotEquals(UmlKernelCommand.KERNEL_K5,
                UmlService.resolveKernelVariant(UmlKernelCommand.KERNEL_V1_VENUS));
    }

    @Test
    public void v0AndM1StillResolve() {
        assertEquals(UmlKernelCommand.KERNEL_V0_HOSTLINK,
                UmlService.resolveKernelVariant(UmlKernelCommand.KERNEL_V0_HOSTLINK));
        assertEquals(UmlKernelCommand.KERNEL_M1,
                UmlService.resolveKernelVariant(UmlKernelCommand.KERNEL_M1));
        assertEquals(UmlKernelCommand.KERNEL_K5,
                UmlService.resolveKernelVariant(null));
    }

    @Test
    public void v1KernelCommandUsesHostlinkKernelAndArg() throws Exception {
        File tmp = Files.createTempDirectory("v1wiring").toFile();
        File nativeDir = new File(tmp, "native"); nativeDir.mkdirs();
        File runtime = new File(tmp, "runtime"); runtime.mkdirs();
        File rootfs = new File(tmp, "rootfs.img"); Files.write(rootfs.toPath(), new byte[]{1});
        File log = new File(tmp, "uml.log");
        File kernel = new File(nativeDir, "libuml-v0-hostlink.so");
        File stub = new File(nativeDir, "libumlstub-v0-hostlink.so");
        Files.write(kernel.toPath(), new byte[]{1}); kernel.setExecutable(true);
        Files.write(stub.toPath(), new byte[]{1}); stub.setExecutable(true);

        UmlKernelCommand.Result r = UmlKernelCommand.create(new UmlKernelCommand.Config(
                nativeDir, runtime, rootfs, 512, 4, true, "/init", log,
                UmlKernelCommand.KERNEL_V1_VENUS,
                new File(runtime, "vhost.sock").getAbsolutePath(),
                Collections.emptyList(),
                Collections.emptyList(),
                new File(runtime, "v0-hostlink").getAbsolutePath()));
        // Must use hostlink kernel (same as V0), not K5.
        String cmd = r.command.toString();
        assertTrue(cmd.contains("libuml-v0-hostlink.so"));
        assertFalse(cmd.contains("libuml-k5.so"));
        // Must include hostlink= and virtio_uml.device args.
        boolean hasHostlink = false;
        boolean hasVhost = false;
        for (String a : r.command) {
            if (a.startsWith("hostlink=") && a.contains("v0-hostlink")) hasHostlink = true;
            if (a.startsWith("virtio_uml.device=") && a.contains("vhost.sock")) hasVhost = true;
        }
        assertTrue("missing hostlink= arg: " + r.command, hasHostlink);
        assertTrue("missing virtio_uml.device arg: " + r.command, hasVhost);
    }
}
