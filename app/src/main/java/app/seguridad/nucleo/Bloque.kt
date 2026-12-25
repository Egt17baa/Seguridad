// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

import java.nio.BufferOverflowException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * What crosses the bridge in several parts goes in one ByteArray (3.0, part 3; `nucleo/src/bloque.rs` is the other side): a
 * little-endian u32 with the number of parts and, for each, a u32 with its length and its bytes.
 *
 * Text goes in UTF-16LE, unit by unit, because the vault admits lone surrogates: never through a `Charset`, which would change
 * them. Whoever creates a block or a part with a secret wipes it.
 */
internal object Bloque {
    /** One part to write. It is read in [escribir], not before, and not copied anywhere else. */
    class Parte private constructor(internal val largo: Long, internal val poner: (ByteBuffer) -> Unit) {
        companion object {
            fun bytes(b: ByteArray) = Parte(b.size.toLong()) { it.put(b) }

            fun texto(t: CharArray) = Parte(2L * t.size) { b -> for (c in t) b.putChar(c) }

            fun texto(t: CharSequence) = Parte(2L * t.length) { b -> for (i in t.indices) b.putChar(t[i]) }

            fun numeros(n: LongArray) = Parte(8L * n.size) { b -> for (i in n) b.putLong(i) }
        }
    }

    /** A block with [partes], in the only array it reserves. DEMASIADO_GRANDE if it does not fit in one. */
    fun escribir(vararg partes: Parte): ByteArray {
        val total = partes.sumOf { Int.SIZE_BYTES + it.largo } + Int.SIZE_BYTES
        if (total > Int.MAX_VALUE) throw NucleoException(Codigo.DEMASIADO_GRANDE)
        val bloque = ByteArray(total.toInt())
        val b = ByteBuffer.wrap(bloque).order(ByteOrder.LITTLE_ENDIAN)
        b.putInt(partes.size)
        for (p in partes) {
            b.putInt(p.largo.toInt())
            // Each part only has the room it was measured with: a text can have changed since then, to more or to less.
            b.limit(b.position() + p.largo.toInt())
            val cabe = try {
                p.poner(b)
                !b.hasRemaining()
            } catch (_: BufferOverflowException) {
                false
            }
            if (!cabe) {
                bloque.fill(0)
                malo()
            }
            b.limit(bloque.size)
        }
        return bloque
    }

    /**
     * The parts of [bloque], as views of it: they are only good until it is wiped. ARGUMENTO_INVALIDO if they do not add up to
     * its bytes, or if they are not [cuantas].
     */
    fun leer(bloque: ByteArray, cuantas: Int): List<ByteBuffer> {
        val b = ByteBuffer.wrap(bloque).order(ByteOrder.LITTLE_ENDIAN)
        if (cuantas < 0 || b.remaining() < Int.SIZE_BYTES || b.getInt() != cuantas) malo()
        val partes = ArrayList<ByteBuffer>()
        repeat(cuantas) {
            val largo = if (b.remaining() < Int.SIZE_BYTES) -1 else b.getInt()
            if (largo !in 0..b.remaining()) malo()
            partes += b.slice().order(ByteOrder.LITTLE_ENDIAN).also { it.limit(largo) }
            b.position(b.position() + largo)
        }
        if (b.hasRemaining()) malo()
        return partes
    }

    /** The bytes of a part, in an array of their own. */
    fun bytes(parte: ByteBuffer): ByteArray = ByteArray(parte.remaining()).also { parte.duplicate().get(it) }

    /** The text of a part. */
    fun texto(parte: ByteBuffer): String {
        if (parte.remaining() % Char.SIZE_BYTES != 0) malo()
        return parte.asCharBuffer().toString()
    }

    /** The text of a part, for a secret that must be wiped later. */
    fun letras(parte: ByteBuffer): CharArray {
        if (parte.remaining() % Char.SIZE_BYTES != 0) malo()
        return CharArray(parte.remaining() / Char.SIZE_BYTES).also { parte.asCharBuffer().get(it) }
    }

    /** The numbers of a part. */
    fun numeros(parte: ByteBuffer): LongArray {
        if (parte.remaining() % Long.SIZE_BYTES != 0) malo()
        return LongArray(parte.remaining() / Long.SIZE_BYTES).also { parte.asLongBuffer().get(it) }
    }

    private fun malo(): Nothing = throw NucleoException(Codigo.ARGUMENTO_INVALIDO)
}
