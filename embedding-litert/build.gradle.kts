/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "io.github.aymanmh.semanticphotosearch.embedding.litert"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        minSdk = 33

        buildConfigField("String", "LITERTLM_VERSION", "\"${libs.versions.litertlm.get()}\"")

        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    buildFeatures {
        buildConfig = true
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
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.litertlm.android)

    testImplementation(libs.junit)
}

tasks.matching { it.name == "check" }.configureEach {
    dependsOn("lint")
}
