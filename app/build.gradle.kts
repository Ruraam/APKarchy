plugins { id("com.android.application") }

val guestReleaseTag = providers.gradleProperty("guestReleaseTag").orElse("arch-rootfs-unconfigured").get()
val guestImageSha256 = providers.gradleProperty("guestImageSha256").orElse("0".repeat(64)).get()
require(guestReleaseTag.matches(Regex("arch-rootfs-[0-9]+"))) { "Invalid or missing guestReleaseTag" }
require(guestImageSha256.matches(Regex("[0-9a-fA-F]{64}"))) { "Invalid guestImageSha256" }

android {
    namespace = "dev.ruraam.apkarchy"
    compileSdk = 36
    defaultConfig {
        applicationId = "dev.ruraam.apkarchy"
        minSdk = 29
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        ndk { abiFilters += "arm64-v8a" }
    }
    packaging { jniLibs { useLegacyPackaging = true } }
    buildFeatures { buildConfig = true }
    defaultConfig {
        buildConfigField("String", "GUEST_RELEASE_TAG", "\"$guestReleaseTag\"")
        buildConfigField("String", "GUEST_IMAGE_SHA256", "\"$guestImageSha256\"")
        buildConfigField("String", "GUEST_IMAGE_URL", "\"https://github.com/Ruraam/APKarchy/releases/download/$guestReleaseTag/rootfs.btrfs.gz\"")
    }
}
