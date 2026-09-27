import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Release signing reads from a local, gitignored keystore.properties (see
// keystore.properties.example) so the real store/key passwords never land in
// git or in this build file. Absent, or with either password left blank
// (the state right after copying the example), release builds fall back to
// the debug key — same as before this file existed — so a plain
// `./gradlew assembleRelease` on a machine without the file still works for
// informal builds. A machine WITH the filled-in file signs with the real
// release key, which is Play's UPLOAD key - so the result is NOT installable
// over a Play install. See the release-key note below.
val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { load(it) }
    }
}
val hasReleaseSigning = keystoreProperties.getProperty("storePassword", "").isNotBlank() &&
    keystoreProperties.getProperty("keyPassword", "").isNotBlank()

android {
    namespace = "com.softreminders"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.softreminders"
        minSdk = 26
        targetSdk = 36
        // versionCode must increase on every build Play accepts, and Play reserves
        // a code permanently once an AAB carrying it is uploaded - discarding the
        // release does not free it. 1 was consumed by a discarded draft
        // (2026-08-21), 2 by the bundle the closed test is running (08-22), and 3
        // by the 1.1 bundle uploaded 2026-09-27 (inactive, never rolled out - it
        // predates the exact-alarm "Not now" fix, so it is superseded).
        versionCode = 4
        versionName = "1.1"
    }

    signingConfigs {
        // Signed with the standard Android debug keystore so a release build is
        // installable for informal sharing (friends/family sideload). NOT
        // suitable for Play Store distribution — that needs a real release key.
        getByName("debug") {
            storeFile = file(System.getProperty("user.home") + "/.android/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        // The real release key, which Play treats as the UPLOAD key: Play App
        // Signing holds a Google-generated app signing key (verified 2026-09-20
        // off an APK downloaded from the Console), so an APK built here cannot be
        // installed over a Play install. For a shareable artifact use Play's own
        // signed APK - see the cut-release-build skill. Only registered when
        // keystore.properties has both passwords filled in — see the loading
        // comment above.
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (hasReleaseSigning) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    buildFeatures {
        compose = true
    }
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    debugImplementation(libs.androidx.ui.tooling)
    testImplementation(libs.junit)
    // Real org.json for pure-JVM tests — android.jar only provides "Stub!" versions.
    testImplementation(libs.org.json)
}
