import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.ezscan.app"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.ezscan.app"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        // Only the phone's processor type, so OpenCV doesn't bloat the app.
        ndk { abiFilters += "arm64-v8a" }
    }

    // The release signing key lives outside the project (D:\Android\keys), never in the code.
    val keyProps = Properties().apply {
        val f = file("D:/Android/keys/ezscan.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    signingConfigs {
        if (keyProps.isNotEmpty()) create("release") {
            storeFile = file(keyProps.getProperty("storeFile"))
            storePassword = keyProps.getProperty("storePassword")
            keyAlias = keyProps.getProperty("keyAlias")
            keyPassword = keyProps.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
            // Only for the one-time move from the test build: lets the saved documents be
            // copied back in. Normal release builds leave this off.
            isDebuggable = providers.gradleProperty("migrationBuild").isPresent
        }
    }

    // Android's extra code check before a release needs a large separate download, so it is
    // off. Turn it back on to have problems reported while building.
    lint {
        checkReleaseBuilds = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")

    // Camera preview, frames for page detection, and photo capture.
    implementation("androidx.camera:camera-camera2:1.7.0")
    implementation("androidx.camera:camera-lifecycle:1.7.0")

    // Finding the page's edges and straightening it.
    implementation("org.opencv:opencv:4.14.0")
}
