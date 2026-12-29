// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026, Unbolt Inc.

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

import java.io.FileInputStream
import java.util.Properties

val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) {
        FileInputStream(file).use { load(it) }
    }
}

android {
    namespace = "com.unbolt.unpaq"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "com.unbolt.unpaq"
        minSdk = 26
        targetSdk = 37
        versionCode = 141
        versionName = "0.1.40"

        // The store's catalogue lives on the suite site; the bundled snapshot is the
        // offline fallback, so a fresh install still shows something real.
        buildConfigField("String", "PACK_BASE_URL", "\"https://www.getyahrootback.com/packs/\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            if (keystoreProperties.isNotEmpty()) {
                // Same resolution order as the rest of the suite: env override,
                // then the configured path.
                val candidates = listOfNotNull(
                    System.getenv("UNBOLT_KEYSTORE"),
                    keystoreProperties.getProperty("storeFile"),
                ).map { file(it) }
                val key = candidates.firstOrNull { it.exists() }
                if (key == null) {
                    logger.warn("Release keystore not found. Tried: " + candidates.joinToString())
                } else {
                    keyAlias = keystoreProperties.getProperty("keyAlias")
                    // v3 lets the key be rotated later without every user reinstalling;
                    // today every APK was v2-only (v4 is install-session only, not shipped).
                    enableV3Signing = true
                    keyPassword = keystoreProperties.getProperty("keyPassword")
                    storeFile = key
                    storePassword = keystoreProperties.getProperty("storePassword")
                }
            }
        }
    }

    buildTypes {
        debug {
            ndk {
                // Emulator matrix only: `-Pemu` adds x86_64 so the x86_64 AVDs can run
                // the app. Release stays phone-only (see abiFilters in defaultConfig).
                if (project.hasProperty("emu")) abiFilters += listOf("x86_64")
            }
        }
        release {
            // The launcher icon must stay the exact desktop icon bytes: no PNG
            // crunching.
            isCrunchPngs = false
            // R8 + resource shrinking: the release dex was 9.8 MB of a 10.4 MB APK
            // because nothing was minified or shrunk.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (keystoreProperties.isNotEmpty()) {
                signingConfig = signingConfigs.getByName("release")
            }

            ndk {
                // Emulator ABIs stay in debug builds; release ships phone ABIs only.
                abiFilters += listOf("arm64-v8a", "armeabi-v7a")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":suite-motion"))
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
