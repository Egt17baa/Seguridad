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

    @Test
    fun nadaDeJString() {
        val jni = repoFile("nucleo/src/jni.rs").readText()
        for (bad in listOf("get_string(", "GetStringUTFChars", "get_array_elements", "GetByteArrayElements", "GetCharArrayElements")) {
            assertFalse("jni.rs must not use $bad", bad in jni)
        }
        assertTrue("the panic hook is installed in JNI_OnLoad", "set_hook" in jni && "JNI_OnLoad" in jni)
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

    @Test
    fun laAppCargaElNucleoAntesQueNada() {
        val app = repoFile("app/src/main/java/app/seguridad/SeguridadApp.kt").readText()
        val onCreate = app.substringAfter("override fun onCreate()")
        val carga = onCreate.indexOf("Nucleo.cargar()")
        assertTrue("SeguridadApp.onCreate loads the core", carga >= 0)
        assertTrue("before any use of the container", carga < onCreate.indexOf("container"))
        assertTrue("and without the core it stops there", "if (!nucleoListo) return" in onCreate.substring(carga, onCreate.indexOf("container")))

        val activity = repoFile("app/src/main/java/app/seguridad/MainActivity.kt").readText()
        val create = activity.substringAfter("override fun onCreate(").substringBefore("override fun ")
        val abi = create.indexOf("NucleoAbiScreen()")
        assertTrue("MainActivity shows NUCLEO_ABI (NucleoAbiScreen) without the core", abi >= 0)
        assertTrue("before using the container", create.indexOf("container").let { it < 0 || abi < it })
        // Every other lifecycle method that reaches the container stops first without the core (it is never created).
        for (metodo in activity.split("override fun ").drop(1).filterNot { it.startsWith("onCreate(") }) {
            val cuerpo = metodo.substringBefore("\n    }\n")
            if ("container" in cuerpo) {
                val guarda = cuerpo.indexOf("if (!nucleoListo) return")
                assertTrue("${metodo.substringBefore("(")} stops without the core", guarda >= 0 && guarda < cuerpo.indexOf("container"))
            }
        }
    }

    @Test
    fun losTextosSonLosDelAbogado() {
        assertEquals("Esta versión de Clavero no funciona con el procesador de este móvil.", NUCLEO_ABI)
        assertEquals("Algo ha fallado dentro de la app y no se ha terminado lo que estabas haciendo.", NUCLEO_INTERNO)
        assertTrue("the screen shows NUCLEO_ABI", "Text(NUCLEO_ABI" in repoFile("app/src/main/java/app/seguridad/ui/NucleoAbi.kt").readText())
    }
}
