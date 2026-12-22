// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.0, part 0: source checks of the bridge (no jstring for a secret, no array elements). */
class NucleoFuenteTest {
    private fun repoFile(path: String): File {
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            val f = File(dir, path)
            if (f.exists() && File(dir, "nucleo").isDirectory) return f
            dir = dir.parentFile
        }
        error("$path not found")
    }

    /**
     * R-15 (the director's ruling on task 1.5): the `scrypt` crate can abort the process if the system does not give it
     * its memory, so nothing in the app calls the core's scrypt until part 5 decides that risk. Only the facade itself
     * (`app/seguridad/nucleo/`) may name it.
     */
    @Test
    fun nadieLlamaAlScryptDelNucleo() {
        val raiz = repoFile("app/src/main/java")
        val nucleo = File(raiz, "app/seguridad/nucleo").canonicalFile
        val llamada = Regex("""\bNucleo(?:Nativo)?\s*\.\s*scrypt\b|import\s+app\.seguridad\.nucleo\.Nucleo(?:Nativo)?\.scrypt\b""")
        val fuera = raiz.walk()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
            .filterNot { it.canonicalFile.startsWith(nucleo) }
            .filter { llamada.containsMatchIn(it.readText()) }
            .map { it.name }
            .toList()
        assertEquals("callers of the core's scrypt outside nucleo/ (R-15)", emptyList<String>(), fuera)
        // The check itself sees a call.
        assertTrue(llamada.containsMatchIn("val k = Nucleo.scrypt(pw, sal, 16, 1, 1, 32)"))
        assertTrue(llamada.containsMatchIn("NucleoNativo .scrypt("))
    }

    /**
     * 3.0, part 0 bis (task 0b.3): the entries of the test field are registered only with the feature prueba-campo, all of
     * them and with the signature Kotlin declares, and the app's own code never names them outside `NucleoNativo.kt`.
     */
    private fun puenteDelCampo(lib: String, jni: String, puente: String, fuentes: Map<String, String>): List<String> {
        val problemas = mutableListOf<String>()
        if ("#[cfg(feature = \"prueba-campo\")]\nmod prueba_campo;" !in lib) problemas += "lib.rs compiles prueba_campo without the feature"
        val registro = "    #[cfg(feature = \"prueba-campo\")]\n    metodos.extend(crate::prueba_campo::metodos());\n"
        if (registro !in jni) problemas += "jni/mod.rs does not register them, or not only with the feature"
        if (Regex("prueba_campo|probarCampo").findAll(jni.replace(registro, "")).any()) problemas += "jni/mod.rs names them somewhere else"
        val kotlin = Regex("""external fun (probarCampo\w+)\(([^)]*)\)(?:: (\w+))?""").findAll(fuentes.getValue("NucleoNativo.kt")).associate {
            val tipos = mapOf("Long" to "J", "Int" to "I", "Boolean" to "Z", "CharArray" to "[C", "ByteArray" to "[B", "" to "V")
            val entran = it.groupValues[2].split(",").filter(String::isNotBlank).joinToString("") { p -> tipos.getValue(p.substringAfter(":").trim()) }
            it.groupValues[1] to "($entran)${tipos.getValue(it.groupValues[3])}"
        }
        val rust = Regex("""jni_str!\("(probarCampo\w+)"\),\s*jni_str!\("([^"]+)"\)""").findAll(puente).associate { it.groupValues[1] to it.groupValues[2] }
        val nombres = listOf("Crear", "Soltar", "Confirmar", "Componer", "Terminar", "Borrar", "Vaciar", "Largo", "Leer", "Resumen").map { "probarCampo$it" }.toSet()
        if (kotlin.keys != nombres) problemas += "NucleoNativo.kt declares ${kotlin.keys}"
        if (rust != kotlin) problemas += "Rust registers $rust and Kotlin declares $kotlin"
        for ((nombre, texto) in fuentes) if (nombre != "NucleoNativo.kt" && "probarCampo" in texto) problemas += "$nombre names probarCampo"
        // Decision (a): the length is compared with the cap before anything is reserved, and in one place only.
        val copia = puente.substringAfter("fn copiar_del_teclado", "").substringBefore("\n}\n")
        val tope = copia.indexOf("if array.len(env)? > TOPE {")
        if (tope < 0 || tope > copia.indexOf("copiar_utf16(env, array)")) problemas += "the cap is not checked before copying"
        if (Regex("copiar_utf16\\(").findAll(puente).count() != 1) problemas += "an entry copies without the cap"
        if (Regex("(?m)^static .*Tabla").findAll(puente).count() != 1 || Regex("Tabla::nueva\\(").findAll(puente).count() != 1) problemas += "not one table"
        return problemas
    }

    @Test
    fun elCampoDePruebaSoloConSuFeature() {
        val lib = repoFile("nucleo/src/lib.rs").readText()
        val jni = repoFile("nucleo/src/jni/mod.rs").readText()
        val puente = File(repoFile("nucleo/src"), "prueba_campo.rs").takeIf { it.isFile }?.readText().orEmpty()
        val fuentes = repoFile("app/src/main/java").walk().filter { it.isFile && it.extension == "kt" }.associate { it.name to it.readText() }
        assertEquals(emptyList<String>(), puenteDelCampo(lib, jni, puente, fuentes))
        fun mal(texto: String, de: String, a: String) = texto.also { assertTrue(de, de in it) }.replaceFirst(de, a)
        val gate = "    #[cfg(feature = \"prueba-campo\")]\n"
        assertTrue(puenteDelCampo(mal(lib, "#[cfg(feature = \"prueba-campo\")]\nmod prueba_campo;", "mod prueba_campo;"), jni, puente, fuentes).isNotEmpty())
        assertTrue(puenteDelCampo(lib, mal(jni, "$gate    metodos.extend(crate::prueba_campo", "    metodos.extend(crate::prueba_campo"), puente, fuentes).isNotEmpty())
        assertTrue(puenteDelCampo(lib, jni, mal(puente, "jni_str!(\"(JIZ)V\")", "jni_str!(\"(JII)V\")"), fuentes).isNotEmpty())
        assertTrue(puenteDelCampo(lib, jni, mal(puente, "if array.len(env)? > TOPE {", "if false {"), fuentes).isNotEmpty())
        assertTrue(puenteDelCampo(lib, jni, puente, fuentes + ("Nucleo.kt" to fuentes.getValue("Nucleo.kt") + "// probarCampoCrear")).isNotEmpty())
    }

    /** The lanes of part 2: the Kotlin class with the native methods and the Rust file with their entries. */
    private val carriles = mapOf("NucleoFormatos" to "formatos", "NucleoBoveda" to "boveda", "NucleoPk" to "pk")

    /**
     * 3.0, part 2 (task 2.3): JNI_OnLoad looks for the four classes and registers each lane's methods, R8 keeps the four, each
     * lane registers exactly what its class declares, with the same signature, no other class has native methods, and every
     * entry goes through `entrada`, which is what stops a panic.
     */
    private fun puentePorCarriles(jni: String, rust: Map<String, String>, kotlin: Map<String, String>, proguard: String): List<String> {
        val problemas = mutableListOf<String>()
        for (clase in listOf("NucleoNativo") + carriles.keys) {
            if (Regex("jni_str!\\(\"app/seguridad/nucleo/$clase\"\\)").findAll(jni).count() != 1) problemas += "registrar does not look for $clase once"
            if ("\n-keep class app.seguridad.nucleo.$clase { native <methods>; }\n" !in proguard) problemas += "R8 can rename or remove $clase"
        }
        val tipos = mapOf("Long" to "J", "Int" to "I", "Boolean" to "Z", "CharArray" to "[C", "ByteArray" to "[B", "LongArray" to "[J", "IntArray" to "[I", "String" to "Ljava/lang/String;", "" to "V")
        fun tipo(t: String) = tipos[t.trim().removeSuffix("?")] ?: "«$t»"
        for ((clase, carril) in carriles) {
            if ("jni_str!(\"app/seguridad/nucleo/$clase\"), $carril::metodos_$carril()" !in jni.replace(Regex("\\s+"), " ")) problemas += "$clase is not registered with metodos_$carril()"
            val texto = kotlin["$clase.kt"].orEmpty()
            if ("\ninternal object $clase {" !in texto) problemas += "$clase is not an internal object"
            val declara = Regex("""external fun (\w+)\(([^)]*)\)(?:: ([\w?]+))?""").findAll(texto).associate {
                val entran = it.groupValues[2].split(",").filter(String::isNotBlank).joinToString("") { p -> tipo(p.substringAfter(":")) }
                it.groupValues[1] to "($entran)${tipo(it.groupValues[3])}"
            }
            if (Regex("external fun").findAll(texto).count() != Regex("@JvmStatic\\s+external fun").findAll(texto).count()) problemas += "$clase has a native method that is not static"
            val fuente = rust["$carril.rs"].orEmpty()
            val registra = Regex("""from_raw_parts\(\s*jni_str!\("(\w+)"\),\s*jni_str!\("([^"]+)"\)""").findAll(fuente).associate { it.groupValues[1] to it.groupValues[2] }
            if (registra != declara) problemas += "$carril.rs registers $registra and $clase declares $declara"
            for (entrada in fuente.split("extern \"system\" fn ").drop(1)) {
                if ("entrada(&mut env" !in entrada.substringBefore("\n}\n")) problemas += "$carril.rs: ${entrada.substringBefore("<").substringBefore("(")} does not go through entrada"
            }
        }
        for ((nombre, texto) in kotlin) if (nombre.removeSuffix(".kt") !in carriles.keys + "NucleoNativo" && Regex("\\bexternal\\s+fun\\b").containsMatchIn(texto)) problemas += "$nombre has native methods"
        return problemas
    }

    @Test
    fun elPuenteRegistraLasCuatroClases() {
        val jni = repoFile("nucleo/src/jni/mod.rs").readText()
        val rust = repoFile("nucleo/src/jni").listFiles().orEmpty().filter { it.extension == "rs" }.associate { it.name to it.readText() }
        assertEquals("a file for each lane, and nothing else", (carriles.values.map { "$it.rs" } + "mod.rs").toSet(), rust.keys)
        val kotlin = repoFile("app/src/main/java").walk().filter { it.isFile && it.extension == "kt" }.associate { it.name to it.readText() }
        val proguard = repoFile("app/proguard-rules.pro").readText()
        assertEquals(emptyList<String>(), puentePorCarriles(jni, rust, kotlin, proguard))
        // A lane with one method, as 2.4 will have, and what must be seen.
        val declara = "package app.seguridad.nucleo\n\ninternal object NucleoFormatos {\n    @JvmStatic external fun abrir(id: Long, clave: ByteArray?,\n        n: Int): ByteArray\n}\n"
        val registra = "extern \"system\" fn abrir<'local>(mut env: EnvUnowned<'local>) {\n    entrada(&mut env, |env| Ok(()))\n}\nNativeMethod::from_raw_parts(\n  jni_str!(\"abrir\"),\n  jni_str!(\"(J[BI)[B\"),\n"
        fun con(k: String, r: String) = puentePorCarriles(jni, rust + ("formatos.rs" to r), kotlin + ("NucleoFormatos.kt" to k), proguard)
        assertEquals(emptyList<String>(), con(declara, registra))
        assertTrue("another signature", con(declara, registra.replace("(J[BI)", "(J[CI)")).isNotEmpty())
        assertTrue("declared and not registered", con(declara, "").isNotEmpty())
        assertTrue("not static", con(declara.replace("@JvmStatic ", ""), registra).isNotEmpty())
        assertTrue("a panic could cross", con(declara, registra.replace("entrada(&mut env, |env| Ok(()))", "()")).isNotEmpty())
        for (clase in carriles.keys) {
            assertTrue(clase, puentePorCarriles(jni.replace("/$clase\"", "/Otra\""), rust, kotlin, proguard).isNotEmpty())
            assertTrue(clase, puentePorCarriles(jni, rust, kotlin, proguard.replace("nucleo.$clase ", "nucleo.Otra ")).isNotEmpty())
        }
        assertTrue(puentePorCarriles(jni, rust, kotlin + ("Otro.kt" to "@JvmStatic external fun x()"), proguard).isNotEmpty())
    }

    /** The index after the bracket that closes the one at [abre]. */
    private fun cierra(t: String, abre: Int): Int {
        val par = mapOf('(' to ')', '{' to '}').getValue(t[abre])
        var dentro = 0
        for (i in abre until t.length) {
            if (t[i] == t[abre]) dentro++
            if (t[i] == par && --dentro == 0) return i + 1
        }
        return t.length
    }

    /**
     * R16-8 of the director: a handle that is not released keeps a key alive, and with 64 of them nothing more can be encrypted
     * until the app restarts. So each call of a lane whose name has «Nuevo» or «Nueva» is `val x = …`, directly or inside
     * `Nucleo.llamar(…) { … }`; the next statement is a `try`, and its `finally` calls a `…Soltar(x)` or `…Cerrar(x)`. The only
     * named exception is the identity, which lives as long as its [app.seguridad.crypto.pk.Identity]: `NucleoPk.identidadNueva`,
     * only in Identity.kt, whose `close()` calls `NucleoPk.identidadSoltar`. [fuentes] is by path.
     */
    private fun manejadoresSinSoltar(fuentes: Map<String, String>): List<String> {
        val problemas = mutableListOf<String>()
        val clases = carriles.keys.joinToString("|")
        // Strings and characters are emptied first, so a «//» or a brace inside one is not read as code.
        val ruido = Regex("\"\"\".*?\"\"\"|\"(?:\\\\.|[^\"\\\\\n])*\"|'(?:\\\\.|[^'\\\\\n])+'|/\\*.*?\\*/|//[^\n]*", RegexOption.DOT_MATCHES_ALL)
        for ((ruta, original) in fuentes) {
            if (ruta.substringAfterLast('/').removeSuffix(".kt") in carriles.keys) continue
            val t = original.replace(ruido) { if (it.value.startsWith("/")) " " else "\"\"" }
                .replace(Regex("(?m)^\\s*import app\\.seguridad\\.nucleo\\.(?:$clases)$"), "")
            for (m in Regex("\\b(?:$clases)\\b(?!\\s*\\.\\s*\\w+\\s*\\()").findAll(t)) problemas += "$ruta: a lane that is not called directly: ${t.substring(m.range.first).lines().first()}"
            for (m in Regex("\\b($clases)\\s*\\.\\s*(\\w*[Nn]uev[oa]\\w*)\\s*\\(").findAll(t)) {
                val nombre = "${m.groupValues[1]}.${m.groupValues[2]}"
                if (nombre == "NucleoPk.identidadNueva") {
                    val close = Regex("""override fun close\(\)[^{=]*\{""").find(t)?.let { t.substring(it.range.last, cierra(t, it.range.last)) }.orEmpty()
                    if (!ruta.endsWith("crypto/pk/Identity.kt")) problemas += "$ruta: $nombre outside Identity.kt"
                    if (!Regex("""\bNucleoPk\s*\.\s*identidadSoltar\(""").containsMatchIn(close)) problemas += "$ruta: close() does not release $nombre"
                    continue
                }
                val val_ = Regex("""\bval (\w+)(?:\s*:\s*Long)?\s*=\s*(Nucleo\s*\.\s*llamar\s*\((?:(?!\bval\b)[^;])*\{\s*)?$""").find(t.substring(0, m.range.first))
                var i = cierra(t, m.range.last)
                if (val_?.groupValues?.get(2)?.isNotEmpty() == true) i = Regex("""\G\s*\}""").find(t, i)?.let { it.range.last + 1 } ?: t.length
                val soltado = val_ != null && Regex("""\G\s*try\s*\{""").find(t, i)?.let { intento ->
                    var j = cierra(t, intento.range.last)
                    while (true) j = cierra(t, (Regex("""\G\s*catch\s*\([^)]*\)\s*\{""").find(t, j) ?: break).range.last)
                    val final = Regex("""\G\s*finally\s*\{""").find(t, j)?.range?.last
                    final != null && Regex("""\b(?:$clases)\s*\.\s*\w*(?:[Ss]oltar|[Cc]errar)\w*\(\s*${val_.groupValues[1]}\s*\)""").containsMatchIn(t.substring(final, cierra(t, final)))
                } == true
                if (!soltado) problemas += "$ruta: $nombre without its release in the finally of the next statement"
            }
        }
        return problemas
    }

    @Test
    fun cadaManejadorSeSuelta() {
        val raiz = repoFile("app/src/main/java/app/seguridad")
        val fuentes = raiz.walk().filter { it.isFile && it.extension == "kt" }.associate { it.relativeTo(raiz).invariantSeparatorsPath to it.readText() }
        assertEquals(emptyList<String>(), manejadoresSinSoltar(fuentes))

        fun mira(t: String, ruta: String = "crypto/FileCrypto.kt") = manejadoresSinSoltar(mapOf(ruta to t))
        val bien = """
            import app.seguridad.nucleo.NucleoFormatos
            fun f() {
                val id = Nucleo.llamar(Nucleo.Contexto.Formato { null }) { NucleoFormatos.flujoNuevoCifrar(cabecera(1), "} // {") }
                // Every record.
                try {
                    if (x) { y() }
                } catch (e: Exception) {
                    throw e
                } finally {
                    NucleoFormatos.flujoSoltar(id)
                }
            }
        """
        assertEquals(emptyList<String>(), mira(bien))
        assertEquals("directly", emptyList<String>(), mira("val c: Long = NucleoPk.contactoNuevoAbrir(a)\ntry { x() } finally { NucleoPk.contactoCerrar(c) }"))
        fun mal(de: String, a: String) = assertTrue("$de -> $a", mira(bien.also { assertTrue(de, de in it) }.replace(de, a)).isNotEmpty())
        mal("finally {\n                    NucleoFormatos.flujoSoltar(id)\n                }", "") // the control of R16-8
        mal("NucleoFormatos.flujoSoltar(id)", "")
        mal("NucleoFormatos.flujoSoltar(id)", "// NucleoFormatos.flujoSoltar(id)")
        mal("NucleoFormatos.flujoSoltar(id)", "NucleoFormatos.flujoSoltar(otro)")
        mal("// Every record.", "leerAntes()") // what throws here leaves it alive
        mal("val id = ", "")
        mal("val id = ", "campo = ")
        mal("nucleo.NucleoFormatos\n", "nucleo.NucleoFormatos as F\n")
        assertTrue("a reference", mira("val nuevo = NucleoFormatos::flujoNuevoCifrar").isNotEmpty())
        assertTrue("with a receiver", mira("with(NucleoFormatos) { flujoNuevoCifrar(a) }").isNotEmpty())
        // The identity, only in its class and with its close().
        val identidad = "class Identity {\n init { manejador = NucleoPk.identidadNueva(s) }\n override fun close() { NucleoPk.identidadSoltar(manejador) }\n}"
        assertEquals(emptyList<String>(), mira(identidad, "crypto/pk/Identity.kt"))
        assertTrue(mira(identidad).isNotEmpty())
        assertTrue(mira(identidad.replace("NucleoPk.identidadSoltar(manejador)", ""), "crypto/pk/Identity.kt").isNotEmpty())
    }

    /**
     * I-1: every feature of the core is a test one, with its marker in the .so, and the three guards know them all: the list of
     * comprobar-so.sh, its look at `cargo tree` and the CI step that proves the check rejects a .so with each one.
     */
    @Test
    fun cadaFeatureDePruebaTieneSuMarcadorYSusGuardas() {
        val cargo = repoFile("nucleo/Cargo.toml").readText().substringAfter("\n[features]\n").substringBefore("\n[")
        val features = Regex("(?m)^([a-z-]+) = \\[]$").findAll(cargo).map { it.groupValues[1] }.toList()
        assertEquals(listOf("test-rng", "canario", "prueba-abort", "prueba-campo"), features)
        val marcas = features.map { "CLAVERO_FEATURE_" + it.uppercase().replace('-', '_') }
        val marcadores = repoFile("nucleo/src/marcadores.rs").readText()
        for ((f, m) in features.zip(marcas)) assertTrue(m, Regex("cfg\\(feature = \"$f\"\\)]\n#\\[used]\npub static \\w+: \\[u8; ${m.length}] = \\*b\"$m\";").containsMatchIn(marcadores))
        val so = repoFile("scripts/nucleo/comprobar-so.sh").readText()
        assertTrue("the markers comprobar-so.sh looks for", "\nfor marca in ${marcas.joinToString(" ")}; do\n" in so)
        assertTrue("the features it looks for in cargo tree", "'feature \"(${features.joinToString("|")})\"'" in so)
        val ci = repoFile(".github/workflows/build-apk.yml").readText()
        assertTrue("the CI proves it rejects each one", "for feature in ${features.zip(marcas).joinToString(" ") { (f, m) -> "$f:$m" }}; do" in ci)
    }

    @Test
    fun nadaDeJString() {
        // I-4 of the branch review: also the names of jni 0.22 (elements and modified UTF-8 copies), in every file.
        val prohibidos = listOf(
            "get_string(", "GetStringUTFChars", "get_array_elements", "GetByteArrayElements", "GetCharArrayElements",
            "get_elements(", "get_elements_critical(", "get_primitive_array_critical", "mutf8_chars(", "try_to_string(",
            "to_str(", "JavaStr", "MUTF8Chars", "AutoElements",
        )
        for (f in repoFile("nucleo/src").walk().filter { it.isFile && it.extension == "rs" }) {
            val t = f.readText()
            for (bad in prohibidos) assertFalse("${f.name} must not use $bad", bad in t)
        }
        val jni = repoFile("nucleo/src/jni/mod.rs").readText()
        assertTrue("the panic hook is installed in JNI_OnLoad", "set_hook" in jni && "JNI_OnLoad" in jni)
    }

    /**
     * R6-1 of the director (task 1.6): JNI_OnLoad puts the guard against crash reports before it registers anything, only on
     * Android (the desktop JVM uses SIGSEGV itself), with libc's sigaction (libsigchain keeps ART's handlers first), and the
     * handler only calls _exit. Nothing else in the core touches signals, and only the test feature can take it away.
     */
    private fun cierreSinInforme(jni: String, cierre: String): List<String> {
        val problemas = mutableListOf<String>()
        val onLoad = jni.substringAfter("fn JNI_OnLoad(", "").substringBefore("\n}\n")
        val instala = Regex("""#\[cfg\(target_os = "android"\)]\s*let _ = crate::cierre::instalar\(\);""").find(onLoad)
        if (instala == null) problemas += "JNI_OnLoad does not install it, or not only on Android"
        if (Regex("""cierre::instalar\(""").findAll(jni).count() != 1) problemas += "installed somewhere else"
        if (instala != null && instala.range.first > onLoad.indexOf("attach_current_thread(registrar)")) problemas += "installed after registrar"
        val codigo = cierre.substringBefore("#[cfg(test)]\nmod tests").lines().filterNot { it.trimStart().startsWith("//") }.joinToString("\n")
        val manejador = codigo.substringAfter("extern \"C\" fn cerrar(", "").substringAfter("{\n").substringBefore("\n}").trim()
        if (manejador != "unsafe { libc::_exit(senal.wrapping_add(128)) }") problemas += "the handler does something else: $manejador"
        for (malo in listOf("syscall", "SIGQUIT", "SIG_DFL", "sigaction64", "asm!(\"svc")) if (malo in codigo) problemas += "cierre.rs uses $malo"
        if ("libc::SA_SIGINFO | libc::SA_ONSTACK" !in codigo || "sigfillset" !in codigo) problemas += "flags or mask"
        if (!Regex("""#\[cfg\(feature = "prueba-abort"\)]\npub\(crate\) fn restaurar""").containsMatchIn(codigo)) problemas += "restaurar outside prueba-abort"
        return problemas
    }

    @Test
    fun elCierreSinInformeSoloEnAndroidYAntesDeRegistrar() {
        val jni = repoFile("nucleo/src/jni/mod.rs").readText()
        val cierre = repoFile("nucleo/src/cierre.rs").readText()
        assertEquals(emptyList<String>(), cierreSinInforme(jni, cierre))
        fun mal(texto: String, de: String, a: String) = texto.also { assertTrue(de, de in it) }.replace(de, a)
        val gate = "        #[cfg(target_os = \"android\")]\n        let _ = crate::cierre::instalar();\n"
        assertTrue(cierreSinInforme(mal(jni, gate, ""), cierre).isNotEmpty())
        assertTrue(cierreSinInforme(mal(jni, gate, "        let _ = crate::cierre::instalar();\n"), cierre).isNotEmpty())
        val registra = "        vm.attach_current_thread(registrar)\n"
        assertTrue(cierreSinInforme(mal(mal(jni, gate, ""), registra, registra + gate), cierre).isNotEmpty())
        assertTrue(cierreSinInforme(jni, mal(cierre, "unsafe { libc::_exit(", "unsafe { libc::raise(senal); libc::_exit(")).isNotEmpty())
        assertTrue(cierreSinInforme(jni, mal(cierre, "libc::SA_SIGINFO | libc::SA_ONSTACK", "libc::SA_SIGINFO")).isNotEmpty())
        assertTrue(cierreSinInforme(jni, mal(cierre, "    libc::SIGTRAP,\n", "    libc::SIGTRAP,\n    libc::SIGQUIT,\n")).isNotEmpty())
        for (f in repoFile("nucleo/src").walk().filter { it.isFile && it.extension == "rs" && it.name != "cierre.rs" }) {
            assertFalse("${f.name} touches signals", "libc::" in f.readText())
        }
        // CSI-7 of the review: nothing else in the .so imports these three, so comprobar-so.sh sees the guard in each ABI.
        assertTrue("for simbolo in sigaction sigfillset _exit; do" in repoFile("scripts/nucleo/comprobar-so.sh").readText())
    }

    /**
     * R-2 of the licence gate of part 1: blake3's `Hash::to_hex`, `Hash::from_hex`, `FromStr` and `Display` come from
     * wireguard-tools' encoding.c (GPL-2.0-OR-MIT, Copyright (C) 2015-2026 Jason A. Donenfeld). The core works with the
     * bytes (`as_bytes`) and never turns a blake3 hash into text or back with them. The reason (task 1.7 bis, RP-20 of the
     * director): GPL-2.0 without «or later» is not compatible with the app's GPL-3.0-only, so of that pair the MIT would
     * have to be chosen and attributed; if the core ever uses them, that notice goes in mit-rust.txt. Practical rule, in
     * every file that mentions blake3: no `to_hex`, `from_hex`, `from_str` or
     * `ArrayString` (the type `to_hex` returns), no `parse::<…Hash>` and no `blake3::Hash` inside a `format!`-like macro or
     * a `Display` impl; no `finalize(` inside a format-like macro; and a file that names the type `Hash` of blake3 or calls `blake3::hash(` (so it
     * can hold one in a binding) has no format-like macro with a `{…}` placeholder and no `to_string(`. An ordinary `format!` in a file that
     * only uses `Hasher` and `as_bytes` is fine. A hash that comes from `Hasher::finalize()` into a binding that is then formatted (`let h = hasher.finalize(); h.to_string()`), or hidden behind a type alias or a generic, is outside what a source
     * check can see: the review of the task that adds it looks for it (README, «Licencias»).
     */
    @Test
    fun blake3SinHexadecimalDeBlake3() {
        // Word-bounded, so `u32::from_str_radix` or a `to_hex_digit` of the core's own are not hits.
        val tokens = listOf(Regex("""\.to_hex\("""), Regex("""Hash::from_hex"""), Regex("""\bfrom_str\b"""), Regex("""\bArrayString\b"""))
        val patterns = listOf(
            Regex("""parse::<[^>]*Hash>"""),
            Regex("""(?s)\b(?:format|write|writeln|print|println|eprint|eprintln|panic|assert|assert_eq|debug_assert)!\([^;]*?blake3::Hash"""),
            Regex("""(?s)impl\s+(?:core::|std::)?fmt::(?:Display|Debug|LowerHex|UpperHex)[^{]*blake3::Hash"""),
        )
        val macro = """(?s)\b(?:format|write|writeln|print|println|eprint|eprintln|panic|assert|assert_eq|debug_assert)!\("""
        val namesHash = Regex("""blake3::Hash\b|use\s+blake3::\{[^}]*\bHash\b|blake3::hash\(""")
        for (f in repoFile("nucleo/src").walk().filter { it.isFile && it.extension == "rs" }) {
            val t = f.readText()
            if ("blake3" !in t) continue
            for (bad in tokens) assertFalse("${f.name} uses blake3 and ${bad.pattern} (R-2: wireguard-tools origin)", bad.containsMatchIn(t))
            assertFalse("${f.name} turns a blake3 finalize() into text (R-2)", Regex("""finalize\(\)\s*\.to_string\(""").containsMatchIn(t))
            for (r in patterns) assertFalse("${f.name} formats or parses a blake3 Hash (R-2): ${r.pattern}", r.containsMatchIn(t))
            assertFalse("${f.name} formats a finalize() of blake3 (R-2)", Regex(macro + """[^;]*finalize\(""").containsMatchIn(t))
            if (namesHash.containsMatchIn(t)) {
                assertFalse("${f.name} names blake3's Hash and uses a format placeholder (R-2)", Regex(macro + """[^;]*\{[^}]*\}""").containsMatchIn(t))
                assertFalse("${f.name} names blake3's Hash and calls to_string( (R-2)", "to_string(" in t)
            }
        }
    }

    @Test
    fun sinRegistrosEnElNucleo() {
        val src = repoFile("nucleo/src").walk().filter { it.isFile && it.extension == "rs" }
        for (f in src) {
            val t = f.readText()
            for (bad in listOf("println!", "eprintln!", "dbg!", "print!(", "eprint!(", "log::", "tracing::")) {
                assertFalse("${f.name} must not use $bad", bad in t)
            }
        }
    }

    /** Code-review of part 0: any failure of System.loadLibrary or JNI_OnLoad gives the screen, never a crash at start. */
    @Test
    fun cargarNoCierraLaApp() {
        val nucleo = repoFile("app/src/main/java/app/seguridad/nucleo/Nucleo.kt").readText()
        assertTrue("catch (_: LinkageError)" in nucleo && "catch (_: SecurityException)" in nucleo)
        assertFalse("not only UnsatisfiedLinkError", "catch (_: UnsatisfiedLinkError)" in nucleo)
    }

    /** FA0-06 of the audit: `log` (through `jni`) stays off at compile time; comprobar-so.sh checks the binary. */
    @Test
    fun logApagadoAlCompilar() {
        val cargo = repoFile("nucleo/Cargo.toml").readText()
        assertTrue(Regex("""(?m)^log = \{ version = "0\.4", features = \["max_level_off", "release_max_level_off"\] \}$""").containsMatchIn(cargo))
        val so = repoFile("scripts/nucleo/comprobar-so.sh").readText()
        assertTrue("the .so is checked for liblog and __android_log", "liblog" in so && "__android_log" in so)
    }

    @Test
    fun laAppCargaElNucleoAntesQueNada() {
        val app = repoFile("app/src/main/java/app/seguridad/SeguridadApp.kt").readText()
        val onCreate = app.substringAfter("override fun onCreate()")
        val carga = onCreate.indexOf("Nucleo.cargar()")
        assertTrue("SeguridadApp.onCreate loads the core", carga >= 0)
        val sinNucleo = onCreate.substring(carga, onCreate.indexOf("container"))
        assertTrue("before any use of the container", carga < onCreate.indexOf("container"))
        assertTrue("and without the core it stops there", "\n            return\n" in sinNucleo.substringAfter("if (!nucleoListo) {", ""))
        // Important of the code-review of part 0: without the core, what an earlier process left decrypted in cacheDir is
        // still deleted (no container needed), as on every start with it.
        assertTrue("without the core the leftovers go too", "borrarRestos(" in sinNucleo)
        val restos = repoFile("app/src/main/java/app/seguridad/Arranque.kt").readText().substringAfter("fun borrarRestos(").substringBefore("\n}\n")
        for (paso in listOf("DECRYPT_TMP_PREFIX", "wipePkTemp(cacheDir)", "removeBackupCheckLeftovers(", "wipeAll()")) {
            assertTrue("borrarRestos does $paso", paso in restos)
        }
        assertFalse("borrarRestos needs no container", "container" in restos)
        assertTrue("and with the core, the same", "borrarRestos(cacheDir, container.shareTemp)" in onCreate)

        val activity = repoFile("app/src/main/java/app/seguridad/MainActivity.kt").readText()
        val create = activity.substringAfter("override fun onCreate(").substringBefore("override fun ")
        val abi = create.indexOf("NucleoAbiScreen()")
        assertTrue("MainActivity shows NUCLEO_ABI (NucleoAbiScreen) without the core", abi >= 0)
        assertTrue("before using the container", create.indexOf("container").let { it < 0 || abi < it })
        // Every other lifecycle method stops first without the core: the container is never created, and it may be
        // reached indirectly. onWindowFocusChanged is the exception: it still clears a leftover copy of the clipboard
        // without the core, so the guard is in clearAfterMs, the only part of clearStaleCopy that reads the container
        // (I-1 of the branch review and FA0-03 of the audit of part 0).
        for (metodo in activity.split("override fun ").drop(1).filterNot { it.startsWith("onCreate(") || it.startsWith("onWindowFocusChanged(") }) {
            val cuerpo = metodo.substringBefore("\n    }\n")
            val lineas = cuerpo.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("//") }
            assertTrue("${metodo.substringBefore("(")} stops without the core right after super", lineas.getOrNull(1)?.startsWith("super.") == true && lineas.getOrNull(2) == "if (!nucleoListo) return")
        }
        val foco = activity.substringAfter("override fun onWindowFocusChanged(").substringBefore("\n    }\n")
        assertTrue("onWindowFocusChanged only clears the clipboard", foco.lines().drop(1).map { it.trim() }.filter { it.isNotEmpty() } == listOf("super.onWindowFocusChanged(hasFocus)", "if (hasFocus) clearStaleCopy(this)"))
        val portapapeles = repoFile("app/src/main/java/app/seguridad/android/Clipboard.kt").readText()
        val espera = portapapeles.substringAfter("private fun clearAfterMs(").substringBefore("\n}\n")
        assertTrue("clearAfterMs reads the container only with the core", Regex("""takeIf \{ it\.nucleoListo \}\?\.container""").containsMatchIn(espera))
        val parado = portapapeles.substringAfter("fun clearStaleCopy(").substringBefore("\n}\n")
        assertFalse("clearStaleCopy reaches the container only through clearAfterMs", "container" in parado)
    }

    @Test
    fun losTextosSonLosDelAbogado() {
        // Word for word, those of abogado-1.8-textos.md: O-3, O-1 and O-2.
        assertEquals(
            "Esta versión de Clavero no funciona con el procesador de este móvil. Si ya tenías aquí una bóveda, no desinstales " +
            "Clavero ni borres sus datos: se borrarían las bóvedas de este móvil y solo te quedarían las copias que hayas guardado " +
            "fuera de la app.",
            NUCLEO_ABI,
        )
        assertEquals("Algo ha fallado dentro de la app y no se ha terminado lo que estabas haciendo.", NUCLEO_INTERNO)
        assertEquals(
            "Clavero no se abre porque no ha podido cargar una de sus partes. Puede que esta copia de la app esté incompleta o " +
            "dañada. No desinstales Clavero ni borres sus datos, aunque Android te lo pida para instalar otra copia: se borrarían " +
            "las bóvedas de este móvil y solo te quedarían las copias que hayas guardado fuera de la app. Reinicia el móvil y abre " +
            "Clavero otra vez. Si sigue igual, instala encima la misma versión o una más nueva, descargada del mismo sitio que la " +
            "que tienes.",
            NUCLEO_NO_CARGA,
        )
        assertEquals(
            "Clavero comprueba su cifrado cada vez que arranca, y esta vez la comprobación ha fallado. Por eso no se abre. No ha " +
            "cambiado tus bóvedas, las copias de tus bóvedas ni tus ajustes. No desinstales Clavero ni borres sus datos: se " +
            "borrarían las bóvedas de este móvil y solo te quedarían las copias que hayas guardado fuera de la app. Reinicia el " +
            "móvil y abre Clavero otra vez. Si sigue igual y sale una versión más nueva, instálala encima, descargada del mismo " +
            "sitio que la que tienes.",
            NUCLEO_AUTOPRUEBA,
        )
        // The three close the ways out that delete the vaults, whatever the cause.
        for (texto in listOf(NUCLEO_ABI, NUCLEO_NO_CARGA, NUCLEO_AUTOPRUEBA)) {
            assertTrue(texto, "o desinstales Clavero ni borres sus datos" in texto && "se borrarían las bóvedas de este móvil" in texto)
        }
        // What uninstalling loses is true: no copy of the system keeps the vault.
        assertTrue("android:allowBackup=\"false\"" in repoFile("app/src/main/AndroidManifest.xml").readText())
        val pantalla = repoFile("app/src/main/java/app/seguridad/ui/NucleoAbi.kt").readText()
        assertTrue("the screen chooses its text from the load and this device's ABIs", "textoSinNucleo(Nucleo.estado(), Build.SUPPORTED_ABIS.toList())" in pantalla)
    }

    /**
     * §6 of abogado-1.8-textos.md: the texts are long warnings, so they are read whole on a small or turned screen and with
     * large letters: the text scrolls, inside the system's bars, and nothing cuts it.
     */
    @Test
    fun laPantallaSinNucleoSeDesplazaDentroDeLasBarras() {
        val pantalla = repoFile("app/src/main/java/app/seguridad/ui/NucleoAbi.kt").readText().substringAfter("fun NucleoAbiScreen()")
        val barras = pantalla.indexOf(".safeDrawingPadding()")
        val desplaza = pantalla.indexOf(".verticalScroll(rememberScrollState())")
        val margen = pantalla.indexOf(".padding(24.dp)")
        assertTrue("inside the system's bars, it scrolls, with its margin inside the scroll", barras in 0..<desplaza && desplaza < margen)
        for (corta in listOf("maxLines", "TextOverflow", ".height(", "heightIn(")) assertFalse("nothing cuts the text: $corta", corta in pantalla)
    }

    /**
     * RB-4 of the review of task 1.8 bis: that screen follows the system's theme and the window's own is dark, so the icons of
     * the system bars follow the system's theme too (with a light one, light icons on a light screen could not be seen).
     */
    @Test
    fun lasBarrasDeLaPantallaSinNucleoSiguenElTemaDelSistema() {
        val create = repoFile("app/src/main/java/app/seguridad/MainActivity.kt").readText().substringAfter("override fun onCreate(").substringBefore("override fun ")
        val rama = create.substringAfter("if (!nucleoListo) {").substringBefore("return")
        val estilo = rama.indexOf("enableEdgeToEdge(statusBarStyle = barras, navigationBarStyle = barras)")
        assertTrue("the style of the bars is the system's, light or dark", "SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)" in rama)
        assertTrue("set with the screen", estilo >= 0 && "NucleoAbiScreen()" in rama)
        assertTrue("the same theme the screen uses", "isSystemInDarkTheme()" in repoFile("app/src/main/java/app/seguridad/ui/NucleoAbi.kt").readText())
    }

    /**
     * I-3 of the branch review: NUCLEO_ABI only when no ABI of the device has a .so; any other failure of the load,
     * NUCLEO_NO_CARGA. R8-5: a self-test that failed has its own text, on any phone (its .so did load).
     */
    @Test
    fun elTextoSinNucleoDependeDeLaAbiYDeLaCarga() {
        val noCarga = EstadoDelNucleo.NO_CARGA
        assertEquals(NUCLEO_ABI, textoSinNucleo(noCarga, listOf("x86")))
        assertEquals(NUCLEO_ABI, textoSinNucleo(noCarga, listOf("mips", "armeabi")))
        assertEquals(NUCLEO_ABI, textoSinNucleo(noCarga, emptyList()))
        assertEquals(NUCLEO_NO_CARGA, textoSinNucleo(noCarga, listOf("arm64-v8a", "armeabi-v7a", "armeabi")))
        assertEquals(NUCLEO_NO_CARGA, textoSinNucleo(noCarga, listOf("x86_64", "x86")))
        assertEquals(NUCLEO_NO_CARGA, textoSinNucleo(noCarga, listOf("armeabi-v7a")))
        for (abis in listOf(listOf("arm64-v8a"), listOf("armeabi-v7a"), listOf("x86"), emptyList())) {
            assertEquals("$abis", NUCLEO_AUTOPRUEBA, textoSinNucleo(EstadoDelNucleo.AUTOPRUEBA_FALLIDA, abis))
        }
        val gradle = repoFile("gradle/nucleo.gradle.kts").readText()
        assertEquals("the ABIs are those cargoAndroid builds", ABIS_DEL_NUCLEO, Regex(""""-t", "([a-z0-9_-]+)"""").findAll(gradle).map { it.groupValues[1] }.toSet())
    }

    // --- 3.0, part 1, task 1.7 ter: the alignment of the core with EgtKorin (director-1.7-y-plan.md, part C, rows 1 to 3) ---

    /**
     * Row 1: with `panic = "abort"` `catch_unwind` catches nothing, so the crate refuses to build (design §7.2). This reads
     * the text; that it does not build is a step of the nucleo job of the CI (WorkflowHardeningTest; Info-1 of the review).
     */
    @Test
    fun laGuardaDeAbortEstaEnLaRaiz() {
        val lib = repoFile("nucleo/src/lib.rs").readText()
        val guarda = Regex("""(?m)^#\[cfg\(panic = "abort"\)]\ncompile_error!\(""").find(lib)
        assertTrue("lib.rs has #[cfg(panic = \"abort\")] compile_error!(…)", guarda != null)
        assertEquals("only one guard, and it is not behind any feature", 1, Regex("""cfg\(panic = "abort"\)""").findAll(lib).count())
        assertTrue("the guard comes before the first module", guarda!!.range.first < lib.indexOf("\npub mod "))
        assertTrue("its message names panic = \"unwind\" and §7.2", lib.substring(guarda.range.first).substringBefore(");").let { "panic = \\\"unwind\\\"" in it && "7.2" in it })
        val cargo = repoFile("nucleo/Cargo.toml").readText()
        assertTrue("the release profile pins unwind", Regex("""(?m)^\[profile\.release]\npanic = "unwind"$""").containsMatchIn(cargo))
        assertFalse("no profile asks for abort", Regex("""(?m)^panic = "abort"""").containsMatchIn(cargo))
    }

    /** Row 2: the minimum Rust is declared, and it is the major and minor of the pinned toolchain (EgtKorin's too). */
    @Test
    fun laVersionMinimaDeRustEsLaDelToolchain() {
        val cargo = repoFile("nucleo/Cargo.toml").readText()
        val paquete = cargo.substringAfter("[package]\n").substringBefore("\n[")
        val minima = Regex("""(?m)^rust-version = "([0-9.]+)"$""").find(paquete)?.groupValues?.get(1)
        assertEquals("rust-version in [package]", "1.100", minima)
        val canal = Regex("""channel = "([0-9]+\.[0-9]+)\.[0-9]+"""").find(repoFile("nucleo/rust-toolchain.toml").readText())!!.groupValues[1]
        assertEquals("the toolchain is that minor version", minima, canal)
    }

    /** Row 3: cargo-deny refuses unmaintained and unsound crates too, and nothing else of deny.toml is loosened. */
    /**
     * 3.0, part 2 (M-1 of the review of task 2.1): the public key crates have functions, public always, that take chosen
     * randomness, or a key and a nonce by hand. clippy fails with them (nucleo/clippy.toml), and nothing in nucleo/src names
     * them or turns that lint off: clippy only sees the code compiled for linux, and an `allow` would hide the call.
     */
    @Test
    fun nadieUsaElAleatorioElegidoDeLosCrates() {
        val clippy = repoFile("nucleo/clippy.toml").readText()
        for (path in listOf("ml_kem::EncapsulationKey::encapsulate_deterministic", "hpke::danger::streaming_enc::create_sender_context", "hpke::danger::streaming_enc::create_receiver_context")) {
            assertTrue("clippy.toml disallows $path", Regex("""(?m)^    \{ path = "${Regex.escape(path)}", reason = "[^"]+" },$""").containsMatchIn(clippy.substringAfter("\ndisallowed-methods = [\n")))
        }
        assertTrue("the CI runs clippy where that file is", "        working-directory: nucleo\n        run: |\n          cargo fmt --check\n          cargo clippy --locked --all-targets --all-features -- -D warnings" in repoFile(".github/workflows/build-apk.yml").readText())
        val prohibido = Regex("""\b(?:encapsulate_deterministic|streaming_enc|create_(?:sender|receiver)_context|disallowed_methods)\b|\bhpke\s*::\s*(?:\{[^}]*\b)?danger\b|\b(?:allow|expect)\s*\([^)]*(?:\bwarnings\b|\bclippy::(?:all|style)\b)""")
        for (f in repoFile("nucleo/src").walk().filter { it.isFile && it.extension == "rs" }) {
            assertEquals("${f.name} (M-1)", null, prohibido.find(f.readText())?.value)
        }
        assertFalse("nor does Cargo.toml set lints", "[lints" in repoFile("nucleo/Cargo.toml").readText())
        // The check itself sees each form.
        for (mal in listOf("ek.encapsulate_deterministic(&m)", "use hpke::{aead::Aead, danger};", "hpke::danger::streaming_enc", "#[allow(clippy::disallowed_methods)]", "#![allow(clippy::pedantic, clippy::style)]", "#[expect(warnings)]")) {
            assertTrue(mal, prohibido.containsMatchIn(mal))
        }
    }

    @Test
    fun cargoDenyRechazaLoAbandonadoYLoUnsound() {
        val deny = repoFile("nucleo/deny.toml").readText()
        fun seccion(nombre: String) = deny.substringAfter("\n[$nombre]\n").substringBefore("\n[").lines().filter { it.isNotBlank() && !it.startsWith("#") }
        assertEquals(listOf("yanked = \"deny\"", "unmaintained = \"all\"", "unsound = \"all\""), seccion("advisories"))
        assertEquals("[graph]: the three Android targets, without the dev-dependencies",
            listOf("targets = [\"aarch64-linux-android\", \"armv7-linux-androideabi\", \"x86_64-linux-android\"]", "exclude-dev = true"), seccion("graph"))
        val bans = seccion("bans")
        assertTrue("[bans] as strict as before", "multiple-versions = \"warn\"" in bans && "wildcards = \"deny\"" in bans)
        for (crate in listOf("log", "tracing", "reqwest", "hyper", "openssl", "rustls", "tokio", "mio", "socket2")) {
            assertTrue("[bans] still denies $crate", bans.any { it.trim().startsWith("{ crate = \"$crate\"") })
        }
        assertEquals("[sources]", listOf("unknown-registry = \"deny\"", "unknown-git = \"deny\"", "allow-registry = [\"https://github.com/rust-lang/crates.io-index\"]"), seccion("sources"))
        for (licencia in listOf("Zlib", "0BSD", "MPL", "GPL-2.0", "LGPL")) {
            assertFalse("$licencia is not added to the licences", licencia in deny.substringAfter("\n[licenses]\n").substringBefore("\nconfidence-threshold"))
        }
    }
}
