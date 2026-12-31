// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import app.seguridad.ui.theme.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.seguridad.android.FilterObscuredTouches
import app.seguridad.crypto.CryptoFailure
import app.seguridad.tools.IDENTITY_SHORT
import app.seguridad.tools.RENEW_IDENTITY
import app.seguridad.tools.RENEW_IDENTITY_DONE
import app.seguridad.tools.RENEW_IDENTITY_WARNING
import app.seguridad.ui.theme.NegativeColor
import app.seguridad.ui.theme.OutlinedTextField
import app.seguridad.vault.ContactName
import app.seguridad.vault.DELETE_IDENTITY_CONFIRMATION
import app.seguridad.vault.DELETE_IDENTITY_WARNING
import app.seguridad.vault.IDENTITY_EXPLANATION
import app.seguridad.vault.IDENTITY_RISK
import app.seguridad.vault.MyCard
import app.seguridad.vault.PK_NOW_NOT
import app.seguridad.vault.VaultEntry
import app.seguridad.vault.VaultStore
import app.seguridad.vault.checkOwnName
import app.seguridad.vault.identity
import app.seguridad.vault.myCard
import app.seguridad.vault.newIdentityEntry
import app.seguridad.vault.renewedIdentityEntry
import app.seguridad.vault.saveFailureMessage
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One pixel per QR module, like the 2FA one (the Image scales it up without smoothing), with the lowest error correction
 * (L): the card is about 2,000 characters in the alphanumeric mode, so the code stays as coarse as it can be and scans from
 * screen to screen. Only in memory, never written anywhere. The text is public (a card holds no secret).
 */
internal fun cardQrBitmap(text: String): Bitmap? = try {
    val m = QRCodeWriter().encode(
        text,
        BarcodeFormat.QR_CODE,
        0,
        0,
        mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L, EncodeHintType.MARGIN to 4),
    )
    val pixels = IntArray(m.width * m.height) { i -> if (m.get(i % m.width, i / m.width)) android.graphics.Color.BLACK else android.graphics.Color.WHITE }
    Bitmap.createBitmap(pixels, m.width, m.height, Bitmap.Config.ARGB_8888)
} catch (e: Exception) {
    null
}

private const val MY_CARD_FAILED = "No se pudo preparar tu tarjeta. Revisa el nombre o inténtalo de nuevo."

/** What the screen has of my card: still being worked out, failed, or ready (the QR may fail on its own). */
private sealed interface MyCardState {
    data object Loading : MyCardState

    class Failed(val message: String) : MyCardState

    class Ready(val card: MyCard, val qr: Bitmap?) : MyCardState
}

/** «Mi identidad» (`contacts/me`): create it, see its QR and fingerprint, share the card, change the name, delete it. */
@Composable
fun IdentityScreen(store: VaultStore, onBack: () -> Unit) {
    ContactsFrame(store, "Mi identidad", onBack) { entries, snackbar -> IdentityBody(store, entries.identity(), snackbar) }
}

