// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.canario

import android.content.ContentProvider
import android.content.ContentValues
import android.net.Uri
import java.io.File

/** El archivo que pide la prueba de R68-5, en la carpeta de datos de la app: lo pone `scripts/emulador/canario.sh`, que es root. */
private const val MARCA = "sin-reservas"

/**
 * La prueba de R68-5 del director, solo a mano (`CANARIO_SIN_RESERVAS` de `canario.sh`): que `kotlinx.serialization` no guarde ningún
 * búfer. La biblioteca lee la propiedad una vez, la primera que los usa, y la app ya los usa al arrancar: por eso va en un
 * proveedor, que Android crea antes que la aplicación. Sin [MARCA] no hace nada, y no da ningún dato a nadie.
 */
class SinReservas : ContentProvider() {
    override fun onCreate(): Boolean {
        pedida = File(checkNotNull(context).dataDir, MARCA).exists()
        if (pedida) System.setProperty("kotlinx.serialization.json.pool.size", "0")
        return true
    }

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?) = null
    override fun getType(uri: Uri) = null
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?) = 0

    companion object {
        private var pedida = false

        /** La línea del resultado, si se ha pedido. Falla si la biblioteca no ha hecho caso. */
        fun dicho(): List<String> {
            if (!pedida) return emptyList()
            val tope = Class.forName("kotlinx.serialization.json.internal.ArrayPoolsKt").getDeclaredField("MAX_CHARS_IN_POOL").apply { isAccessible = true }
            check(tope.getInt(null) == 0) { "sigue habiendo reservas" }
            return listOf("Reservas de kotlinx.serialization: ninguna. No es la prueba normal.")
        }
    }
}
