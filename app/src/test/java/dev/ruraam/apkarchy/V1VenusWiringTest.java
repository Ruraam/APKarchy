package dev.ruraam.apkarchy;

import org.junit.Test;
import java.io.File;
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
        File nativeDir = new File("/tmp/native");
        File runtime = new File("/tmp/runtime");
        File rootfs = new File("/tmp/rootfs.img");
        File log = new File("/tmp/uml.log");
        UmlKernelCommand.Result r = UmlKernelCommand.create(new UmlKernelCommand.Config(
                nativeDir, runtime, rootfs, 512, 4, true, "/init", log,
                UmlKernelCommand.KERNEL_V1_VENUS,
                "/tmp/runtime/vhost.sock",
                Collections.emptyList(),
                Collections.emptyList(),
                "/data/data/dev.ruraam.apkarchy/files/uml-runtime/v0-hostlink"));
        // Must use hostlink kernel (same as V0), not K5.
        assertTrue(r.command.toString().contains("libuml-v0-hostlink.so"));
        assertFalse(r.command.toString().contains("libuml-k5.so"));
        // Must include hostlink= arg.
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
