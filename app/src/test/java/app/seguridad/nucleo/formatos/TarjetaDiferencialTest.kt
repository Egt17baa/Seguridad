// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo.formatos

import app.seguridad.crypto.CryptoFailure
import app.seguridad.crypto.KdfParams
import app.seguridad.crypto.pk.IdentidadesDePrueba
import app.seguridad.crypto.pk.Card
import app.seguridad.crypto.pk.cardBytes
import app.seguridad.crypto.pk.cardNameOrNull
import app.seguridad.crypto.pk.isForbiddenNameCodePoint
import app.seguridad.crypto.pk.parseCard
import app.seguridad.imports.compareKey
import app.seguridad.nucleo.Codigo
import app.seguridad.nucleo.Nucleo
import app.seguridad.nucleo.NucleoException
import app.seguridad.nucleo.NucleoPk
import app.seguridad.vault.CardCheck
import app.seguridad.vault.EntryType
import app.seguridad.vault.VaultEntry
import app.seguridad.vault.VaultState
import app.seguridad.vault.VaultStore
import app.seguridad.vault.checkIncomingCard
import app.seguridad.vault.contactNameKey
import app.seguridad.vault.contactCard
import app.seguridad.vault.newContactEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.math.BigInteger
import java.security.MessageDigest
import java.text.Normalizer
import java.util.Base64
import java.util.Locale
import app.seguridad.oraculo.crypto.pk.Identity as IdentidadLa212
import app.seguridad.oraculo.crypto.pk.cardBytes as tarjetaLa212
import app.seguridad.oraculo.crypto.pk.hpkeSuite as hpkeLa212
import app.seguridad.oraculo.crypto.pk.isForbiddenNameCodePoint as prohibidoLa212
import app.seguridad.oraculo.crypto.pk.parseCard as leeLa212
import app.seguridad.oraculo.vault.CardCheck as CompruebaLa212
import app.seguridad.oraculo.vault.EntryType as TipoLa212
import app.seguridad.oraculo.vault.VaultEntry as EntradaLa212
import app.seguridad.oraculo.vault.checkIncomingCard as compruebaLa212

/** Doce bytes, que al ponerlos en NFKC pasan de 64, con las marcas del primero de [MARCAS]. */
private const val CRECE = "\uFDFA\uFDFA\u0628\u0897\u0650"

/**
 * Nombres con marcas que el Unicode del móvil puede no conocer: como los deja su NFC, como los deja el del núcleo, y los primeros
 * con un U+200D entre las marcas, que no deja ordenarlas.
 */
private val MARCAS = listOf(
    Triple("\u0628\u0897\u0650", "\u0628\u0650\u0897", "\u0628\u0897\u200D\u0650"),
    Triple("Bea\u0897\u0323", "Be\u1EA1\u0897", "Bea\u0897\u200D\u0323"),
    Triple("a\u1AE0\u0323", "\u1EA1\u1AE0", "a\u1AE0\u200D\u0323"),
    Triple("Bea\uD818\uDD2F\u0301", "Be\u00E1\uD818\uDD2F", "Bea\uD818\uDD2F\u200D\u0301"),
)

private const val PARTIDAS = "\u0628\u0897\u200D\u0650"

/** Lo guardado y lo que llega, iguales salvo las mayúsculas, con marcas que el U+200D no deja ordenar; en los dos sentidos. */
private val MAYUSCULAS = listOf(
    "\uFDFA" + "\u1E9E".repeat(10) + PARTIDAS to "\uFDFA" + "\u00DF".repeat(10) + PARTIDAS,
    "H\u0897\u200D\u0331" to "h\u0897\u200D\u0331",
).flatMap { (a, b) -> listOf(a to b, b to a) }

