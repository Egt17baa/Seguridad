// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.tools

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * 3.0, part 0 (task 0.8, O-4 of the Abogado): every crate in the core's .so is attributed in the same PR it enters, in
 * NOTICE (the «--- crates ---» block that checkCrateLicenses compares with `cargo metadata`) and in Licencias, with the
 * Rust standard library and the pieces of the NDK.
 */
class CrateLicensesTest {
    private val repo: File = generateSequence(File(".").absoluteFile) { it.parentFile }
        .first { File(it, "nucleo/Cargo.toml").isFile }

    private fun read(path: String) = File(repo, path).readText()

    private fun crates(): List<Triple<String, String, String>> {
        val notice = read("NOTICE")
        assertTrue("NOTICE has the crates block", "--- crates ---\n" in notice && "\n--- fin de crates ---" in notice)
        return notice.substringAfter("--- crates ---\n").substringBefore("\n--- fin de crates ---").lines().map {
            val (name, version, licence) = it.split(" ", limit = 3)
            Triple(name, version, licence)
        }
    }

    @Test
    fun cadaCrateEstaEnLicencias() {
        val screen = read("app/src/main/java/app/seguridad/ui/screens/LicensesScreen.kt")
        assertTrue("Biblioteca estándar de Rust" in screen)
        assertTrue("libunwind" in screen && "LLVM-exception" in screen)
        val list = crates()
        assertTrue("the part 0 crates are there", list.any { it.first == "jni" } && list.any { it.first == "zeroize" })
        for ((name, _, licence) in list) {
            assertTrue("$name is named in Licencias", Regex("""\b${Regex.escape(name)}\b""").containsMatchIn(screen))
            // unicode-normalization (O-4 of the Abogado, part 2): code under Apache-2.0 and data tables under Unicode-3.0, both at once.
            assertTrue("$name: licence $licence allowed (O-2)", (name == "unicode-normalization" && licence == "(MIT OR Apache-2.0) AND Unicode-3.0") ||
                licence in setOf("Apache-2.0", "Apache-2.0 WITH LLVM-exception", "MIT", "BSD-2-Clause", "BSD-3-Clause", "ISC", "Unicode-3.0"))
        }
    }

    @Test
    fun losAvisosMitEstanEnLaApp() {
        val mit = read("app/src/main/assets/licenses/mit-rust.txt")
        for ((name, _, licence) in crates()) {
            if (licence == "MIT") assertTrue("$name has its MIT notice", Regex("""(?m)^${Regex.escape(name)}: Copyright""").containsMatchIn(mit))
        }
        assertTrue("Permission is hereby granted, free of charge" in mit)
        assertTrue("THE SOFTWARE IS PROVIDED \"AS IS\"" in mit)
    }

    @Test
    fun laListaEsLaDeCargo() {
        // The same order and format as scripts/nucleo/licencias-crates.sh (sorted by name and version).
        val list = crates()
        assertEquals(list.sortedWith(compareBy({ it.first }, { it.second })), list)
        val gradle = read("gradle/nucleo.gradle.kts")
        assertTrue("checkCrateLicenses compares NOTICE with the script", "checkCrateLicenses" in gradle && "licencias-crates.sh" in gradle)
        // I-2 of the branch review of part 0: `check` alone is never run, so the CI and CLAUDE.md name the task.
        val ci = read(".github/workflows/build-apk.yml")
        assertTrue("the CI runs checkCrateLicenses", Regex("""run: \./gradlew [^\n]*:app:checkCrateLicenses""").containsMatchIn(ci))
        assertTrue("CLAUDE.md runs checkCrateLicenses", Regex("""\./gradlew [^\n]*:app:checkCrateLicenses""").containsMatchIn(read("CLAUDE.md")))
    }

