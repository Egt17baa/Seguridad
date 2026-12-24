// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.canario

import android.os.Bundle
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
import androidx.compose.ui.unit.dp
import app.seguridad.SeguridadApp
import app.seguridad.android.secureWindow
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/** El resultado, en la carpeta privada: lo lee `scripts/emulador/canario.sh`, que sabe que está entero por su última línea. */
private const val RESULTADO = "canario.txt"
private const val FIN = "FIN"

/**
 * 3.0, parte 3, tarea 3.4: la única pantalla de la variante de prueba canario, que no se publica nunca. Al abrirla hace el
 * [Recorrido], una vez por proceso, y deja el resultado en [RESULTADO]. Pinta lo que enseñarían la lista y la ficha.
 */
class CanarioActivity : ComponentActivity() {
    private var estado by mutableStateOf(EN_MARCHA)
    private var pintado by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Como todas las de Clavero: sin capturas, sin grabación y sin toques a través de otra ventana.
        secureWindow()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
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
                        Text(pintado)
                    }
                }
            }
        }
        if (empezado.compareAndSet(false, true)) Thread({ hacer() }, "recorrido").start()
    }

    private fun hacer() {
        val archivo = File(filesDir, RESULTADO)
        archivo.delete()
        val lineas = if (!(application as SeguridadApp).nucleoListo) {
            listOf("ERROR $SIN_NUCLEO")
        } else {
            try {
                Recorrido(this, avisa = { runOnUiThread { estado = "$EN_MARCHA $it" } }, pinta = { runOnUiThread { pintado = it } }).correr()
            } catch (e: Throwable) {
                // La clase y dónde, sin su mensaje, que podría llevar un dato.
                val donde = e.stackTrace.firstOrNull { it.className.startsWith("app.seguridad") }
                listOf("ERROR ${e.javaClass.simpleName} en ${donde?.fileName}:${donde?.lineNumber}, en «$estado»")
            }
        }
        // Entero o nada: quien espera el archivo no lo ve a medias.
        val nuevo = File(filesDir, "$RESULTADO.nuevo")
        nuevo.writeText((lineas + FIN).joinToString("\n", postfix = "\n"))
        nuevo.renameTo(archivo)
        runOnUiThread { estado = HECHA }
    }

    private companion object {
        val empezado = AtomicBoolean()
    }
}