/**
 * 3.0, parte 2, tarea 2.10: la tarjeta en el núcleo contra la v2.1.2. Lo que se escribe es igual byte a byte, y se lee y se
 * rechaza lo mismo, con el mismo error, salvo la diferencia admitida de la DD-1: una clave de Ed25519 de orden mixto, que solo se
 * hace a propósito. Los casos hostiles al azar, en `CaracterizacionTest.tarjeta`.
 */
class TarjetaDiferencialTest {
    @get:Rule val ids = IdentidadesDePrueba()
    @get:Rule val tmp = TemporaryFolder()

    private val semilla = ByteArray(32) { 9 }

    @Before fun conElNucleo() = assertTrue(Nucleo.cargar())

    /** Una tarjeta hecha a mano y bien firmada por la identidad de [semilla], con lo que se quiera dentro. */
    private fun aMano(kem: ByteArray, nombre: ByteArray = "Ana".toByteArray(), largo: Int = nombre.size): ByteArray = IdentidadLa212(semilla).use { yo ->
        val cuerpo = byteArrayOf(0x53, 0x47, 2, 1, 1) + yo.edPublic + kem + largo.toByte() + nombre
        cuerpo + yo.sign("seguridad-card-v1", cuerpo)
    }

    private fun kem() = IdentidadLa212(semilla).use { it.kemPublic }

    /** Lo que da cada lado al leer [tarjeta], que tiene que ser lo mismo. */
    private fun igual(que: String, tarjeta: ByteArray): Desenlace {
        val la212 = desenlace { leeLa212(tarjeta).run { "${edPublic.toHexString()} ${kemPublic.toHexString()} $name" } }
        assertEquals(que, la212, desenlace { parseCard(tarjeta).run { "${edPublic.toHexString()} ${kemPublic.toHexString()} $name" } })
        return la212
    }

    /**
     * La lista prohibida, en los 1 114 112 puntos de código: la de Rust, la de Kotlin y la de la v2.1.2. El núcleo mira el nombre
     * antes que la identidad, así que con un número que no existe se ve sin firmar nada.
     */
    @Test fun laListaProhibida() {
        val distintos = (0..0x10FFFF).filter { cp ->
            val la212 = prohibidoLa212(cp)
            // Un sustituto suelto no llega a Rust: no es UTF-8, y lo rechaza Kotlin.
            val rust = if (cp in 0xD800..0xDFFF) true else when (val c = assertThrows(NucleoException::class.java) { NucleoPk.tarjetaEscribir(0, String(Character.toChars(cp)).toByteArray()) }.codigo) {
                Codigo.NOMBRE_CARACTERES -> true
                Codigo.ARGUMENTO_INVALIDO -> false
                else -> throw AssertionError("%04X: $c".format(cp))
            }
            la212 != rust || la212 != isForbiddenNameCodePoint(cp)
        }
        assertEquals(emptyList<String>(), distintos.map { "%04X".format(it) })
    }

    @Test fun seEscribenIguales() = IdentidadLa212(semilla).use { la212 ->
        val yo = ids.de(semilla)
        for (n in listOf("", "Ana", "Ana\u0301", "á".repeat(32), "a\u0301".repeat(32), "👨\u200D👩", " Ana ", "\u1100\u1161", "\u212B")) {
            val hoy = yo.cardBytes(n)
            assertArrayEquals(n, la212.tarjetaLa212(n), hoy)
            igual(n, hoy)
        }
        for (n in listOf("á".repeat(33), "\n" + "a".repeat(64), "a\nb", "\uD800", "\uD800" + "a".repeat(99), "\u202Ea", "\uDBFF\uDFFF")) {
            assertEquals(n, desenlace { la212.tarjetaLa212(n) }, desenlace { yo.cardBytes(n) })
        }
    }

