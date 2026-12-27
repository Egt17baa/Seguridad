// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
// 3.0, part 0: the Rust core (nucleo/). Applied by app/build.gradle.kts and jvm-check/build.gradle.kts.
//
// cargoHost builds the linux .so with the test-rng and prueba-campo features (never in the APK) for the JVM tests, which find
// it through java.library.path. cargoAndroid (task 0.6) builds the .so of the APK; cargoAndroidPruebaAbort (task 1.6 of part 1)
// cargoAndroidPruebaCampo (part 0 bis) and cargoAndroidCanario (task 3.4) the ones of the test variants, which are never published.

val raizNucleo: File = listOf(rootDir, rootDir.parentFile).first { File(it, "nucleo/Cargo.toml").isFile }
val nucleoDir = File(raizNucleo, "nucleo")

val cargoHost = tasks.register<Exec>("cargoHost") {
    description = "Builds the linux .so of the Rust core (features test-rng and prueba-campo) for the JVM tests."
    workingDir = nucleoDir
    // Its own target dir: `cargo test` and `cargo build` without the feature never overwrite this .so.
    commandLine(
        "cargo", "build", "--locked", "--features", "test-rng,prueba-campo",
        "--manifest-path", File(nucleoDir, "Cargo.toml").path, "--target-dir", File(nucleoDir, "target/jvm").path,
    )
    inputs.dir(File(nucleoDir, "src")).withPropertyName("nucleoSrc").withPathSensitivity(PathSensitivity.RELATIVE)
    // Task 1.9 bis (R-3 of the Abogado): the copy of twofish is source of the .so too.
    inputs.dir(File(nucleoDir, "terceros")).withPropertyName("nucleoTerceros").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(File(nucleoDir, "Cargo.toml"), File(nucleoDir, "Cargo.lock"), File(nucleoDir, "rust-toolchain.toml"))
        .withPropertyName("nucleoManifest").withPathSensitivity(PathSensitivity.RELATIVE)
    // The host's file name (libclavero_nucleo.so on linux, .dylib on macOS, .dll on Windows), so it can be up to date.
    outputs.file(File(nucleoDir, "target/jvm/debug/${System.mapLibraryName("clavero_nucleo")}")).withPropertyName("nucleoHostSo")
}

tasks.withType<Test>().configureEach {
    // As inputs, by content, and not only `dependsOn`: java.library.path is a path that never changes, so with a change in Rust
    // alone the tests stayed UP-TO-DATE, a false green. The .so, which brings its task along; and the sources, which some tests
    // read (NucleoFuenteTest) and part of which this .so does not carry.
    inputs.files(cargoHost).withPropertyName("nucleoHostSo").withPathSensitivity(PathSensitivity.NONE)
    inputs.dir(File(nucleoDir, "src")).withPropertyName("nucleoReadByTests").withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("java.library.path", File(nucleoDir, "target/jvm/debug").path)
    // 3.0, part 2 (R1-1 of its audit): with AVX-512, the JVM's second compiler gets the oracle's `verifySignedText` wrong now and
    // then, and it refuses a good signature: a false red, or a false green where a refusal is expected (tarea-2.14-informe.md).
    // Without AVX-512 it does not happen. On another processor, where that is not known, without that compiler. Only the tests:
    // the measurements (jvm-check, `medidas`) keep the JVM as it is, or their times would not be true.
    jvmArgs(if (System.getProperty("os.arch") in listOf("amd64", "x86_64")) "-XX:UseAVX=2" else "-XX:TieredStopAtLevel=1")
}

// Task 0.6: the .so of the APK, for the three ABIs, with 16 KB pages. Only the packaging tasks depend on it (never the
// unit tests), and it needs an NDK of version 28 or later: ANDROID_NDK_HOME, or the pinned one in the SDK.
val nucleoNdkFijado = "30.0.16248370"
val nucleoJniLibs = layout.buildDirectory.dir("nucleoJniLibs")
extra["nucleoJniLibs"] = nucleoJniLibs
// 3.0, part 1, task 1.6 (the FA0-10 gate): the .so of the test variant pruebaAbort, with the feature prueba-abort. Its own
// output and target directories: it never goes in the debug or release APK (app/build.gradle.kts adds each directory
// only to its build type), and scripts/nucleo/comprobar-so.sh rejects it by its marker.
val nucleoJniLibsPruebaAbort = layout.buildDirectory.dir("nucleoJniLibsPruebaAbort")
extra["nucleoJniLibsPruebaAbort"] = nucleoJniLibsPruebaAbort
// 3.0, part 0 bis: the same for the test variant pruebaCampo, with the feature prueba-campo.
val nucleoJniLibsPruebaCampo = layout.buildDirectory.dir("nucleoJniLibsPruebaCampo")
extra["nucleoJniLibsPruebaCampo"] = nucleoJniLibsPruebaCampo
// 3.0, part 3, task 3.4: the same for the test variant canario, with the feature canario.
val nucleoJniLibsCanario = layout.buildDirectory.dir("nucleoJniLibsCanario")
extra["nucleoJniLibsCanario"] = nucleoJniLibsCanario

