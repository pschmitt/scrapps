// scrapps: a code-only APK that never gets installed. The app pushes it to the remote device
// and runs it with app_process next to the scrcpy server, whose FakeContext gives it a
// PackageManager. See README.md.
plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "dev.pschmitt.scrapps.helper"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.pschmitt.scrapps.helper"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
