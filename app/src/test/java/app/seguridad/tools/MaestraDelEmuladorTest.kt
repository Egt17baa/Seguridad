// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * 3.0, part 3, task 3.6: `elige_maestra` of `scripts/emulador/subida.sh`, whole and with the real `subida.py`, against an Android made up
 * in bash: two fields, a button that is enabled when they are the same, and a keyboard that uiautomator does not show and that
 * takes the touches of what it covers. In the runs #223 and #224, on Android 13, the touch on «Crear bóveda» wrote a letter.
 */
class MaestraDelEmuladorTest {
    @get:Rule val tmp = TemporaryFolder()

    private val repo = File(System.getProperty("user.dir")!!).let { d -> generateSequence(d) { it.parentFile }.first { File(it, "scripts/emulador/subida.sh").isFile } }
    private val maestra = "kaluvo-Remit-9402"

    private val android = """
        set -euo pipefail
        source scripts/emulador/comun.sh
        partes="§(sed -e '/^titulo "De la 2.1.2 publicada a la 3.0"§/,§d' -e '/^source /d' scripts/emulador/subida.sh)"
        set -- /ninguno /ninguno
        eval "§partes"
        trap - EXIT
        en app.prueba
        CASO=Prueba PASO=maestra ANCHO=1000 ALTO=1000
        A="" B="" VE_A=0 VE_B=0 FOCO="" ENTIENDE=0 CREADA=0 TECLADO=0 ESCRITAS=0
        sleep() { :; }
        pinta() {
            local y="§1" t="§2"
            if [ "§4" = 0 ]; then t="§(printf "%§{#2}s" "" | sed 's/ /•/g')"; fi
            echo "<node package='app.prueba' class='android.widget.EditText' text='§t' hint='§3' focused='§([ "§FOCO" = "§5" ] && echo true || echo false)' bounds='[0,§y][1000,§((y + 100))]'>"
            echo "<node package='app.prueba' text='Ver' bounds='[800,§y][1000,§((y + 100))]' /></node>"
        }
        pantalla() {
            if [ "§LEE_MAL" -gt 0 ] && [ "§ESCRITAS" -ge 2 ]; then LEE_MAL=§((LEE_MAL - 1)); rm -f "§trabajo/ui.xml"; return 1; fi
            {
                echo "<h>"
                if [ "§CREADA" = 1 ]; then echo "<node package='app.prueba' text='§crear_primera' bounds='[0,0][1000,100]' />"; else
                    pinta 100 "§A" "Contraseña maestra (mínimo 10 caracteres)" "§VE_A" a
                    pinta 300 "§B" "Repítela" "§VE_B" b
                    if [ -n "§B" ] && [ "§A" != "§B" ]; then echo "<node package='app.prueba' text='No coinciden' bounds='[0,420][1000,460]' />"; fi
                    echo "<node package='app.prueba' text='Entiendo que si olvido la contraseña maestra nadie puede recuperar lo que guarde.' bounds='[0,500][1000,600]' />"
                    echo "<node package='app.prueba' enabled='§([ "§A" = "§B" ] && [ "§ENTIENDE" = 1 ] && echo true || echo false)' bounds='[0,900][1000,1000]'><node package='app.prueba' text='Crear bóveda' bounds='[0,900][1000,1000]' /></node>"
                fi
                echo "</h>"
            } > "§trabajo/ui.xml"
        }
        teclea() { if [ "§FOCO" = a ]; then A+="§1"; elif [ "§FOCO" = b ]; then B+="§1"; fi; }
        toque() {
            if [ "§TECLADO" = 1 ] && [ "§2" -ge 700 ]; then teclea x
            elif [ "§2" = 150 ] && [ "§1" = 900 ]; then VE_A=§((1 - VE_A))
            elif [ "§2" = 350 ] && [ "§1" = 900 ]; then VE_B=§((1 - VE_B))
            elif [ "§2" = 150 ]; then FOCO=a; TECLADO=§HAY_TECLADO
            elif [ "§2" = 350 ]; then FOCO=b; TECLADO=§HAY_TECLADO
            elif [ "§2" = 550 ]; then ENTIENDE=1
            elif [ "§2" = 950 ] && [ "§A" = "§B" ] && [ "§ENTIENDE" = 1 ]; then CREADA=1; fi
        }
        adb_() {
            shift
            case "§*" in
                "input tap "*) toque "§3" "§4" ;;
                "input text "*)
                    ESCRITAS=§((ESCRITAS + 1))
                    if [ "§ESCRITAS" = "§TUERCE" ] || [ "§TUERCE" = siempre ] && [ "§FOCO" = b ]; then teclea "Z§{3:1}"; else teclea "§3"; fi ;;
                "input keyevent KEYCODE_BACK") TECLADO=0 ;;
                *KEYCODE_DEL*) if [ "§FOCO" = a ]; then A=""; else B=""; fi ;;
                "dumpsys input_method") printf "§DUMPSYS\n" "§([ "§TECLADO" = 1 ] && echo true || echo false)" ;;
                "settings get secure default_input_method") echo com.android.inputmethod.latin/.LatinIME ;;
            esac
        }
        if [ "§VUELVE" != no ]; then
            # Turned off, it comes back that many times, as Android 13 does while it finishes starting.
            echo "§VUELVE" > "§trabajo/vuelve"
            touch "§trabajo/teclado"
            adb_() {
                local n
                case "§2 §3" in
                    "ime list") if [ -e "§trabajo/teclado" ]; then echo com.android.inputmethod.latin/.LatinIME; fi ;;
                    "ime disable") n="§(cat "§trabajo/vuelve")"; if [ "§n" = 0 ]; then rm -f "§trabajo/teclado"; else echo §((n - 1)) > "§trabajo/vuelve"; fi ;;
                esac
            }
            apaga_teclados
            [ -e "§trabajo/teclado" ] && echo encendido || echo apagado
            exit 0
        fi
        if [ "§CAMARA" != no ]; then
            # Android 13 with the made-up camera of the pixel_6: the text of the tab is left with no box. It may take CAMARA tries.
            echo "§CAMARA" > "§trabajo/camara"
            VISTO=0
            adb_() {
                local n
                n="§(cat "§trabajo/camara")"
                case "§MAL: §*" in
                    "version: shell getprop "*) return 1 ;;
                    "lista: shell cmd overlay list") return 1 ;;
                    "lista vacia: shell cmd overlay list") return 0 ;;
                    "lista a medias: shell cmd overlay list") echo "[x] com.android.networkstack.tethering.emulator"; return 1 ;;
                    "lista una vez: shell cmd overlay list") if [ ! -e "§trabajo/fallo" ]; then touch "§trabajo/fallo"; return 1; fi ;;
                esac
                case "§*" in
                    "shell getprop ro.build.version.release") echo "§VERSION_DE_ANDROID" ;;
                    "shell cmd overlay list") echo "[ ] com.android.internal.emulation.pixel_5"; if [ "§n" -gt 0 ]; then echo "[x] com.android.internal.emulation.pixel_6"; fi; echo "[x] com.android.networkstack.tethering.emulator" ;;
                    "shell cmd overlay disable com.android.internal.emulation.pixel_6") echo §((n - 1)) > "§trabajo/camara" ;;
                    "shell cmd overlay disable "*) echo "otra" > "§trabajo/camara" ;;
                    "shell dumpsys window displays") echo "    init=1080x2400 420dpi cur=1080x2400 app=1080x§([ "§n" -gt 0 ] && echo 2146 || echo 2274) rng=1080x1048-2274x2242" ;;
                    "shell input tap 503 "*) VISTO=1 ;;
                esac
            }
            pantalla() {
                local caja="[432,2179][574,2216]"
                if [ "§(cat "§trabajo/camara")" != 0 ]; then caja="[0,0][0,0]"; fi
                if [ "§VISTO" = 1 ]; then
                    echo "<h><node package='app.prueba' text='Abrir lo recibido' bounds='[0,0][9,9]' /></h>"
                else
                    echo "<h><node package='app.prueba' clickable='true' bounds='[409,2074][597,2146]'><node package='app.prueba' text='Contactos' bounds='§caja' /></node></h>"
                fi > "§trabajo/ui.xml"
            }
            [ "§QUITA" = no ] || quita_la_camara
            pulsa "§paquete" "Contactos" nodo "§paquete" "Abrir lo recibido"
            echo "en Contactos"
            exit 0
        fi
        elige_maestra "§LA_MAESTRA" "Crear bóveda"
        [ "§CREADA" = 1 ] && [ "§A" = "§LA_MAESTRA" ] && [ "§B" = "§LA_MAESTRA" ] && echo "creada con ella, escrita §ESCRITAS veces"
    """.trimIndent().replace("§", "${'$'}")