    /** O-1 to O-3 and O-5 of the licence gate: what cargo deny does not see (the standard library and the NDK). */
    @Test
    fun laBibliotecaEstandarYElNdkEstanAtribuidos() {
        val notice = read("NOTICE")
        val screen = read("app/src/main/java/app/seguridad/ui/screens/LicensesScreen.kt")
        val mit = read("app/src/main/assets/licenses/mit-rust.txt")
        for (std in listOf("addr2line", "adler2", "gimli", "hashbrown", "libc", "miniz_oxide", "object", "rustc-demangle", "compiler_builtins")) {
            assertTrue("$std named in NOTICE", Regex("""\b${Regex.escape(std)}\b""").containsMatchIn(notice))
            assertTrue("$std named in Licencias", Regex("""\b${Regex.escape(std)}\b""").containsMatchIn(screen))
        }
        assertTrue("compiler_builtins has its MIT notice", Regex("""(?m)^compiler_builtins\b.*Copyright""").containsMatchIn(mit))
        assertTrue("libm has its MIT notice", Regex("""(?m)^libm\b.*Copyright""").containsMatchIn(mit) && "Sun Microsystems" in mit)
        val unicode = read("app/src/main/assets/licenses/unicode-3.0.txt")
        assertTrue("the Unicode-3.0 text", "UNICODE LICENSE V3" in unicode && "Unicode, Inc." in unicode)
        assertTrue("Licencias links it", "\"unicode-3.0.txt\"" in screen && "Unicode-3.0" in notice)
        val llvm = read("app/src/main/assets/licenses/llvm-ndk.txt")
        assertTrue("the LLVM exceptions", "LLVM Exceptions to the Apache 2.0 License" in llvm)
        assertTrue("the legacy NCSA notice", "Copyright (c) 2003-2019 University of Illinois at Urbana-Champaign." in llvm)
        assertTrue("the compiler-rt notice", "The compiler_rt library is dual licensed" in llvm)
        assertTrue("Licencias links it", "\"llvm-ndk.txt\"" in screen)
    }

