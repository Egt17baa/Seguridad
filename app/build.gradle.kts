// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
import com.github.jk1.license.filter.LicenseBundleNormalizer

plugins {
    alias(libs.plugins.android.application)
    // No org.jetbrains.kotlin.android: AGP 9 compiles Kotlin itself (built-in Kotlin).
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.license.report)
}

// 3.0, part 0: the Rust core (cargoHost for the JVM tests; cargoAndroid for the APK).
apply(from = file("../gradle/nucleo.gradle.kts"))

// 3.0, task P.5 (RP-22): Gradle does not know of the upload key. It runs the code of its plugins, so a release leaves here
// without a signature, and scripts/publicar/firmar.sh signs it afterwards. On request (-PfirmaDePrueba=true), signed with the
// public debug key: anyone can sign an "update" with that key, so that APK must never be distributed.
val firmaDePrueba = providers.gradleProperty("firmaDePrueba").orNull == "true"

android {
    namespace = "app.seguridad"
    compileSdk = 37
    // 3.0, task P.3: the pinned ones (sdk-versions.properties), not the default of AGP.
    buildToolsVersion = "37.0.0"

    defaultConfig {
        // Fixed for ever from the first published 3.0: Android takes another one for another app. Up to 2.1.x it was the one in
        // docs/PUBLICAR.md, so 3.0 is installed next to 2.x (R28-1). The Kotlin namespace stays app.seguridad.
        applicationId = "io.github.egt17baa.clavero"
        // Android 13 (R34-1; owner, 23-12-2026): scripts/check-manifest.sh asks the same of the APK that is published.
        minSdk = 33
        targetSdk = 36
        // 3.0, task P.4 (RP-24): major × 10000 + minor × 100 + patch of versionName; VersionTest ties them. Never the CI's run
        // number again: it changes with every run, so the source would never give the same APK twice. There is no way back:
        // 20103 is already above any run number, and Android refuses a lower one.
        versionCode = 20103
        versionName = "2.1.3"
        // SHA-256 of the certificate in debug.keystore (public test key), for verifying the installed debug build.
        buildConfigField("String", "DEBUG_CERT_SHA256", "\"C0014DF66F103A436485115FE0880512C9F05DB39E0E3A94D659997EE9411834\"")
    }

    signingConfigs {
        // Shared debug key (not secret, never accepted by Play) so local and CI test builds update each other.
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        // 2.1.2 (design §6, discarded): the debug build keeps the release applicationId and the public debug key. An
        // applicationId of its own would break the Maestro flows (.maestro/), which open io.github.egt17baa.clavero.
        // A debug APK still never updates a signed one: Android refuses an update with another certificate.
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (firmaDePrueba) signingConfigs.getByName("debug") else null
            // 3.0, task P.4 (DP-5): without the commit of the clone. AGP writes something else when it compiles the published
            // source archive, which has no .git, and that archive has to give the same APK.
            vcsInfo.include = false
        }
        // 3.0, part 1, task 1.6 (the FA0-10 gate): a test app that is never published, to see what Android's crash report
        // keeps when the core aborts (docs/superpowers/handoff/sdd-3.0/fa0-10-abort.md). Its own applicationId, so it is
        // installed next to Clavero without touching it; not debuggable, like the release, so the report is the one a
        // user's phone makes; signed with the public debug key; its core built with the feature prueba-abort. Its screen
        // and manifest live only in src/pruebaAbort (the manifest removes MainActivity: no vault can be made in it). The
        // CI builds it only in a manual run (artifact Clavero-prueba-abort); check-manifest.sh ignores it and refuses it
        // with --release.
        create("pruebaAbort") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".pruebaabort"
            isDebuggable = false
            signingConfig = signingConfigs.getByName("debug")
        }
        // 3.0, part 0 bis: a second test app that is never published, the prototype of the password field whose text lives in
        // the core (docs/superpowers/plans/2026-12-22-clavero-3.0-parte-0-bis.md). The same rules as pruebaAbort, with the
        // feature prueba-campo; its code lives only in src/pruebaCampo.
        create("pruebaCampo") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".pruebacampo"
            isDebuggable = false
            signingConfig = signingConfigs.getByName("debug")
        }
        // 3.0, part 3, task 3.4: a third test app that is never published, the canary of §9.4 of the design: it makes a vault with
        // invented data and looks for them in its own memory. The same rules as pruebaAbort, with the feature canario; its code
        // lives only in src/canario.
        create("canario") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".canario"
            isDebuggable = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    // 3.0, part 0: the .so of the Rust core (gradle/nucleo.gradle.kts), for three ABIs: cargoAndroid's for debug and
    // release, cargoAndroidPruebaAbort's (task 1.6) only for pruebaAbort, cargoAndroidPruebaCampo's only for pruebaCampo, cargoAndroidCanario's only for canario. Never in main, which every variant merges.
    sourceSets.getByName("debug").jniLibs.directories.add(layout.buildDirectory.dir("nucleoJniLibs").get().asFile.path)
    sourceSets.getByName("release").jniLibs.directories.add(layout.buildDirectory.dir("nucleoJniLibs").get().asFile.path)
    sourceSets.getByName("pruebaAbort").jniLibs.directories.add(layout.buildDirectory.dir("nucleoJniLibsPruebaAbort").get().asFile.path)
    sourceSets.getByName("pruebaCampo").jniLibs.directories.add(layout.buildDirectory.dir("nucleoJniLibsPruebaCampo").get().asFile.path)
    sourceSets.getByName("canario").jniLibs.directories.add(layout.buildDirectory.dir("nucleoJniLibsCanario").get().asFile.path)
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // 3.0, task P.4: without the list of dependencies that AGP encrypts for Google Play (the block 0x504b4453 of the signing
    // zone): only Google can read it, and it changes with every build, so no APK would ever be reproducible.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    // Robolectric (testPruebaCampo) inflates the resources of the variant; the other unit tests do not look at them.
    testOptions.unitTests.isIncludeAndroidResources = true
    androidResources {
        // AGP's default patterns (copied from AGP 8.13, the same in AGP 9.5.0) stop applying once the list is not empty, so
        // they are kept here.
        ignoreAssetsPatterns += "!.svn:!.git:!.ds_store:!*.scc:.*:<dir>_*:!CVS:!thumbs.db:!picasa.ini:!*~".split(':')
        // OkHttp 5 ships Mozilla's Public Suffix List (MPL-2.0) as an asset. It reads it only to parse cookies and in
        // HttpUrl.topPrivateDomain(): the app uses CookieJar.NO_COOKIES and never calls topPrivateDomain(). Without the
        // file both throw IllegalStateException on the phone (the JVM tests still find it in okhttp-jvm). See checkAssets.
        ignoreAssetsPatterns += "!PublicSuffixDatabase.list"
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.bouncycastle)
    implementation(libs.androidx.biometric)
    // MainActivity is a FragmentActivity (for BiometricPrompt): fragment >= 1.3.0 or no picker or scanner opens.
    // biometric 1.1.0 alone resolves fragment 1.2.5; checkFragmentVersion (below) fails the build if that comes back.
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.zxing.embedded)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    // R38-3: the real views of the field, only in its test variant; nothing of it reaches the other tests nor any APK.
    // Its javax.annotation-api (CDDL, or GPL 2 only with the classpath exception) is replaced by Tomcat's annotations (Apache-2.0).
    "testPruebaCampoImplementation"(libs.robolectric) { exclude(group = "javax.annotation", module = "javax.annotation-api") }
    "testPruebaCampoImplementation"(libs.tomcat.annotations)
}

