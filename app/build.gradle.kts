plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.nexivo.allinone"
    compileSdk = 35

    // GitHub Actions sets these. Every build gets a higher number, so Android treats
    // each new APK as an upgrade of the one already installed.
    val runNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
    val repo = System.getenv("GITHUB_REPOSITORY") ?: ""

    defaultConfig {
        applicationId = "com.nexivo.allinone"
        minSdk = 24
        targetSdk = 35
        versionCode = runNumber
        versionName = "0.4.$runNumber"
        buildConfigField("String", "UPDATE_REPO", "\"$repo\"")
    }

    // One fixed key for TEST builds, so a new APK can be installed over the old one.
    // This is NOT your Play Store key. Keep that one secret and out of GitHub.
    signingConfigs {
        create("shared") {
            storeFile = file("allinone-test.keystore")
            storePassword = "android"
            keyAlias = "allinone"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("shared")
            // Test builds can check GitHub for a newer APK. Play Store builds never do.
            buildConfigField("boolean", "UPDATE_CHECK", "true")
        }
        release {
            isMinifyEnabled = false
            buildConfigField("boolean", "UPDATE_CHECK", "false")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    packaging {
        resources { excludes += setOf("META-INF/versions/**", "META-INF/DEPENDENCIES") }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("com.google.mlkit:text-recognition-devanagari:16.0.1")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
}
