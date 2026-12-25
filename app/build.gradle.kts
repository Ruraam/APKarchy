plugins { id("com.android.application") }

// The guest image is a runtime download, never a build input.
// Pin an immutable release and its compressed-asset digest in the APK.
val guestReleaseTag = providers.gradleProperty("GUEST_RELEASE_TAG").getOrElse("arch-rootfs-51654181280")
val guestImageSha256 = providers.gradleProperty("GUEST_IMAGE_SHA256").getOrElse("5d44877818af759de49d6c0b9a886abc132e623c98017da8d4a8fca9e545f0a7")

require(guestReleaseTag.matches(Regex("arch-rootfs-[0-9]+"))) { "Invalid guestReleaseTag" }
require(guestImageSha256.matches(Regex("[0-9a-fA-F]{64}"))) { "Invalid guestImageSha256" }

android {
    namespace = "dev.ruraam.apkarchy"
    compileSdk = 36
    ndkVersion = "27.2.12479018"
    defaultConfig {
        applicationId = "dev.ruraam.apkarchy"
        minSdk = 29
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        ndk { abiFilters += "arm64-v8a" }
        buildConfigField("String", "GUEST_RELEASE_TAG", "\"$guestReleaseTag\"")
        buildConfigField("String", "GUEST_IMAGE_SHA256", "\"$guestImageSha256\"")
        buildConfigField("String", "GUEST_IMAGE_URL", "\"https://github.com/Ruraam/APKarchy/releases/download/$guestReleaseTag/manifest.json\"")
    }
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }
    packaging { jniLibs { useLegacyPackaging = true } }
    buildFeatures { buildConfig = true }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