    /** Cada fallo, en una tarjeta bien firmada: así llega a su comprobación. Y en cada una están también los fallos de detrás. */
    @Test fun losErroresEnSuOrden() {
        val mala = kem().also { it.fill(0, 1184, 1216) }
        val byteMalo = byteArrayOf(-1)
        val casos = listOf(
            "La tarjeta es demasiado grande" to ByteArray(4097),
            "No es un dato compatible" to ByteArray(4096),
            "Es de otro tipo" to byteArrayOf(0x53, 0x47, 2, 4, 1),
            "La tarjeta está dañada o incompleta" to aMano(mala, byteMalo, 65).copyOf(1317),
            "El nombre es demasiado largo: como máximo 64 bytes en UTF-8" to aMano(mala, byteMalo, 65),
            "La tarjeta está dañada o incompleta" to aMano(mala, byteMalo, 2),
            "La firma de la tarjeta no es válida" to aMano(mala, byteMalo).also { it[it.size - 40]++ },
            "El nombre de la tarjeta no es válido" to aMano(mala, byteArrayOf(10, -1)),
            "El nombre de la tarjeta no es válido" to aMano(mala, "\ne\u0301".toByteArray()),
            "El nombre de la tarjeta tiene caracteres de control, de dirección del texto, invisibles o no permitidos" to aMano(mala, "\n".toByteArray()),
            "La clave de cifrado de la tarjeta no es válida" to aMano(mala),
        )
        for ((texto, tarjeta) in casos) assertEquals(desenlace { throw CryptoFailure(texto) }, igual(texto, tarjeta))
        assertTrue(igual("buena", aMano(kem())) is Desenlace.Bien)
    }

    /** Un contacto de la v2.1.2 con la tarjeta [nombre], bien firmada, que el núcleo no lee por su NFC. */
    private fun guardadoPorLa212(nombre: String, id: String = nombre): VaultEntry {
        val tarjeta = aMano(kem(), nombre.toByteArray())
        // Una plataforma que ya conozca la marca tampoco la lee; una que no, la guardó así.
        if (Normalizer.isNormalized(nombre, Normalizer.Form.NFC)) assertEquals(nombre, leeLa212(tarjeta).name)
        assertEquals("El nombre de la tarjeta no es válido", assertThrows(CryptoFailure::class.java) { parseCard(tarjeta) }.message)
        return VaultEntry(id, EntryType.CONTACT, nombre, card = Base64.getEncoder().encodeToString(tarjeta), createdAt = 1, updatedAt = 1)
    }

    private fun tarjetaDe(semilla: Int, nombre: String): Card = parseCard(ids.de(ByteArray(32) { semilla.toByte() }).cardBytes(nombre))

    /** RZ2-1: el aviso sale también cuando el contacto dejó de leerse por marcas que el Unicode de la plataforma no conoce. */
    @Test fun elAvisoDelContactoQueNoSeLeePorSuNfc() {
        for ((guardado, nuevo) in MARCAS) {
            val contacto = guardadoPorLa212(guardado)
            // De otra persona, y la de la misma, vuelta a enviar; escrito de las dos maneras.
            for (quien in listOf(8, 9)) for (escrito in listOf(guardado, nuevo)) {
                val llega = tarjetaDe(quien, escrito)
                assertEquals(nuevo, llega.name)
                assertEquals("$guardado, $quien", CardCheck.UnreadableNamesake(contacto, llega), checkIncomingCard(llega, listOf(contacto)))
            }
            // Un homónimo que se lee sigue ganando, y otro nombre sigue siendo otro.
            val llega = tarjetaDe(8, nuevo)
            val legible = VaultEntry("l", EntryType.CONTACT, nuevo, card = Base64.getEncoder().encodeToString(ids.de(ByteArray(32) { 7 }).cardBytes(nuevo)), createdAt = 1, updatedAt = 1)
            assertEquals(CardCheck.KeysChanged(legible, llega), checkIncomingCard(llega, listOf(contacto, legible)))
            val otra = tarjetaDe(8, "Luis")
            assertEquals(CardCheck.New(otra), checkIncomingCard(otra, listOf(contacto)))
        }
    }

    private fun base64(b: ByteArray) = Base64.getEncoder().encodeToString(b)

