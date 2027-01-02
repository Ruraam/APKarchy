plugins { id("com.android.application") }
require(listOf("APKARCHY_KEYSTORE_PATH", "APKARCHY_KEYSTORE_PASSWORD", "APKARCHY_KEY_ALIAS", "APKARCHY_KEY_PASSWORD").all { !System.getenv(it).isNullOrBlank() }) { "Permanent APK signing secrets are required." }

// The guest image is a runtime download, never a build input.
// Pin an immutable release and its compressed-asset digest in the APK.
val guestReleaseTag = providers.gradleProperty("GUEST_RELEASE_TAG").getOrElse("arch-rootfs-51869548063")
val guestImageSha256 = providers.gradleProperty("GUEST_IMAGE_SHA256").getOrElse("349f4a4922186f76d9a43bdbbeba44c6bde0ec46e35be5ddb5a76c28617f4937")

require(guestReleaseTag.matches(Regex("arch-rootfs-[0-9]+"))) { "Invalid guestReleaseTag" }
require(guestImageSha256.matches(Regex("[0-9a-fA-F]{64}"))) { "Invalid guestImageSha256" }

android {
    namespace = "dev.ruraam.apkarchy"
    compileSdk = 36
    ndkVersion = "27.2.12479018"
    signingConfigs { create("apkarchyRelease") { storeFile = file(System.getenv("APKARCHY_KEYSTORE_PATH")!!); storePassword = System.getenv("APKARCHY_KEYSTORE_PASSWORD"); keyAlias = System.getenv("APKARCHY_KEY_ALIAS"); keyPassword = System.getenv("APKARCHY_KEY_PASSWORD") } }
    defaultConfig {
        applicationId = "dev.ruraam.apkarchy"
        minSdk = 29
        targetSdk = 35
        versionCode = 34
        versionName = "0.1.11"
        ndk { abiFilters += "arm64-v8a" }
        buildConfigField("String", "GUEST_RELEASE_TAG", "\"$guestReleaseTag\"")
        buildConfigField("String", "GUEST_IMAGE_SHA256", "\"$guestImageSha256\"")
        buildConfigField("String", "GUEST_IMAGE_URL", "\"https://github.com/Ruraam/APKarchy/releases/download/$guestReleaseTag/manifest.json\"")
    }
    buildTypes { getByName("debug") { signingConfig = signingConfigs.getByName("apkarchyRelease") }; getByName("release") { signingConfig = signingConfigs.getByName("apkarchyRelease"); isMinifyEnabled = false } }
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }
    packaging { jniLibs { useLegacyPackaging = true } }
    buildFeatures { buildConfig = true }
}


// Keep JVM test diagnostics visible in GitHub Actions, including stderr emitted
// immediately before an assertion failure.
tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    testLogging {
        events("failed", "standardOut", "standardError")
        showStandardStreams = true
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