// R38-3: by itself Robolectric downloads the images of Android while the tests run, where Gradle checks nothing. Here Gradle brings
// them, with their SHA-256 in verification-metadata.xml, and Robolectric is told to look only in that directory. They are two
// versions of one module, which a single configuration would reduce to the higher one.
val imagenesDeAndroid = listOf(libs.robolectric.android13, libs.robolectric.android16).map { imagen ->
    configurations.detachedConfiguration(dependencies.create(imagen.get())).apply { isTransitive = false }
}
val robolectricSinRed = tasks.register<Sync>("robolectricSinRed") {
    description = "Las imágenes de Android de Robolectric, comprobadas por Gradle, para los tests de pruebaCampo."
    from(imagenesDeAndroid)
    into(layout.buildDirectory.dir("robolectricSinRed"))
}
tasks.withType<Test>().matching { it.name == "testPruebaCampoUnitTest" }.configureEach {
    dependsOn(robolectricSinRed)
    systemProperty("robolectric.offline", "true")
    systemProperty("robolectric.dependency.dir", layout.buildDirectory.dir("robolectricSinRed").get().asFile.path)
    // Each version of Android has its own class loader, and the .so of the core is loaded once in each process.
    forkEvery = 1
    jvmArgs("--add-opens=java.base/java.lang=ALL-UNNAMED", "--add-opens=java.base/java.io=ALL-UNNAMED")
}

