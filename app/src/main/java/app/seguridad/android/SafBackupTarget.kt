// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.android

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.core.net.toUri
import app.seguridad.vault.BackupEntry
import app.seguridad.vault.BackupFile
import app.seguridad.vault.BackupTarget
import app.seguridad.vault.FolderGrant
import app.seguridad.vault.documentOfTree
import app.seguridad.vault.folderGrant
import app.seguridad.vault.hasFolderGrant
import app.seguridad.vault.sameFolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException
import java.io.IOException
import java.io.OutputStream

/**
 * The folder the user chose with the system picker (OpenDocumentTree), through [DocumentsContract] with the
 * persistable permission taken by [takeFolder]. A revoked permission throws SecurityException; a folder that was
 * deleted, FileNotFoundException (some providers only say IllegalArgumentException, also turned into it).
 */
class SafBackupTarget(private val resolver: ContentResolver, private val tree: Uri) : BackupTarget {
    private fun folderId(): String = DocumentsContract.getTreeDocumentId(tree)

    /**
     * 2.1.2, V-1: the URI the provider gives back is only used if it is a `content:` document of the tree's own authority
     * ([documentOfTree]). Anything else (a `file:` URI to Clavero's own files, another provider's folder) throws
     * FileNotFoundException, the folder error of always (AUTO_BACKUP_NO_FOLDER): nothing is written, and that URI is not
     * deleted either, because it may belong to someone else.
     */
    override suspend fun create(name: String): BackupFile {
        val doc = withContext(Dispatchers.IO) {
            saf {
                val folder = DocumentsContract.buildDocumentUriUsingTree(tree, folderId())
                // Plain bytes: no app treats the copy as a ZIP to open, and no provider adds an extension.
                DocumentsContract.createDocument(resolver, folder, "application/octet-stream", name)
            } ?: throw FileNotFoundException()
        }
        // The checked string is what is used (decision (b)): a Uri from another process is not trusted to resolve
        // to the authority its string shows.
        val checked = doc.toString()
        if (!documentOfTree(tree.toString(), checked)) throw FileNotFoundException()
        return Created(Uri.parse(checked))
    }

    /**
     * The document [create] made, by the URI the provider gave back: never another one with the same name. [doc] is
     * always a URI [documentOfTree] took (V-1), so writing, renaming and deleting never reach anything else.
     */
    private inner class Created(private var doc: Uri) : BackupFile {
        override val id: String get() = DocumentsContract.getDocumentId(doc)

        /** What the provider says of it (FLAG_SUPPORTS_RENAME); if it cannot be read, renaming is tried. */
        override val canRename: Boolean
            get() = try {
                resolver.query(doc, arrayOf(Document.COLUMN_FLAGS), null, null, null)?.use { c ->
                    !c.moveToFirst() || c.isNull(0) || (c.getInt(0) and Document.FLAG_SUPPORTS_RENAME) != 0
                } ?: true
            } catch (e: Exception) {
                true
            }

        override suspend fun write(writer: suspend (OutputStream) -> Unit) {
            val out = withContext(Dispatchers.IO) { saf { resolver.openOutputStream(doc, "wt") } } ?: throw FileNotFoundException()
            out.use { writer(it) }
        }

        /**
         * Throws if the provider cannot (UnsupportedOperationException, or null): [AutoBackup] then writes the copy under
         * its name. 2.1.2, V-1: a new URI that [documentOfTree] does not take is never kept; the document of before
         * (already checked) is deleted, as in any failed copy, and FileNotFoundException is thrown. The checked string is
         * what is kept (Uri.parse), never the Uri object the provider sent.
         *
         * Final review of 2.1.2, A-4, a named limit: if the provider renamed the document and gives back a URI that V-1
         * refuses, the URI of before may no longer exist, so the renamed copy (whole, with its final name) can stay in the
         * provider without its record, and the next rotation does not touch it (it has not the temporary name). A URI that
         * was not checked is never deleted, on purpose; only a provider that lies, inside its own storage, gets there.
         */
        override fun rename(to: String) {
            val renamed = saf { DocumentsContract.renameDocument(resolver, doc, to) }?.toString() ?: throw IOException()
            if (!documentOfTree(tree.toString(), renamed)) {
                try {
                    delete()
                } catch (e: Exception) {
                    // Gone already (the provider may have moved it); AutoBackup discards it again, and a leftover
                    // temporary copy is cleaned up by the next one.
                }
                throw FileNotFoundException()
            }
            doc = Uri.parse(renamed)
        }

        override fun delete() {
            saf { if (!DocumentsContract.deleteDocument(resolver, doc)) throw IOException() }
        }
    }