    private fun contactoQueSeLee(nombre: String, titulo: String): VaultEntry =
        VaultEntry("l", EntryType.CONTACT, titulo, card = Base64.getEncoder().encodeToString(ids.de(ByteArray(32) { 7 }).cardBytes(nombre)), createdAt = 1, updatedAt = 1)

    /** Repaso de RZ2-1: mi nombre, escrito con las marcas en otro orden que el del núcleo. */
    @Test fun elAvisoDeMiNombrePorSuNfc() {
        for ((mio, nuevo) in MARCAS) {
            val yo = VaultEntry("yo", EntryType.IDENTITY, "Mi identidad", username = mio, identitySeed = Base64.getEncoder().encodeToString(ByteArray(32) { 6 }), createdAt = 1, updatedAt = 1)
            for (escrito in listOf(mio, nuevo)) {
                val llega = tarjetaDe(8, escrito)
                assertEquals(mio, CardCheck.NameIsMine(yo, llega), checkIncomingCard(llega, listOf(yo)))
            }
        }
    }

    /** Repaso de RZ2-1: un contacto que se lee y cuyo título, cambiado a mano, es lo único que coincide. */
    @Test fun elAvisoDelTituloCambiadoPorSuNfc() {
        for ((titulo, nuevo) in MARCAS) {
            val contacto = contactoQueSeLee("Luis", titulo)
            for (escrito in listOf(titulo, nuevo)) {
                val llega = tarjetaDe(8, escrito)
                assertEquals(titulo, CardCheck.KeysChanged(contacto, llega), checkIncomingCard(llega, listOf(contacto)))
            }
        }
    }

    /** Repaso de RZ2-1: un U+200D entre las marcas impide que el NFC de la tarjeta las ordene, y sin él se ve igual que un contacto que se lee. */
    @Test fun elAvisoConUnInvisibleEntreLasMarcas() {
        for ((_, nuevo, partido) in MARCAS) {
            val contacto = contactoQueSeLee(nuevo, nuevo)
            val llega = tarjetaDe(8, partido)
            assertEquals(partido, llega.name)
            assertEquals(nuevo, CardCheck.KeysChanged(contacto, llega), checkIncomingCard(llega, listOf(contacto)))
        }
    }

    /** La clave de los nombres solo cambia donde el NFC del núcleo ordena más que el de la plataforma. */
    @Test fun laClaveDeUnNombreCorrienteNoCambia() {
        fun deAntes(n: String) = compareKey(n).lowercase(Locale.ROOT)
        for (n in listOf("Bea Ruiz", "  Bea\u00A0 RUIZ ", "Jose\u0301", "\uFF22\uFF25\uFF21", "\u0130pek", "\u0412\u0435\u0440\u0430", "\u674E\u5C0F\u9F99", "\uFDFA", "Bea\uD800", "")) {
            assertEquals(n, deAntes(n), contactNameKey(n))
        }
        // Los que el núcleo no admite como nombre: pasan de 64 bytes, también al ponerlos en NFKC.
        for (n in listOf("Bea" + "a".repeat(62), "a".repeat(5000), "\uFDFA".repeat(2))) {
            assertEquals(null, cardNameOrNull(compareKey(n)))
            assertEquals(n.take(9), deAntes(n), contactNameKey(n))
        }
    }

