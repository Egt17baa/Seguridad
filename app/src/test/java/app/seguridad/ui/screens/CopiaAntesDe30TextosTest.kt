// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.ui.screens

import app.seguridad.tools.PASSWORD_CHANGE_REPLACE_COPIES
import app.seguridad.vault.CoreCopyNotice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * 3.0, part 1, task 1.7, round of fixes: the texts of the copy before 3.0 (m-5 of the review) and of its line «Copia hecha»
 * (RP-9, A.5 of the director), as the Abogado Digital left them (O-1 and O-2 of abogado-parte-1-textos.md). Here and not in
 * CopiaAntesDe30Test because jvm-check leaves out ui/.
 */
class CopiaAntesDe30TextosTest {
    /** m-5 and A.5: the texts, and the name of the copy as plain text. */
    @Test fun losTextosDeLaRonda() {
        assertEquals(
            "Esta versión cambia por dentro el código que cifra la bóveda, sin cambiar el tipo de cifrado. Antes de guardar " +
                "nada, exporta una copia de la bóveda tal como está.",
            CORE_COPY_BODY,
        )
        assertEquals(
            "Hacer una copia nueva y borrar las anteriores (automáticas, de antes de importar y de antes de la 2.0 y de la 3.0)",
            PASSWORD_CHANGE_REPLACE_COPIES,
        )
        assertEquals("Copia hecha", CORE_COPY_DONE_TITLE)
        assertEquals(
            "Antes de guardar nada con esta versión, Clavero ha hecho una copia de la bóveda tal como estaba. Está en la carpeta " +
                "de la copia automática: «seguridad-antes-de-3-0-20270115-080000.sgbak».",
            coreCopyDoneBody(CoreCopyNotice.Automatic("seguridad-antes-de-3-0-20270115-080000.sgbak")),
        )
        assertEquals("La copia de la bóveda tal como estaba se ha escrito en el sitio que elegiste.", CORE_COPY_DONE_MANUAL)
        assertEquals(CORE_COPY_DONE_MANUAL, coreCopyDoneBody(CoreCopyNotice.Manual))
        assertEquals(
            "La copia está cifrada con tu contraseña maestra de ahora. Si cambias la contraseña maestra y eliges borrar las " +
                "copias anteriores, Clavero borrará también esta, si sigue en la carpeta de la copia automática. Puedes revisarla con «Comprobar una copia».",
            CORE_COPY_DONE_MORE_AUTOMATIC,
        )
        assertEquals(
            "La copia está cifrada con tu contraseña maestra de ahora. Clavero no la apunta, así que no la borra si cambias la " +
                "contraseña maestra. Puedes revisarla con «Comprobar una copia».",
            CORE_COPY_DONE_MORE_MANUAL,
        )
        assertEquals(CORE_COPY_DONE_MORE_AUTOMATIC, coreCopyDoneMore(CoreCopyNotice.Automatic("x")))
        assertEquals(CORE_COPY_DONE_MORE_MANUAL, coreCopyDoneMore(CoreCopyNotice.Manual))
        // A name with controls or direction marks is shown as plain text.
        val shown = coreCopyDoneBody(CoreCopyNotice.Automatic("copia\u202Egbs.exe\u0007"))
        assertFalse(shown, shown.any { it == '\u202E' || it == '\u0007' })
    }
}