    override fun list(prefix: String): List<BackupEntry> = children(whole = true).filter { it.name.startsWith(prefix) }

    override fun nombres(prefix: String): Set<String> = children(whole = false).map { it.name }.filterTo(HashSet()) { it.startsWith(prefix) }

    /** Only a document in the folder ([children]): an id from the settings never reaches anything else. */
    override fun delete(id: String) {
        // Seeing it is enough: the whole list is only needed to say that something is not there (R91).
        if (children(whole = false).none { it.id == id }) throw IOException()
        saf {
            if (!DocumentsContract.deleteDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, id))) throw IOException()
        }
    }

    /** Each file in the folder, with its document id. With [whole], IOException if they are not all ([saysNotWhole], or a row with no id or no name). */
    private fun children(whole: Boolean): List<BackupEntry> = saf {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, folderId())
        resolver.query(uri, arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            if (whole && c.extras.saysNotWhole()) throw IOException()
            buildList {
                while (c.moveToNext()) {
                    val id = c.getString(0)
                    val name = c.getString(1)
                    if (id == null || name == null) {
                        if (whole) throw IOException()
                        continue
                    }
                    add(BackupEntry(id, name))
                }
            }
        } ?: throw FileNotFoundException() // The provider no longer knows the folder.
    }

    /**
     * 3.3 bis (R84, R85): the notices of a provider that shows a folder from its cache, or only part of it. A folder that the
     * phone's own provider cannot read comes empty and with none of them: that one, [app.seguridad.vault.AutoBackup] tells.
     */
    private fun Bundle?.saysNotWhole(): Boolean = this != null &&
        (getBoolean(DocumentsContract.EXTRA_LOADING) || containsKey(DocumentsContract.EXTRA_ERROR) || containsKey(DocumentsContract.EXTRA_INFO))

    private inline fun <T> saf(block: () -> T): T = try {
        block()
    } catch (e: IllegalArgumentException) {
        throw FileNotFoundException()
    }

    companion object {
        private const val FLAGS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

        /** Keeps access to [tree] across restarts; false if the provider refused it. */
        fun takeFolder(resolver: ContentResolver, tree: Uri): Boolean = try {
            resolver.takePersistableUriPermission(tree, FLAGS)
            true
        } catch (e: SecurityException) {
            false
        }

        /**
         * Gives the access back (when the copies are turned off or another folder is chosen); never fails. 2.1.2, R-19:
         * also the permission of the same folder written another way ([sameFolder]), which [open] would use; the caller
         * (AppContainer.releaseIfUnused) has checked that no target of any vault is that folder.
         */
        fun releaseFolder(resolver: ContentResolver, tree: String) {
            val same = try {
                resolver.persistedUriPermissions.map { it.uri.toString() }.filter { sameFolder(it, tree) }
            } catch (e: Exception) {
                emptyList()
            }
            for (uri in (listOf(tree) + same).distinct()) {
                try {
                    resolver.releasePersistableUriPermission(uri.toUri(), FLAGS)
                } catch (e: Exception) {
                    // Already gone (revoked or the app's data cleared), or never held with this spelling.
                }
            }
        }

        /**
         * The folder of the settings to write the copies to, only if the app holds a persisted read and write permission
         * for it, which only the system picker gives ([takeFolder]). The settings file is not authenticated: a folder
         * put there by anything else (CADENAS-1) throws SecurityException, which AutoBackup reports as
         * AUTO_BACKUP_NO_PERMISSION («Vuelve a elegirla»), and no copy is made. Compared by authority and tree document
         * id ([hasFolderGrant]), so a folder saved by 1.2.2 with another spelling of the same URI still matches. 2.1.2,
         * R-19: the folder is then used by the URI of the permission that matched ([folderGrant]), never by the spelling
         * of the settings, so every call goes to the URI the system gave the permission for.
         */
        fun open(resolver: ContentResolver, tree: String): SafBackupTarget {
            val grants = resolver.persistedUriPermissions.map { FolderGrant(it.uri.toString(), it.isReadPermission, it.isWritePermission) }
            val grant = folderGrant(tree, grants) ?: throw SecurityException("No persisted permission for the backup folder")
            return SafBackupTarget(resolver, grant.uri.toUri())
        }

        /** What to show for the folder: the provider's id of it (such as «primary:Copias»), never more. */
        fun label(tree: String): String = try {
            DocumentsContract.getTreeDocumentId(tree.toUri())
        } catch (e: Exception) {
            "carpeta elegida"
        }
    }
}
