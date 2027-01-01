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

    /**
     * B-3 of the review of task 2.3: what [rust] registers with a signature whose function takes or gives something else. Neither
     * the compiler nor JNI compares them (the function goes as a pointer), and a difference reads memory that is not there.
     */
    private fun punterosDistintos(rust: String): List<String> {
        val tipos = mapOf(
            "jlong" to "J", "jint" to "I", "jboolean" to "Z", "JCharArray" to "[C", "JByteArray" to "[B", "JLongArray" to "[J",
            "JIntArray" to "[I", "JString" to "Ljava/lang/String;", "" to "V",
        )
        fun tipo(t: String) = tipos[t.trim().removeSuffix("<'local>")] ?: "«${t.trim()}»"
        val funciones = Regex("""extern "system" fn (\w+)<'local>\(([^)]*)\)(?:\s*->\s*([^{]+))?\s*\{""").findAll(rust).associate {
            val entran = it.groupValues[2].split(",").map(String::trim).filter(String::isNotEmpty).map { p -> p.substringAfter(":").trim().removePrefix("jni::").removePrefix("objects::") }
            val deJni = if (entran.take(2) == listOf("EnvUnowned<'local>", "JClass<'local>")) entran.drop(2) else listOf("not env and class first") + entran
            it.groupValues[1] to "(${deJni.joinToString("", transform = ::tipo)})${tipo(it.groupValues[3])}"
        }
        val registros = Regex("""from_raw_parts\(\s*jni_str!\("(\w+)"\),\s*jni_str!\("([^"]+)"\),\s*(?:super::|crate::\w+::)?(\w+) as \*mut c_void,?\s*\)""").findAll(rust).map { it.groupValues }.toList()
        val problemas = registros.filter { (_, _, firma, puntero) -> funciones[puntero] != firma }
            .map { (_, nombre, firma, puntero) -> "$nombre is registered as $firma and $puntero is ${funciones[puntero]}" }.toMutableList()
        if (registros.size != Regex("""from_raw_parts\(""").findAll(rust).count()) problemas += "a method registered in a way this test does not read"
        if (registros.map { it[3] }.toSet().size != registros.size) problemas += "one function registered twice"
        return problemas
    }

    /**
     * The native methods of the lanes that give a `Long` which is not a handle of [app.seguridad.nucleo.Nucleo.conManejador], as `Class.method`:
     * the `sesionNueva*` give the number of a draft (3.0, part 3, task 3.12), and the number of a vault has its own owner, `SesionBoveda`.
     */
    private val noSonManejadores = setOf("Creada", "Maestra", "Clave", "Importada").map { "NucleoSesion.sesionNueva$it" }.toSet() + "NucleoSesion.sesionReservar"

    /**
     * M-1 of the review of task 2.3: what gives a `Long` is a handle and its name says so (`…Nuevo…`, `…Nueva…`), or it is in
     * [noSonManejadores]; and each kind of handle has its `…Soltar(id: Long)` in the same lane.
     */
    private fun manejadoresMalDeclarados(lane: String): List<String> {
        val clase = Regex("""internal object (\w+)""").find(lane)?.groupValues?.get(1)
        val metodos = Regex("""external fun (\w+)\(([^)]*)\)(?:: ([\w?]+))?""").findAll(lane).map { it.groupValues }.toList()
        val sueltan = metodos.filter { (_, nombre, entran, sale) -> nombre.endsWith("Soltar") && Regex("""\w+: Long""").matches(entran.trim()) && sale.isEmpty() }.map { it[1] }
        return metodos.mapNotNull { (_, nombre, _, sale) ->
            val nuevo = Regex("""(\w*)Nuev[oa]\w*""").matchEntire(nombre)
            when {
                "$clase.$nombre" in noSonManejadores -> null
                (sale == "Long") != (nuevo != null) -> "$nombre gives «$sale»: a handle is a Long, and its name has «Nuevo» or «Nueva»"
                nuevo != null && "${nuevo.groupValues[1]}Soltar" !in sueltan -> "$nombre has no ${nuevo.groupValues[1]}Soltar(id: Long)"
                else -> null
            }
        }
    }

    /** The lanes of parts 2 and 3: the Kotlin class with the native methods and the Rust file with their entries. */
    private val carriles = mapOf("NucleoFormatos" to "formatos", "NucleoBoveda" to "boveda", "NucleoPk" to "pk", "NucleoSesion" to "sesion")

    /**
     * 3.0, part 2 (task 2.3): JNI_OnLoad looks for the five classes and registers each lane's methods, R8 keeps the five, each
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
            problemas += punterosDistintos(fuente).map { "$carril.rs: $it" }
            problemas += manejadoresMalDeclarados(texto).map { "$clase: $it" }
            for (entrada in fuente.split("extern \"system\" fn ").drop(1)) {
                if (!Regex("""\bentrada(_sin_borrar)?\(&mut env""").containsMatchIn(entrada.substringBefore("\n}\n"))) problemas += "$carril.rs: ${entrada.substringBefore("<").substringBefore("(")} does not go through entrada"
            }
        }
        for ((nombre, texto) in kotlin) if (nombre.removeSuffix(".kt") !in carriles.keys + "NucleoNativo" && Regex("\\bexternal\\s+fun\\b").containsMatchIn(texto)) problemas += "$nombre has native methods"
        return problemas
    }

    @Test
    fun elPuenteRegistraLasCincoClases() {
        val jni = repoFile("nucleo/src/jni/mod.rs").readText()
        val rust = repoFile("nucleo/src/jni").listFiles().orEmpty().filter { it.extension == "rs" }.associate { it.name to it.readText() }
        assertEquals("a file for each lane, and nothing else", (carriles.values.map { "$it.rs" } + "mod.rs").toSet(), rust.keys)
        val kotlin = repoFile("app/src/main/java").walk().filter { it.isFile && it.extension == "kt" }.associate { it.name to it.readText() }
        val proguard = repoFile("app/proguard-rules.pro").readText()
        assertEquals(emptyList<String>(), puentePorCarriles(jni, rust, kotlin, proguard))
        assertEquals("the first class too", emptyList<String>(), punterosDistintos(jni + repoFile("nucleo/src/prueba_abort.rs").readText()))
        // A lane with one method, as 2.4 will have, and what must be seen.
        val declara = "package app.seguridad.nucleo\n\ninternal object NucleoFormatos {\n    @JvmStatic external fun abrir(id: Long, clave: ByteArray?,\n        n: Int): ByteArray\n}\n"
        val registra = "extern \"system\" fn abrir_entrada<'local>(\n    mut env: EnvUnowned<'local>,\n    _: JClass<'local>,\n    id: jlong,\n    clave: JByteArray<'local>,\n    n: jint,\n) -> JByteArray<'local> {\n    entrada(&mut env, |env| Ok(()))\n}\n" +
            "NativeMethod::from_raw_parts(\n  jni_str!(\"abrir\"),\n  jni_str!(\"(J[BI)[B\"),\n  abrir_entrada as *mut c_void,\n)\n"
        fun con(k: String, r: String) = puentePorCarriles(jni, rust + ("formatos.rs" to r), kotlin + ("NucleoFormatos.kt" to k), proguard)
        assertEquals(emptyList<String>(), con(declara, registra))
        assertTrue("another signature", con(declara, registra.replace("(J[BI)", "(J[CI)")).isNotEmpty())
        assertTrue("declared and not registered", con(declara, "").isNotEmpty())
        assertTrue("not static", con(declara.replace("@JvmStatic ", ""), registra).isNotEmpty())
        assertTrue("a panic could cross", con(declara, registra.replace("entrada(&mut env, |env| Ok(()))", "()")).isNotEmpty())
        // B-3 of the review of task 2.3: JNI does not check the function behind the signature either.
        for ((de, por) in listOf(
            "id: jlong" to "id: jint", "clave: JByteArray" to "clave: JCharArray", "    n: jint,\n" to "", ") -> JByteArray" to ") -> JCharArray", ") -> JByteArray<'local>" to "",
            "    _: JClass<'local>,\n" to "", "abrir_entrada as" to "otra as", "abrir_entrada as *mut c_void" to "puntero()",
        )) assertTrue("$de -> $por", con(declara, registra.also { assertTrue(de, de in it) }.replaceFirst(de, por)).isNotEmpty())
        // M-1: what gives a Long is a handle, by its name, and has its release.
        val flujo = "package app.seguridad.nucleo\n\ninternal object NucleoFormatos {\n    @JvmStatic external fun flujoNuevo(): Long\n    @JvmStatic external fun flujoSoltar(id: Long)\n}\n"
        fun entradaDe(nombre: String, entra: String, sale: String, firma: String) = "extern \"system\" fn $nombre<'local>(mut env: EnvUnowned<'local>, _: JClass<'local>$entra)$sale {\n    entrada(&mut env, |env| Ok(()))\n}\nNativeMethod::from_raw_parts(jni_str!(\"$nombre\"), jni_str!(\"$firma\"), $nombre as *mut c_void)\n"
        val soltar = entradaDe("flujoSoltar", ", id: jlong", "", "(J)V")
        assertEquals(emptyList<String>(), con(flujo, entradaDe("flujoNuevo", "", " -> jlong", "()J") + soltar))
        assertTrue("8, a handle without its name", con(flujo.replace("flujoNuevo", "flujoAbrir"), entradaDe("flujoAbrir", "", " -> jlong", "()J") + soltar).isNotEmpty())
        assertTrue("without its release", con(flujo.replace("    @JvmStatic external fun flujoSoltar(id: Long)\n", ""), entradaDe("flujoNuevo", "", " -> jlong", "()J")).isNotEmpty())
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

    /** CR-2: a `CharArray` made inside the call to the core cannot be wiped by who made it. An `SG1:` is ciphertext: nothing to wipe. */
    @Test
    fun ningunTextoSeCopiaSinBorrarse() {
        val sueltos = repoFile("app/src/main/java").walk().filter { it.isFile && it.extension == "kt" }.flatMap { f ->
            Regex("""\bNucleo\w*\.\w+\([^\n]*?(\w+)\.toCharArray\(\)""").findAll(f.readText()).filterNot { "conSecreto(" in it.value }.map { "${f.name}: ${it.groupValues[1]}" }
        }.toList()
        assertEquals(listOf("Crypto.kt: token"), sueltos)
    }

    /**
     * Z2-2: JNI does not allow creating an object with an exception pending. HotSpot lets it pass, so no test on the JVM sees it;
     * ART with CheckJNI closes the process.
     */
    @Test
    fun laExcepcionPendienteSeQuitaAntesDeCrearLaNuestra() {
        fun mal(jni: String): Boolean {
            val lanzar = jni.substringAfter("\nfn lanzar(", "").substringBefore("\n}\n")
            val pasos = listOf("= env.exception_occurred() {", "        env.exception_clear();", "env.new_object(", "env.throw(").map { lanzar.indexOf(it) }
            return -1 in pasos || pasos != pasos.sorted()
        }
        val jni = repoFile("nucleo/src/jni/mod.rs").readText()
        assertFalse(mal(jni))
        assertTrue(mal(jni.replace("        env.exception_clear();\n", "")))
        assertTrue(mal(jni.replace("        env.exception_clear();\n", "        // env.exception_clear();\n")))
    }

    /** The native methods of the lanes that take a password (a `CharArray` that is not a token or a text), as `Class.method`. */
    private fun conContrasena(lanes: Collection<String>): Set<String> = lanes.flatMap { lane ->
        val clase = Regex("""internal object (\w+)""").find(lane)?.groupValues?.get(1)
        Regex("""external fun (\w+)\(([^)]*)\)""").findAll(lane).filter { it.groupValues[2].tomaContrasena() }.map { "$clase.${it.groupValues[1]}" }
    }.toSet()

    /**
     * R16-8 of the director: a handle that is not released keeps a key alive, and with 64 of them nothing more can be encrypted
     * until the app restarts. So a call of a lane whose name has «Nuevo» or «Nueva» is only in the `crear` of a
     * [Nucleo.conManejador], written as `Nucleo.conManejador(crear = { … }, soltar = { Class.prefixSoltar(it) }) { id -> … }`,
     * and `…Soltar` only in its `soltar`: the one of the same class and prefix, alone (M-1 of the review of task 2.3; a
     * `…Cerrar` is no release, M-2). `crear` is the native call and nothing else, inside `Nucleo.llamar(…) { … }`,
     * `KdfLock.deriveBlocking(borrar = { Class.prefixSoltar(it) }) { … }` (3.0, task 3.2: the same release, for a handle that
     * cannot be handed back), `KdfLock.derive(context, { Class.prefixSoltar(it) }) { … }` (the same, R88) or the two branches of an `if`. One of [derivan] is under the
     * lock, except in the `else` of `if (x is Secret.Password)`. The only named exception is the identity, which lives as long
     * as its [app.seguridad.crypto.pk.Identity]: `NucleoPk.identidadNueva`, only in Identity.kt, whose `close()` calls
     * `NucleoPk.identidadSoltar`. The other exception is the number of an open vault, `NucleoSesion.sesionReservar` (task 3.12): only in
     * `vault/SesionBoveda.kt`, whose `soltarLuego()` takes it to `sesionSoltar`. [fuentes] is by path.
     */
    private fun manejadoresSinSoltar(fuentes: Map<String, String>, derivan: Set<String>): List<String> {
        val problemas = mutableListOf<String>()
        val clases = carriles.keys.joinToString("|")
        // Strings and characters are emptied first, so a «//» or a brace inside one is not read as code.
        val ruido = Regex("\"\"\".*?\"\"\"|\"(?:\\\\.|[^\"\\\\\n])*\"|'(?:\\\\.|[^'\\\\\n])+'|/\\*.*?\\*/|//[^\n]*", RegexOption.DOT_MATCHES_ALL)
        for ((ruta, original) in fuentes) {
            if (ruta.substringAfterLast('/').removeSuffix(".kt") in carriles.keys) continue
            val t = original.replace(ruido) { if (it.value.startsWith("/")) " " else "\"\"" }
                .replace(Regex("(?m)^\\s*import app\\.seguridad\\.nucleo\\.(?:$clases)$"), "")
            for (m in Regex("\\b(?:$clases)\\b(?!\\s*\\.\\s*\\w+\\s*\\()").findAll(t)) problemas += "$ruta: a lane that is not called directly: ${t.substring(m.range.first).lines().first()}"
            // Where a handle may be made and released: the calls of the helper that are well written.
            val dentro = mutableListOf<IntRange>()
            for (m in Regex("""\bNucleo\s*\.\s*conManejador\s*\(""").findAll(t)) {
                val fin = cierra(t, m.range.last)
                fun tras(patron: String, desde: Int) = Regex("\\G$patron").find(t, desde)?.range?.last
                val crear = tras("""\s*crear\s*=\s*\{""", m.range.last + 1)
                val soltar = crear?.let { tras("""\s*,\s*soltar\s*=\s*\{""", cierra(t, it)) }
                val bien = soltar != null && tras("""\s*,?\s*\)""", cierra(t, soltar)) == fin - 1 && tras("""\s*\{""", fin) != null
                val nuevo = if (bien) soloCrea(t.substring(crear + 1, cierra(t, crear) - 1), derivan, bajoCerrojo = false) else null
                val suelta = if (bien) t.substring(soltar + 1, cierra(t, soltar) - 1).filterNot(Char::isWhitespace) else null
                if (nuevo == null || suelta != "${nuevo.replace(Regex("Nuev[oa]\\w*$"), "")}Soltar(it)") problemas += "$ruta: a conManejador that makes $nuevo and releases with «$suelta»"
                else dentro += m.range.first until fin
            }
            for (m in Regex("\\b($clases)\\s*\\.\\s*(\\w*(?:[Nn]uev[oa]\\w*|[Rr]eservar|[Ss]oltar))\\s*\\(").findAll(t)) {
                val nombre = "${m.groupValues[1]}.${m.groupValues[2]}"
                if (nombre == "NucleoSesion.sesionReservar" || nombre == "NucleoSesion.sesionSoltar") {
                    if (ruta != "vault/SesionBoveda.kt") problemas += "$ruta: $nombre outside SesionBoveda.kt"
                    fun cuerpo(de: String) = Regex("""\bfun $de\(\)[^{=]*\{""").find(t)?.let { t.substring(it.range.last, cierra(t, it.range.last)) }.orEmpty()
                    val lanza = Regex("""proceso\s*\.\s*launch\(hilo\)\s*\{\s*vaciarCola\(\)\s*\}""").containsMatchIn(cuerpo("soltarLuego"))
                    if (!lanza || "NucleoSesion.sesionSoltar(s.id)" !in cuerpo("vaciarCola")) problemas += "$ruta: soltarLuego() does not release the vault"
                } else if (nombre in noSonManejadores) {
                    // The number of a draft: nothing to release.
                } else if (nombre == "NucleoPk.identidadNueva" || nombre == "NucleoPk.identidadSoltar") {
                    val close = Regex("""override fun close\(\)[^{=]*\{""").find(t)?.let { it.range.last until cierra(t, it.range.last) } ?: IntRange.EMPTY
                    if (!ruta.endsWith("crypto/pk/Identity.kt")) problemas += "$ruta: $nombre outside Identity.kt"
                    if (!Regex("""\bNucleoPk\s*\.\s*identidadSoltar\(""").containsMatchIn(t.substring(close))) problemas += "$ruta: close() does not release the identity"
                } else if (dentro.none { m.range.first in it }) {
                    problemas += "$ruta: $nombre outside Nucleo.conManejador"
                }
            }
        }
        return problemas
    }

    /**
     * The native method that [crear] calls, as `Class.method`, if that is all it does (see [manejadoresSinSoltar]) and, for one
     * of [derivan], under the lock; if not, null.
     */
    private fun soloCrea(crear: String, derivan: Set<String>, bajoCerrojo: Boolean): String? {
        val t = crear.trim()
        fun abre(patron: String) = Regex("^$patron").find(t)?.range?.last
        /** What is between the brace at [abre] and its own, when nothing comes after it. */
        fun bloque(abre: Int?) = abre?.takeIf { cierra(t, it) == t.length }?.let { t.substring(it + 1, t.length - 1) }
        fun trasParentesis(patron: String) = abre(patron)?.let { cierra(t, it) }
        fun llave(desde: Int?) = desde?.let { Regex("""\G\s*\{""").find(t, it)?.range?.last }

        abre("""(?:${carriles.keys.joinToString("|")})\s*\.\s*\w*[Nn]uev[oa]\w*\s*\(""")?.let { i ->
            val nombre = t.substring(0, i).filterNot(Char::isWhitespace)
            return nombre.takeIf { cierra(t, i) == t.length && (bajoCerrojo || it !in derivan) }
        }
        bloque(llave(trasParentesis("""Nucleo\s*\.\s*llamar\s*\(""")))?.let { return soloCrea(it, derivan, bajoCerrojo) }
        // An identity gives its own number ([app.seguridad.crypto.pk.Identity.conSuNumero]): the same call, inside a lambda with a name.
        bloque(llave(trasParentesis("""\w+\s*\.\s*conSuNumero\s*\(""")))?.let { return soloCrea(it.replaceFirst(Regex("""^\s*\w+\s*->"""), ""), derivan, bajoCerrojo) }
        // R88: `derive` too says how to release a handle that cannot be handed back. Between its parentheses, the context goes first.
        val borrar = Regex("""^KdfLock\s*\.\s*(?:deriveBlocking\s*\(|derive\s*\(\s*[\w.]+\s*,)\s*(?:borrar\s*=\s*)?\{\s*([\w.]+)Soltar\(it\)\s*\}\s*\)\s*\{""").find(t)
        bloque(borrar?.range?.last)?.let { dentro ->
            return soloCrea(dentro, derivan, true)?.takeIf { it.replace(Regex("Nuev[oa]\\w*$"), "") == borrar!!.groupValues[1] }
        }
        val si = trasParentesis("""if\s*\(""") ?: return null
        val sinContrasena = Regex("""if\s*\(\s*\w+ is Secret\.Password\s*\)""").matches(t.substring(0, si))
        // The «else» of this «if»: the one outside every brace of the first branch, which has no other «if» of its own there.
        val otro = Regex("""\belse\b""").findAll(t).map { it.range.first }.firstOrNull { i -> t.substring(si, i).let { r -> r.count { it == '{' } == r.count { it == '}' } } } ?: return null
        val una = soloCrea(t.substring(si, otro), derivan, bajoCerrojo)
        val otra = soloCrea(t.substring(otro + "else".length), if (sinContrasena) emptySet() else derivan, bajoCerrojo)
        return una.takeIf { it == otra }
    }

    @Test
    fun cadaManejadorSeSuelta() {
        val raiz = repoFile("app/src/main/java/app/seguridad")
        val fuentes = raiz.walk().filter { it.isFile && it.extension == "kt" }.associate { it.relativeTo(raiz).invariantSeparatorsPath to it.readText() }
        val derivan = conContrasena(carriles.keys.map { fuentes.getValue("nucleo/$it.kt") })
        assertEquals("the ones with a password are read", setOf("NucleoFormatos.textoCifrar", "NucleoFormatos.textoAbrir"), derivan.filter { ".texto" in it }.toSet())
        assertEquals(emptyList<String>(), manejadoresSinSoltar(fuentes, derivan))
        // The helper itself: nothing between the handle and its try, and the release whatever happens (NucleoCargaTest runs it).
        val ayudante = fuentes.getValue("nucleo/Nucleo.kt").substringAfter("inline fun <T> conManejador(", "").substringBefore("\n    }\n").replace(Regex("\\s+"), " ")
        assertEquals("crear: () -> Long, soltar: (Long) -> Unit, usar: (Long) -> T): T { val id = crear() return try { usar(id) } finally { soltar(id) }", ayudante)

        fun mira(t: String, ruta: String = "crypto/FileCrypto.kt") = manejadoresSinSoltar(mapOf(ruta to t), setOf("NucleoFormatos.flujoNuevoCifrar"))
        val nuevo = "NucleoFormatos.flujoNuevoCifrar(cabecera(1), \"} // {\")"
        fun forma(crear: String, soltar: String = "NucleoFormatos.flujoSoltar(it)") =
            "import app.seguridad.nucleo.NucleoFormatos\nfun f() {\n    Nucleo.conManejador(\n        crear = { $crear }, // x\n        soltar = { $soltar },\n    ) { id ->\n        NucleoFormatos.flujoLote(id, a)\n    }\n}\n"
        val cerrojo = "KdfLock.deriveBlocking(borrar = { NucleoFormatos.flujoSoltar(it) })"
        val conCerrojo = "$cerrojo { Nucleo.llamar(c) { $nuevo } }"
        for (bien in listOf(
            conCerrojo,
            "Nucleo.llamar(c) { $cerrojo { $nuevo } }",
            "Nucleo.llamar(c) { if (secret is Secret.Password) $cerrojo { $nuevo } else $nuevo }",
            "if (secret is Secret.Password) $cerrojo { Nucleo.llamar(c) { $nuevo } } else Nucleo.llamar(c) { $nuevo }",
        )) assertEquals(bien, emptyList<String>(), mira(forma(bien)))
        // R88: the same with the one that suspends.
        val suspende = "KdfLock.derive(hilo, { NucleoFormatos.flujoSoltar(it) }) { Nucleo.llamar(c) { $nuevo } }"
        for (bien in listOf(suspende, suspende.replace("hilo, {", "Dispatchers.Default, borrar = {"))) assertEquals(bien, emptyList<String>(), mira(forma(bien)))
        val contacto = forma("Nucleo.llamar(c) { NucleoPk.contactoNuevoAbrir(a) }", "NucleoPk.contactoSoltar(it)").replace("flujoLote(id, a)", "flujoLote(id, a)\n        NucleoPk.contactoCerrar(id)")
        assertEquals("nothing to derive, and the cryptographic end inside", emptyList<String>(), mira(contacto))
        val conIdentidad = contacto.replace("Nucleo.llamar(c) { NucleoPk", "me.conSuNumero(c) { yo -> NucleoPk")
        assertEquals("with the number of an identity", emptyList<String>(), mira(conIdentidad))
        fun mal(nombre: String, t: String) = assertTrue(nombre, mira(t).isNotEmpty())
        // The table of the review of task 2.3 (M-1, M-2). By hand, with the lock or without it, there is no form that is accepted.
        fun aMano(crear: String, final: String = "NucleoFormatos.flujoSoltar(id)") = "fun f() {\n    val id = $crear\n    try { x(id) } finally { $final }\n}\n"
        mal("1, by hand", aMano(conCerrojo))
        mal("2, by hand", aMano("Nucleo.llamar(c) { $cerrojo { $nuevo } }"))
        mal("3, by hand", aMano("if (p) $conCerrojo else Nucleo.llamar(c) { $nuevo }"))
        mal("4, by hand without the lock", aMano("Nucleo.llamar(c) { $nuevo }"))
        mal("4, without the lock", forma("Nucleo.llamar(c) { $nuevo }"))
        mal("4, without the lock for something else than a key", forma("if (p) $conCerrojo else Nucleo.llamar(c) { $nuevo }"))
        mal("4, a handle lost under the lock is not released", forma(conCerrojo.replace("(borrar = { NucleoFormatos.flujoSoltar(it) })", "")))
        mal("4, nor with derive (R88)", forma("KdfLock.derive(hilo) { Nucleo.llamar(c) { $nuevo } }"))
        mal("4, nor if what it does is something else", forma(suspende.replace("NucleoFormatos.flujoSoltar(it)", "x()")))
        mal("4, or another one is, with derive", forma(suspende.replace("flujoSoltar", "otroSoltar")))
        mal("4, or another one is", forma(conCerrojo.replace("flujoSoltar", "otroSoltar")))
        mal("4, after the lock", forma("$cerrojo { x() }\n Nucleo.llamar(c) { $nuevo }"))
        mal("5, by hand", aMano(nuevo, "if (ok) NucleoFormatos.flujoSoltar(id)"))
        mal("5, only sometimes", forma(conCerrojo, "if (ok) NucleoFormatos.flujoSoltar(it)"))
        mal("6, by hand", aMano(nuevo, "output.close(); NucleoFormatos.flujoSoltar(id)"))
        mal("6, after something that can fail", forma(conCerrojo, "output.close(); NucleoFormatos.flujoSoltar(it)"))
        mal("7, by hand", aMano(nuevo, "NucleoPk.identidadSoltar(id)"))
        mal("7, another class", forma(conCerrojo, "NucleoPk.flujoSoltar(it)"))
        mal("7, another handle", forma(conCerrojo, "NucleoFormatos.otroSoltar(it)"))
        mal("M-2, the cryptographic end", contacto.replace("contactoSoltar", "contactoCerrar"))
        mal("something else with the identity", conIdentidad.replace("yo -> ", "yo -> leer(); "))
        mal("M-2, by hand", aMano("NucleoPk.contactoNuevoAbrir(a)", "NucleoPk.contactoCerrar(id)"))
        // 8, a handle with another name: elPuenteRegistraLasCincoClases, by what the lane declares.
        mal("another number", forma("$conCerrojo; 5L"))
        mal("something between the handle and its try", forma("val id = $conCerrojo\n leer()\n id"))
        mal("released by hand too", forma(conCerrojo) + "fun g() = NucleoFormatos.flujoSoltar(7)")
        mal("commented", forma(conCerrojo, "/* NucleoFormatos.flujoSoltar(it) */"))
        mal("another name", forma(conCerrojo).replace("nucleo.NucleoFormatos\n", "nucleo.NucleoFormatos as F\n"))
        mal("a reference", "val nuevo = NucleoFormatos::flujoNuevoCifrar")
        mal("with a receiver", "with(NucleoFormatos) { flujoNuevoCifrar(a) }")
        // The identity, only in its class and with its close().
        val identidad = "class Identity {\n init { manejador = NucleoPk.identidadNueva(s) }\n override fun close() { NucleoPk.identidadSoltar(manejador) }\n}"
        assertEquals(emptyList<String>(), mira(identidad, "crypto/pk/Identity.kt"))
        assertTrue(mira(identidad).isNotEmpty())
        assertTrue(mira(identidad.replace("NucleoPk.identidadSoltar(manejador)", ""), "crypto/pk/Identity.kt").isNotEmpty())
        // The number of an open vault, only in its owner, and with the way to release it. That of a draft needs none.
        val dueno = fuentes.getValue("vault/SesionBoveda.kt")
        assertTrue(mira(dueno, "vault/VaultStore.kt").isNotEmpty())
        for ((de, a) in listOf("NucleoSesion.sesionSoltar(s.id)" to "x(s.id)", "proceso.launch(hilo) { vaciarCola() }" to "x()", "{ vaciarCola() }" to "{ }")) {
            assertTrue(de, de in dueno)
            assertTrue(de, mira(dueno.replace(de, a), "vault/SesionBoveda.kt").isNotEmpty())
        }
        mal("a vault by hand", "val id = NucleoSesion.sesionReservar()")
        assertEquals(emptyList<String>(), mira("s.usar({ }) { id -> NucleoSesion.sesionNuevaClave(id, a, k, 1, 2, x) }"))
    }

    /** The Kotlin of the app that calls the session, without comments or texts. */
    private fun llamadasALaSesion(fuentes: Map<String, String>): List<String> {
        val ruido = Regex("\"\"\".*?\"\"\"|\"(?:\\\\.|[^\"\\\\\n])*\"|'(?:\\\\.|[^'\\\\\n])+'|/\\*.*?\\*/|//[^\n]*", RegexOption.DOT_MATCHES_ALL)
        // Without the name next to the dot, as CryptoInventarioTest sees it.
        val problemas = CryptoInventarioTest().escondites(fuentes).toMutableList()
        for ((ruta, original) in fuentes) {
            if (ruta == "nucleo/NucleoSesion.kt") continue
            val t = original.replace(ruido) { if (it.value.startsWith("/")) " " else "\"\"" }
            if (ruta != "vault/SesionBoveda.kt") {
                // Who works on the core's threads: the owner's `usar` and `derivar`, or what has no vault, given those threads.
                // What gives a key or the whole list, only through the owner and with a `borrar` that does something.
                val borran = mutableListOf<IntRange>()
                val dentro = Regex("""\.\s*(?:usar|derivar)\b|\b(?:KdfLock\s*\.\s*derive|withContext)\s*\(\s*(?:hiloSesion|NucleoHilos\s*\.\s*sesion)\b""").findAll(t).mapNotNull { m ->
                    val parentesis = if (m.value.contains('(')) m.range.first + m.value.indexOf('(') else Regex("""\G\s*\(""").find(t, m.range.last + 1)?.range?.last
                    val desde = parentesis?.let { cierra(t, it) } ?: (m.range.last + 1)
                    Regex("""\G\s*\{""").find(t, desde)?.range?.last?.let { it until cierra(t, it) }?.also {
                        val nada = parentesis == null || Regex("""\{\s*(?:\w+\s*->\s*)?(?:Unit\s*)?\}""").containsMatchIn(t.substring(parentesis, desde))
                        if (m.value.startsWith(".") && !nada) borran += it
                    }
                }.toList()
                for (m in Regex("""\bNucleoSesion\s*(\.|::)\s*(\w+)""").findAll(t)) {
                    if (t.substring(0, m.range.first).substringAfterLast('\n').trimStart().startsWith("import ")) continue
                    if (m.groupValues[1] == "::" || m.groupValues[2] == "sesionBloquear" || dentro.none { m.range.first in it }) problemas += "$ruta: ${m.value}"
                    if (m.groupValues[2] in setOf("sesionCopiaClave", "entradasParaKotlinTemporal") && borran.none { m.range.first in it }) problemas += "$ruta: nobody wipes ${m.value}"
                }
            } else {
                // The owner: each call, where it has to be.
                val metodos = Regex("""\bNucleoSesion\s*\.\s*(\w+)""").findAll(t).map { it.groupValues[1] }.toList()
                if (metodos.sorted() != listOf("sesionBloquear", "sesionReservar", "sesionSoltar", "sesionSoltar")) problemas += "$ruta calls $metodos"
                val reserva = Regex("""return\s+withContext\(hilo\)\s*\{""").findAll(t).map { t.substring(it.range.last, cierra(t, it.range.last)) }.toList()
                if (reserva.none { "NucleoSesion.sesionReservar()" in it && "vaciarCola()" in it }) problemas += "$ruta reserves on another thread"
                if (Regex("""\bvaciarCola\(\)""").findAll(t).count() != 3 || "proceso.launch(hilo) { vaciarCola() }" !in t) problemas += "$ruta releases on another thread"
                if (Regex("""\bconDueno\(""").findAll(t).count() != 2) problemas += "$ruta: conDueno is called from somewhere else"
                if (!Regex("""fun bloquear\(guarda: Boolean\) = NucleoSesion\.sesionBloquear\(id, guarda\)\n""").containsMatchIn(t)) problemas += "$ruta: bloquear waits for something"
            }
        }
        return problemas
    }

    /** D3-1: [app.seguridad.nucleo.NucleoSesion.sesionBloquear] is the only entry of the vault that is called out of the core's threads. */
    @Test
    fun laSesionSoloEnSusHilos() {
        val raiz = repoFile("app/src/main/java/app/seguridad")
        val fuentes = raiz.walk().filter { it.isFile && it.extension == "kt" }.associate { it.relativeTo(raiz).invariantSeparatorsPath to it.readText() }
        assertEquals(emptyList<String>(), llamadasALaSesion(fuentes))
        val conVault = fuentes.filterKeys { it == "vault/Vault.kt" }
        fun mira(t: String, ruta: String = "vault/VaultStore.kt") = llamadasALaSesion(conVault + (ruta to t))
        for (bien in listOf(
            "s.usar({ }) { id -> Nucleo.llamar(c) { NucleoSesion.sesionEstado(id) } }",
            "s.derivar({ }) { NucleoSesion.sesionNuevaMaestra(it, a) }",
            "KdfLock.derive(hiloSesion, { it.fill(0) }) { NucleoSesion.sesionNombreConMaestra(a, m, k) }",
            "withContext(NucleoHilos.sesion) { NucleoSesion.archivoCabecera(a) }",
            "import app.seguridad.nucleo.NucleoSesion\n// NucleoSesion.sesionEstado(id)",
            "s.usar({ it.fill(0) }) { NucleoSesion.sesionCopiaClave(it) }",
            "s.usar({ (json, _) -> json.fill('0') }) { val n = LongArray(1); NucleoSesion.entradasParaKotlinTemporal(it, n) to n[0] }",
        )) assertEquals(bien, emptyList<String>(), mira(bien))
        for (mal in listOf(
            "NucleoSesion.sesionEstado(id)", "s.usar({ }) { } + NucleoSesion.sesionEstado(id)", "s.usar({ }, NucleoSesion::sesionEstado)",
            "withContext(Dispatchers.Default) { NucleoSesion.archivoCabecera(a) }", "NucleoSesion.sesionBloquear(id, true)",
            "s.usar({ }) { NucleoSesion.sesionBloquear(it, true) }",
            // A key or the list that nobody wipes if the caller is cancelled.
            "s.usar({ }) { NucleoSesion.sesionCopiaClave(it) }", "s.derivar({ _ -> }) { NucleoSesion.sesionCopiaClave(it) }",
            "s.usar({ Unit }) { NucleoSesion.entradasParaKotlinTemporal(it, n) }", "s.usar({ /* fill */ }) { NucleoSesion.sesionCopiaClave(it) }",
            "withContext(NucleoHilos.sesion) { NucleoSesion.sesionCopiaClave(id) }",
            // The ways to call it without its name next to the dot: those CryptoInventarioTest knows.
            "with(NucleoSesion) { sesionEstado(id) }", "NucleoSesion.run { sesionEstado(id) }", "val n = NucleoSesion\n n.sesionEstado(id)",
            "import app.seguridad.nucleo.NucleoSesion as N\n N.sesionEstado(id)", "import app.seguridad.nucleo.NucleoSesion.sesionEstado\n sesionEstado(id)",
            "import app.seguridad.nucleo.NucleoSesion.*\n sesionEstado(id)", "typealias N = app.seguridad.nucleo.NucleoSesion",
        )) assertTrue(mal, mira(mal).isNotEmpty())
        val dueno = fuentes.getValue("vault/SesionBoveda.kt")
        for ((de, a) in listOf(
            "= NucleoSesion.sesionBloquear(id, guarda)\n" to "= synchronized(cerrojo) { NucleoSesion.sesionBloquear(id, guarda) }\n",
            "return withContext(hilo) {\n" to "return run {\n", "proceso.launch(hilo) { vaciarCola() }" to "vaciarCola()",
            "pedida = true\n" to "pedida = true\n            NucleoSesion.sesionSoltar(id)\n",
        )) {
            assertTrue(de, de in dueno)
            assertTrue(de, mira(dueno.replace(de, a), "vault/SesionBoveda.kt").isNotEmpty())
        }
    }

    /** What is wrong in how `jni/sesion.rs` uses the table of the vaults (§3.2 of the plan of part 3, R90). */
    private fun turnosDeLaSesion(rust: Map<String, String>): List<String> {
        val problemas = mutableListOf<String>()
        fun codigo(t: String) = t.replace(Regex("""//[^\n]*"""), "").replace(Regex("""(?ms)^#\[cfg\((test|feature = "test-rng")\)]\n(pub(\(\w+\))? )?mod \w+ \{\n.*?^}\n"""), "")
        val estaticas = rust.flatMap { (ruta, t) -> Regex("""\bstatic\s+\w+\s*:\s*[^=;]*\bSesiones\b""").findAll(codigo(t)).map { ruta } }
        if (estaticas != listOf("jni/sesion.rs")) problemas += "the table of the vaults is in $estaticas"
        val t = codigo(rust.getValue("jni/sesion.rs"))
        val funciones = Regex("""(?ms)^(?:pub\(super\) )?(?:extern "system" )?fn (\w+).*?^}\n""").findAll(t).associate { it.groupValues[1] to it.value }
        fun quien(metodo: String) = funciones.flatMap { (f, c) -> Regex("""\bSESIONES\s*\.\s*$metodo\(""").findAll(c).map { f } }.sorted()
        // Who goes on with a save under way; `guardar` is the end of the three that change the vault.
        for ((metodo, deben) in mapOf(
            "con_y_termina" to listOf("guardar", "reemplazar_datos_temporal", "sesion_borrador", "sesion_cambiar", "sesion_cambiar_maestra"),
            "con_adjuntos" to listOf("sesion_adjuntos", "sesion_adjuntos"),
            "confirmar" to listOf("sesion_confirmar"), "descartar" to listOf("sesion_descartar"), "soltar" to listOf("sesion_soltar"), "bloquear" to listOf("sesion_bloquear"),
        )) if (quien(metodo) != deben) problemas += "$metodo is used by ${quien(metodo)}"
        val guardan = funciones.filter { (f, c) -> f != "guardar" && Regex("""\bguardar\(""").containsMatchIn(c) }.keys
        if (guardan != setOf("sesion_cambiar", "sesion_cambiar_maestra", "reemplazar_datos_temporal")) problemas += "guardar is called by $guardan"
        // R90: inside a turn, only what is sealed goes to an array of Java, and no other turn nor release.
        for (m in Regex("""\bSESIONES\s*\.\s*(con|con_y_termina|con_adjuntos)\(""").findAll(t)) {
            val dentro = t.substring(m.range.last, cierra(t, m.range.last))
            if (Regex("""\bSESIONES\s*\.\s*(?!sigue\()""").containsMatchIn(dentro)) problemas += "a turn inside another: $dentro"
            if (Regex("""\bsoltar\(|\bdar_leido\(|\bdar_bytes\(|_from_slice\(|\barray_nuevo\(|PrimitiveArray""").containsMatchIn(dentro)) problemas += "an array or a release inside the turn: $dentro"
        }
        val sellan = funciones.filter { (f, c) -> f != "array_sellado" && Regex("""\barray_sellado\(""").containsMatchIn(c) }.keys
        if (sellan != setOf("guardar", "sesion_borrador", "sesion_sellar")) problemas += "array_sellado is called by $sellan"
        // What is read in a turn comes out only through `dar_leido`, which looks at the mark again and wipes.
        for ((f, c) in funciones) if (Regex("""\bSESIONES\s*\.\s*con(_adjuntos)?\(""").containsMatchIn(c) && Regex("""-> J\w+Array""").containsMatchIn(c) && f != "sesion_sellar") {
            if (!Regex("""\bdar_(leido|bytes)\(""").containsMatchIn(c) || "_from_slice(" in c) problemas += "$f gives what it read by itself"
        }
        if ("if let Err(e) = llenar(env, &array).and_then(|()| vale()) {\n        let _ = poner_a_cero(env, &array, n);" !in funciones["dar_leido"].orEmpty()) problemas += "dar_leido does not wipe, or hides its error"
        return problemas
    }

    @Test
    fun losTurnosDeLaSesion() {
        val raiz = repoFile("nucleo/src")
        val rust = raiz.walk().filter { it.isFile && it.extension == "rs" }.associate { it.relativeTo(raiz).invariantSeparatorsPath to it.readText() }
        assertEquals(emptyList<String>(), turnosDeLaSesion(rust))
        fun mal(de: String, a: String, archivo: String = "jni/sesion.rs") {
            val t = rust.getValue(archivo)
            assertTrue(de, de in t)
            assertTrue("$de -> $a", turnosDeLaSesion(rust + (archivo to t.replaceFirst(de, a))).isNotEmpty())
        }
        mal("\nuse ", "\nstatic OTRA: crate::boveda::sesion::Sesiones = crate::boveda::sesion::Sesiones::nueva();\nuse ", "jni/pk.rs")
        mal("SESIONES.con(id, Sesion::estado)", "SESIONES.con_y_termina(id, |s| s.estado())")
        mal("SESIONES.con_adjuntos(id, |_| Ok(()))", "SESIONES.con(id, |_| Ok(()))")
        mal("SESIONES.con(id, Sesion::copia_de_la_clave)", "SESIONES.con(id, |s| { SESIONES.soltar(id); s.copia_de_la_clave() })")
        mal("        dar_bytes(env, id, &clave[..])", "        Ok(env.byte_array_from_slice(&clave[..])?)")
        mal("        let _ = poner_a_cero(env, &array, n);\n", "")
        mal("        let _ = poner_a_cero(env, &array, n);\n", "        poner_a_cero(env, &array, n)?;\n")
        mal("let bytes = s.entregar(borrador)?;\n            array_sellado(env, &bytes)", "let bytes = s.entregar(borrador)?;\n            dar_bytes(env, id, &bytes)")
    }

    /**
     * I-3 of the review of task 2.3: an [app.seguridad.crypto.pk.Identity] keeps its private keys in the core until it is closed.
     * What opens one ends it with `use`, or is `openIdentity()`, whose callers do the same.
     */
    private fun identidadesSinCerrar(fuentes: Map<String, String>): List<String> {
        val ruido = Regex("\"\"\".*?\"\"\"|\"(?:\\\\.|[^\"\\\\\n])*\"|/\\*.*?\\*/|//[^\n]*", RegexOption.DOT_MATCHES_ALL)
        return fuentes.flatMap { (ruta, original) ->
            val t = original.replace(ruido) { if (it.value.startsWith("/")) " " else "\"\"" }
            val problemas = mutableListOf<String>()
            for (m in Regex("""(?<!\bclass )\b(Identity|openIdentity)\s*\(""").findAll(t)) {
                if (Regex("""fun VaultEntry\.$""").containsMatchIn(t.substring(0, m.range.first))) continue
                val antes = t.substring(0, m.range.first).trimEnd()
                val abre = ruta == "vault/Contacts.kt" && m.groupValues[1] == "Identity" && antes.endsWith("return")
                val seUsa = Regex("""\G\s*\.\s*use\s*[({]""").find(t, cierra(t, m.range.last)) != null
                if (!abre && !seUsa) problemas += "$ruta: ${t.substring(m.range.first).lines().first()}"
            }
            if (Regex("""::\s*(Identity|openIdentity)\b|\b(Identity|openIdentity)\s+as\b""").containsMatchIn(t)) problemas += "$ruta: a reference or another name"
            problemas
        }
    }

    @Test
    fun cadaIdentidadSeCierra() {
        val raiz = repoFile("app/src/main/java/app/seguridad")
        val fuentes = raiz.walk().filter { it.isFile && it.extension == "kt" }.associate { it.relativeTo(raiz).invariantSeparatorsPath to it.readText() }
        assertEquals(emptyList<String>(), identidadesSinCerrar(fuentes))
        assertTrue("it finds them", Regex("""openIdentity\(\)\.use""").findAll(fuentes.getValue("vault/ContactsView.kt")).count() >= 2)
        fun mira(t: String, ruta: String = "vault/Trash.kt") = identidadesSinCerrar(mapOf(ruta to t))
        for (bien in listOf("e.openIdentity().use { it.edPublic }", "e.openIdentity().use(block)", "Identity(a(b)).use { }", "e.openIdentity()\n    .use { }", "// Identity(s)", "class Identity(seed: ByteArray)"))
            assertEquals(bien, emptyList<String>(), mira(bien))
        assertEquals(emptyList<String>(), mira("return Identity(seed)", "vault/Contacts.kt"))
        for (mal in listOf("return Identity(seed)", "val yo = e.openIdentity()", "Identity(s).also { it.use { } }", "e.openIdentity().edPublic", "f(::Identity)", "import app.seguridad.crypto.pk.Identity as I", "e.openIdentity() // .use { }"))
            assertTrue(mal, mira(mal).isNotEmpty())
        assertTrue(mira("val yo = Identity(seed)", "vault/Contacts.kt").isNotEmpty())
    }

    /**
     * R17-1 and R17-2 of the director: only pk/hpke.rs names the crate `hpke`, whose plain X-Wing takes what Bouncy Castle
     * refuses, and `rand_core`, whose only generator will give the bytes that came from Kotlin.
     */
    private fun nombranHpke(fuentes: Map<String, String>): List<String> = fuentes.filterKeys { it != "pk/hpke.rs" }.flatMap { (ruta, t) ->
        val codigo = t.lines().filterNot { it.trimStart().startsWith("//") }.joinToString("\n")
        // `super::hpke::` and `pk::hpke::` are the module of the core, not the crate.
        listOf(Regex("""(?<!\bsuper::)(?<!\bpk::)\bhpke\s*::"""), Regex("""\b(use|extern crate)\s+(::)?hpke\b"""), Regex("""\brand_core\b"""), Regex("""\bx_wing\b"""))
            .mapNotNull { r -> r.find(codigo)?.let { "$ruta: ${it.value}" } }
    }

    @Test
    fun soloUnArchivoNombraHpke() {
        val raiz = repoFile("nucleo/src")
        val fuentes = raiz.walk().filter { it.isFile && it.extension == "rs" }.associate { it.relativeTo(raiz).invariantSeparatorsPath to it.readText() }
        assertEquals(emptyList<String>(), nombranHpke(fuentes))
        val hpke = fuentes.getValue("pk/hpke.rs").lines().filterNot { it.trimStart().startsWith("//") }.joinToString("\n")
        assertTrue("it is there", "use hpke::" in hpke)
        assertFalse("never the X-Wing that takes a point of small order", Regex("""\bXWing\b""").containsMatchIn(hpke))
        assertFalse("never the derivation of HPKE", Regex("""\b(derive_keypair|gen_keypair\w*)\b""").containsMatchIn(hpke))
        fun mira(t: String) = nombranHpke(mapOf("pk/firma.rs" to t))
        for (bien in listOf("use super::hpke::Privada;", "use crate::pk::hpke::Privada;", "// hpke::Kem", "mod hpke;")) assertEquals(bien, emptyList<String>(), mira(bien))
        for (mal in listOf("use hpke::Kem;", "use ::hpke::Kem;", "let k = hpke::kem::XWing;", "extern crate hpke;", "use hpke as h;", "use rand_core::TryRng;", "use ed25519_dalek::rand_core;", "x_wing::X"))
            assertTrue(mal, mira(mal).isNotEmpty())
    }

    /**
     * B-2 of the review of task 2.8: the seed of an identity never goes through the heap, so the count of wiped bytes does not
     * see it. The entry copies it with `copiar_fijo`, whose two arrays wipe themselves, and nothing in the carrils keeps a
     * value from being dropped.
     */
    @Test
    fun laSemillaSeBorra() {
        val pk = repoFile("nucleo/src/jni/pk.rs").readText()
        val nueva = pk.substringAfter("fn identidad_nueva<'local>(").substringBefore("\n}\n")
        assertEquals(listOf("semilla: JByteArray<'local>,", "let semilla = copiar_fijo(env, &semilla)?;", "let identidad = Identidad::desde_semilla(&semilla)?;", "drop(semilla);"), nueva.lines().map { it.trim() }.filter { "semilla" in it })
        val fijo = repoFile("nucleo/src/jni/mod.rs").readText().substringAfter("fn copiar_fijo<").substringBefore("\n}\n")
        for (l in listOf(") -> Result<Zeroizing<[u8; N]>, Codigo> {", "let mut leido = Zeroizing::new([0i8; N]);", "let mut copia = Zeroizing::new([0u8; N]);")) assertTrue(l, l in fijo)
        // B-1 of the review of tasks 2.9 and 2.10: the key that comes out of the seed is an array too, and what the core gives in Signatures.kt.
        val claves = repoFile("nucleo/src/pk/identidad.rs").readText().substringAfter("fn desde_semilla(").substringBefore("\n    }\n").lines().map { it.trim() }
        assertEquals(listOf("let mut clave = Zeroizing::new([0; 32]);"), claves.filter { "clave = " in it })
        assertEquals("both keys come out in it", 2, claves.count { "&mut *clave)?;" in it })
        val firmas = repoFile("app/src/main/java/app/seguridad/crypto/pk/Signatures.kt").readText()
        assertTrue("private fun text(utf8: ByteArray): String = try {\n    utf8.decodeToString()\n} finally {\n    utf8.fill(0)\n}\n" in firmas)
        assertEquals("nobody else reads them", 1, firmas.split("decodeToString(").size - 1)
        val guarda = Regex("""\bforget\b|\bManuallyDrop\b|\bleak\b""")
        val carriles = repoFile("nucleo/src/jni").listFiles().orEmpty().filter { it.name != "mod.rs" }
        assertTrue(carriles.any { it.name == "pk.rs" })
        for (f in carriles) assertEquals(f.name, null, guarda.find(f.readText())?.value)
    }

    /**
     * Tasks 2.11 and 2.12: what a test cannot look at while it runs. In Kotlin, the texts and the record 0 that the core gives, and the
     * `CharArray` it takes; in Rust, the key of a file for a contact, which is an array and not on the heap (the allocator wipes that), and
     * nothing in pk/ that keeps a value from being dropped. The rest, in `loQueSeBorra` of MensajeDiferencialTest and of
     * ArchivoContactoDiferencialTest.
     */
    @Test
    fun loDeLosContactosSeBorra() {
        val pk = repoFile("app/src/main/java/app/seguridad/crypto/pk")
        for ((archivo, desde, borra) in listOf(
            Triple("Message.kt", "val chars = text.toCharArray()", "chars.fill('\\u0000')"),
            Triple("Message.kt", "NucleoPk.mensajeAbrir(id, raw, signer) }", "message.fill(0)"),
            Triple("FileMessage.kt", "val plain0 = Nucleo.llamar(OPENING_FILE) { NucleoPk.contactoNombre(id, sealed0) }", "plain0.fill(0)"),
        )) {
            val tras = File(pk, archivo).readText().substringAfter(desde, "").replace(Regex("\\s+"), " ")
            assertEquals("$archivo: the next finally after «$desde»", "$borra }", tras.substringAfter("} finally { ", "").take(borra.length + 2))
        }
        val raiz = repoFile("nucleo/src/pk")
        val archivo = File(raiz, "archivo.rs").readText().substringBefore("#[cfg(test)]")
        val claves = archivo.lines().map { it.trim() }.filter { "clave = " in it }
        assertEquals(List(2) { "let mut clave = Zeroizing::new([0; 32]);" }, claves)
        val guarda = Regex("""\bforget\b|\bManuallyDrop\b|\bleak\b""")
        for (f in raiz.listFiles().orEmpty()) assertEquals(f.name, null, guarda.find(f.readText())?.value)
    }

    /** RBB-3: only NO_ES_PARA_TI tries another join of the pieces; any other failure of the core is itself, never «No es para ti». */
    @Test
    fun soloLoQueNoEsParaTiPruebaOtraUnion() {
        val mensaje = repoFile("app/src/main/java/app/seguridad/crypto/pk/Message.kt").readText()
        val captura = mensaje.substringAfter("NucleoPk.mensajeAbrir(id, raw, signer) }", "").substringAfter("catch (e: NucleoException) {", "").substringBefore("}")
        assertEquals("if (e.codigo == Codigo.NO_ES_PARA_TI) continue else throw e", captura.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("//") }.joinToString(" "))
    }

    /** DD-1 (R17-4): only pk/firma.rs checks a signature, with the strict functions of the crate. */
    @Test
    fun soloUnArchivoVerificaFirmas() {
        val raiz = repoFile("nucleo/src")
        // Not `verifying_key(`, which is the public key of a private one.
        val otras = Regex("""\bverify(_\w+)?\s*\(|\bVerifier\b|\bhazmat\b|\braw_verify\w*|\bverify_batch\b""")
        for (mal in listOf("k.verify(m, &f)", "k.verify_prehashed(r, c, &f)", "Verifier::verify(k)", "hazmat::raw_verify(k)")) assertTrue(mal, otras.containsMatchIn(mal))
        assertFalse(otras.containsMatchIn("k.verifying_key().to_bytes()"))
        for (f in raiz.walk().filter { it.isFile && it.extension == "rs" }) {
            val codigo = f.readLines().filterNot { it.trimStart().startsWith("//") }.joinToString("\n")
            val llamadas = otras.findAll(codigo).map { it.value }.toList()
            val firma = f.relativeTo(raiz).invariantSeparatorsPath == "pk/firma.rs"
            assertEquals(f.name, if (firma) listOf("verify_strict(", "verify_prehashed_strict(") else emptyList<String>(), llamadas)
        }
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
        // Task 3.8: and the names of the test entries of part 3, which the CI proves it sees too.
        val entradas = mapOf("test-rng" to "probarJsonLeer probarJsonArchivo probarReglas", "prueba-abort" to "probarAzar")
        assertTrue("the entries comprobar-so.sh looks for", "\nfor entrada in ${entradas.values.joinToString(" ")}; do\n" in so)
        assertTrue("the features it looks for in cargo tree", "'feature \"(${features.joinToString("|")})\"'" in so)
        val ci = repoFile(".github/workflows/build-apk.yml").readText()
        assertTrue("the CI proves it rejects each one", "for feature in ${features.zip(marcas).joinToString(" ") { (f, m) -> "$f:$m" }}; do" in ci)
        for ((f, e) in entradas) assertTrue("the CI proves it sees $e", " $f) entradas=\"$e\" ;;\n" in ci)
    }

    /**
     * H-4 of the review of task 0b.3: which .so goes in each build type. The published ones take only cargoAndroid's directory,
     * which is built with no feature; each test variant has its own feature, output and target directories, and its code is in
     * no other source set.
     */
    private fun soDeCadaVariante(app: String, nucleo: String): List<String> {
        val problemas = mutableListOf<String>()
        fun codigo(t: String) = t.lines().filterNot { it.trimStart().startsWith("//") }.joinToString("\n")
        val a = codigo(app)
        val n = codigo(nucleo)
        val destinos = Regex("""sourceSets\.getByName\("(\w+)"\)\.jniLibs\.directories\.add\(layout\.buildDirectory\.dir\("(\w+)"\)""")
            .findAll(a).map { it.groupValues[1] to it.groupValues[2] }.toList()
        val esperados = listOf(
            "debug" to "nucleoJniLibs", "release" to "nucleoJniLibs",
            "pruebaAbort" to "nucleoJniLibsPruebaAbort", "pruebaCampo" to "nucleoJniLibsPruebaCampo", "canario" to "nucleoJniLibsCanario",
        )
        if (destinos != esperados) problemas += "jniLibs: $destinos"
        if (Regex("sourceSets").findAll(a).count() != esperados.size) problemas += "another use of sourceSets"
        if (Regex("jniLibs").findAll(a).count() != esperados.size) problemas += "another use of jniLibs"
        for (v in listOf("src/pruebaAbort", "src/pruebaCampo", "src/canario")) {
            if (a.lines().filter { v in it }.any { !it.trim().startsWith("inputs.dir(\"$v\")") }) problemas += "$v used outside its variant"
        }
        val tareas = Regex("""= registrarCargoAndroid\(\s*"(\w+)", "[^"]*",\s*(.+), (\w+), "([^"]+)",\s*\)""")
            .findAll(n).map { it.groupValues.drop(1) }.toList()
        if (tareas != listOf(
                listOf("cargoAndroid", "emptyList()", "nucleoJniLibs", "target/android"),
                listOf("cargoAndroidPruebaAbort", "listOf(\"prueba-abort\")", "nucleoJniLibsPruebaAbort", "target/android-prueba-abort"),
                listOf("cargoAndroidPruebaCampo", "listOf(\"prueba-campo\")", "nucleoJniLibsPruebaCampo", "target/android-prueba-campo"),
                listOf("cargoAndroidCanario", "listOf(\"canario\")", "nucleoJniLibsCanario", "target/android-canario"),
            )
        ) problemas += "tasks: $tareas"
        for (dir in listOf("nucleoJniLibs", "nucleoJniLibsPruebaAbort", "nucleoJniLibsPruebaCampo", "nucleoJniLibsCanario")) {
            if ("val $dir = layout.buildDirectory.dir(\"$dir\")\n" !in n) problemas += "$dir is another directory"
        }
        for (rama in listOf("\"mergePruebaAbortJniLibFolders\" -> cargoAndroidPruebaAbort\n", "\"mergePruebaCampoJniLibFolders\" -> cargoAndroidPruebaCampo\n", "\"mergeCanarioJniLibFolders\" -> cargoAndroidCanario\n", "else -> cargoAndroid\n")) {
            if (rama !in n) problemas += "without $rama"
        }
        return problemas
    }

    @Test
    fun cadaVarianteLlevaSuSo() {
        val app = repoFile("app/build.gradle.kts").readText()
        val nucleo = repoFile("gradle/nucleo.gradle.kts").readText()
        assertEquals(emptyList<String>(), soDeCadaVariante(app, nucleo))
        fun mal(texto: String, de: String, a: String) = texto.also { assertTrue(de, de in it) }.replaceFirst(de, a)
        val release = "sourceSets.getByName(\"release\").jniLibs.directories.add(layout.buildDirectory.dir(\"nucleoJniLibs"
        assertTrue(soDeCadaVariante(mal(app, "$release\"", "${release}PruebaCampo\""), nucleo).isNotEmpty())
        val fuentes = "sourceSets.getByName(\"release\").java.directories.add(\"src/pruebaCampo/java\")\n    $release"
        assertTrue(soDeCadaVariante(mal(app, release, fuentes), nucleo).isNotEmpty())
        assertTrue(soDeCadaVariante(app, mal(nucleo, "    emptyList(), nucleoJniLibs,", "    listOf(\"prueba-campo\"), nucleoJniLibs,")).isNotEmpty())
        assertTrue(soDeCadaVariante(app, mal(nucleo, "nucleoJniLibsPruebaCampo, \"target", "nucleoJniLibs, \"target")).isNotEmpty())
        assertTrue(soDeCadaVariante(app, mal(nucleo, "buildDirectory.dir(\"nucleoJniLibsPruebaCampo\")", "buildDirectory.dir(\"nucleoJniLibs\")")).isNotEmpty())
        assertTrue(soDeCadaVariante(app, mal(nucleo, "else -> cargoAndroid\n", "else -> cargoAndroidPruebaCampo\n")).isNotEmpty())
        // Task 3.4: without its branch, the canary would carry the published .so, and find nothing.
        assertTrue(soDeCadaVariante(app, mal(nucleo, "            \"mergeCanarioJniLibFolders\" -> cargoAndroidCanario\n", "")).isNotEmpty())
        assertTrue(soDeCadaVariante(mal(app, "$release\"", "${release}Canario\""), nucleo).isNotEmpty())
    }

    /**
     * The .so that the JVM tests load and the Rust they read are inputs of every `Test` task, by their content: with only
     * `dependsOn(cargoHost)`, a change in Rust alone left them UP-TO-DATE, a false green.
     */
    private fun entradasDeCadaTest(nucleo: String, proyectos: List<String>): List<String> {
        val problemas = mutableListOf<String>()
        val lineas = nucleo.lines().map { it.trim() }.filterNot { it.startsWith("//") }
        val bloque = lineas.dropWhile { it != "tasks.withType<Test>().configureEach {" }.drop(1).takeWhile { it != "}" }
        for (linea in listOf(
            "inputs.files(cargoHost).withPropertyName(\"nucleoHostSo\").withPathSensitivity(PathSensitivity.NONE)",
            "inputs.dir(File(nucleoDir, \"src\")).withPropertyName(\"nucleoReadByTests\").withPathSensitivity(PathSensitivity.RELATIVE)",
        )) if (linea !in bloque) problemas += "the Test tasks without: $linea"
        if (lineas.none { it.startsWith("outputs.file(File(nucleoDir, \"target/jvm/debug/") }) problemas += "cargoHost does not say its .so"
        if (proyectos.any { "\napply(from = file(\"../gradle/nucleo.gradle.kts\"))\n" !in it }) problemas += "a build that does not apply it"
        return problemas
    }

    @Test
    fun laSoYElRustSonEntradaDeCadaTest() {
        val nucleo = repoFile("gradle/nucleo.gradle.kts").readText()
        val proyectos = listOf("app/build.gradle.kts", "jvm-check/build.gradle.kts").map { repoFile(it).readText() }
        assertEquals(emptyList<String>(), entradasDeCadaTest(nucleo, proyectos))
        fun mal(de: String, a: String) = assertTrue(de, entradasDeCadaTest(nucleo.also { assertTrue(de, de in it) }.replace(de, a), proyectos).isNotEmpty())
        mal("    inputs.files(cargoHost)", "    dependsOn(cargoHost)\n    // inputs.files(cargoHost)")
        mal("inputs.files(cargoHost).withPropertyName(\"nucleoHostSo\").withPathSensitivity(PathSensitivity.NONE)", "inputs.files(cargoHost).withPathSensitivity(PathSensitivity.ABSOLUTE)")
        mal("withPropertyName(\"nucleoReadByTests\")", "withPropertyName(\"otro\")")
        mal("tasks.withType<Test>().configureEach {", "tasks.withType<Test>().matching { it.name == \"test\" }.configureEach {")
        assertTrue(entradasDeCadaTest(nucleo, proyectos + "plugins { }\n").isNotEmpty())
    }

    /**
     * R66 of the director (part 3, task 3.4): the hooks of the canary. Without its feature `crate::canario` does not exist, so a
     * hook without its cfg does not compile; what nothing else would see is one that changes what is published by saying
     * `not(feature = "canario")`, `not(any(feature = "canario", …))` or `!cfg!(feature = "canario")`: so its feature is only named in
     * a whole line `#[cfg(feature = "canario")]` (B-2 of the review of the task). The hooks are these four (the last one, of the wiping of the stack, since task 3.12) and nowhere else, and its native methods are the ones of its class.
     */
    private fun ganchosDelCanario(rust: Map<String, String>): List<String> {
        val problemas = mutableListOf<String>()
        for ((nombre, texto) in rust) {
            val dichas = Regex("""feature\s*=\s*"canario"""").findAll(texto).count()
            val enteras = texto.lines().count { it.trim() == "#[cfg(feature = \"canario\")]" }
            if (dichas != enteras) problemas += "$nombre: the feature canario named in another way"
        }
        val usos = rust.mapValues { (_, texto) -> Regex("""\n\s*(#\[cfg\(feature = "canario"\)])?\s*(crate::canario::[^\n]+)""").findAll(texto).map { it.groupValues[1].isNotEmpty() to it.groupValues[2] }.toList() }
            .filterValues { it.isNotEmpty() }
        val esperados = mapOf(
            "jni/mod.rs" to listOf(true to "crate::canario::registrar(env)?;"),
            "formato/sobre.rs" to listOf(true to "crate::canario::apuntar_claves(&kek, &envuelta);", true to "crate::canario::apuntar_claves(&kek, dek);"),
            "pila.rs" to listOf(true to "crate::canario::antes_de_borrar();"),
        )
        if (usos != esperados) problemas += "hooks: $usos"
        if ("#[cfg(feature = \"canario\")]\nmod canario;\n" !in rust["lib.rs"].orEmpty()) problemas += "the module without its feature"
        return problemas
    }

    @Test
    fun elCanarioSoloConSuFeature() {
        val raiz = repoFile("nucleo/src")
        val rust = raiz.walk().filter { it.isFile && it.extension == "rs" }.associate { it.relativeTo(raiz).path to it.readText() }
        assertEquals(emptyList<String>(), ganchosDelCanario(rust))
        fun con(archivo: String, de: String, a: String) = ganchosDelCanario(rust + (archivo to rust.getValue(archivo).also { assertTrue(de, de in it) }.replaceFirst(de, a)))
        assertTrue(con("cierre.rs", "use ", "#[cfg(not(feature = \"canario\"))]\nuse ").isNotEmpty())
        assertTrue(con("cierre.rs", "use ", "#[cfg(all(not( feature=\"canario\" )))]\nuse ").isNotEmpty())
        for (otra in listOf("#[cfg(not(any(feature = \"canario\", test)))]\nuse ", "#[cfg_attr(feature = \"canario\", inline)]\nuse ", "const X: bool = !cfg!(feature = \"canario\");\nuse ")) {
            assertTrue(otra, con("cierre.rs", "use ", otra).isNotEmpty())
        }
        assertTrue(con("formato/sobre.rs", "    #[cfg(feature = \"canario\")]\n", "").isNotEmpty())
        assertTrue(con("formato/sobre.rs", "    crate::canario::apuntar_claves(&kek, dek);\n", "").isNotEmpty())
        assertTrue(con("prim/kdf.rs", "\nuse ", "\ncrate::canario::otra();\nuse ").isNotEmpty())
        assertTrue(con("lib.rs", "#[cfg(feature = \"canario\")]\nmod canario;\n", "mod canario;\n").isNotEmpty())
        // Part 3, task 3.5: the stack through the bridge, in a file and a class of their own.
        metodosDeLaVariante(rust.getValue("canario.rs"), "NucleoCanario", 9)
        metodosDeLaVariante(rust.getValue("canario/medida_pila.rs"), "NucleoPila", 11, sinEntrada = setOf("pintar", "leer", "fondo", "disperso", "dejar_sin_borrar", "quedan"))
    }

    /** The native methods that [fuente] registers are the [cuantos] of [objeto], and each one goes through `entrada` but those that touch no JNI. */
    private fun metodosDeLaVariante(fuente: String, objeto: String, cuantos: Int, sinEntrada: Set<String> = emptySet()) {
        val firmas = Regex("""from_raw_parts\(\s*jni_str!\("(\w+)"\),\s*jni_str!\("([^"]+)"\)""").findAll(fuente).associate { it.groupValues[1] to it.groupValues[2] }
        val clase = repoFile("app/src/canario/java/app/seguridad/canario").walk().filter { it.isFile }.map { it.readText() }.single { "\ninternal object $objeto {" in it }
            .substringAfter("\ninternal object $objeto {").substringBefore("\n}\n")
        val tipos = mapOf("Int" to "I", "CharArray" to "[C", "ByteArray" to "[B", "IntArray" to "[I", "Boolean" to "Z")
        val declara = Regex("""@JvmStatic\s+external fun (\w+)\(([^)]*)\)(?:: (\w+))?""").findAll(clase).associate { m ->
            val entra = m.groupValues[2].split(", ").filter { it.isNotEmpty() }.joinToString("") { tipos.getValue(it.substringAfter(": ")) }
            m.groupValues[1] to "($entra)${if (m.groupValues[3].isEmpty()) "V" else tipos.getValue(m.groupValues[3])}"
        }
        assertEquals(declara, firmas)
        assertEquals(cuantos, firmas.size)
        assertEquals(emptyList<String>(), punterosDistintos(fuente))
        for (entrada in fuente.split("extern \"system\" fn ").drop(1)) {
            val nombre = entrada.takeWhile { it.isLetterOrDigit() || it == '_' }
            assertEquals(nombre, nombre !in sinEntrada, "entrada(&mut env" in entrada.substringBefore("\n}\n"))
        }
    }

    /**
     * Part 3, task 3.12 (R69, R71, R74): the stack is wiped on the way out of every entry of the bridge but the ones of
     * `entradas_que_no_borran` (pila-entradas.sh). The body of an entry is that call alone: what it did apart would be in a frame that nobody
     * wipes. And nothing decides if it is wiped, but that it fits. What the compiler does with it, comprobar-pila-so.sh.
     */
    private fun pilaSinBorrar(rust: Map<String, String>, noBorran: Set<String>): List<String> {
        val problemas = mutableListOf<String>()
        val puente = rust.filterKeys { it.startsWith("jni/") }
        val metodos = puente.values.flatMap { t -> Regex("""from_raw_parts\(\s*jni_str!\("(\w+)"\),\s*jni_str!\("[^"]+"\),\s*(\w+) as \*mut c_void""").findAll(t).map { it.groupValues[2] to it.groupValues[1] } }.toMap()
        val sinBorrar = mutableSetOf<String>()
        for ((archivo, texto) in puente) {
            // The ones of the test features are inside a module, and are not in any published .so.
            for (m in Regex("""(?m)^(?:pub(?:\(\w+\))? )?extern "system" fn (\w+)""").findAll(texto)) {
                val nombre = m.groupValues[1]
                if (nombre == "JNI_OnLoad") continue
                val cuerpo = texto.substring(m.range.first).substringBefore("\n}\n").substringAfter("{\n").lines()
                    .filter { l -> l.isNotBlank() && !l.trimStart().startsWith("//") && !l.startsWith("     ") }.map { it.trim() }
                val llamada = Regex("""^entrada(_sin_borrar)?\(&mut env, \|.*""").find(cuerpo.firstOrNull().orEmpty())
                val acaba = if (cuerpo.size == 1) cuerpo[0].endsWith(")") else cuerpo.size == 2 && Regex("""}\);?""").matches(cuerpo[1])
                if (llamada == null || !acaba) problemas += "$archivo: $nombre does something else: $cuerpo"
                if (llamada?.groupValues?.get(1) == "_sin_borrar") sinBorrar += metodos[nombre] ?: nombre
            }
        }
        if (sinBorrar != noBorran) problemas += "without wiping: $sinBorrar"
        val pila = rust.getValue("pila.rs").substringBefore("#[cfg(test)]\nmod tests")
        for (trozo in listOf(
            "#[inline(always)]\npub(crate) fn con_borrado<R: SinSecreto>(f: impl FnOnce() -> R) -> R {\n    let r = trabajo(f);\n    borrar_pila();\n    r\n}\n",
            "#[inline(never)]\nextern \"C\" fn trabajo<R: SinSecreto>(f: impl FnOnce() -> R) -> R {\n    f()\n}\n",
            "#[inline(never)]\npub(crate) extern \"C\" fn borrar_pila() {\n    #[cfg(feature = \"canario\")]\n    crate::canario::antes_de_borrar();\n    let aqui = 0_u8;\n" +
                "    if cabe((&raw const aqui).addr(), suelo()) {\n        poner_a_cero();\n    } else {\n        NO_CABE.fetch_add(1, Ordering::Relaxed);\n    }\n}\n",
            "#[inline(never)]\nfn poner_a_cero() {\n",
            // What an entry may give: nothing, a number or a reference of Java. A key would go out by value.
            "\nsin_secreto!(\n    (),\n    jlong,\n    jint,\n    jboolean,\n    JByteArray<'_>,\n    JString<'_>,\n    JCharArray<'_>,\n    JLongArray<'_>\n);\n",
        )) if (trozo !in pila) problemas += "pila.rs without: $trozo"
        if (Regex("""impl (cerrado::Cerrado|SinSecreto) for""").findAll(rust.values.joinToString("\n")).count() != 2) problemas += "another type without secrets"
        val puenteMod = rust.getValue("jni/mod.rs")
        if ("-> R {\n    con_borrado(|| atender(env, f))\n}\n" !in puenteMod) problemas += "entrada does not wipe"
        for ((donde, f) in listOf("mod" to "anadir_tramo", "mod" to "escribir_tramo", "sesion" to "escribir_utf16"))
            if (!Regex("""#\[inline\(never\)]\n(pub\(super\) )?fn $f\(""").containsMatchIn(rust.getValue("jni/$donde.rs"))) problemas += "$f may go in line"
        val codigo = rust.filterKeys { it != "pila.rs" }.mapValues { (_, t) -> t.lines().filterNot { it.trimStart().startsWith("//") }.joinToString("\n") }
        for ((que, veces) in mapOf("con_borrado(" to 1, "borrar_pila(" to 0)) {
            val hay = codigo.values.sumOf { t -> t.split(Regex("""(?<![\w])${Regex.escape(que)}""")).size - 1 }
            if (hay != veces) problemas += "$que called $hay times out of pila.rs"
        }
        // R74: the self-test does not wipe because it only has public vectors, and it is the deepest of all: no other published entry runs it.
        val publicado = codigo.filterKeys { it != "prim/autoprueba.rs" }.mapValues { (_, t) -> t.replace(Regex("""(?ms)^#\[cfg\(feature = "test-rng"\)]\nmod \w+ \{\n.*?^}\n"""), "") }
        val llaman = publicado.flatMap { (archivo, t) -> Regex("""\bautoprueba::(\{[^}]*\b)?autoprueba\b|\bautoprueba::\*|\bpk::autoprueba::""").findAll(t).map { archivo } }
        val suya = publicado["jni/mod.rs"].orEmpty().substringAfter("extern \"system\" fn autoprueba_entrada<").substringBefore("\n}\n")
        if (llaman != listOf("jni/mod.rs") || "autoprueba::autoprueba(romper)" !in suya) problemas += "the self-test, from somewhere else: $llaman"
        return problemas
    }

    @Test
    fun cadaEntradaBorraSuPila() {
        val raiz = repoFile("nucleo/src")
        val rust = raiz.walk().filter { it.isFile && it.extension == "rs" }.associate { it.relativeTo(raiz).path to it.readText() }
        val p = ProcessBuilder("bash", "-c", "source scripts/nucleo/pila-entradas.sh; entradas_que_no_borran").directory(raiz.parentFile.parentFile).redirectErrorStream(true).start()
        val lista = p.inputStream.readBytes().decodeToString().trim().lines()
        assertEquals(0, p.waitFor())
        assertTrue("each one with its reason: $lista", lista.all { Regex("""\w+: \S.{9,}""").matches(it) })
        val noBorran = lista.map { it.substringBefore(":") }.toSet()
        // One more here needs the reason why it has no secret.
        assertEquals(setOf("version", "autoprueba", "huella", "firmaArchivoNueva", "firmaArchivoNuevaVerificar", "sesionBloquear"), noBorran)
        assertEquals(emptyList<String>(), pilaSinBorrar(rust, noBorran))
        fun mal(archivo: String, de: String, a: String) =
            assertTrue("$archivo: $de -> $a", pilaSinBorrar(rust + (archivo to rust.getValue(archivo).also { assertTrue(de, de in it) }.replaceFirst(de, a)), noBorran).isNotEmpty())
        mal("jni/boveda.rs", "    entrada(&mut env, ", "    entrada_sin_borrar(&mut env, ")
        mal("jni/boveda.rs", "    entrada(&mut env, |env| {", "    let clave = copiar_fijo(&env, &clave);\n    entrada(&mut env, |env| {")
        mal("jni/mod.rs", "Ok(env.new_string(crate::version())?))\n}\n", "Ok(env.new_string(crate::version())?));\n    otra()\n}\n")
        mal("jni/mod.rs", "    entrada_sin_borrar(&mut env, |env| Ok(", "    entrada(&mut env, |env| Ok(")
        mal("jni/mod.rs", "con_borrado(|| atender(env, f))", "atender(env, f)")
        for (f in listOf("anadir_tramo", "escribir_tramo")) mal("jni/mod.rs", "#[inline(never)]\nfn $f(", "fn $f(")
        mal("jni/sesion.rs", "#[inline(never)]\nfn escribir_utf16(", "fn escribir_utf16(")
        mal("pila.rs", "    borrar_pila();\n", "    #[cfg(not(feature = \"test-rng\"))]\n    borrar_pila();\n")
        mal("pila.rs", "    borrar_pila();\n", "    if ZONA > 0 {\n        borrar_pila();\n    }\n")
        mal("pila.rs", "        poner_a_cero();\n", "")
        mal("pila.rs", "#[inline(never)]\nextern \"C\" fn trabajo", "extern \"C\" fn trabajo")
        mal("pila.rs", "    JLongArray<'_>\n);", "    JLongArray<'_>,\n    [u8; 32]\n);")
        mal("secreto.rs", "\nuse ", "\nimpl SinSecreto for [u8; 32] {}\nuse ")
        mal("jni/pk.rs", "\nuse ", "\nfn otra() {\n    crate::prim::autoprueba::autoprueba(None)\n}\nuse ")
        mal("jni/mod.rs", "\nfn metodos_kdf()", "\nfn otra() {\n    let _ = crate::prim::autoprueba::autoprueba(None);\n}\n\nfn metodos_kdf()")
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
            // Of libc, prueba_abort.rs only reads the property of its control (Z2-1).
            // canario.rs (task 3.4) only lets its own process be read, in the variant that is never published.
            val suyo = when (f.name) {
                "prueba_abort.rs" -> Regex("""libc::(__system_property_get|PROP_VALUE_MAX)\b""")
                "canario.rs" -> Regex("""libc::(prctl|PR_SET_DUMPABLE)\b""")
                // Task 3.12: where the stack of the thread ends and, in that variant, which thread it is.
                "pila.rs" -> Regex("""libc::(pthread_(self|getattr_np|attr_(t|getstack|getguardsize|destroy)))\b""")
                "medida_pila.rs" -> Regex("""libc::(gettid|getpid|prctl|PR_GET_NAME)\b""")
                else -> Regex("$^")
            }
            assertFalse("${f.name} touches signals", "libc::" in f.readText().replace(suyo, ""))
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

    /** Task 3.3 (N-3): the sentence of a failure of the core goes always with what is known, and only where that is known. */
    @Test
    fun nucleoInternoSoloEnSusSitios() {
        val main = repoFile("app/src/main/java/app/seguridad")
        fun usan(nombre: String) = main.walk().filter { it.isFile && it.extension == "kt" }
            .filter { Regex("""\b$nombre\b""").containsMatchIn(CryptoInventarioTest.SinComentarios(it.readText()).leer()) }
            .map { it.relativeTo(main).invariantSeparatorsPath }.toSet()
        assertEquals("never alone", setOf("nucleo/NucleoTexts.kt"), usan("NUCLEO_INTERNO"))
        assertEquals(setOf("nucleo/NucleoTexts.kt", "vault/VaultStore.kt", "imports/ImportFlow.kt", "AppContainer.kt"), usan("textoDeInterno"))
        // The copy is known to be made only in the flow that made it.
        assertEquals(setOf("nucleo/NucleoTexts.kt", "imports/ImportFlow.kt"), usan("COPIA_HECHA_SIN_IMPORTAR"))
        for (s in Sabido.entries) {
            assertEquals("Algo ha fallado dentro de la app y no se ha terminado lo que estabas haciendo. ${s.frase}", textoDeInterno(s))
        }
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

    /** Clavero writes nothing in the log nor in its output, and neither does the test app: its program (PuenteSolo) uses `Os.write`. */
    @Test
    fun nadaSeEscribeEnElRegistro() {
        val registro = Regex("""\bandroid\.util\.Log\b|\bLog\.(v|d|i|w|e|wtf|println)\(|\bprintln\(|printStackTrace\(|\bSystem\.(out|err)\b""")
        fun conRegistro(dir: String) = repoFile(dir).walkTopDown().filter { it.extension in setOf("kt", "java") && registro.containsMatchIn(it.readText()) }.map { it.name }.toList()
        assertEquals(emptyList<String>(), conRegistro("app/src/main/java"))
        assertEquals(emptyList<String>(), conRegistro("app/src/pruebaAbort/java"))
        assertEquals(emptyList<String>(), conRegistro("app/src/canario/java"))
        assertTrue(registro.containsMatchIn("Log.i(ETIQUETA, it)"))
    }

    /**
     * R81: on Android 13, a Deflater already used writes broken data after its level or its strategy changes, so nothing of the app names
     * what changes them, in quotes neither. The JVM does not break it: what proves the copies is `copiaIdaYVuelta`, on ART (fa0-10.sh).
     */
    @Test
    fun nadieCambiaElNivelDelZip() {
        fun cambia(codigo: String) = Regex("""\bset(Level|Strategy)\b""").containsMatchIn(CryptoInventarioTest.SinComentarios(codigo).leer())
        val fuentes = repoFile("app/src/main").walkTopDown().filter { it.extension in setOf("kt", "java") }.toList()
        assertTrue("${fuentes.size}", fuentes.size > 100)
        assertEquals(emptyList<String>(), fuentes.filter { cambia(it.readText()) }.map { it.name })
        val malos = listOf("zip.setLevel(Deflater.NO_COMPRESSION)", "zip\n    .setLevel (0)", "zip.`setLevel`(0)", "Deflater::setLevel", "d.setStrategy(2)", "c.getMethod(\"setLevel\")")
        for (mal in malos) assertTrue(mal, cambia(mal))
        for (bien in listOf("// Never setLevel here", "/* setStrategy */ zip.finish()", "notice.level = 1", "offsetLevel(1)")) assertFalse(bien, cambia(bien))
    }

    /**
     * Part 2, Z2-1: `jni` looks for OutOfMemoryError when the core is loaded, before anything else. Only the test variant can leave
     * it out, which is the control that `fa0-10.sh` runs in the emulator: with another name of the property, or without that part,
     * a run in green would no longer prove that the search is needed.
     */
    @Test
    fun laBusquedaDeOutOfMemoryErrorSoloFaltaEnLaPrueba() {
        fun problemas(jni: String, prueba: String, guion: String): List<String> {
            val registrar = jni.substringAfter("fn registrar(").substringBefore("\n}\n").lines().filterNot { it.trim().startsWith("//") }.joinToString("\n")
            val busca = registrar.indexOf("<JOutOfMemoryError as Reference>::lookup_class(env, &LoaderContext::None)?;")
            val propiedad = Regex("""c"(debug\.[a-z.]+)"\.as_ptr\(\)""").find(prueba)?.groupValues?.get(1).orEmpty()
            return listOfNotNull(
                "the search is not first".takeUnless { busca in 0 until registrar.indexOf("find_class") },
                "the search can be left out of a release".takeUnless {
                    """#\[cfg\(feature = "prueba-abort"\)]\s+let buscar = !crate::prueba_abort::sin_busqueda\(\);\s+#\[cfg\(not\(feature = "prueba-abort"\)\)]\s+let buscar = true;\s+if buscar \{\s+<JOut"""
                        .toRegex().containsMatchIn(registrar)
                },
                "the control is not run".takeUnless { propiedad.isNotEmpty() && "setprop $propiedad 1" in guion && "setprop $propiedad 0" in guion.substringAfter("setprop $propiedad 1") },
                "the recursion is not checked".takeUnless { "\n[ \"\$mas\" -ge 20 ] || falla " in guion },
            )
        }
        val jni = repoFile("nucleo/src/jni/mod.rs").readText()
        val prueba = repoFile("nucleo/src/prueba_abort.rs").readText()
        val guion = repoFile("scripts/emulador/fa0-10.sh").readText()
        assertEquals(emptyList<String>(), problemas(jni, prueba, guion))
        assertEquals(listOf("the search can be left out of a release"), problemas(jni.replace("let buscar = true;", "let buscar = false;"), prueba, guion))
        assertEquals(listOf("the control is not run"), problemas(jni, prueba.replace("sinbusqueda", "otra"), guion))
        assertEquals(listOf("the recursion is not checked"), problemas(jni, prueba, guion.replace("-ge 20 ] || falla ", "-ge 20 ] || di ")))
    }
}

/** The parameters of a native method with a password: any `CharArray` but a `token` or a `texto`, which are what is opened or signed. */
internal fun String.tomaContrasena(): Boolean =
    Regex("""(\w+)\s*:\s*CharArray""").findAll(this).any { it.groupValues[1] !in setOf("token", "texto") }
