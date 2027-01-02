package dev.ruraam.apkarchy;

final class GuestImageGuard {
    private GuestImageGuard() {}

    static void requireInstalledReleaseMatches(String expectedDigest, String installedDigest) {
        if (expectedDigest == null || !expectedDigest.equals(installedDigest)) {
            throw new IllegalStateException(
                    "A different Arch guest release is already installed; refusing destructive replacement");
        }
    }
}
