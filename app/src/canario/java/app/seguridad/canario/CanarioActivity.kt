// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.canario

import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.unit.dp
import app.seguridad.SeguridadApp
import app.seguridad.android.secureWindow
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/** El resultado, en la carpeta privada: lo lee `scripts/emulador/canario.sh`, que sabe que está entero por su última línea. */
private const val RESULTADO = "canario.txt"
private const val FIN = "FIN"

/** Cuántas veces ha creado Android la pantalla. */
private const val PANTALLAS = "canario.pantallas"

/**
 * 3.0, parte 3, tarea 3.4: la única pantalla de la variante de prueba canario, que no se publica nunca. Al abrirla hace el
 * [Recorrido], una vez por proceso, y deja el resultado en [RESULTADO]. Pinta lo que enseñarían la lista y la ficha.
 *
 * Android puede rehacerla a mitad: nada más arrancar el emulador llegan los datos de su tarjeta SIM (mcc y mnc), que son un cambio
 * de configuración (rojo de la CI #218). Por eso el recorrido, lo que se pinta y la cuenta de lo dibujado son del proceso, y los
 * pinta la pantalla que haya.
 */
class CanarioActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Como todas las de Clavero: sin capturas, sin grabación y sin toques a través de otra ventana.
        secureWindow()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // Para canario.sh, si algo falla: más de una es que Android la ha rehecho.
        File(filesDir, PANTALLAS).writeText("${++creadas}\n")
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(TITULO, style = MaterialTheme.typography.headlineSmall)
                        Text(EXPLICACION)
                        Text(estado, style = MaterialTheme.typography.bodyLarge)
                        val este = pintado
                        Text(
                            este.texto,
                            Modifier.drawWithContent {
                                drawContent()
                                dibujado = este.numero
                                if (fuera != este.numero) avisaCuandoSalga(este.numero)
                            },
                        )
                    }
                }
            }
        }
        if (empezado.compareAndSet(false, true)) {
            val app = application as SeguridadApp
            Thread({ hacer(app) }, "recorrido").start()
        }
    }

    /** Dibujado en el hilo principal. El que lo pinta de verdad va detrás y en orden: con el fotograma siguiente fuera, este ya salió. */
    private fun avisaCuandoSalga(numero: Int) {
        val vista = window.decorView
        vista.post {
            vista.viewTreeObserver.registerFrameCommitCallback { fuera = numero }
            vista.invalidate()
        }
    }

    private class Pintado(val numero: Int, val texto: String)

    private companion object {
        /** Sin aceleración, el emulador tarda. */
        const val TOPE_DIBUJO_MS = 60_000L

        val empezado = AtomicBoolean()

        /** Cuántas pantallas ha creado Android en este proceso. Solo se toca en el hilo principal. */
        var creadas = 0

        var estado by mutableStateOf(EN_MARCHA)
        var pintado by mutableStateOf(Pintado(0, ""))

        /** El número del último [Pintado] que se ha dibujado entero, y el del último cuyo fotograma ha salido. */
        @Volatile
        var dibujado = 0

        @Volatile
        var fuera = 0

        fun hacer(app: SeguridadApp) {
            val archivo = File(app.filesDir, RESULTADO)
            archivo.delete()
            val lineas = if (!app.nucleoListo) {
                listOf("ERROR $SIN_NUCLEO")
            } else {
                try {
                    Recorrido(app, avisa = { app.mainExecutor.execute { estado = "$EN_MARCHA $it" } }, pinta = { pintar(app, it) }).correr()
                } catch (e: Throwable) {
                    // La clase y dónde, sin su mensaje, que podría llevar un dato.
                    val donde = e.stackTrace.firstOrNull { it.className.startsWith("app.seguridad") }
                    listOf("ERROR ${e.javaClass.simpleName} en ${donde?.fileName}:${donde?.lineNumber}, en «$estado»")
                }
            }
            // Entero o nada: quien espera el archivo no lo ve a medias.
            val nuevo = File(app.filesDir, "$RESULTADO.nuevo")
            nuevo.writeText((lineas + FIN).joinToString("\n", postfix = "\n"))
            nuevo.renameTo(archivo)
            app.mainExecutor.execute { estado = HECHA }
        }

        /**
         * Pinta [texto] y vuelve cuando su fotograma ha salido, o falla: sin haberse dibujado, lo que se cuenta de lo mostrado no dice
         * nada. Nunca desde el hilo principal.
         */
        fun pintar(app: SeguridadApp, texto: String) {
            val numero = pintado.numero + 1
            app.mainExecutor.execute { pintado = Pintado(numero, texto) }
            var hasta = SystemClock.elapsedRealtime() + TOPE_DIBUJO_MS
            while (dibujado != numero) {
                check(SystemClock.elapsedRealtime() < hasta) { "el texto no se dibuja" }
                Thread.sleep(20)
            }
            hasta = SystemClock.elapsedRealtime() + TOPE_DIBUJO_MS
            while (fuera != numero) {
                check(SystemClock.elapsedRealtime() < hasta) { "el fotograma no sale" }
                Thread.sleep(20)
            }
        }
    }
}
