/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
import com.diffplug.gradle.spotless.SpotlessExtension

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.room) apply false
    alias(libs.plugins.spotless) apply false
}

apply(plugin = "base")
apply(plugin = "com.diffplug.spotless")

val licenseHeader = rootProject.file("gradle/license-header.txt")
val ktlintVersion = libs.versions.ktlint.get()
val gradleScriptDelimiter =
    "(import |package |@file|plugins|pluginManagement|dependencyResolutionManagement|rootProject|buildscript)"

configure<SpotlessExtension> {
    kotlinGradle {
        target("*.gradle.kts")
        ktlint(ktlintVersion)
        licenseHeaderFile(licenseHeader, gradleScriptDelimiter)
    }
}

subprojects {
    apply(plugin = "com.diffplug.spotless")

    configure<SpotlessExtension> {
        kotlin {
            target("src/**/*.kt")
            ktlint(ktlintVersion)
            licenseHeaderFile(licenseHeader)
        }
        kotlinGradle {
            target("*.gradle.kts")
            ktlint(ktlintVersion)
            licenseHeaderFile(licenseHeader, gradleScriptDelimiter)
        }
    }

    tasks.matching { it.name == "check" }.configureEach {
        dependsOn("spotlessCheck")
    }
}

tasks.named("check") {
    dependsOn("spotlessCheck")
    dependsOn(subprojects.map { "${it.path}:check" })
}