fun registrarCargoAndroid(nombre: String, descripcion: String, features: List<String>, salidaDir: Provider<Directory>, targetDir: String) =
    tasks.register<Exec>(nombre) {
        description = descripcion
        workingDir = nucleoDir
        inputs.dir(File(nucleoDir, "src")).withPropertyName("nucleoSrc").withPathSensitivity(PathSensitivity.RELATIVE)
        inputs.dir(File(nucleoDir, "terceros")).withPropertyName("nucleoTerceros").withPathSensitivity(PathSensitivity.RELATIVE)
        inputs.files(File(nucleoDir, "Cargo.toml"), File(nucleoDir, "Cargo.lock"), File(nucleoDir, "rust-toolchain.toml"))
            .withPropertyName("nucleoManifest").withPathSensitivity(PathSensitivity.RELATIVE)
        outputs.dir(salidaDir).withPropertyName("nucleoJniLibs")
        val salida = salidaDir.get().asFile
        val sdk = System.getenv("ANDROID_HOME") ?: System.getenv("ANDROID_SDK_ROOT")
        val ndk = System.getenv("ANDROID_NDK_HOME") ?: sdk?.let { "$it/ndk/$nucleoNdkFijado" }
        environment("ANDROID_NDK_HOME", ndk ?: "")
        // 16 KB pages (Android 15+ devices and Play): every LOAD segment aligned to 0x4000. FA0-09 of the audit of part 0:
        // the paths of the machine that builds (its user, in ~/.cargo and in the checkout) never reach the .so.
        val cargoHome = System.getenv("CARGO_HOME") ?: "${System.getProperty("user.home")}/.cargo"
        val rustupHome = System.getenv("RUSTUP_HOME") ?: "${System.getProperty("user.home")}/.rustup"
        val rustflags = listOf(
            "-C", "link-arg=-Wl,-z,max-page-size=16384",
            "--remap-path-prefix=$cargoHome=/cargo", "--remap-path-prefix=$rustupHome=/rustup",
            "--remap-path-prefix=${nucleoDir.path}=/nucleo",
        ).joinToString(" ")
        environment("CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS", rustflags)
        environment("CARGO_TARGET_ARMV7_LINUX_ANDROIDEABI_RUSTFLAGS", rustflags)
        environment("CARGO_TARGET_X86_64_LINUX_ANDROID_RUSTFLAGS", rustflags)
        // Minor 5 of the branch review: another NDK or other flags build the .so again.
        inputs.property("nucleoNdk", ndk.orEmpty())
        inputs.property("nucleoRustflags", rustflags)
        inputs.property("nucleoFeatures", features)
        commandLine(
            listOf(
                "cargo", "ndk", "--platform", "33",
                "-t", "arm64-v8a", "-t", "armeabi-v7a", "-t", "x86_64",
                "-o", salida.path,
                "build", "--release", "--locked", "--target-dir", File(nucleoDir, targetDir).path,
            ) + features.flatMap { listOf("--features", it) },
        )
        doFirst {
            val props = ndk?.let { File(it, "source.properties") }
            require(props != null && props.isFile) {
                "$nombre: no NDK. Set ANDROID_NDK_HOME to an NDK of version 28 or later (the CI uses $nucleoNdkFijado)."
            }
            val revision = props.readLines().firstOrNull { it.startsWith("Pkg.Revision") }?.substringAfter("=")?.trim().orEmpty()
            val mayor = revision.substringBefore(".").toIntOrNull() ?: 0
            require(mayor >= 28) { "$nombre: the NDK at $ndk is $revision; it must be 28 or later (16 KB pages)." }
            salida.deleteRecursively()
        }
    }

val cargoAndroid = registrarCargoAndroid(
    "cargoAndroid", "Builds the release .so of the Rust core for arm64-v8a, armeabi-v7a and x86_64 (cargo-ndk).",
    emptyList(), nucleoJniLibs, "target/android",
)
val cargoAndroidPruebaAbort = registrarCargoAndroid(
    "cargoAndroidPruebaAbort", "Builds the .so of the test variant pruebaAbort (feature prueba-abort; never published).",
    listOf("prueba-abort"), nucleoJniLibsPruebaAbort, "target/android-prueba-abort",
)
val cargoAndroidPruebaCampo = registrarCargoAndroid(
    "cargoAndroidPruebaCampo", "Builds the .so of the test variant pruebaCampo (feature prueba-campo; never published).",
    listOf("prueba-campo"), nucleoJniLibsPruebaCampo, "target/android-prueba-campo",
)
val cargoAndroidCanario = registrarCargoAndroid(
    "cargoAndroidCanario", "Builds the .so of the test variant canario (feature canario; never published).",
    listOf("canario"), nucleoJniLibsCanario, "target/android-canario",
)

