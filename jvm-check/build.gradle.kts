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
        "../README.md", "../NOTICE", "../SECURITY.md", "../.gitignore",
        "../docs/privacidad.html", "../docs/ficha-google-play.md", "../docs/PUBLICAR.md", "../docs/PUBLICAR-PLAY.md",
        "../docs/superpowers/specs/2026-10-27-seguridad-1.3.0-textos.md",
        "../.github/workflows/build-apk.yml",
        "../app/build.gradle.kts", "../app/src/main/AndroidManifest.xml",
        // 3.0, task 1.7 bis (C-5): the licence texts and the core's licence and cargo-deny rules (LicenciaGplTest).
        "../LICENSE", "../LICENSES/Apache-2.0.txt", "../nucleo/Cargo.toml", "../nucleo/clippy.toml", "../nucleo/deny.toml",
        // 3.0, task P.3: the pinned SDK (SdkFijadoTest, WorkflowHardeningTest).
        "../sdk-versions.properties", "../gradle.properties",
    ).withPropertyName("textsReadByTests").withPathSensitivity(PathSensitivity.RELATIVE)
    // 3.0, task 1.9 bis: the copy of twofish, its licences and its notices (CrateLicensesTest).
    inputs.dir("../nucleo/terceros").withPropertyName("tercerosReadByTests").withPathSensitivity(PathSensitivity.RELATIVE)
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

// 3.0, part 1, task 1.9: the measurements of src/test/kotlin/app/seguridad/medidas/Medidas.kt, with the .so built as the
// APK builds it (release, no test feature) in its own target directory. Run by hand: no other task depends on it.
val nucleoRaiz = rootDir.parentFile.resolve("nucleo")
val cargoMedidas = tasks.register<Exec>("cargoMedidas") {
    description = "Builds the host's release .so of the Rust core, for the measurements."
    workingDir = nucleoRaiz
    commandLine("cargo", "build", "--release", "--locked", "--target-dir", nucleoRaiz.resolve("target/medidas").path)
}
tasks.register<JavaExec>("medidas") {
    group = "verification"
    description = "Measures the app's crypto with the Rust core against the oracle of v2.1.2 (-Pmedidas=argon2,archivo…)."
    dependsOn(cargoMedidas)
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass = "app.seguridad.medidas.MedidasKt"
    maxHeapSize = "1g"
    systemProperty("java.library.path", nucleoRaiz.resolve("target/medidas/release").path)
    jvmArgs("-Dstdout.encoding=UTF-8")
    args(providers.gradleProperty("medidas").orNull?.split(",").orEmpty())
}