    /** R-3 of the licence gate: a new toolchain or NDK fails here until NOTICE, Licencias and the texts are reviewed. */
    @Test
    fun laVersionDeRustYDelNdkEsLaFijada() {
        val rust = Regex("""channel = "([0-9.]+)"""").find(read("nucleo/rust-toolchain.toml"))!!.groupValues[1]
        val ndk = Regex("""val nucleoNdkFijado = "([0-9.]+)"""").find(read("gradle/nucleo.gradle.kts"))!!.groupValues[1]
        val notice = read("NOTICE")
        val screen = read("app/src/main/java/app/seguridad/ui/screens/LicensesScreen.kt")
        assertTrue("NOTICE names Rust $rust", "Rust $rust" in notice)
        assertTrue("Licencias names Rust $rust", "Biblioteca estándar de Rust $rust" in screen)
        assertTrue("mit-rust.txt names Rust $rust", "Rust $rust" in read("app/src/main/assets/licenses/mit-rust.txt"))
        assertTrue("unicode-3.0.txt names Rust $rust", "Rust $rust" in read("app/src/main/assets/licenses/unicode-3.0.txt"))
        assertTrue("NOTICE names the NDK $ndk", "NDK $ndk" in notice)
        assertTrue("llvm-ndk.txt is from the NDK $ndk", "NDK $ndk" in read("app/src/main/assets/licenses/llvm-ndk.txt").lineSequence().first())
    }

    /** 3.0, part 1 (task 1.1): the list is the union of the three ABIs, and the licences chosen among several are fixed. */
    @Test
    fun laListaUneLasTresAbiYLasLicenciasElegidas() {
        val script = read("scripts/nucleo/licencias-crates.sh")
        for (abi in listOf("aarch64-linux-android", "armv7-linux-androideabi", "x86_64-linux-android")) {
            assertTrue("the script looks at $abi", abi in script)
        }
        val list = crates().associateBy { it.first }
        // The dependencies by platform: cpufeatures and libc are not in every ABI, so one ABI alone would miss them.
        assertTrue("cpufeatures (aarch64 and x86_64) is attributed", list.containsKey("cpufeatures"))
        assertTrue("libc (aarch64) is attributed", list.containsKey("libc"))
        // password-hash and phc are in Cargo.lock but off (argon2 without its password-hash feature): not in the .so.
        assertTrue("an off optional dependency is not attributed", !list.containsKey("password-hash") && !list.containsKey("phc"))
        assertEquals("RA-3: blake3 under Apache-2.0", "Apache-2.0", list["blake3"]?.third)
        assertEquals("constant_time_eq under Apache-2.0", "Apache-2.0", list["constant_time_eq"]?.third)
        for (name in listOf("aes-gcm", "chacha20poly1305", "twofish-tablas", "serpent", "camellia", "argon2", "scrypt", "pbkdf2", "hkdf", "hmac", "sha1", "sha2", "sha3", "blake2", "blake3")) {
            assertTrue("$name is a crate of the .so", list.containsKey(name))
        }
    }

    /** 3.0, part 2 (task 2.1): the crates of the public key and of the NFC, with their exact features, and the 17 of the .so. */
    @Test
    fun losCratesDeLaClavePublicaYDelNfc() {
        val cargo = read("nucleo/Cargo.toml").substringAfter("\n[dependencies]\n").substringBefore("\n[").lines().map { it.substringBefore(" #") }
        val declared = listOf(
            """hpke = { version = "0.15.3", default-features = false, features = ["mlkem", "x25519", "chacha", "alloc"] }""",
            // R16-3: exactly 0.3.7; 0.3.8 brings AVX2 and NEON with unsafe. It is looked at again in part 7.
            """ml-kem = { version = "=0.3.7", default-features = false, features = ["zeroize"] }""",
            """ed25519-dalek = { version = "3.0.0", default-features = false, features = ["fast", "zeroize", "digest"] }""",
            """x25519-dalek = { version = "3.0.0", default-features = false, features = ["static_secrets", "zeroize"] }""",
            // Without `lizard`, which brings MIT code of another holder: turning it on goes back to the Abogado.
            """curve25519-dalek = { version = "5.1.0", default-features = false, features = ["zeroize"] }""",
            // R17-2: no features, so never the random generator of the system.
            """rand_core = { version = "0.10.1", default-features = false }""",
            """unicode-normalization = { version = "0.1.26", default-features = false }""",
        )
        for (line in declared) assertTrue("nucleo/Cargo.toml declares $line", line in cargo)
        val list = crates().associate { it.first to it.third }
        val apache = listOf("ed25519", "hpke", "kem", "ml-kem", "module-lattice", "num-traits", "rand_core", "shake", "signature", "tinyvec", "turboshake", "x-wing")
        for (name in apache) assertEquals("$name is used under Apache-2.0", "Apache-2.0", list[name])
        for (name in BSD) assertEquals("$name is under BSD-3-Clause", "BSD-3-Clause", list[name])
        assertEquals("(MIT OR Apache-2.0) AND Unicode-3.0", list["unicode-normalization"])
        // Part 3 (O-3 of the Abogado): the random generator of the system, only as a direct dependency of the core and with no features.
        assertTrue("getrandom is fixed", """getrandom = { version = "=0.4.4", default-features = false }""" in cargo)
        assertEquals("getrandom is used under Apache-2.0", "Apache-2.0", list["getrandom"])
        // What must not be in the .so (this list is the one of cargo tree, checkCrateLicenses): fiat-crypto and the macros, which are
        // in Cargo.lock and are not linked, and the generators in user space.
        for (name in listOf("rand", "fiat-crypto", "curve25519-dalek-derive", "zeroize_derive")) assertTrue("$name is not in the .so", name !in list)
        val bans = read("nucleo/deny.toml").substringAfter("\n[bans]\n").substringBefore("\n[")
        for (name in listOf("curve25519-dalek", "ml-kem", "poly1305", "subtle", "x-wing")) {
            assertTrue("only one version of $name", "    { crate = \"$name\", deny-multiple-versions = true }," in bans.lines())
        }
    }

    /**
     * 3.0, part 2 (task 2.1; O-2, O-3 and R-1 of the Abogado): each notice is the one of the published crate, byte for byte,
     * after its header line. The crate is the one that Cargo.lock fixes, in cargo's registry, so another version fails here
     * until its text is copied again. The LICENSE of curve25519-dalek does not have the notice of The Go Authors: it is in its
     * ACKNOWLEDGEMENTS.md.
     */
    @Test
    fun losTextosDeLasLicenciasSonLosDeLosCrates() {
        val screen = read("app/src/main/java/app/seguridad/ui/screens/LicensesScreen.kt")
        val versions = crates().associate { it.first to it.second }
        fun bsdHeader(name: String) = "BSD 3-Clause License: $name ${versions[name]}, a crate of the Rust core of Clavero (libclavero_nucleo.so), used under this licence.\n\n"
        fun check(asset: String, expected: ByteArray) {
            assertArrayEquals("$asset is the text of the crate", expected, File(repo, "app/src/main/assets/licenses/$asset").readBytes())
            assertTrue("Licencias links $asset", "\"$asset\"" in screen)
        }
        for (name in BSD - "curve25519-dalek") {
            check("bsd-3-clause-$name.txt", bsdHeader(name).toByteArray() + published(name, versions.getValue(name), "LICENSE"))
        }
        val dalek = versions.getValue("curve25519-dalek")
        val acknowledgements = published("curve25519-dalek", dalek, "ACKNOWLEDGEMENTS.md").toString(Charsets.UTF_8)
        val go = GO_AUTHORS + acknowledgements.substringAfter("\n```\n$GO_AUTHORS", "").substringBefore("```\n")
        assertTrue("the whole notice of The Go Authors", go.endsWith("EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.\n"))
        val portions = "\nPortions of curve25519-dalek were originally derived from Adam Langley's Go ed25519 implementation, found at https://github.com/agl/ed25519/, under the following licence:\n\n"
        check("bsd-3-clause-curve25519-dalek.txt", bsdHeader("curve25519-dalek").toByteArray() + published("curve25519-dalek", dalek, "LICENSE") + (portions + go).toByteArray())
        // R-1: said on its own too, so an update never loses it.
        assertTrue("The Go Authors", GO_AUTHORS in read("app/src/main/assets/licenses/bsd-3-clause-curve25519-dalek.txt"))
        check(
            "unicode-3.0-normalization.txt",
            "Unicode License v3: data tables of unicode-normalization ${versions["unicode-normalization"]}, a crate of the Rust core of Clavero (libclavero_nucleo.so).\n\n".toByteArray() +
                published("unicode-normalization", versions.getValue("unicode-normalization"), "LICENSE-UNICODE"),
        )
        val notice = read("NOTICE").replace(Regex("\\s+"), " ")
        assertTrue("NOTICE says which licence is used and where each notice is (O-4)",
            "unicode-normalization is used under Apache-2.0, and its data tables under Unicode-3.0 (unicode-3.0-normalization.txt). " +
                "subtle, curve25519-dalek, ed25519-dalek and x25519-dalek are under BSD-3-Clause, each with its own notice (bsd-3-clause-*.txt); " +
                "the one of curve25519-dalek includes the notice of The Go Authors." in notice)
    }

    /** The files under [raiz] that name the cfg that chooses the source of getrandom, by their path. */
    private fun eligenElMotor(raiz: File): List<String> {
        val compilado = setOf("nucleo/target", "nucleo/fuzz/target").map { File(raiz, it) }
        val sueltos = listOf("app/build.gradle.kts", "gradle.properties").map { File(raiz, it) }
        val dentro = listOf(".github", "gradle", "scripts", "nucleo").flatMap { dir -> File(raiz, dir).walk().onEnter { it !in compilado }.filter { it.isFile } }
        return (dentro + sueltos).filter { it.isFile && "getrandom_backend" in it.readText(Charsets.ISO_8859_1) }.filterNot { f ->
            // Only the comment of the review of the Abogado.
            f == File(raiz, "scripts/nucleo/avisos-revisados.txt") && f.readLines().filter { "getrandom_backend" in it }.all { it.startsWith("#") }
        }.map { it.relativeTo(raiz).invariantSeparatorsPath }
    }

    /**
     * 3.0, part 3 (task 3.8; R-1 of the Abogado): nobody chooses the source of getrandom, `--cfg getrandom_backend`. The one of
     * `rdrand` says that it is adapted from the Linux kernel, and the app takes its random bytes from the system.
     */
    @Test
    fun nadieEligeElMotorDeGetrandom() {
        assertEquals(emptyList<String>(), eligenElMotor(repo))
        val copia = java.nio.file.Files.createTempDirectory("motor").toFile()
        try {
            val motor = "--cfg getrandom_backend=\"rdrand\""
            val mal = listOf(".github/workflows/x.yml", "app/build.gradle.kts", "gradle.properties", "gradle/x.kts", "nucleo/.cargo/config.toml", "nucleo/fuzz/Cargo.toml", "scripts/nucleo/avisos-revisados.txt", "scripts/x.sh")
            for (f in mal + "nucleo/target/x" + "nucleo/fuzz/target/x") File(copia, f).apply { parentFile.mkdirs() }.writeText(motor)
            assertEquals(mal, eligenElMotor(copia).sorted())
            File(copia, "scripts/nucleo/avisos-revisados.txt").writeText("# $motor")
            assertEquals(mal - "scripts/nucleo/avisos-revisados.txt", eligenElMotor(copia).sorted())
        } finally {
            copia.deleteRecursively()
        }
    }

    /**
     * 3.0, part 2 (M-2 of the review of task 2.1): the features that are on are the reviewed ones, and checkCrateLicenses
     * compares them. A feature turned on out of the line of [dependencies] brings no new crate, so the list of NOTICE does not
     * see it: the script runs here on changed copies of nucleo/ and has to refuse them, naming the feature.
     */
    @Test
    fun lasFuncionesActivasSonLasRevisadas() {
        val gradle = read("gradle/nucleo.gradle.kts").substringAfter("tasks.register(\"checkCrateLicenses\")")
        assertTrue("checkCrateLicenses runs the script and has the list as input", "funciones-crates.sh" in gradle && "funciones-revisadas.txt" in gradle)
        val reviewed = read("scripts/nucleo/funciones-revisadas.txt").lines().filter { it.isNotBlank() && !it.startsWith("#") }
        val features = reviewed.flatMap { it.substringAfter("[").substringBefore("]").split(",") }
        for (name in listOf("lizard", "legacy_compatibility", "getrandom", "sys_rng", "serde")) assertTrue("$name is not on", name !in features)

        val copy = java.nio.file.Files.createTempDirectory("nucleo").toFile()
        try {
            val source = File(repo, "nucleo")
            source.walk().onEnter { it != File(source, "target") }.filter { it.isFile }
                .forEach { it.copyTo(File(copy, it.relativeTo(source).path)) }
            fun run(): Pair<Int, String> {
                val process = ProcessBuilder("bash", File(repo, "scripts/nucleo/funciones-crates.sh").path, copy.path).directory(repo).redirectErrorStream(true).start()
                val out = process.inputStream.bufferedReader().readText()
                return process.waitFor() to out
            }
            val manifest = File(copy, "Cargo.toml")
            val lock = File(copy, "Cargo.lock")
            val same = run()
            assertEquals("the unchanged copy passes: ${same.second}", 0, same.first)

            fun refuses(feature: String, change: () -> Unit) {
                val before = manifest.readText() to lock.readText()
                change()
                assertTrue("the copy changes", before != manifest.readText() to lock.readText())
                val bad = run()
                assertTrue("it refuses $feature: ${bad.second}", bad.first != 0 && Regex("""(?m)^\+\S+ \S+ \[[^]]*\b$feature\b""").containsMatchIn(bad.second))
                manifest.writeText(before.first)
                lock.writeText(before.second)
            }
            refuses("lizard") {
                manifest.appendText("\n[target.\"cfg(unix)\".dependencies]\ncurve25519-dalek = { version = \"5.1.0\", default-features = false, features = [\"lizard\"] }\n")
            }
            // Only for one ABI of the three.
            refuses("legacy_compatibility") {
                manifest.appendText("\n[target.armv7-linux-androideabi.dependencies]\ned25519-dalek = { version = \"3.0.0\", default-features = false, features = [\"legacy_compatibility\"] }\n")
            }
            refuses("sys_rng") {
                manifest.writeText(manifest.readText().replace("\"chacha\", \"alloc\"]", "\"chacha\", \"alloc\", \"getrandom\"]"))
                val text = lock.readText()
                val hpke = text.indexOf("name = \"hpke\"\n")
                val at = text.indexOf(" \"hkdf\",\n", hpke)
                lock.writeText(text.substring(0, at) + " \"getrandom\",\n" + text.substring(at))
            }
        } finally {
            copy.deleteRecursively()
        }
    }

    /** The bytes of [path] in the published crate [name] [version], from the sources that cargo has for nucleo/Cargo.lock. */
    private fun published(name: String, version: String, path: String): ByteArray {
        val manifest = Regex("\"manifest_path\":\"([^\"]*/${Regex.escape("$name-$version")})/Cargo\\.toml\"").find(metadata)
        assertTrue("cargo metadata has $name $version", manifest != null)
        return File(manifest!!.groupValues[1], path).readBytes()
    }

    private val metadata: String by lazy {
        val process = ProcessBuilder("cargo", "metadata", "--locked", "--format-version", "1", "--manifest-path", File(repo, "nucleo/Cargo.toml").path)
            .directory(repo).redirectError(ProcessBuilder.Redirect.INHERIT).start()
        val out = process.inputStream.bufferedReader().readText()
        assertEquals("cargo metadata", 0, process.waitFor())
        out
    }

    /** 3.0, part 1 (task 1.1): blake3 without C code in the three ABIs, and clippy pedantic in the CI. */
    @Test
    fun blake3NoLlevaCodigoEnCYLaCiMiraClippyPedantic() {
        val ci = read(".github/workflows/build-apk.yml")
        assertTrue("the CI checks blake3", "comprobar-blake3.sh target" in ci)
        assertTrue("clippy pedantic", "-D warnings -W clippy::pedantic" in ci)
        val script = read("scripts/nucleo/comprobar-blake3.sh")
        assertTrue("it looks for link-lib and *_ffi", "rustc-link-" in script && "_ffi" in script)
        // Task 1.1 bis (the director's ruling of 9-12-2026): every argument, every rule, spaces before an instruction.
        assertTrue("it checks every directory it gets", "for raiz in \"\$@\"" in script)
        assertTrue("rustc-flags and blake3_neon too", "rustc-flags" in script && "blake3_neon" in script)
        assertTrue("an instruction with spaces before it", "^[[:space:]]*cargo::?" in script)
        // The CI step checks why a fake output fails (as the marker step does), a pure output passes, and an empty
        // directory fails; and the build job checks the blake3 of the .so its APK carries (gradle/nucleo.gradle.kts).
        val step = ci.substringAfter("- name: blake3 has no C code in the three ABIs").substringBefore("\n      - name:")
        assertTrue("the step checks the reason", "grep -qF \"\$motivo\"" in step)
        for (rule in listOf("rustc-link-lib", "rustc-link-arg", "rustc-cdylib-link-arg", "rustc-flags", "_ffi", "blake3_neon")) assertTrue("a fake output for $rule", rule in step)
        // Review M-6 (the director's ruling of 9-12-2026): the cdylib alias of rustc-link-arg is refused, and a failing
        // find fails the check (closed), with a fake find in the step that shows it.
        assertTrue("the cdylib alias is a rule", "cargo::?rustc-(link-|cdylib-link-arg)" in script)
        assertTrue("a failing find fails closed", "find failed" in script && "find failed" in step)
        assertTrue("an output that cannot be read fails", "cannot be read" in script)
        assertTrue("both layouts", "build/blake3/0/run/stdout" in step && "build/blake3-0/output" in step)
        assertTrue("a pure output passes", "CARGO_FEATURE_PURE" in step)
        assertTrue("an empty directory fails for that reason", "no build/blake3" in step)
        val build = ci.substringAfter("\n  build:\n").substringBefore("\n  dependency-metadata:")
        assertTrue("the build job checks its own core", "run: bash scripts/nucleo/comprobar-blake3.sh nucleo/target/android" in build)
        assertTrue("blake3 is pure", "\"pure\"" in read("nucleo/Cargo.toml").lines().first { it.startsWith("blake3") })
    }

    /**
     * 3.0, part 1 (task 1.9 bis; O-3 to O-7 of the Abogado): twofish-tablas, the only component of the .so that Clavero
     * modifies, says so where it is attributed and in the copy, keeps its two licences, and its tables rest on the check
     * of the CI: the published crate plus the patch.
     */
    @Test
    fun laCopiaDeTwofishDiceQueEstaModificada() {
        val notice = read("NOTICE").replace(Regex("\\s+"), " ")
        val screen = read("app/src/main/java/app/seguridad/ui/screens/LicensesScreen.kt")
        assertTrue("NOTICE", "twofish-tablas is not from crates.io: it is a modified copy of the crate twofish 0.8.0 of RustCrypto" in notice)
        assertTrue("NOTICE: its own licence, without section 7", "are available under MIT OR Apache-2.0, without the additional terms of section 7 above" in notice)
        assertTrue("Licencias", "Component(\"twofish-tablas (copia modificada del crate twofish 0.8.0 de RustCrypto)\", \"Apache-2.0\"" in screen)
        assertTrue("RustCrypto does not endorse it", "RustCrypto no ha publicado, revisado ni avalado esta copia." in screen && "has not published, reviewed or endorsed this copy" in notice)
        // The published crate, the oracle of the tests, is not in the .so.
        assertTrue(crates().none { it.first == "twofish" })

        val copy = "nucleo/terceros/twofish-tablas"
        assertTrue("LICENSE-APACHE", "Version 2.0, January 2004" in read("$copy/LICENSE-APACHE"))
        assertTrue("LICENSE-MIT", "Copyright (c) 2017 Alexander Krotov" in read("$copy/LICENSE-MIT") && "Permission is hereby granted, free of charge" in read("$copy/LICENSE-MIT"))
        for (modified in listOf("src/lib.rs", "Cargo.toml")) {
            val head = read("$copy/$modified").lines().take(2)
            assertTrue("$modified: SPDX", head[0].endsWith(" SPDX-License-Identifier: MIT OR Apache-2.0"))
            assertTrue("$modified: MODIFIED FILE (Apache-2.0, art. 4.b)", " MODIFIED FILE: " in head[1])
        }
        assertTrue("never published", Regex("(?m)^publish = false$").containsMatchIn(read("$copy/Cargo.toml")))
        // The sum the check starts from is the one of the published crate that Cargo.lock keeps (dev-dependency).
        val lock = read("nucleo/Cargo.lock").substringAfter("\nname = \"twofish\"\n").substringBefore("\n[[package]]")
        val sum = Regex("(?m)^checksum = \"([0-9a-f]{64})\"$").find(lock)!!.groupValues[1]
        assertTrue("CAMBIOS.md gives that sum", "`$sum`" in read("$copy/CAMBIOS.md"))
        assertTrue("twofish 0.8.0, exactly", Regex("(?m)^twofish = \"=0\\.8\\.0\"$").containsMatchIn(read("nucleo/Cargo.toml").substringAfter("\n[dev-dependencies]\n").substringBefore("\n[")))

        // R14-12 (19B-4): the only crates by path are the core and the copy, and the core compiles the copy of terceros/.
        val byPath = read("nucleo/Cargo.lock").split("\n[[package]]\n").drop(1).filter { "\nsource = " !in it }
            .map { Regex("^name = \"([^\"]+)\"\n").find(it)!!.groupValues[1] }
        assertEquals("the packages of nucleo/Cargo.lock without a source", listOf("clavero_nucleo", "twofish-tablas"), byPath)
        assertEquals("the dependency on the copy",
            listOf("twofish_tablas = { package = \"twofish-tablas\", path = \"terceros/twofish-tablas\", version = \"0.8.0\", features = [\"zeroize\"] }"),
            read("nucleo/Cargo.toml").lines().filter { "twofish-tablas\"" in it })

        val ci = read(".github/workflows/build-apk.yml")
        val step = ci.substringAfter("- name: The copy of twofish is the published crate plus its patch").substringBefore("\n      - name:")
        assertTrue("the CI checks the copy and runs its tests", "          bash scripts/nucleo/comprobar-twofish.sh --tests\n" in step)
        assertTrue("and that the check catches each change", listOf("rm twofish-tablas/src/consts.rs", "rm twofish-tablas.patch", "chmod +x", "Cargo.lock", "build.rs").all { it in step })
        // R14-12 (19B-1): the manifest whole, each barrier on its own, the graph of nucleo/ and the configuration of cargo.
        for (case in listOf("\\\"build\\\" = ", "npath = ", " [build-dependencies]", "license = ", "../otra", "otro/Cargo.toml", ", optional = true", "../.cargo/config.toml", "proc-macro = true",
            "sin_sha_rechaza \"\$build\"", "sin_sha_rechaza \"\$lib\"", "the targets of the copy are not", "the crates by path of nucleo/ are not", "tracks a configuration of cargo", "configuration of cargo on disk")) {
            assertTrue("the CI tries the case $case", case in step)
        }
        assertTrue("for its reason", "grep -qF \"\$2\" <<< \"\$salida\"" in step)
        // 19B-3: before anything of that job compiles the copy.
        val steps = Regex("(?m)^      - name: (.*)$").findAll(ci.substringAfter("\n  nucleo:\n")).map { it.groupValues[1] }.take(4).toList()
        assertEquals("the order of the job nucleo", listOf("Install the toolchains and the tools", "Install the Android SDK and NDK, each with its SHA-256", "The copy of twofish is the published crate plus its patch", "Format and clippy"), steps)
        // R14-13 (19B-2): the advisories of the development dependencies, twofish among them, fail too, and fail closed.
        val deny = ci.substringAfter("- name: Advisories, with the development dependencies too (cargo-deny)").substringBefore("\n      - name:")
        val copyOfDeny = "\"\$RUNNER_TEMP/deny-dev.toml\""
        assertTrue("a copy of deny.toml with them", "sed 's/^exclude-dev = true$/exclude-dev = false/' deny.toml > $copyOfDeny\n" in deny)
        assertTrue("it fails closed", "          grep -qx 'exclude-dev = false' $copyOfDeny\n" in deny)
        assertTrue("only the advisories", "          cargo deny --locked --config $copyOfDeny check advisories\n" in deny)
        assertTrue("deny.toml keeps the line and the rules", listOf("exclude-dev = true", "yanked = \"deny\"", "unmaintained = \"all\"", "unsound = \"all\"").all { it in read("nucleo/deny.toml").lines() })
        // 19B-10: --config in the command could replace the copy without the script seeing it. Only cargo deny has one.
        assertTrue("no --config where Gradle builds the core", "--config" !in read("gradle/nucleo.gradle.kts"))
        assertEquals("the only --config of the CI is the one of cargo deny",
            listOf("cargo deny --locked --config $copyOfDeny check advisories"), ci.lines().filter { "--config" in it }.map { it.trim() })
        // A change in the copy builds the .so again and runs the licence check again (R-3).
        assertEquals("cargoHost, cargoAndroid and checkCrateLicenses", 3, Regex("""inputs\.dir\(File\(nucleoDir, "terceros"\)\)""").findAll(read("gradle/nucleo.gradle.kts")).count())
    }

    /** R-5 of the licence gate of part 1 (O-1): the BearSSL notice of the code of polyval, MIT, in the app. */
    @Test
    fun elAvisoDeBearSslEstaMientrasPolyvalEste() {
        assumeTrue("polyval is in the .so", crates().any { it.first == "polyval" })
        val mit = read("app/src/main/assets/licenses/mit-rust.txt")
        assertTrue("BearSSL notice (Thomas Pornin)", Regex("""(?m)^polyval\b.*BearSSL.*Copyright \(c\) 2016 Thomas Pornin""").containsMatchIn(mit))
        assertTrue("the notice of HPCrypt, named in the source of polyval", Regex("""(?m)^polyval\b.*HPCrypt.*Copyright \(c\) 2024 HPCrypt Contributors""").containsMatchIn(mit))
        assertTrue("NOTICE names BearSSL", "BearSSL" in read("NOTICE"))
        assertTrue("Licencias names BearSSL", "BearSSL" in read("app/src/main/java/app/seguridad/ui/screens/LicensesScreen.kt"))
    }

    /** R-3: the sweep of the headers of the sources is a gate: a notice that is not reviewed fails. */
    @Test
    fun elBarridoDeCabecerasEsUnaPuerta() {
        val script = read("scripts/nucleo/barrido-cabeceras.sh")
        assertTrue("it looks for the notices", listOf("copyright", "adapted from", "derived from", "ported from", "based on").all { it in script })
        val reviewed = read("scripts/nucleo/avisos-revisados.txt").lines().filter { it.isNotBlank() && !it.startsWith("#") }
        assertTrue("the BearSSL files are reviewed", reviewed.any { it.startsWith("polyval-0.7.3 src/field_element/mul32.rs") })
        val gradle = read("gradle/nucleo.gradle.kts")
        assertTrue("the gradle task runs it and has it as input", gradle.split("barrido-cabeceras.sh").size > 2 && "avisos-revisados.txt" in gradle)
        // It really runs: with the real list it passes, and with an empty list it fails naming the files (a gate that opens).
        fun sweep(list: String?): Pair<Int, String> {
            val pb = ProcessBuilder("bash", File(repo, "scripts/nucleo/barrido-cabeceras.sh").path).directory(repo).redirectErrorStream(true)
            if (list != null) {
                pb.environment()["AVISOS_REVISADOS"] = list
                pb.environment()["BARRIDO_PRUEBA"] = "1"
            }
            val p = pb.start()
            val out = p.inputStream.bufferedReader().readText()
            return p.waitFor() to out
        }
        val ok = sweep(null)
        assertEquals(ok.second, 0, ok.first)
        // The override is for tests only: without BARRIDO_PRUEBA=1 the script ignores it, and the gradle task clears both.
        val emptyList = File.createTempFile("avisos", ".txt")
        try {
            val pb = ProcessBuilder("bash", File(repo, "scripts/nucleo/barrido-cabeceras.sh").path).directory(repo).redirectErrorStream(true)
            pb.environment()["AVISOS_REVISADOS"] = emptyList.path
            val p = pb.start()
            val out = p.inputStream.bufferedReader().readText()
            assertEquals("AVISOS_REVISADOS alone must not weaken the gate: $out", 0, p.waitFor())
        } finally {
            emptyList.delete()
        }
        assertTrue("the gradle task removes AVISOS_REVISADOS and BARRIDO_PRUEBA from the sweep's environment",
            gradle.contains("environment().remove(\"AVISOS_REVISADOS\")") && gradle.contains("environment().remove(\"BARRIDO_PRUEBA\")"))
        val empty = File.createTempFile("avisos", ".txt")
        try {
            val bad = sweep(empty.path)
            assertTrue("an empty allow-list fails: ${bad.second}", bad.first != 0 && "polyval-0.7.3 src/field_element/mul32.rs" in bad.second)
        } finally {
            empty.delete()
        }
    }

    /** O-2 and O-3 of the licence gate: no false «también con la licencia MIT» and blake3 is not RustCrypto. */
    @Test
    fun losTextosDeLasPrimitivasSonExactos() {
        val screen = read("app/src/main/java/app/seguridad/ui/screens/LicensesScreen.kt")
        assertTrue("O-2", "Salvo blake3 y constant_time_eq, se ofrecen también con la licencia MIT" in screen)
        assertTrue("O-3", "the RustCrypto crates aes, aes-gcm" in read("NOTICE") && "RustCrypto crates of the primitives" !in read("NOTICE"))
    }

    private companion object {
        val BSD = listOf("curve25519-dalek", "ed25519-dalek", "subtle", "x25519-dalek")
        const val GO_AUTHORS = "Copyright (c) 2012 The Go Authors. All rights reserved.\n"
    }
}
