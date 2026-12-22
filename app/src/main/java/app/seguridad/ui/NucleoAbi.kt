// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.ui

import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.isSystemInDarkTheme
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
 * else of the app is created (no container, no settings), so it uses the system's light or dark theme.
 */
@Composable
fun NucleoAbiScreen() {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
        Surface(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(textoSinNucleo(Nucleo.estado(), Build.SUPPORTED_ABIS.toList()), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            }
        }
    }
}
