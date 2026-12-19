// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.settings

import app.seguridad.vault.VaultData
import app.seguridad.vault.FolderGrant
import app.seguridad.vault.VaultState
import app.seguridad.vault.hasFolderGrant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Audit 1.3.0, batch F3: COV2-1 (owner ruling) and the persisted-permission check of the backup folder (CADENAS-1). */
class SettingsEditableTest {
    @Test fun `COV2-1 the guarded settings change only with the vault open or with no vault on the phone`() {
        val open = VaultState.Unlocked(VaultData(entries = emptyList()))
        for (anyFile in listOf(true, false)) {
            assertTrue(settingsEditable(open, anyFile))
            assertFalse(settingsEditable(VaultState.Locked, anyFile))
            assertFalse("not known yet: closed", settingsEditable(VaultState.Loading, anyFile))
        }
        assertTrue("no vault at all: nothing to protect, and Argon2id also serves text and file encryption", settingsEditable(VaultState.NoVault, anyVaultFile = false))
        // RT-22 (i): an empty vault shown while another one has its file protects nothing of that one: closed.
        assertFalse(settingsEditable(VaultState.NoVault, anyVaultFile = true))
        assertEquals("Abre una de tus bóvedas (pestaña Bóveda) para cambiar este ajuste.", SETTINGS_NEED_AN_OPEN_VAULT)
        assertEquals(SETTINGS_NEED_AN_OPEN_VAULT, settingsLockedText(VaultState.NoVault))
        assertEquals(app.seguridad.tools.SETTINGS_NEED_OPEN_VAULT, settingsLockedText(VaultState.Locked))
    }

    private val tree = "content://com.android.externalstorage.documents/tree/primary%3ACopias"

    @Test fun `the backup folder is used only with a persisted read and write grant`() {
        assertTrue(hasFolderGrant(tree, listOf(FolderGrant(tree, read = true, write = true))))
        assertFalse("none at all (a settings.json written by someone else)", hasFolderGrant(tree, emptyList()))
        assertFalse(hasFolderGrant(tree, listOf(FolderGrant(tree, read = true, write = false))))
        assertFalse(hasFolderGrant(tree, listOf(FolderGrant(tree, read = false, write = true))))
        assertFalse("another folder's grant", hasFolderGrant("content://com.prueba.evil/tree/x", listOf(FolderGrant(tree, read = true, write = true))))
        assertFalse("not a content URI", hasFolderGrant("file:///data/user/0/x/files", listOf(FolderGrant("file:///data/user/0/x/files", read = true, write = true))))
    }

    @Test fun `M2 the grant is compared by authority and tree document id, not as a raw string`() {
        val grant = listOf(FolderGrant(tree, read = true, write = true))
        assertTrue("lower-case escape", hasFolderGrant("content://com.android.externalstorage.documents/tree/primary%3aCopias", grant))
        assertTrue("decoded colon", hasFolderGrant("content://com.android.externalstorage.documents/tree/primary:Copias", grant))
        assertTrue("user prefix in the folder", hasFolderGrant("content://10@com.android.externalstorage.documents/tree/primary%3ACopias", grant))
        assertTrue(
            "user prefix in the grant",
            hasFolderGrant(tree, listOf(FolderGrant("content://0@com.android.externalstorage.documents/tree/primary%3ACopias", read = true, write = true))),
        )
        assertFalse("another tree", hasFolderGrant("content://com.android.externalstorage.documents/tree/primary%3ACopias2", grant))
        assertFalse("another authority", hasFolderGrant("content://com.prueba.evil/tree/primary%3ACopias", grant))
        assertFalse("not a tree", hasFolderGrant("content://com.android.externalstorage.documents/document/primary%3ACopias", grant))
        assertFalse("a malformed escape", hasFolderGrant("content://com.android.externalstorage.documents/tree/primary%3", grant))
        assertFalse("upper-case scheme, as Android", hasFolderGrant("CONTENT://com.android.externalstorage.documents/tree/primary%3ACopias", grant))
        assertFalse("upper-case tree segment, as Android", hasFolderGrant("content://com.android.externalstorage.documents/TREE/primary%3ACopias", grant))
        assertFalse("fullwidth hex digits", hasFolderGrant("content://com.android.externalstorage.documents/tree/primary%\uFF13\uFF21Copias", grant))
        assertFalse("Arabic-Indic hex digit", hasFolderGrant("content://com.android.externalstorage.documents/tree/primary%\u0663ACopias", grant))
        assertFalse("read only", hasFolderGrant("content://10@com.android.externalstorage.documents/tree/primary%3aCopias", listOf(FolderGrant(tree, read = true, write = false))))
    }
}