// Licence gate: the app is GPL-3.0-only (task 1.7 bis), and checkLicense still asks for permissive licences in what goes
// into the APK: it fails if any library shipped in the release APK has a licence outside config/allowed-licenses.json
// (Apache-2.0, MIT, BSD-2/3-Clause, ISC, CC BY). Copyleft and proprietary fail (CLAUDE.md, O-8 of the GPLv3 opinion).
licenseReport {
    configurations = arrayOf("releaseRuntimeClasspath")
    filters = arrayOf(LicenseBundleNormalizer())
    allowedLicensesFile = rootProject.file("config/allowed-licenses.json")
}

// Task 1.6 (the FA0-10 gate): the unit tests of the test variant pruebaAbort (src/testPruebaAbort: what its screen looks for
// in the crash report). AGP 9 makes host tests only for the debug build type by default; this adds
// testPruebaAbortUnitTest, which the CI job prueba-abort runs with --tests 'app.seguridad.pruebaabort.*'. The same for the
// tests of pruebaCampo (part 0 bis, src/testPruebaCampo) and the job prueba-campo, and of canario (task 3.4, src/testCanario).
for (variante in listOf("pruebaAbort", "pruebaCampo", "canario")) {
    androidComponents.beforeVariants(androidComponents.selector().withBuildType(variante)) { variant ->
        variant.hostTests[com.android.build.api.variant.HostTestBuilder.UNIT_TEST_TYPE]?.enable = true
    }
}

