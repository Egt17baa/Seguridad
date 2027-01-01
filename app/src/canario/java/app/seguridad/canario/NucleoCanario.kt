// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.canario

/**
 * 3.0, parte 3, tarea 3.4: las entradas de `nucleo/src/canario.rs`, que solo está en el núcleo de esta variante (*feature*
 * `canario`, nunca en lo publicado). `JNI_OnLoad` las registra: sin esta clase, el núcleo no carga. Se llaman dentro de
 * `Nucleo.llamar`. Lo que devuelven es un informe de números ([leerInforme]), nunca un dato.
 */
internal object NucleoCanario {
    /** 0 si `/proc/self/mem` se puede abrir sin más, y 1 si hizo falta `PR_SET_DUMPABLE`. */
    @JvmStatic
    external fun preparar(): Int

    /** Apunta la aguja, tapada. [como]: [DE_TEXTO], [DE_BASE64] o [DE_BASE32]. Quien llama borra su [texto]. */
    @JvmStatic
    external fun apuntar(aguja: Int, como: Int, texto: CharArray)

    /** Los patrones apuntados: aguja y forma de cada uno, seguidas. Falla si no han cabido todos. */
    @JvmStatic
    external fun patrones(): IntArray

    /** Empieza otro paso: la cuenta de sucesos del asignador, de cero. Lo que se sabe de cada bloque no se olvida. */
    @JvmStatic
    external fun paso()

    /** Barre la memoria del proceso. */
    @JvmStatic
    external fun barrer(): ByteArray

    /** Lo mismo con una copia de cada patrón en un bloque del núcleo ([EN_BLOQUE]) o en la pila de este hilo ([EN_PILA]). */
    @JvmStatic
    external fun controlar(donde: Int): ByteArray

    /** La copia de control del patrón [cual], para dejarla en el montón de Java. */
    @JvmStatic
    external fun copia(cual: Int): ByteArray

    /** Busca en el volcado de Java de [ruta], que tiene que estar entero. */
    @JvmStatic
    external fun barrerHprof(ruta: ByteArray): ByteArray

    /** En qué hilos se ha borrado la pila y cuántas veces no cabía la zona ([leerBorrados]). */
    @JvmStatic
    external fun borrados(): ByteArray

    const val DE_TEXTO = 0
    const val DE_BASE64 = 1
    const val DE_BASE32 = 2
    const val EN_BLOQUE = 0
    const val EN_PILA = 1
}