    /**
     * R40-2: dos nombres que la v2.1.2 ve iguales lo siguen siendo, también si solo cambian las mayúsculas y eso los pone a los dos lados
     * de los 64 bytes, o solo uno tiene una letra compuesta («ẖ»; «H̱» no la tiene). En los pasos 4 y 5, y con la v2.1.2 al lado.
     */
    @Test fun loQueLa212VeIgualSigueAvisando() {
        val semillaMia = base64(ByteArray(32) { 6 })
        for ((guardado, escrito) in MAYUSCULAS) {
            val bytes = ids.de(ByteArray(32) { 8 }).cardBytes(escrito)
            val yo = VaultEntry("yo", EntryType.IDENTITY, "Mi identidad", username = guardado, identitySeed = semillaMia, createdAt = 1, updatedAt = 1)
            val yoLa212 = EntradaLa212("yo", TipoLa212.IDENTITY, "Mi identidad", username = guardado, identitySeed = semillaMia, createdAt = 1, updatedAt = 1)
            assertEquals(guardado, CompruebaLa212.NameIsMine(yoLa212, leeLa212(bytes)), compruebaLa212(leeLa212(bytes), listOf(yoLa212)))
            assertEquals(guardado, CardCheck.NameIsMine(yo, parseCard(bytes)), checkIncomingCard(parseCard(bytes), listOf(yo)))
        }
    }

    @Test fun loQueLa212VeIgualSigueAvisandoPorElTitulo() {
        // El último, de 70 bytes, no cabe en una tarjeta: solo puede ser un título.
        val deLuis = base64(ids.de(ByteArray(32) { 7 }).cardBytes("Luis"))
        for ((guardado, escrito) in MAYUSCULAS + ("\u1E9E".repeat(20) + PARTIDAS to "\u00DF".repeat(20) + PARTIDAS)) {
            val bytes = ids.de(ByteArray(32) { 8 }).cardBytes(escrito)
            val luis = VaultEntry("l", EntryType.CONTACT, guardado, card = deLuis, createdAt = 1, updatedAt = 1)
            val luisLa212 = EntradaLa212("l", TipoLa212.CONTACT, guardado, card = deLuis, createdAt = 1, updatedAt = 1)
            assertEquals(guardado, CompruebaLa212.KeysChanged(luisLa212, leeLa212(bytes)), compruebaLa212(leeLa212(bytes), listOf(luisLa212)))
            assertEquals(guardado, CardCheck.KeysChanged(luis, parseCard(bytes)), checkIncomingCard(parseCard(bytes), listOf(luis)))
        }
    }

    /** RZ2-1: un título que el núcleo no admite como nombre se compara como antes, sin caerse, y nada de lo que ya coincidía deja de hacerlo. */
    @Test fun unTituloQueElNucleoRechazaSeComparaComoAntes() {
        val contacto = guardadoPorLa212("Bea\u0897\u0323")
        val bea = tarjetaDe(8, "Bea")
        for (titulo in listOf("Be\u200Ba", "Bea" + "\u200D".repeat(40), "Bea" + " ".repeat(5000), "Bea\uD800")) {
            assertEquals(null, cardNameOrNull(titulo))
            val c = contacto.copy(title = titulo)
            assertEquals(titulo.take(9), CardCheck.UnreadableNamesake(c, bea), checkIncomingCard(bea, listOf(c)))
        }
        // El invisible impide que el NFC del núcleo reordene la que llega, y sin él las dos se ven igual.
        val partida = tarjetaDe(8, "Bea\u0897\u200D\u0323")
        assertEquals(CardCheck.UnreadableNamesake(contacto, partida), checkIncomingCard(partida, listOf(contacto)))
        assertEquals("Be\u1EA1\u0897", cardNameOrNull("Bea\u0897\u0323"))
        assertEquals("", cardNameOrNull(""))
    }

    /**
     * Un nombre que cabe en una tarjeta, pero que al ponerlo en NFKC pasa de 64 bytes (U+FDFA son 18 caracteres), y con marcas que el
     * móvil no ordena: el núcleo no admite esa clave y se queda sin ordenar. El de un contacto que no se lee avisa igual, porque su
     * título se compara también en el NFC del núcleo antes de crecer.
     */
    @Test fun unNombreQueCreceDemasiadoAvisaSiElContactoNoSeLee() {
        val contacto = guardadoPorLa212(CRECE)
        val llega = tarjetaDe(8, CRECE)
        assertEquals(null, cardNameOrNull(compareKey(CRECE)))
        assertEquals(CardCheck.UnreadableNamesake(contacto, llega), checkIncomingCard(llega, listOf(contacto)))
        val corriente = tarjetaDe(8, "\uFDFA\uFDFA")
        assertEquals(CardCheck.UnreadableNamesake(contacto.copy(title = "\uFDFA\uFDFA"), corriente), checkIncomingCard(corriente, listOf(contacto.copy(title = "\uFDFA\uFDFA"))))
    }

