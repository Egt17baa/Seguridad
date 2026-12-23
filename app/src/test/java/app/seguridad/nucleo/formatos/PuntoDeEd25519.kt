// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo.formatos

import java.math.BigInteger

/**
 * Un punto de la curva de Ed25519 (RFC 8032, §5.1), con cuentas de libro y sin prisa: solo para fabricar en los tests claves y
 * firmas de orden mixto, que ninguna biblioteca hace. No es código de la app ni comprueba nada.
 */
internal class PuntoDeEd25519(private val x: BigInteger, private val y: BigInteger) {
    operator fun plus(o: PuntoDeEd25519): PuntoDeEd25519 {
        val e = D * x * o.x * y * o.y
        return PuntoDeEd25519((x * o.y + o.x * y) * (UNO + e).modInverse(P) % P, (y * o.y + x * o.x) * (UNO - e).modInverse(P) % P)
    }

    operator fun times(n: BigInteger): PuntoDeEd25519 =
        (n.bitLength() - 1 downTo 0).fold(CERO) { p, i -> (p + p).let { if (n.testBit(i)) it + this else it } }

    /** Sus 32 bytes: la y, con el signo de la x en el bit alto. */
    fun bytes(): ByteArray = enBytes(y.mod(P)).also { if (x.mod(P).testBit(0)) it[31] = (it[31].toInt() or 0x80).toByte() }

    companion object {
        private val UNO: BigInteger = BigInteger.ONE
        val P: BigInteger = BigInteger.TWO.pow(255) - BigInteger.valueOf(19)

        /** El orden de [BASE]. */
        val L: BigInteger = BigInteger.TWO.pow(252) + BigInteger("27742317777372353535851937790883648493")
        private val D: BigInteger = (BigInteger.valueOf(-121665) * BigInteger.valueOf(121666).modInverse(P)).mod(P)
        val CERO = PuntoDeEd25519(BigInteger.ZERO, UNO)
        val BASE = deY((BigInteger.valueOf(4) * BigInteger.valueOf(5).modInverse(P)).mod(P))

        /** Un punto de orden 8: sus múltiplos son los ocho de orden pequeño. */
        val DE_ORDEN_8 = deY(numero("c7176a703d4dd84fba3c0b760d10670f2a2053fa2c39ccc64ec7fd7792ac037a".hexToByteArray()))
            .also { t -> check((t * BigInteger.valueOf(8)).bytes().contentEquals(CERO.bytes()) && !(t * BigInteger.valueOf(4)).bytes().contentEquals(CERO.bytes())) }

        /** Los 32 bytes de [n], con el menor primero. */
        fun enBytes(n: BigInteger): ByteArray = n.toByteArray().reversedArray().copyOf(32)

        fun numero(bytes: ByteArray) = BigInteger(1, bytes.reversedArray())

        /** El punto de esa y, con la x par. */
        private fun deY(y: BigInteger): PuntoDeEd25519 {
            val cuadrado = ((y * y - UNO) * (D * y * y + UNO).modInverse(P)).mod(P)
            var x = cuadrado.modPow((P + BigInteger.valueOf(3)) / BigInteger.valueOf(8), P)
            if ((x * x).mod(P) != cuadrado) x = (x * BigInteger.TWO.modPow((P - UNO) / BigInteger.valueOf(4), P)).mod(P)
            check((x * x).mod(P) == cuadrado)
            return PuntoDeEd25519(if (x.testBit(0)) P - x else x, y)
        }
    }
}
