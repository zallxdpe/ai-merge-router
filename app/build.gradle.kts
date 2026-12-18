plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "id.gantar.aimergerouter"
    compileSdk = 34

    defaultConfig {
        applicationId = "id.gantar.aimergerouter"
        // minSdk 24 keeps the app usable on old devices / Android Go (Samsung SM-A025F and friends).
        minSdk = 24
        targetSdk = 34
        versionCode = 3
        versionName = "1.1.1"
        resourceConfigurations += listOf("in", "en")

        // The app ships no native code (OkHttp + Compose are pure Java/Kotlin), so one universal
        // APK already runs on both ABIs. These filters keep any future native dep inside armv7a/arm64.
        ndk {
            abiFilters += listOf("armeabi-v7a", "arm64-v8a")
        }
    }

    signingConfigs {
        create("release") {
            // Throwaway demo key, committed on purpose so rebuilds stay upgrade-compatible.
            // Replace it if you ever publish on Play.
            storeFile = file("../keystore/release.keystore")
            storePassword = "aimerge2026"
            keyAlias = "aimerge"
            keyPassword = "aimerge2026"
        }
    }

    buildTypes {
        getByName("debug") {
            isMinifyEnabled = false
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "META-INF/*.kotlin_module")
    }
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
    lint {
        abortOnError = false
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("io.coil-kt:coil-compose:2.6.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.runtime:runtime")

    // Pure-Java HTTP stack: no .so files, so the APK stays ABI-agnostic.
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // pemuat gambar (lampiran + gambar dari model), murni Kotlin tanpa .so
    implementation("io.coil-kt:coil-compose:2.6.0")
}