    /** Límite con nombre (repaso de RZ2-1): con ese mismo nombre, el mío y el título de un contacto que se lee no avisan. */
    @Test fun unNombreQueCreceDemasiadoNoAvisaEnLosDemas() {
        val llega = tarjetaDe(8, CRECE)
        val yo = VaultEntry("yo", EntryType.IDENTITY, "Mi identidad", username = CRECE, identitySeed = Base64.getEncoder().encodeToString(ByteArray(32) { 6 }), createdAt = 1, updatedAt = 1)
        val renombrado = contactoQueSeLee("Luis", CRECE)
        // Una plataforma que ya conozca la marca la ordena ella, y avisa.
        val sinOrdenar = Normalizer.isNormalized(CRECE, Normalizer.Form.NFC)
        assertEquals(if (sinOrdenar) CardCheck.New(llega) else CardCheck.NameIsMine(yo, llega), checkIncomingCard(llega, listOf(yo)))
        assertEquals(if (sinOrdenar) CardCheck.New(llega) else CardCheck.KeysChanged(renombrado, llega), checkIncomingCard(llega, listOf(renombrado)))
        // Sin esas marcas, el largo no quita el aviso.
        val corriente = tarjetaDe(8, "\uFDFA\uFDFA")
        assertEquals(CardCheck.NameIsMine(yo.copy(username = corriente.name), corriente), checkIncomingCard(corriente, listOf(yo.copy(username = corriente.name))))
    }

    /** Los errores de `tarjetaNombre`, en su orden, con el tope antes de mirar nada. */
    @Test fun losErroresDelNombre() {
        fun codigo(b: ByteArray) = assertThrows(NucleoException::class.java) { NucleoPk.tarjetaNombre(b) }.codigo
        assertEquals(Codigo.DEMASIADO_LARGO, codigo(ByteArray(4097) { -1 }))
        assertEquals(Codigo.NOMBRE_NO_VALIDO, codigo(ByteArray(4096) { -1 }))
        assertEquals(Codigo.DEMASIADO_LARGO, codigo("\n${"a".repeat(64)}".toByteArray()))
        assertEquals(Codigo.NOMBRE_CARACTERES, codigo("a\nb".toByteArray()))
        assertArrayEquals("á".repeat(32).toByteArray(), NucleoPk.tarjetaNombre("a\u0301".repeat(32).toByteArray()))
    }

    /** I-3 de la revisión: con una tarjeta mala, por dentro o por la firma, las claves no se escriben. */
    @Test fun sinTarjetaBuenaNoHayClaves() {
        val (ed, kem) = ByteArray(32) to ByteArray(1216)
        val buena = aMano(kem())
        for (mala in listOf(buena.con(buena.size - 40 to buena[buena.size - 40] + 1), aMano(ByteArray(1216) { -1 }), aMano(kem(), "\n".toByteArray()), aMano(kem(), byteArrayOf(-1)), buena.copyOf(50))) {
            assertThrows(NucleoException::class.java) { NucleoPk.tarjetaLeer(mala, ed, kem) }
            assertArrayEquals(ByteArray(32), ed)
            assertArrayEquals(ByteArray(1216), kem)
        }
        NucleoPk.tarjetaLeer(buena, ed, kem)
        assertArrayEquals(kem(), kem)
        assertArrayEquals(IdentidadLa212(semilla).use { it.edPublic }, ed)
    }

