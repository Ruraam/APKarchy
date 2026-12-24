plugins {
    id("com.android.application")
}

android {
    namespace = "dev.ruraam.apkarchy"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.ruraam.apkarchy"
        minSdk = 29
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }

    buildFeatures {
        buildConfig = true
    }
}
