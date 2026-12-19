// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
// JVM-only verification harness: compiles the platform-independent sources of
// :app and runs its unit tests using Maven Central only (no Android SDK).
pluginManagement { repositories { gradlePluginPortal(); maven("https://maven-central.storage-download.googleapis.com/maven2/"); mavenCentral() } }
dependencyResolutionManagement {
    repositories { maven("https://maven-central.storage-download.googleapis.com/maven2/"); mavenCentral() }
    versionCatalogs { create("libs") { from(files("../gradle/libs.versions.toml")) } }
}
rootProject.name = "jvm-check"