    /** Los 7 puntos de orden pequeño de X25519 (RFC 7748, §6.1), con el bit alto, que no cuenta, a 0 y a 1. */
    @Test fun x25519DeOrdenPequeno() {
        val p = PuntoDeEd25519.enBytes(PuntoDeEd25519.P)
        fun entorno(d: Int) = p.copyOf().also { it[0] = (it[0] + d).toByte() }
        val puntos = listOf(
            ByteArray(32), ByteArray(32).also { it[0] = 1 }, entorno(-1), entorno(0), entorno(1),
            "e0eb7a7c3b41b8ae1656e3faf19fc46ada098deb9c32b1fd866205165f49b800".hexToByteArray(),
            "5f9c95bca3508c24b1d0b1559c83ef5b04445cc4581c8e86d8224eddd09f1157".hexToByteArray(),
        )
        for (u in puntos) for (alto in listOf(0, 0x80)) {
            val punto = u.copyOf().also { it[31] = (it[31].toInt() or alto).toByte() }
            assertTrue(punto.toHexString(), igual(punto.toHexString(), aMano(kem().also { punto.copyInto(it, 1184) })) is Desenlace.Mal)
        }
    }

    /**
     * R17-1: los 277 casos «clave» de `xwing-entradas-malas.txt`, sin fiarse de lo que dice. `bc` es si la v2.1.2 cifra para esa
     * clave; `rust`, si el núcleo la da por buena, en una tarjeta bien firmada. Los bytes que salen al cifrar, en `MensajeDiferencialTest.entradasMalas`.
     */
    @Test fun clavesDeDestinatario() {
        val lineas = requireNotNull(javaClass.getResource("/vectors/xwing-entradas-malas.txt")).readText().lines().filter { it.isNotBlank() && !it.startsWith("#") }
        val buena = lineas.first { it.startsWith("base clave ") }.substringAfterLast(' ').hexToByteArray()
        val casos = lineas.map { it.split(' ') }.filter { it[0] != "base" && it[1] == "clave" }
        var rechazadas = 0
        for ((nombre, _, _, cambio, bc, rust) in casos) {
            val clave = when {
                cambio == "=" -> buena
                cambio.startsWith("largo:") -> buena.copyOf(cambio.substringAfter(':').toInt())
                else -> buena.copyOf().also { cambio.substringAfter(':').hexToByteArray().copyInto(it, cambio.substringBefore(':').toInt()) }
            }
            val cifraLa212 = runCatching { hpkeLa212().run { setupBaseS(deserializePublicKey(clave), "x".toByteArray()) } }.isSuccess
            assertEquals("$nombre, bc", bc != "no", cifraLa212)
            // En una tarjeta, además, el mismo resultado y el mismo error que la v2.1.2.
            val vale = clave.size == 1216 && igual(nombre, aMano(clave)) is Desenlace.Bien
            assertEquals("$nombre, rust", rust != "no", vale)
            if (!vale) rechazadas++
        }
        assertEquals(277, casos.size)
        assertTrue("$rechazadas", rechazadas >= 14)
    }

    private operator fun List<String>.component6() = this[5]

