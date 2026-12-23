// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.tools

import app.seguridad.imports.IMPORT_TRADEMARKS
import app.seguridad.imports.OTHER_PRODUCT_NAMES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * 3.0, task P.8 (O-1, O-2 and R-1 of the Abogado for the start of parts P and 0 bis): the notes of each version, in
 * docs/versiones/, are checked as they are published, with scripts/publicar/bloque-notas.md after them and filled in by the
 * code of publicar.py itself. They go inside the tag, so an error seen after it would cost a version: firma waits for this test.
 */
class NotasDeVersionTest {
    @get:Rule val tmp = TemporaryFolder()

    private val repo: File = generateSequence(File(".").absoluteFile) { it.parentFile }
        .first { File(it, ".github/workflows/build-apk.yml").isFile }
    private val folder = File(repo, "docs/versiones")
    private val block = File(repo, "scripts/publicar/bloque-notas.md")
    private val fingerprint = Regex("""UPLOAD_CERT_SHA256: ([0-9A-F]{64})""").find(File(repo, ".github/workflows/build-apk.yml").readText())!!.groupValues[1].lowercase()

    private val licence = "**Licencia:** GPL-3.0-only, sin ninguna garantía. Copyright (C) 2026 Egt17baa. El texto está en `LICENSE.txt`; los " +
        "términos adicionales y los avisos de terceros, en `NOTICE.txt`."
    private fun source(tag: String, version: String) = "**Código fuente de esta versión:** la etiqueta " +
        "[$tag](https://github.com/Egt17baa/Seguridad/tree/$tag) y el archivo `Clavero-$version-source.tar.gz`. Las versiones exactas " +
        "de las bibliotecas que usa están, dentro de ese archivo, en `nucleo/Cargo.lock` (crates.io) y en los archivos de Gradle " +
        "(Google Maven y Maven Central)."
    private val certificate = "**Huella SHA-256 del certificado de firma:** `$fingerprint`"

    private val pwned = "La app solo se conecta a internet si pulsas «¿Filtrada?» o «Comprobar filtraciones de los accesos». Envía a Have I " +
        "Been Pwned (api.pwnedpasswords.com) los 5 primeros caracteres de la huella SHA-1 de cada contraseña, nunca la contraseña. " +
        "Ese servicio ve además tu dirección IP y el nombre y la versión de la app."
    private val reproducible = listOf(
        "La CI compila dos veces el APK sin firmar, la segunda desde el archivo de fuentes y en otra carpeta, y no sigue si no salen " +
            "idénticos. El APK publicado es ese, con la firma añadida. Para repetirlo, compila el archivo de fuentes y compáralo con " +
            "`scripts/publicar/comprobar-firma.py`.",
        "GitHub genera una atestación de cada *release* inmutable, con su etiqueta, su commit y sus archivos. Dice qué se publicó y que no " +
            "ha cambiado; no dice que la app no tenga fallos.",
    )

    /** What O-2 forbids. */
    private val neverSaid = listOf("compilación verificada", "certificada", "garantizada", "verificada por github", "por terceros", "independiente")

    /** The body of the release as `redacta` of publicar.py writes it, or why it refuses it. */
    private fun body(tag: String, notes: File, block: File): Result<String> {
        val script = """
            import importlib.util, sys
            from pathlib import Path
            sys.dont_write_bytecode = True
            spec = importlib.util.spec_from_file_location("publicar", sys.argv[1])
            m = importlib.util.module_from_spec(spec)
            spec.loader.exec_module(m)
            tag = sys.argv[2]
            files = {n: (b"", "ab" * 32) for n in (f"Clavero-{tag}.apk", f"Clavero-{tag}.apk.sha256", f"Clavero-{tag[1:]}-source.tar.gz", "LICENSE.txt", "NOTICE.txt")}
            try:
                sys.stdout.buffer.write(m.redacta(Path(sys.argv[3]), Path(sys.argv[4]), tag, files).encode())
            except m.Fallo as x:
                sys.stdout.buffer.write(str(x).encode())
                sys.exit(3)
        """.trimIndent()
        val out = File(tmp.root, "body")
        val p = ProcessBuilder("python3", "-I", "-c", script, File(repo, "scripts/publicar/publicar.py").path, tag, notes.path, block.path)
            .redirectErrorStream(true).redirectOutput(out).start()
        assertTrue(p.waitFor(60, TimeUnit.SECONDS))
        val text = out.readText()
        assertTrue(text, p.exitValue() in listOf(0, 3))
        return if (p.exitValue() == 0) Result.success(text) else Result.failure(Exception(text))
    }

