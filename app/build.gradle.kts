/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

val releaseStoreFile = providers.gradleProperty("SPS_RELEASE_STORE_FILE").map { it.trim() }
val releaseStorePassword = providers.gradleProperty("SPS_RELEASE_STORE_PASSWORD").map { it.trim() }
val releaseKeyAlias = providers.gradleProperty("SPS_RELEASE_KEY_ALIAS").map { it.trim() }
val releaseKeyPassword = providers.gradleProperty("SPS_RELEASE_KEY_PASSWORD").map { it.trim() }
// Debug signing key. This is a local development key, not a secret: the alias and
// passwords below are the public Android debug defaults. Pinning the file (instead
// of using AGP's environment-dependent default debug keystore) keeps every build
// signed with the same certificate, which is what lets `adb install -r` update an
// installed debug/benchmark app without uninstalling it and losing its data.
val defaultDebugStoreFile =
    providers
        .systemProperty("user.home")
        .map { file("$it/keys/semantic-photo-search-debug.keystore") }
val debugStoreFile =
    providers
        .gradleProperty("SPS_DEBUG_STORE_FILE")
        .map { file(it) }
        .orElse(defaultDebugStoreFile)
        .get()
val releaseSigningConfigured =
    listOf(releaseStoreFile, releaseStorePassword, releaseKeyAlias, releaseKeyPassword).all {
        it.isPresent
    }

android {
    namespace = "io.github.aymanmh.semanticphotosearch"
    compileSdk {
        version = release(37)
    }

    signingConfigs {
        getByName("debug") {
            storeFile = debugStoreFile
            // Public Android debug defaults, not secrets.
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        if (releaseSigningConfigured) {
            create("release") {
                storeFile = file(releaseStoreFile.get())
                storePassword = releaseStorePassword.get()
                keyAlias = releaseKeyAlias.get()
                keyPassword = releaseKeyPassword.get()
            }
        }
    }

    defaultConfig {
        applicationId = "io.github.aymanmh.semanticphotosearch"
        minSdk = 33
        targetSdk = 36
        versionCode = 1
        versionName = "0.0.0-dev"

        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    ndkVersion = libs.versions.ndk.get()

    buildFeatures {
        compose = true
        buildConfig = true
    }

    buildTypes {
        release {
            if (releaseSigningConfigured) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }

        create("benchmark") {
            initWith(getByName("release"))
            applicationIdSuffix = ".benchmark"
            isDebuggable = false
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }

    sourceSets {
        getByName("debug").kotlin.directories.add(file("src/devtools").path)
        getByName("benchmark").kotlin.directories.add(file("src/devtools").path)
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":domain"))
    implementation(project(":data"))
    implementation(project(":embedding-litert"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.coil.compose)
    implementation(libs.telephoto.zoomable.image.coil3)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.kotlinx.serialization.core)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    implementation(libs.timber)

    testImplementation(libs.junit)
}

tasks.matching { it.name == "check" }.configureEach {
    dependsOn("lint")
}

if (!releaseSigningConfigured) {
    logger.warn("Release signing not configured; see docs/slices/01a-release-signing.md")
}
