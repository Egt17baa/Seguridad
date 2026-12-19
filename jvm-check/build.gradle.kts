// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

// Android/Compose-only files; everything else in app/src/main is compiled here.
val androidOnly = listOf(
    "**/ui/**",
    "**/android/**",
    "**/MainActivity.kt",
    "**/SeguridadApp.kt",
)

sourceSets {
    main {
        kotlin.srcDir("../app/src/main/java")
        kotlin.exclude(androidOnly)
    }
    test {
        kotlin.srcDir("../app/src/test/java")
        // Tests of Compose code (for example NoCopyMenuTest) need the Android build: :app:testDebugUnitTest runs them.
        kotlin.exclude("**/ui/**")
        resources.srcDir("../app/src/test/resources")
    }
}

kotlin { jvmToolchain(21) }

// 3.0, part 0: the Rust core (cargoHost for the JVM tests; cargoAndroid for the APK).
apply(from = file("../gradle/nucleo.gradle.kts"))

dependencies {
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.bouncycastle)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
}

tasks.test {
    testLogging { events("passed", "failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
    // The source-text tests (MasterPolicyTest, PlatformSourcesTest, DocumentUriTest...) read the Android-only sources, which are
    // not compiled here. As inputs, a change in only one of them reruns the tests instead of leaving the task UP-TO-DATE.
    inputs.files(fileTree("../app/src/main/java") { include(androidOnly) })
        .withPropertyName("androidOnlySources")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    // MasterPolicyTest reads the word lists of the app (the same assets the screens load): a change in them reruns the tests.
    inputs.dir("../app/src/main/assets")
        .withPropertyName("appAssets")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    // The tests that read files outside the sources: a change in only one of them reruns the tests (branch review C of
    // 1.4.0, M-6): the published texts (PublishedTextsTest, FinalLegalReviewTest, AppNameTest, ImportTextsTest, with the
    // Play «Novedades» drafts of the handoffs), the build, the manifest, the strings and the workflow (AppNameTest,
    // SourceTextsTest, PlatformSourcesTest). The same list is in app/build.gradle.kts. Plain files, resolved at
    // configuration time: configuration-cache safe.
    inputs.files(
        "../README.md", "../NOTICE", "../SECURITY.md",
        "../docs/privacidad.html", "../docs/ficha-google-play.md", "../docs/PUBLICAR.md",
        "../docs/superpowers/specs/2026-10-27-seguridad-1.3.0-textos.md",
        "../.github/workflows/build-apk.yml",
        "../app/build.gradle.kts", "../app/src/main/AndroidManifest.xml",
        // 3.0, task 1.7 bis (C-5): the licence texts and the core's licence and cargo-deny rules (LicenciaGplTest).
        "../LICENSE", "../LICENSES/Apache-2.0.txt", "../nucleo/Cargo.toml", "../nucleo/deny.toml",
    ).withPropertyName("textsReadByTests").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(fileTree("../docs/superpowers/handoff") { include("*-traspaso.md", "*-notas.md") })
        .withPropertyName("handoffsReadByTests")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir("../app/src/main/res")
        .withPropertyName("appRes")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    // Audit C-1: PublishedFilesNameNoModelTest reads every document and the advisor skill's table of names.
    inputs.dir("../docs").withPropertyName("docsReadByTests").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files("../.claude/skills/advisor/SKILL.md").withPropertyName("modelNamesReadByTests").withPathSensitivity(PathSensitivity.RELATIVE)
    // Recheck C-1.m1: the rest of what that test walks (without any build/), so a change in only one of them reruns it.
    inputs.files("../CLAUDE.md", "../build.gradle.kts", "../settings.gradle.kts", "build.gradle.kts", "settings.gradle.kts")
        .withPropertyName("rootFilesReadByTests").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(listOf("../.maestro", "../scripts", "../gradle", "../.github", "src", "../app/src").map { fileTree(it) { exclude("**/build/**") } })
        .withPropertyName("treesReadByTests").withPathSensitivity(PathSensitivity.RELATIVE)
}