@Composable
private fun IdentityBody(store: VaultStore, identity: VaultEntry?, snackbar: SnackbarHostState) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    // The name on my card: optional, and it is the only thing of mine other people read. Public, so it may be saved state.
    var name by rememberSaveable(identity?.id) { mutableStateOf(identity?.username.orEmpty()) }
    val nameCheck = checkOwnName(name)

    fun report(result: Result<Boolean>) {
        saveFailureMessage(result)?.let { scope.launch { snackbar.showSnackbar(it) } }
    }

    Column(
        Modifier.imePadding().verticalScroll(rememberScrollState()).padding(16.dp), // M-9: fields above the keyboard.
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(IDENTITY_SHORT, modifier = Modifier.fillMaxWidth())
        MoreInfo { Text(IDENTITY_EXPLANATION, modifier = Modifier.fillMaxWidth()) }
        if (identity == null) {
            NameField(name, { name = it }, nameCheck)
            Text(IDENTITY_RISK, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth())
            Button(
                enabled = !busy && nameCheck is ContactName.Valid,
                onClick = {
                    val own = (nameCheck as? ContactName.Valid)?.name ?: return@Button
                    busy = true
                    val since = store.lockEpoch // Final review of 2.1.2, B1-2: the epoch of the tap.
                    scope.launch {
                        report(attempt { store.upsert(newIdentityEntry(System.currentTimeMillis()).copy(username = own), since) })
                        busy = false
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Crear mi identidad") }
            return@Column
        }
        MyCardSection(identity, snackbar)
        NameField(name, { name = it }, nameCheck)
        Button(
            enabled = !busy && nameCheck is ContactName.Valid && nameCheck.name != identity.username,
            onClick = {
                val own = (nameCheck as? ContactName.Valid)?.name ?: return@Button
                busy = true
                val since = store.lockEpoch // Final review of 2.1.2, B1-2: the epoch of the tap.
                scope.launch {
                    report(attempt { store.upsert(identity.copy(username = own, updatedAt = System.currentTimeMillis()), since) })
                    busy = false
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Guardar nombre") }
        Text(IDENTITY_RISK, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth())
        RenewIdentity(store, identity, snackbar, enabled = !busy)
        DeleteIdentity(store, identity, snackbar, enabled = !busy)
    }
}

@Composable
private fun NameField(name: String, onChange: (String) -> Unit, check: ContactName) {
    OutlinedTextField(
        value = name,
        onValueChange = onChange,
        label = { Text("Tu nombre en la tarjeta (opcional)") },
        singleLine = true,
        isError = check is ContactName.Invalid,
        supportingText = { Text((check as? ContactName.Invalid)?.message ?: "Lo verán tus contactos. Puedes dejarlo vacío.") },
        modifier = Modifier.fillMaxWidth(),
    )
}

/** The QR, the fingerprint and «Compartir mi tarjeta». The card is worked out off the main thread once per identity and name. */
@Composable
private fun MyCardSection(identity: VaultEntry, snackbar: SnackbarHostState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // The identity itself is opened inside `myCard()` and closed there: only the public card is kept.
    val state by produceState<MyCardState>(MyCardState.Loading, identity.id, identity.username, identity.updatedAt) {
        value = withContext(Dispatchers.Default) {
            try {
                val card = identity.myCard()
                MyCardState.Ready(card, cardQrBitmap(card.qrText))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                MyCardState.Failed(if (e is CryptoFailure && e.message == PK_NOW_NOT) PK_NOW_NOT else MY_CARD_FAILED)
            }
        }
    }
    when (val s = state) {
        MyCardState.Loading -> Text("Preparando tu tarjeta…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        is MyCardState.Failed -> Text(s.message, color = NegativeColor)
        is MyCardState.Ready -> {
            if (s.qr == null) {
                Text("No se pudo generar el QR. Comparte la tarjeta como texto.", color = NegativeColor)
            } else {
                // White quiet zone whatever the theme: scanners need dark modules on a light background.
                Box(Modifier.fillMaxWidth().aspectRatio(1f).background(Color.White)) {
                    Image(
                        s.qr.asImageBitmap(),
                        contentDescription = "Código QR de tu tarjeta",
                        filterQuality = FilterQuality.None,
                        modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                    )
                }
                Text(
                    "Para añadirte, tu contacto pulsa «Escanear QR» en Contactos → Añadir contacto.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            FingerprintBlock("Tu huella", s.card.fingerprint, Modifier.fillMaxWidth())
            Text(
                "Tu contacto debe ver estas mismas cifras en su móvil. Compáralas en persona o por llamada.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = {
                    // The card is public (name and public keys). `shareText` never sets VaultLock.keepOpenOnce: leaving
                    // for the chat locks the vault as usual, and coming back shows the gate.
                    if (!shareText(context, s.card.text, "Compartir mi tarjeta")) {
                        scope.launch { snackbar.showSnackbar("No se pudo abrir el menú de compartir") }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Compartir mi tarjeta") }
            Text(
                "Se comparte como texto: tu nombre y tus claves públicas, nada secreto.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * «Renovar identidad»: a fresh seed for the same entry, after the strong warning. The confirmation fires once (it is
 * disabled, and the dialog cannot be dismissed, while the work runs); the entry is only replaced after confirming.
 */
@Composable
private fun RenewIdentity(store: VaultStore, identity: VaultEntry, snackbar: SnackbarHostState, enabled: Boolean) {
    val scope = rememberCoroutineScope()
    var asking by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { asking = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text(RENEW_IDENTITY) }
    if (asking) {
        AlertDialog(
            onDismissRequest = { if (!working) asking = false },
            title = { Text(RENEW_IDENTITY) },
            text = {
                FilterObscuredTouches()
                Text(RENEW_IDENTITY_WARNING)
            },
            confirmButton = {
                Button(
                    enabled = !working,
                    onClick = {
                        if (working) return@Button
                        working = true
                        val since = store.lockEpoch // Final review of 2.1.2, B1-2: the epoch of the tap.
                        scope.launch {
                            val result = attempt { store.upsert(renewedIdentityEntry(identity, System.currentTimeMillis()), since) }
                            working = false
                            asking = false
                            snackbar.showSnackbar(saveFailureMessage(result) ?: RENEW_IDENTITY_DONE)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NegativeColor, contentColor = MaterialTheme.colorScheme.surface),
                ) { Text(RENEW_IDENTITY) }
            },
            dismissButton = { TextButton(enabled = !working, onClick = { asking = false }) { Text("Cancelar") } },
        )
    }
}

/** «Borrar mi identidad»: the warning of the design, then a second confirmation with a red button. */
@Composable
private fun DeleteIdentity(store: VaultStore, identity: VaultEntry, snackbar: SnackbarHostState, enabled: Boolean) {
    val scope = rememberCoroutineScope()
    var step by remember { mutableIntStateOf(0) }
    OutlinedButton(onClick = { step = 1 }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Text("Borrar mi identidad", color = NegativeColor)
    }
    if (step == 1) {
        AlertDialog(
            onDismissRequest = { step = 0 },
            title = { Text("Borrar mi identidad") },
            text = {
                FilterObscuredTouches()
                Text(DELETE_IDENTITY_WARNING)
            },
            confirmButton = { TextButton(onClick = { step = 2 }) { Text("Continuar", color = NegativeColor) } },
            dismissButton = { TextButton(onClick = { step = 0 }) { Text("Cancelar") } },
        )
    }
    if (step == 2) {
        AlertDialog(
            onDismissRequest = { step = 0 },
            title = { Text("¿Borrar tu identidad?") },
            text = {
                FilterObscuredTouches()
                Text(DELETE_IDENTITY_CONFIRMATION)
            },
            confirmButton = {
                Button(
                    onClick = {
                        step = 0
                        val since = store.lockEpoch // 2.1.2, R-4 (M-2): the epoch of the tap, before the work is launched.
                        scope.launch {
                            saveFailureMessage(attempt { store.delete(identity.id, since) })?.let { snackbar.showSnackbar(it) }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NegativeColor, contentColor = MaterialTheme.colorScheme.surface),
                ) { Text("Borrar mi identidad") }
            },
            dismissButton = { TextButton(onClick = { step = 0 }) { Text("Cancelar") } },
        )
    }
}