// Only when an APK or an AAB is packaged: the merge of the native libraries runs then and never for unit tests. Each
// variant waits only for its own .so: pruebaAbort for cargoAndroidPruebaAbort, pruebaCampo for cargoAndroidPruebaCampo, canario for cargoAndroidCanario, every
// other for cargoAndroid.
tasks.matching { it.name.startsWith("merge") && it.name.endsWith("JniLibFolders") }.configureEach {
    dependsOn(
        when (name) {
            "mergePruebaAbortJniLibFolders" -> cargoAndroidPruebaAbort
            "mergePruebaCampoJniLibFolders" -> cargoAndroidPruebaCampo
            "mergeCanarioJniLibFolders" -> cargoAndroidCanario
            else -> cargoAndroid
        },
    )
}

// Task 0.8 (O-4): every crate of the .so is attributed in NOTICE. scripts/nucleo/licencias-crates.sh lists them from
// `cargo metadata`; this fails if the «--- crates ---» block of NOTICE misses one, has one too many, or has another
// version or licence. CrateLicensesTest checks that Licencias names each one.
val checkCrateLicenses = tasks.register("checkCrateLicenses") {
    group = "verification"
    description = "Fails if NOTICE does not list exactly the crates of the core's .so, with their versions and licences."
    val script = File(raizNucleo, "scripts/nucleo/licencias-crates.sh")
    val notice = File(raizNucleo, "NOTICE")
    inputs.files(script, notice, File(nucleoDir, "Cargo.toml"), File(nucleoDir, "Cargo.lock"), File(raizNucleo, "scripts/nucleo/barrido-cabeceras.sh"), File(raizNucleo, "scripts/nucleo/avisos-revisados.txt"),
        File(raizNucleo, "scripts/nucleo/funciones-crates.sh"), File(raizNucleo, "scripts/nucleo/funciones-revisadas.txt"))
        .withPropertyName("crateLicenceInputs").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir(File(nucleoDir, "terceros")).withPropertyName("nucleoTerceros").withPathSensitivity(PathSensitivity.RELATIVE)
    val stamp = layout.buildDirectory.file("checkCrateLicenses/ok")
    outputs.file(stamp)
    doLast {
        // stderr to a file: reading stdout to the end while stderr fills its pipe would block both (code-review).
        val errores = File(temporaryDir, "licencias-crates.err")
        val proceso = ProcessBuilder("bash", script.path).directory(raizNucleo)
            .redirectError(ProcessBuilder.Redirect.to(errores)).start()
        val salida = proceso.inputStream.bufferedReader().readText()
        if (proceso.waitFor() != 0) throw GradleException("licencias-crates.sh failed:\n${errores.readText()}")
        val deCargo = salida.trim().lines().filter { it.isNotBlank() }
        val texto = notice.readText()
        if ("--- crates ---\n" !in texto || "\n--- fin de crates ---" !in texto) {
            throw GradleException("NOTICE has no «--- crates ---» block.")
        }
        val deNotice = texto.substringAfter("--- crates ---\n").substringBefore("\n--- fin de crates ---").lines()
        val faltan = deCargo - deNotice.toSet()
        val sobran = deNotice - deCargo.toSet()
        if (faltan.isNotEmpty() || sobran.isNotEmpty()) {
            throw GradleException(
                "NOTICE does not match the crates of the core's .so (O-4: attribute them in the same PR).\n" +
                    "Missing from NOTICE: $faltan\nIn NOTICE but not in the .so: $sobran",
            )
        }
        // R-3 of the licence gate of part 1: a notice in the header of a source file that nobody reviewed fails too.
        val barrido = File(raizNucleo, "scripts/nucleo/barrido-cabeceras.sh")
        val salidaBarrido = File(temporaryDir, "barrido-cabeceras.out")
        val pbBarrido = ProcessBuilder("bash", barrido.path).directory(raizNucleo)
            .redirectErrorStream(true).redirectOutput(salidaBarrido)
        // The override of the allow-list is for the sweep's own tests: the gate never takes it from the environment.
        pbBarrido.environment().remove("AVISOS_REVISADOS")
        pbBarrido.environment().remove("BARRIDO_PRUEBA")
        val procesoBarrido = pbBarrido.start()
        if (procesoBarrido.waitFor() != 0) throw GradleException("barrido-cabeceras.sh failed:\n${salidaBarrido.readText()}")
        // 3.0, part 2 (M-2 of the review of task 2.1): a feature turned on without a new crate fails too.
        val salidaFunciones = File(temporaryDir, "funciones-crates.out")
        val procesoFunciones = ProcessBuilder("bash", File(raizNucleo, "scripts/nucleo/funciones-crates.sh").path).directory(raizNucleo)
            .redirectErrorStream(true).redirectOutput(salidaFunciones).start()
        if (procesoFunciones.waitFor() != 0) throw GradleException("funciones-crates.sh failed:\n${salidaFunciones.readText()}")
        stamp.get().asFile.apply { parentFile.mkdirs() }.writeText("ok\n")
        logger.lifecycle("checkCrateLicenses: ${deCargo.size} crates, the same as NOTICE")
    }
}
plugins.withId("com.android.application") { tasks.named("check") { dependsOn(checkCrateLicenses) } }
