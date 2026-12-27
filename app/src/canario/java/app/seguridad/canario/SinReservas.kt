// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.canario

import android.content.ContentProvider
import android.content.ContentValues
import android.net.Uri
import java.io.File

/** El archivo que pide la prueba de R68-5, en la carpeta de datos de la app: lo pone `scripts/emulador/canario.sh`, que es root. */
internal const val MARCA = "sin-reservas"
internal const val PROPIEDAD = "kotlinx.serialization.json.pool.size"

/**
 * La prueba de R68-5 del director, solo a mano (`CANARIO_SIN_RESERVAS` de `canario.sh`): que `kotlinx.serialization` no guarde ningún
 * búfer. La biblioteca lee la propiedad una vez, la primera que los usa, y la app ya los usa al arrancar: por eso va en un
 * proveedor, que Android crea antes que la aplicación. Sin [MARCA] no hace nada, y no da ningún dato a nadie.
 */
class SinReservas : ContentProvider() {
    override fun onCreate(): Boolean {
        pedida = quitaSiSePide(checkNotNull(context).dataDir)
        return true
    }

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?) = null
    override fun getType(uri: Uri) = null
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?) = 0

    companion object {
        private var pedida = false

        /** La línea del resultado, si se ha pedido. */
        fun dicho(): List<String> = if (pedida) listOf(sinReservas(topeDeLasReservas())) else emptyList()
    }
}

/** Con [MARCA] en [datos], pone la propiedad. Da si se ha pedido. */
internal fun quitaSiSePide(datos: File): Boolean = File(datos, MARCA).exists().also { if (it) System.setProperty(PROPIEDAD, "0") }

/** Lo que la biblioteca ha leído de la propiedad, o su valor de siempre: los caracteres que guarda en sus reservas. */
internal fun topeDeLasReservas(): Int =
    Class.forName("kotlinx.serialization.json.internal.ArrayPoolsKt").getDeclaredField("MAX_CHARS_IN_POOL").apply { isAccessible = true }.getInt(null)

/** Falla si la biblioteca no ha hecho caso: el resultado diría que es una prueba que no se ha hecho. */
internal fun sinReservas(tope: Int): String {
    check(tope == 0) { "sigue habiendo reservas" }
    return "Reservas de kotlinx.serialization: ninguna. No es la prueba normal."
}
