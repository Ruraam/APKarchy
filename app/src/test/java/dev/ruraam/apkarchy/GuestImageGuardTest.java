package dev.ruraam.apkarchy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import org.junit.Test;

public class GuestImageGuardTest {
    private static final String INSTALLED_RELEASE =
            "349f4a4922186f76d9a43bdbbeba44c6bde0ec46e35be5ddb5a76c28617f4937";
    private static final String ROLLBACK_APK_PINNED_RELEASE =
            "349f4a4922186f76d9a43bdbbeba44c6bde0ec46e35be5ddb5a76c28617f4937";
    private static final String DIFFERENT_RELEASE =
            "5d44877818af759de49d6c0b9a886abc132e623c98017da8d4a8fca9e545f0a7";

    @Test
    public void existingInstalledRelease_allowsReuseWithoutReplacement() {
        // APK ships no guest image (V0/build-guest exempted); existing installed rootfs is reused.
        GuestImageGuard.requireInstalledReleaseMatches(ROLLBACK_APK_PINNED_RELEASE, INSTALLED_RELEASE);
    }

    @Test
    public void differentRelease_refusesDestructiveReplacement() {
        IllegalStateException err = assertThrows(IllegalStateException.class,
                () -> GuestImageGuard.requireInstalledReleaseMatches(DIFFERENT_RELEASE, INSTALLED_RELEASE));
        assertEquals("A different Arch guest release is already installed; refusing destructive replacement",
                err.getMessage());
    }

    @Test
    public void unknownInstalledRelease_refusesDestructiveReplacement() {
        assertThrows(IllegalStateException.class,
                () -> GuestImageGuard.requireInstalledReleaseMatches(ROLLBACK_APK_PINNED_RELEASE, null));
    }
}
