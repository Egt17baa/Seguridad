// 3.0, part 0: the Rust core (nucleo/). Applied by app/build.gradle.kts and jvm-check/build.gradle.kts.
//
// cargoHost builds the linux .so with the test-rng feature (never in the APK) for the JVM tests, which find it
// through java.library.path. cargoAndroid (task 0.6) builds the .so of the APK.

val raizNucleo: File = listOf(rootDir, rootDir.parentFile).first { File(it, "nucleo/Cargo.toml").isFile }
val nucleoDir = File(raizNucleo, "nucleo")

val cargoHost = tasks.register<Exec>("cargoHost") {
    description = "Builds the linux .so of the Rust core (feature test-rng) for the JVM tests."
    workingDir = nucleoDir
    // Its own target dir: `cargo test` and `cargo build` without the feature never overwrite this .so.
    commandLine(
        "cargo", "build", "--locked", "--features", "test-rng",
        "--manifest-path", File(nucleoDir, "Cargo.toml").path, "--target-dir", File(nucleoDir, "target/jvm").path,
    )
    inputs.dir(File(nucleoDir, "src")).withPropertyName("nucleoSrc").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(File(nucleoDir, "Cargo.toml"), File(nucleoDir, "Cargo.lock"), File(nucleoDir, "rust-toolchain.toml"))
        .withPropertyName("nucleoManifest").withPathSensitivity(PathSensitivity.RELATIVE)
    outputs.file(File(nucleoDir, "target/jvm/debug/libclavero_nucleo.so")).withPropertyName("nucleoHostSo")
}

tasks.withType<Test>().configureEach {
    dependsOn(cargoHost)
    systemProperty("java.library.path", File(nucleoDir, "target/jvm/debug").path)
}

// Task 0.6: the .so of the APK, for the three ABIs, with 16 KB pages. Only the packaging tasks depend on it (never the
// unit tests), and it needs an NDK of version 28 or later: ANDROID_NDK_HOME, or the pinned one in the SDK.
val nucleoNdkFijado = "29.0.14206865"
val nucleoJniLibs = layout.buildDirectory.dir("nucleoJniLibs")
extra["nucleoJniLibs"] = nucleoJniLibs

val cargoAndroid = tasks.register<Exec>("cargoAndroid") {
    description = "Builds the release .so of the Rust core for arm64-v8a, armeabi-v7a and x86_64 (cargo-ndk)."
    workingDir = nucleoDir
    inputs.dir(File(nucleoDir, "src")).withPropertyName("nucleoSrc").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(File(nucleoDir, "Cargo.toml"), File(nucleoDir, "Cargo.lock"), File(nucleoDir, "rust-toolchain.toml"))
        .withPropertyName("nucleoManifest").withPathSensitivity(PathSensitivity.RELATIVE)
    outputs.dir(nucleoJniLibs).withPropertyName("nucleoJniLibs")
    val salida = nucleoJniLibs.get().asFile
    val sdk = System.getenv("ANDROID_HOME") ?: System.getenv("ANDROID_SDK_ROOT")
    val ndk = System.getenv("ANDROID_NDK_HOME") ?: sdk?.let { "$it/ndk/$nucleoNdkFijado" }
    environment("ANDROID_NDK_HOME", ndk ?: "")
    // 16 KB pages (Android 15+ devices and Play): every LOAD segment aligned to 0x4000.
    environment("CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS", "-C link-arg=-Wl,-z,max-page-size=16384")
    environment("CARGO_TARGET_ARMV7_LINUX_ANDROIDEABI_RUSTFLAGS", "-C link-arg=-Wl,-z,max-page-size=16384")
    environment("CARGO_TARGET_X86_64_LINUX_ANDROID_RUSTFLAGS", "-C link-arg=-Wl,-z,max-page-size=16384")
    commandLine(
        "cargo", "ndk", "--platform", "26",
        "-t", "arm64-v8a", "-t", "armeabi-v7a", "-t", "x86_64",
        "-o", salida.path,
        "build", "--release", "--locked", "--target-dir", File(nucleoDir, "target/android").path,
    )
    doFirst {
        val props = ndk?.let { File(it, "source.properties") }
        require(props != null && props.isFile) {
            "cargoAndroid: no NDK. Set ANDROID_NDK_HOME to an NDK of version 28 or later (the CI uses $nucleoNdkFijado)."
        }
        val revision = props.readLines().firstOrNull { it.startsWith("Pkg.Revision") }?.substringAfter("=")?.trim().orEmpty()
        val mayor = revision.substringBefore(".").toIntOrNull() ?: 0
        require(mayor >= 28) { "cargoAndroid: the NDK at $ndk is $revision; it must be 28 or later (16 KB pages)." }
        salida.deleteRecursively()
    }
}

// Only when an APK or an AAB is packaged: the merge of the native libraries runs then and never for unit tests.
tasks.matching { it.name.startsWith("merge") && it.name.endsWith("JniLibFolders") }.configureEach { dependsOn(cargoAndroid) }