    /**
     * R16-1: un contacto guardado cuya tarjeta leía la v2.1.2 y el núcleo no. Su clave es A = aB + T, con T de orden 8: la firma
     * cuadra si se multiplica por el cofactor, que es lo que hace Bouncy Castle, y con `verify_strict` solo si k anula T. Nadie
     * tiene una así sin fabricarla.
     */
    @Test fun tarjetaGuardadaQueDejaDeLeerse() = runTest {
        val a = BigInteger("123456789012345678901234567890")
        val clave = (PuntoDeEd25519.BASE * a + PuntoDeEd25519.DE_ORDEN_8).bytes()
        fun fabricada(nombre: String): Pair<ByteArray, BigInteger> {
            val cuerpo = byteArrayOf(0x53, 0x47, 2, 1, 1) + clave + kem() + nombre.length.toByte() + nombre.toByteArray()
            val r = BigInteger("987654321098765432109876543210")
            val rB = (PuntoDeEd25519.BASE * r).bytes()
            val k = PuntoDeEd25519.numero(MessageDigest.getInstance("SHA-512").digest(rB + clave + "seguridad-card-v1\u0000".toByteArray() + cuerpo)).mod(PuntoDeEd25519.L)
            val s = PuntoDeEd25519.enBytes((r + k * a).mod(PuntoDeEd25519.L))
            return cuerpo + rB + s to k
        }
        val hechas = generateSequence(0) { it + 1 }.map { "Eva $it" to fabricada("Eva $it") }
        // Control: si k es múltiplo de 8, T se anula, y los dos lados la leen. La ecuación y la firma están bien hechas.
        val (conControl, control) = hechas.first { (_, h) -> h.second.toInt() and 7 == 0 }
        assertEquals(conControl, leeLa212(control.first).name)
        assertEquals(conControl, parseCard(control.first).name)
        val (nombre, hecha) = hechas.first { (_, h) -> h.second.toInt() and 7 != 0 }
        val tarjeta = hecha.first
        assertEquals("la v2.1.2 la lee", nombre, leeLa212(tarjeta).name)

        fun contacto(n: String, semilla: Int) = ids.de(ByteArray(32) { semilla.toByte() }).cardBytes(n).let { newContactEntry(parseCard(it), it, now = 1_000, viaQr = true) }
        val enBase64 = Base64.getEncoder().encodeToString(tarjeta)
        val ilegible = VaultEntry("eva", EntryType.CONTACT, nombre, card = enBase64, createdAt = 1_000, updatedAt = 1_000)
        val nota = VaultEntry("nota", EntryType.NOTE, "Una nota", notes = "secreto", createdAt = 0, updatedAt = 0)
        val todas = listOf(contacto("Ana", 1), ilegible, contacto("Luis", 2), nota)
        val archivo = File(tmp.root, "vault.bin")
        fun almacen() = VaultStore(archivo, Dispatchers.Unconfined, Dispatchers.Unconfined, now = { 2_000 }, kdf = { KdfParams(1024, 1, 1) }, elapsed = { 2_000 })
        fun VaultStore.entradas() = (state.value as VaultState.Unlocked).entries.associateBy { it.title }
        almacen().run {
            load()
            create("maestra".toCharArray())
            for (e in todas) upsert(e)
            // Tocar otra entrada vuelve a guardar la bóveda entera.
            upsert(nota.copy(notes = "otro"))
            lock()
        }
        val despues = almacen().run { load(); unlock("maestra".toCharArray()); entradas() }
        assertEquals(todas.map { it.title }.toSet(), despues.keys)
        assertEquals("los mismos bytes", enBase64, despues.getValue(nombre).card)
        assertEquals("La firma de la tarjeta no es válida", assertThrows(CryptoFailure::class.java) { despues.getValue(nombre).contactCard() }.message)
        for (n in listOf("Ana", "Luis")) assertEquals(n, despues.getValue(n).contactCard().name)
        assertEquals("otro", despues.getValue("Una nota").notes)

        // Lo que dice la pantalla de ese contacto ante cualquier fallo de contactCard().
        val pantalla = generateSequence(File(".").absoluteFile) { it.parentFile }.map { File(it, "app/src/main/java/app/seguridad/ui/screens/ContactDetailScreen.kt") }.first { it.isFile }.readText().replace(Regex("\\s+"), " ")
        assertTrue("SavedFingerprint.Ready(cardFingerprint(entry.contactCard())) } catch (e: CancellationException) { throw e } catch (e: Exception) { SavedFingerprint.Unreadable }" in pantalla)
        assertTrue("SavedFingerprint.Unreadable -> Text( \"La tarjeta guardada de este contacto no se puede leer. Puedes borrarlo y volver a añadirlo con una tarjeta nueva que te dé esa persona.\"," in pantalla)
    }
}