    /** The code and what it says, which never has the master. */
    private fun elige(dumpsys: String = ANDROID_16, teclado: Int = 0, tuerce: String = "0", leeMal: Int = 0, vuelve: String = "no", camara: String = "no", quita: String = "si", version: String = "13", mal: String = "no"): Pair<Int, String> {
        val guion = tmp.newFile().apply { writeText(android) }
        val p = ProcessBuilder("bash", guion.path).directory(repo).redirectErrorStream(true).also {
            it.environment() += mapOf(
                "RUNNER_TEMP" to tmp.newFolder().path, "ANDROID_HOME" to "/no-existe", "EMULADOR_ESPERA" to "3", "LANG" to "C.UTF-8", "LC_ALL" to "C.UTF-8", "DUMPSYS" to dumpsys,
                "HAY_TECLADO" to "$teclado", "TUERCE" to tuerce, "LEE_MAL" to "$leeMal", "LA_MAESTRA" to maestra, "VUELVE" to vuelve, "CAMARA" to camara, "QUITA" to quita, "VERSION_DE_ANDROID" to version, "MAL" to mal,
            )
            it.environment() -= "GITHUB_STEP_SUMMARY"
        }.start()
        val dice = p.inputStream.bufferedReader().readText()
        assertTrue("it does not end", p.waitFor(120, TimeUnit.SECONDS))
        assertFalse(dice, maestra.drop(1) in dice)
        return p.exitValue() to dice
    }

