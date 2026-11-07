/*
 * Hanin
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

/**
 * Slice 9: the version comes from the latest `vX.Y.Z` tag. A build without a tag (or without a
 * git checkout) is a development build. `scripts/release.sh` passes the version being released
 * through `-Psps.versionName` / `-Psps.versionCode`, because it creates the tag only after the
 * build succeeded.
 *
 * `providers.exec` keeps the git lookup lazy and configuration-cache safe; a non-zero exit
 * (for example, no tags) maps to null and falls back to the development version.
 */
val latestTagVersion =
    providers
        .exec {
            commandLine("git", "describe", "--tags", "--abbrev=0")
            workingDir = rootDir
            isIgnoreExitValue = true
        }.standardOutput.asText
        .map { output ->
            val match = Regex("^v(\\d+)\\.(\\d+)\\.(\\d+)$").matchEntire(output.trim())
            if (match == null) {
                null
            } else {
                val major = match.groupValues[1].toIntOrNull()
                val minor = match.groupValues[2].toIntOrNull()
                val patch = match.groupValues[3].toIntOrNull()
                if (major == null || minor == null || patch == null) {
                    null
                } else {
                    "$major.$minor.$patch" to (major * 10_000 + minor * 100 + patch)
                }
            }
        }

val versionNameOverride = providers.gradleProperty("sps.versionName")
val versionCodeOverride = providers.gradleProperty("sps.versionCode")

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
        applicationId = "io.github.aymanmh.hanin"
        minSdk = 33
        targetSdk = 36
        versionCode =
            versionCodeOverride.orNull?.trim()?.toIntOrNull()
                ?: latestTagVersion.orNull?.second
                ?: 1
        versionName =
            versionNameOverride.orNull?.trim()?.takeIf { it.isNotEmpty() }
                ?: latestTagVersion.orNull?.first
                ?: "0.0.0-dev"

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
        getByName("debug").res.directories.add(file("src/devtools/res").path)
        getByName("benchmark").res.directories.add(file("src/devtools/res").path)
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        // Slice 14.3: the Security category is promoted to error and lint errors fail the build.
        // The other categories stay non-fatal (warnings are still reported).
        abortOnError = true
        checkReleaseBuilds = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

tasks.register("checkReleaseSigning") {
    group = "verification"
    description = "Fails when the SPS_RELEASE_* signing properties are missing."
    doLast {
        if (!releaseSigningConfigured) {
            throw GradleException(
                "Release signing is not configured: set SPS_RELEASE_STORE_FILE, " +
                    "SPS_RELEASE_STORE_PASSWORD, SPS_RELEASE_KEY_ALIAS and " +
                    "SPS_RELEASE_KEY_PASSWORD in ~/.gradle/gradle.properties " +
                    "(see docs/slices/01a-release-signing.md).",
            )
        }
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
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)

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
