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
