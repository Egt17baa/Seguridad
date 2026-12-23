// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo.formatos

import org.junit.Assert.assertEquals

/**
 * R35-1 (the director): the only UTF-16 unit that the core takes for white space and the oracle on the JVM does not. The real
 * oracle is 2.1.2 on Android, where `Char.isWhitespace` takes U+180E too. One value, and each new one goes to the director.
 */
internal val ESPACIOS_SOLO_DE_ANDROID = setOf(0x180E)

/**
 * The closed exception: out of [ESPACIOS_SOLO_DE_ANDROID] both agree in every unit; in it the core says «space» **and** the
 * JVM «no», so the exception fails by itself if either of them changes.
 */
internal fun mismosEspaciosSalvoLosDeAndroid(que: String, delNucleo: Set<Int>, deLaJvm: Set<Int>) {
    assertEquals("R35-1: one value", 1, ESPACIOS_SOLO_DE_ANDROID.size)
    assertEquals("$que: only the core", ESPACIOS_SOLO_DE_ANDROID, delNucleo - deLaJvm)
    assertEquals("$que: only the JVM", emptySet<Int>(), deLaJvm - delNucleo)
}
