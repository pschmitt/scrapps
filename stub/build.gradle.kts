// scrapps: the template of the tiny launcher APKs that put remote apps in the app drawer. The
// app patches its manifest (package, label, target) and icon per remote app on the phone, signs
// it with its own key and installs it. See README.md.
plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "dev.pschmitt.scrapps.stub"
    compileSdk = 36

    defaultConfig {
        // Replaced per remote app; see app/src/scrapps/java/dev/pschmitt/scrapps/StubApk.kt.
        applicationId = "dev.pschmitt.scrapps.stubtemplate"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