    /** What is wrong with the notes of [tag] as they would be published; empty if nothing. */
    private fun problems(tag: String, notes: File, block: File = this.block): List<String> {
        val text = body(tag, notes, block).getOrElse { return listOf(it.message!!) }
        val out = ForbiddenWords.problems(text).toMutableList()
        val flat = ForbiddenWords.normalise(text)
        out += neverSaid.filter { it in flat }
        // The other apps are named only to say which format is read, and with the line of the trademarks (R31 of 1.4.0).
        val withoutMaven = flat.replace("(google maven y maven central)", "")
        val named = OTHER_PRODUCT_NAMES.filter { it in withoutMaven }
        if (named.isNotEmpty() && ForbiddenWords.normalise(IMPORT_TRADEMARKS) !in flat) out += "names $named without the line of the trademarks"
        if ("pwned" in flat && ForbiddenWords.normalise(pwned) !in flat) out += "Have I Been Pwned without the text of R-1"
        for (left in listOf("pendiente", "x.y.z", "todo:", "tbd")) if (left in flat) out += "left: $left"
        val paragraphs = text.split("\n\n").map { it.trim() }
        for (p in listOf(licence, source(tag, tag.drop(1)), certificate)) if (paragraphs.count { it == p } != 1) out += "not once, whole: ${p.take(40)}"
        val prints = Regex("""huella sha-256 del certificado[^`]*`([^`]*)`""").findAll(flat).map { it.groupValues[1] }.toList()
        if (prints != listOf(fingerprint)) out += "fingerprint: $prints"
        val sums = Regex("""(?m)^([0-9a-f]{64})  (\S+)$""").findAll(text).map { it.groupValues[2] }.toList()
        if (sums != listOf("Clavero-$tag.apk", "Clavero-${tag.drop(1)}-source.tar.gz", "LICENSE.txt", "NOTICE.txt")) out += "sums: $sums"
        if (text.indexOf("ab".repeat(32)) < text.indexOf(certificate)) out += "the sums do not go after the block"
        return out
    }

    private fun notes(text: String) = File(tmp.root, "notas.md").apply { writeText(text) }

    private val good = "Clavero 3.0.0 cambia por dentro: la criptografía pasa a un núcleo nuevo.\n\n- Antes de actualizar, exporta una copia.\n"

    @Test fun theNotesOfEveryVersionCanBePublished() {
        val files = folder.listFiles()!!.map { it.name }.toSet() - "README.md"
        for (name in files) {
            assertTrue(name, Regex("""v(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.md""").matches(name))
            assertEquals(name, emptyList<String>(), problems(name.removeSuffix(".md"), File(folder, name)))
        }
    }

    @Test fun inventedNotesPassAndWhatMustNotBeThereIsFound() {
        assertEquals(emptyList<String>(), problems("v3.0.0", notes(good)))
        assertEquals(emptyList<String>(), problems("v3.0.0", notes("$good\n${reproducible.joinToString("\n\n")}\n\n$pwned\n")))
        assertEquals(emptyList<String>(), problems("v3.0.0", notes("$good\nLee el CSV de Bitwarden. $IMPORT_TRADEMARKS\n")))
        for (bad in listOf(
            "Es seguro.", "Garantiza tus datos.", "Lee el CSV de Bitwarden.", "PENDIENTE: la fecha", "Clavero {version}", "Clavero vX.Y.Z",
            "Compilación\nverificada.", "Versión certificada.", "Privacidad garantizada.", "Verificada por GitHub.", "Revisada por terceros.", "Auditoría independiente.",
            "Consulta Have I Been Pwned.", "Huella SHA-256 del certificado: `${"cd".repeat(32)}`", licence,
        )) assertTrue(bad, problems("v3.0.0", notes("$good\n$bad\n")).isNotEmpty())
        assertTrue("empty", problems("v3.0.0", notes("\n")).isNotEmpty())
    }

    @Test fun theBlockSaysWhatTheLicenceAsksFor() {
        val text = block.readText()
        for (p in listOf(licence, source("{etiqueta}", "{version}"), certificate)) assertTrue(p, p in text.split("\n\n").map { it.trim() })
        fun altered(from: String, to: String): File {
            assertTrue(from, from in text)
            return File(tmp.root, "bloque.md").apply { writeText(text.replaceFirst(from, to)) }
        }
        for ((from, to) in listOf(
            "sin ninguna garantía" to "sin garantía", "/tree/{etiqueta}" to "/tree/main", "`nucleo/Cargo.lock` (crates.io)" to "crates.io",
            fingerprint to "c0014df66f103a436485115fe0880512c9f05db39e0e3a94d659997ee9411834", "{sumas}" to "", "{sumas}" to "{sumas} {fecha}",
        )) assertTrue(to, problems("v3.0.0", notes(good), altered(from, to)).isNotEmpty())
        assertTrue("the sums first", problems("v3.0.0", notes(good), File(tmp.root, "b.md").apply { writeText("{sumas}\n\n" + text.replace("{sumas}", "")) }).isNotEmpty())
    }

    @Test fun theReadmeKeepsTheTextsThatAreReady() {
        val readme = File(folder, "README.md").readText()
        for (p in reproducible + pwned) assertTrue(p, "> $p" in readme.lines())
    }
}