// Regression guard for Seguridad 1.0.0: androidx.biometric 1.1.0 alone brings androidx.fragment 1.2.5, whose
// FragmentActivity.startActivityForResult rejects the request codes of ActivityResultRegistry (>= 0x10000) with
// "Can only use lower 16 bits for requestCode". MainActivity is a FragmentActivity (BiometricPrompt needs one), so
// every file picker and the QR scanner failed on the phone. From 1.3.0 FragmentActivity uses the registry itself.
val checkFragmentVersion = tasks.register("checkFragmentVersion") {
    group = "verification"
    description = "Falla si el APK llevaría androidx.fragment:fragment anterior a 1.3.0."
    val root = configurations.named("releaseRuntimeClasspath").flatMap { it.incoming.resolutionResult.rootComponent }
    doLast {
        val seen = mutableSetOf<ComponentIdentifier>()
        val queue = ArrayDeque(listOf(root.get()))
        var fragment: String? = null
        while (queue.isNotEmpty()) {
            val c = queue.removeFirst()
            if (!seen.add(c.id)) continue
            val id = c.moduleVersion
            if (id != null && id.group == "androidx.fragment" && id.name == "fragment") fragment = id.version
            c.dependencies.filterIsInstance<ResolvedDependencyResult>().forEach { queue.add(it.selected) }
        }
        val found = fragment ?: throw GradleException("androidx.fragment:fragment no está en releaseRuntimeClasspath.")
        val parts = found.split('.', '-').take(3).map { p -> p.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val (major, minor) = parts + listOf(0, 0)
        if (major < 1 || (major == 1 && minor < 3)) {
            throw GradleException(
                "androidx.fragment:fragment $found es anterior a 1.3.0: su FragmentActivity rechaza los códigos de petición " +
                    "de ActivityResultRegistry y el escáner QR y los selectores de archivos fallan. Declara fragment-ktx >= 1.3.0 " +
                    "en gradle/libs.versions.toml.",
            )
        }
        logger.lifecycle("androidx.fragment:fragment $found (>= 1.3.0)")
    }
}
tasks.named("check") { dependsOn(checkFragmentVersion) }

// Licence gate for data files: checkLicense reads each library's licence, but a library can ship an asset under another
// one (OkHttp 5 brings Mozilla's Public Suffix List, MPL-2.0, excluded above). Every asset of the release APK must come
// from app/src/main/assets, so an asset a new library adds fails the build until its licence has been reviewed.
// Only assets/: Java resources of library jars are not checked (OkHttp's Android artifact ships the list as an asset).
// It also fails if a word list of the rule of a new master is missing from the APK (final review 1.3.1, M2): the app
// would then turn the word check off without a sign (loadMasterWords gives an empty set). And, since 3.0 (task 1.7 bis,
// RB-14), if the GPL or the NOTICE is missing: Licencias reads them strictly and would only leave their button off,
// while the GPL and term (b) of section 7 ask for them with the binary (LicenciaGplTest).
val releaseAssets = objects.listProperty<Directory>()
androidComponents.onVariants(androidComponents.selector().withBuildType("release")) { variant ->
    releaseAssets.add(variant.artifacts.get(com.android.build.api.artifact.SingleArtifact.ASSETS))
}
val checkAssets = tasks.register("checkAssets") {
    group = "verification"
    description = "Falla si el APK llevaría un archivo en assets/ que no sea de app/src/main/assets, " +
        "o si le faltaría una lista de palabras de la contraseña maestra o de «Repartir un secreto», la GPL o el NOTICE."
    val merged = releaseAssets
    // MASTER_WORD_LISTS in vault/MasterPolicy.kt (MasterPolicyTest checks that this list names them all), and the list of
    // «Repartir un secreto» (1.4.0, task 4), without which that tool cannot work.
    val wordLists = listOf("eff_large_wordlist.txt", "bip39_english.txt", "bip39_spanish.txt", "slip39_english.txt")
    val licenseTexts = listOf("licenses/gpl-3.0.txt", "licenses/notice.txt")
    val own = layout.projectDirectory.dir("src/main/assets").asFile
    val stamp = layout.buildDirectory.file("checkAssets/ok")
    // The merged assets already hold the app's own, so they are the only input.
    inputs.files(merged)
    outputs.file(stamp)
    doLast {
        fun relative(root: File) = root.walkTopDown().filter { it.isFile }.map { it.relativeTo(root).invariantSeparatorsPath }.toSet()
        val packed = merged.get().flatMap { relative(it.asFile) }.toSet()
        val missing = wordLists - packed
        if (missing.isNotEmpty()) {
            throw GradleException(
                "Al APK le faltarían listas de palabras: ${missing.joinToString()}. Sin ellas, la regla de una " +
                    "maestra nueva no reconoce una sola palabra, o «Repartir un secreto» no funciona: no las quites " +
                    "ni las excluyas en androidResources.",
            )
        }
        val missingLicenses = licenseTexts - packed
        if (missingLicenses.isNotEmpty()) {
            throw GradleException(
                "Al APK le faltarían textos de licencia: ${missingLicenses.joinToString()}. Clavero es GPL-3.0-only y " +
                    "tiene que llevar la GPL y su NOTICE: no los quites ni los excluyas en androidResources.",
            )
        }
        val foreign = packed - relative(own)
        if (foreign.isNotEmpty()) {
            throw GradleException(
                "El APK llevaría assets que no son de la app: ${foreign.sorted().joinToString()}. Una biblioteca puede traer " +
                    "datos con otra licencia que la suya: revísala y, si no se usan, exclúyelos en androidResources.",
            )
        }
        stamp.get().asFile.writeText("ok\n")
        logger.lifecycle("assets/: solo archivos de app/src/main/assets, con las cuatro listas de palabras, la GPL y el NOTICE")
    }
}
tasks.named("check") { dependsOn(checkAssets) }

// The unit tests that read files outside the compiled sources declare them as inputs, so a change in only one of them
// reruns the tests instead of leaving them UP-TO-DATE (branch review C of 1.4.0, M-6): the published texts
// (PublishedTextsTest, FinalLegalReviewTest, AppNameTest, ImportTextsTest, with the Play «Novedades» drafts of the
// handoffs), the build, the manifest, the strings and the workflow (AppNameTest, SourceTextsTest, PlatformSourcesTest),
// the sources read without their comments, and the assets. The same list is in jvm-check/build.gradle.kts. Plain files,
// resolved at configuration time: configuration-cache safe.
tasks.withType<Test>().configureEach {
    // The tests that build a vault at its data limit (24 MiB) hold the vault, its copy and the vault read back at the
    // same time: with Gradle's default 512 MiB they ran out of memory on JDK 17, the one CI used (PR #22). This is the
    // test JVM only; the app's own memory limits are the named risks of rows 51, 55 and 58 of pendientes.md.
    maxHeapSize = "1g"
    inputs.files(
        "../README.md", "../NOTICE", "../SECURITY.md", "../.gitignore",
        "../docs/privacidad.html", "../docs/ficha-google-play.md", "../docs/PUBLICAR.md", "../docs/PUBLICAR-PLAY.md",
        "../docs/superpowers/specs/2026-10-27-seguridad-1.3.0-textos.md",
        "../.github/workflows/build-apk.yml",
        "build.gradle.kts", "src/main/AndroidManifest.xml",
        // 3.0, task 1.7 bis (C-5): the licence texts and the core's licence and cargo-deny rules (LicenciaGplTest).
        "../LICENSE", "../LICENSES/Apache-2.0.txt", "../nucleo/Cargo.toml", "../nucleo/clippy.toml", "../nucleo/deny.toml",
        // 3.0, task P.3: the pinned SDK (SdkFijadoTest, WorkflowHardeningTest).
        "../sdk-versions.properties", "../gradle.properties",
    ).withPropertyName("textsReadByTests").withPathSensitivity(PathSensitivity.RELATIVE)
    // 3.0, task 1.9 bis: the copy of twofish, its licences and its notices (CrateLicensesTest).
    inputs.dir("../nucleo/terceros").withPropertyName("tercerosReadByTests").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(fileTree("../docs/superpowers/handoff") { include("*-traspaso.md", "*-notas.md") })
        .withPropertyName("handoffsReadByTests").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir("src/main/res").withPropertyName("resReadByTests").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir("src/main/assets").withPropertyName("assetsReadByTests").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir("src/main/java").withPropertyName("sourcesReadByTests").withPathSensitivity(PathSensitivity.RELATIVE)
    // Task 1.6, part 0 bis and task 3.4: the code, strings and manifests of the test variants (SourceTextsTest, AppNameTest). jvm-check
    // already takes all of ../app/src.
    inputs.dir("src/pruebaAbort").withPropertyName("testVariantReadByTests").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir("src/pruebaCampo").withPropertyName("fieldVariantReadByTests").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir("src/canario").withPropertyName("canaryVariantReadByTests").withPathSensitivity(PathSensitivity.RELATIVE)
    // Audit C-1: PublishedFilesNameNoModelTest reads every document and the advisor skill's table of names.
    inputs.dir("../docs").withPropertyName("docsReadByTests").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files("../.claude/skills/advisor/SKILL.md").withPropertyName("modelNamesReadByTests").withPathSensitivity(PathSensitivity.RELATIVE)
    // Recheck C-1.m1: the rest of what that test walks (without any build/), so a change in only one of them reruns it.
    inputs.files("../CLAUDE.md", "../build.gradle.kts", "../settings.gradle.kts", "../jvm-check/build.gradle.kts", "../jvm-check/settings.gradle.kts")
        .withPropertyName("rootFilesReadByTests").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(listOf("../.maestro", "../scripts", "../gradle", "../.github", "../jvm-check/src").map { fileTree(it) { exclude("**/build/**") } })
        .withPropertyName("treesReadByTests").withPathSensitivity(PathSensitivity.RELATIVE)
}
