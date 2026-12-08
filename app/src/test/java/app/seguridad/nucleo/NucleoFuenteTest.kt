package app.seguridad.nucleo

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
}
