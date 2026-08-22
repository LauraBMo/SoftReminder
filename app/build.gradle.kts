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
// informal builds; only a machine with the filled-in file produces something
// installable on top of a Play-App-Signing-enrolled listing.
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
        // release does not free it. 1 was consumed by a discarded draft (2026-08-21).
        versionCode = 2
        versionName = "1.0"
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
        // The real release key, enrolled in Play App Signing (ToPublish.org
        // §Phase 1). Only registered when keystore.properties actually has
        // both passwords filled in — see the loading comment above.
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
