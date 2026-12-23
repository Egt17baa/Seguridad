// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebacampo

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import android.os.SystemClock
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.inputmethod.InputConnection

/** The orders of the scripts: [ORDEN_AL_TECLADO] for the test keyboard and [ORDEN_A_LA_PANTALLA] for the screen. */
internal const val ORDEN_AL_TECLADO = "app.seguridad.pruebacampo.TECLADO"
internal const val ORDEN_A_LA_PANTALLA = "app.seguridad.pruebacampo.PANTALLA"

/** Of the platform: `adb shell` has it and no installed app can have it. */
internal const val PERMISO_DE_ADB = "android.permission.DUMP"

internal const val HECHO_POR_EL_TECLADO = "hecho"
internal const val SIN_CAMPO = "sin campo"
private const val SIN_RESPUESTA = "sin respuesta"

/** After so many writes it waits for the app: all of them travel in a queue of the system with a limit. */
private const val DE_GOLPE = 64

/** In milliseconds, at 60 per second. */
private const val UN_FOTOGRAMA = 17L

/** The UTF-16 units of [hex], four digits each, so that a lone surrogate or a line break can be ordered; null if it is not that. */
internal fun unidadesDeHex(hex: String?): String? {
    if (hex == null || hex.length % 4 != 0 || hex.any { it !in '0'..'9' && it !in 'a'..'f' }) return null
    return hex.chunked(4) { it.toString().toInt(16).toChar() }.joinToString("")
}

/**
 * Does the order [orden] on [ic] and waits until the app has done it. The answer: [HECHO_POR_EL_TECLADO], or why not.
 *
 * `letras` ([u], [n] times, one letter at a time), `confirma` ([u] at once), `compone` ([u], growing one letter at a time),
 * `termina`, `borra` ([n] units), `borraPuntos` ([n] code points), `accion` and `menu` ([n], the id),
 * `tecla` ([n], with the modifiers [m]: a key, which goes to the window of the app and not through the text),
 * `lote` (what was being composed ends, and [u] is composed and confirmed, all in one batch), `selecciona` ([n], the place of
 * the cursor; whether the field took it, a keyboard is not told) and `vaiven` ([u] is written and deleted, [n] times, each change
 * after a frame of the one before: what `dumpsys gfxinfo` measures).
 */
internal fun escribe(orden: String, u: String, n: Int, ic: InputConnection?, m: Int = 0): String {
    if (ic == null) return SIN_CAMPO
    val bien = when (orden) {
        "letras" -> letras(u, n, ic) ?: return SIN_RESPUESTA
        "confirma" -> ic.commitText(u, 1)
        "compone" -> letrasDe(u).runningReduce(String::plus).all { ic.setComposingText(it, 1) }
        "termina" -> ic.finishComposingText()
        "borra" -> ic.deleteSurroundingText(n, 0)
        "borraPuntos" -> ic.deleteSurroundingTextInCodePoints(n, 0)
        "accion" -> ic.performEditorAction(n)
        "menu" -> ic.performContextMenuAction(n)
        "lote" -> lote(u, ic)
        "tecla" -> tecla(n, m, ic)
        "vaiven" -> (1..n).all { ic.commitText(u, 1) && descansa(ic) && ic.deleteSurroundingText(u.length, 0) && descansa(ic) }
        "selecciona" -> {
            ic.setSelection(n, n)
            true
        }
        else -> return "orden desconocida"
    }
    if (!bien) return "rechazado"
    return if (espera(ic)) HECHO_POR_EL_TECLADO else SIN_RESPUESTA
}

/** Without the notice that Android shows over the screen, which could cover a field: an emulator lets any app ask for that. */
internal fun ponEnElPortapapeles(context: Context, texto: String) {
    val clip = ClipData.newPlainText(null, texto)
    clip.description.extras = PersistableBundle().apply { putBoolean("com.android.systemui.SUPPRESS_CLIPBOARD_OVERLAY", true) }
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}

/** One text for each code point; a lone surrogate counts as one. */
private fun letrasDe(u: String): List<String> = buildList {
    var i = 0
    while (i < u.length) {
        val fin = i + Character.charCount(u.codePointAt(i))
        add(u.substring(i, fin))
        i = fin
    }
}

private fun letras(u: String, n: Int, ic: InputConnection): Boolean? {
    val una = letrasDe(u)
    for (i in 0 until una.size * n) {
        if (!ic.commitText(una[i % una.size], 1)) return false
        if (i % DE_GOLPE == DE_GOLPE - 1 && !espera(ic)) return null
    }
    return true
}

/** A key as a keyboard sends it: down and up, with the modifiers [m] (KeyEvent.META_*). */
internal fun tecla(n: Int, m: Int, ic: InputConnection): Boolean = bajaYSube { accion ->
    val ahora = SystemClock.uptimeMillis()
    ic.sendKeyEvent(KeyEvent(ahora, ahora, accion, n, 0, m, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, KeyEvent.FLAG_SOFT_KEYBOARD))
}

/** Both, also if the first one is refused. */
internal fun bajaYSube(manda: (Int) -> Boolean): Boolean = manda(KeyEvent.ACTION_DOWN) and manda(KeyEvent.ACTION_UP)

private fun lote(u: String, ic: InputConnection): Boolean {
    ic.beginBatchEdit()
    val bien = ic.finishComposingText() && letrasDe(u).runningReduce(String::plus).all { ic.setComposingText(it, 1) } && ic.commitText(u, 1)
    // Its answer is whether another batch is still open.
    ic.endBatchEdit()
    return bien
}

/** Until the app has done it, and one frame more. */
private fun descansa(ic: InputConnection): Boolean = espera(ic).also { Thread.sleep(UN_FOTOGRAMA) }

/** The writes do not wait for the app and the reads do, in the same queue: when one is answered, every write before it is done. */
private fun espera(ic: InputConnection): Boolean = (1..5).any { ic.getTextBeforeCursor(1, 0) != null }

/**
 * The lengths of what the five reads of a keyboard give (the fifth only from Android 12) and whether any of them has [u]. The
 * text itself never goes out. The first read is never null while the field is connected, neither ours nor today's.
 */
internal fun lineaDeLecturas(lecturas: List<CharSequence?>, u: String, cinco: Boolean): String {
    if (lecturas.first() == null) return SIN_RESPUESTA
    val largos = lecturas.mapIndexed { i, l -> if (i == 4 && !cinco) "-" else "${l?.length ?: 0}" }
    return (largos + if (u.isNotEmpty() && lecturas.any { it != null && u in it }) "sí" else "no").joinToString(" ")
}
