
// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Release signing: reads env vars (set by GitHub Actions) and falls back to the debug key locally.
val ksPath: String? = System.getenv("CLEAN_KEYSTORE_PATH")
val hasReleaseKey = !ksPath.isNullOrBlank() && file(ksPath).exists()

android {
    namespace = "com.evilenor.clean"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.evilenor.clean"
        minSdk = 21
        targetSdk = 35
        versionCode = 5
        versionName = "1.3.1"
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("clean") {
                storeFile = file(ksPath!!)
                storePassword = System.getenv("CLEAN_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("CLEAN_KEY_ALIAS")
                keyPassword = System.getenv("CLEAN_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (hasReleaseKey) signingConfigs.getByName("clean")
            else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf(
            "-Xno-param-assertions",
            "-Xno-call-assertions",
            "-Xno-receiver-assertions"
        )
    }

    lint {
        checkReleaseBuilds = true
        abortOnError = true
        // Both are deliberate: file access and the package list are the whole point of a cleaner,
        // and the app is distributed from GitHub, not Google Play.
        disable += setOf("QueryAllPackagesPermission", "ScopedStorage")
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    packaging {
        resources {
            excludes += setOf("/META-INF/**", "kotlin/**", "DebugProbesKt.bin")
        }
    }
}

// Zero runtime dependencies: only the Android framework and the (R8-shrunk) Kotlin runtime.
dependencies {
    // JVM unit tests only (cleaning rules, size formatting). Not packaged into the APK.
    testImplementation("junit:junit:4.13.2")
}