    @Test fun withoutAKeyboardItIsWrittenOnce() = assertEquals(0 to "creada con ella, escrita 2 veces\n", elige())

    /** The cause: the keyboard is closed before the button is touched, however Android says that it is there. */
    @Test fun aKeyboardOverTheButtonIsClosed() {
        for (d in listOf(ANDROID_13, ANDROID_16)) assertEquals(d, 0 to "creada con ella, escrita 2 veces\n", elige(d, teclado = 1))
    }

    /** One that Android does not tell of: the case fails, and says in what they differ and not what they are. */
    @Test fun whatWasWrittenByTheTouchIsSaid() {
        val (codigo, dice) = elige("nada %s", teclado = 1)
        assertEquals(dice, 1, codigo)
        assertTrue(dice, "«Repítela»: 18 caracteres de 17; el primero distinto, el 18: una minúscula en vez de nada." in dice)
        assertTrue(dice, "«Contraseña maestra (mínimo 10 caracteres)»: 17 caracteres de 17, todos iguales." in dice)
    }

    /** A wrong key with the right length is only seen by the app; and a reading that could not be made does not hide it. */
    @Test fun theyAreWrittenAgainAlsoAfterReadingsThatFail() {
        for (malas in listOf(0, 1, 7)) {
            val (codigo, dice) = elige(tuerce = "2", leeMal = malas)
            assertEquals(dice, 0, codigo)
            assertTrue(dice, "el primero distinto, el 1: una mayúscula en vez de una minúscula." in dice)
            assertTrue(dice, dice.endsWith("creada con ella, escrita 4 veces\n"))
        }
    }

    @Test fun threeTimesAtMost() {
        val (codigo, dice) = elige(tuerce = "siempre")
        assertEquals(dice, 1, codigo)
        assertTrue(dice, "las dos maestras no coinciden tras escribirlas 3 veces." in dice)
    }

    /** Turned off too soon, Android 13 turns it on again: it was the first half of the cause. */
    @Test fun theKeyboardThatComesBackIsTurnedOffAgain() {
        for (veces in listOf("0", "1", "3")) assertEquals(veces, 0 to "apagado\n", elige(vuelve = veces))
        assertEquals(0 to "Android no deja apagar su teclado: se cierra cada vez que sale.\nencendido\n", elige(vuelve = "9"))
    }

    /** In the run #225, «Contactos» was in the window and its text was not: with the made-up camera, uiautomator cuts 128 pixels too soon. */
    @Test fun withoutTheMadeUpCameraTheTabsAreRead() {
        val (codigo, dice) = elige(camara = "1", quita = "no")
        assertEquals(dice, 1, codigo)
        assertTrue(dice, "en 3 s no se ha visto «Contactos» de Clavero" in dice && "«Contactos» (su texto no se ve)" in dice)
        for (veces in listOf("0", "1", "3")) assertEquals(veces, 0 to "Android 13, sin cámara simulada: las apps tienen 2274 píxeles de alto.\nen Contactos\n", elige(camara = veces))
        val (otro, queda) = elige(camara = "9")
        assertEquals(queda, 1, otro)
        assertTrue(queda, "Android 13 no deja quitar la cámara simulada" in queda)
        // Any other Android is left as it is.
        assertEquals(0 to "en Contactos\n", elige(camara = "0", version = "16"))
    }

    /** B-1 of its review: what could not be read is never taken for «there is no camera» nor for «it is not Android 13». */
    @Test fun aCameraThatCannotBeLookedForIsNotTakenForNone() {
        for (mal in listOf("lista", "lista vacia", "lista a medias")) for (camara in listOf("0", "1")) {
            val (codigo, dice) = elige(camara = camara, mal = mal)
            assertEquals("$mal: $dice", 1, codigo)
            assertTrue("$mal: $dice", "no se ha podido leer si Android 13 simula una cámara" in dice && "sin cámara simulada" !in dice)
        }
        for ((version, mal) in listOf("13" to "version", "16" to "version", "" to "no", "trece" to "no")) {
            val (codigo, dice) = elige(camara = "1", version = version, mal = mal)
            assertEquals("$version, $mal: $dice", 1, codigo)
            assertTrue("$version, $mal: $dice", "Android no dice su versión" in dice)
        }
        // One reading that fails is made again.
        assertEquals(0 to "Android 13, sin cámara simulada: las apps tienen 2274 píxeles de alto.\nen Contactos\n", elige(camara = "1", mal = "lista una vez"))
    }

    private companion object {
        /** Where each Android writes it: with other values in one line, or by itself. */
        const val ANDROID_13 = "  mShowRequested=true mShowExplicitlyRequested=false mShowForced=false mInputShown=%s"
        const val ANDROID_16 = "    mInputShown=%s"
    }
}
