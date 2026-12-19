// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebaabort

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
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
import app.seguridad.nucleo.NucleoNativo
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 3.0, part 1, task 1.6 (the FA0-10 gate): the only screen of the test variant pruebaAbort, which is never published
 * (docs/superpowers/handoff/sdd-3.0/fa0-10-abort.md). «Provocar el cierre» calls [NucleoNativo.probarAbort], which writes
 * invented patterns and aborts; «Leer el informe» reads the crash report Android kept of this app's last native crash
 * (ApplicationExitInfo, Android 12+) and says how many copies of the patterns it holds. Nothing real goes in it.
 */
class PruebaAbortActivity : ComponentActivity() {
    private var resultado by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // As every screen of Clavero: no screenshots, no recording, no taps through an overlay.
        secureWindow()
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(TITULO, style = MaterialTheme.typography.headlineSmall)
                        Text(EXPLICACION)
                        Button(onClick = ::provocar, modifier = Modifier.fillMaxWidth()) { Text(PROVOCAR) }
                        Button(onClick = ::leer, modifier = Modifier.fillMaxWidth()) { Text(LEER) }
                        Text(resultado, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }

    private fun provocar() {
        if (!(application as SeguridadApp).nucleoListo) {
            resultado = SIN_NUCLEO
            return
        }
        // Off the main thread, as the core's real calls (I-2). The process ends there.
        Thread {
            try {
                NucleoNativo.probarAbort()
            } catch (_: UnsatisfiedLinkError) {
                runOnUiThread { resultado = SIN_FUNCION }
            }
        }.start()
    }

    private fun leer() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            resultado = SIN_ANDROID_12
            return
        }
        resultado = LEYENDO
        Thread {
            val texto = leerElInforme()
            runOnUiThread { resultado = texto }
        }.start()
    }

    /**
     * The newest REASON_CRASH_NATIVE of this app, read with a limit and counted. Any error of the reading, the call to
     * getHistoricalProcessExitReasons included, gives a line instead of closing this app with a Java crash (review m-1);
     * OutOfMemoryError too, as the last defence (the limit already keeps it far, m-3).
     */
    @RequiresApi(Build.VERSION_CODES.S)
    private fun leerElInforme(): String {
        var fecha: String? = null
        return try {
            val am = getSystemService(ActivityManager::class.java)
            val cierre = am.getHistoricalProcessExitReasons(packageName, 0, 0)
                .filter { it.reason == ApplicationExitInfo.REASON_CRASH_NATIVE }
                .maxByOrNull { it.timestamp } ?: return SIN_INFORME
            val cuando = DateTimeFormatter.ofPattern("d-M-yyyy HH:mm:ss").withZone(ZoneId.systemDefault())
                .format(Instant.ofEpochMilli(cierre.timestamp))
            fecha = cuando
            val traza = cierre.traceInputStream ?: return sinTraza(cuando)
            val informe = traza.use { leerInforme(it, TOPE_DEL_INFORME) } ?: return demasiadoGrande(cuando)
            textoDelRecuento(cuando, informe.bytes.size, recontar(informe.bytes, packageName), informe.comprimido)
        } catch (_: Exception) {
            noSeLee(fecha)
        } catch (_: OutOfMemoryError) {
            noSeLee(fecha)
        }
    }
}
