// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.ui

import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.seguridad.nucleo.Nucleo
import app.seguridad.nucleo.textoSinNucleo

/**
 * 3.0, part 0: the only screen when the core is not ready on this device: [app.seguridad.nucleo.NUCLEO_ABI] if no .so
 * is for its processor, [app.seguridad.nucleo.NUCLEO_NO_CARGA] if it does not load (I-3 of the branch review) and
 * [app.seguridad.nucleo.NUCLEO_AUTOPRUEBA] if its self-test failed (R8-5). Its state is already known: nothing loads here. Nothing
 * else of the app is created (no container, no settings), so it uses the system's light or dark theme. The texts are long
 * warnings, so it scrolls, inside the system's bars.
 */
@Composable
fun NucleoAbiScreen() {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
        Surface(Modifier.fillMaxSize()) {
            // The text in the middle while it fits; if not (a small or turned screen, large letters), it scrolls.
            Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
                Text(
                    textoSinNucleo(Nucleo.estado(), Build.SUPPORTED_ABIS.toList()),
                    Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
