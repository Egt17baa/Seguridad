// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo.formatos

import app.seguridad.oraculo.core.appJson
import app.seguridad.oraculo.crypto.Aead
import app.seguridad.oraculo.crypto.KdfParams
import app.seguridad.oraculo.crypto.Secret
import app.seguridad.oraculo.crypto.decryptStream
import app.seguridad.oraculo.crypto.decryptText
import app.seguridad.oraculo.crypto.encryptStream
import app.seguridad.oraculo.crypto.encryptText
import app.seguridad.oraculo.crypto.inspectText
import app.seguridad.oraculo.crypto.pk.Card
import app.seguridad.oraculo.crypto.pk.Identity
import app.seguridad.oraculo.crypto.pk.cardAndBytesFromAnyText
import app.seguridad.oraculo.crypto.pk.cardBytes
import app.seguridad.oraculo.crypto.pk.cardQr
import app.seguridad.oraculo.crypto.pk.cardText
import app.seguridad.oraculo.crypto.pk.decryptFileFor
import app.seguridad.oraculo.crypto.pk.decryptMessage
import app.seguridad.oraculo.crypto.pk.encryptFileFor
import app.seguridad.oraculo.crypto.pk.encryptMessage
import app.seguridad.oraculo.crypto.pk.fingerprint
import app.seguridad.oraculo.crypto.pk.isForbiddenNameCodePoint
import app.seguridad.oraculo.crypto.pk.parseCard
import app.seguridad.oraculo.crypto.pk.signFile
import app.seguridad.oraculo.crypto.pk.signText
import app.seguridad.oraculo.crypto.pk.verifyFileSignature
import app.seguridad.oraculo.crypto.pk.verifySignedText
import app.seguridad.oraculo.vault.AttachmentRef
import app.seguridad.oraculo.vault.AttachmentStore
import app.seguridad.oraculo.vault.BackupReader
import app.seguridad.oraculo.vault.EntryType
import app.seguridad.oraculo.vault.VaultCrypto
import app.seguridad.oraculo.vault.VaultData
import app.seguridad.oraculo.vault.checkCopyData
import app.seguridad.oraculo.vault.contactCard
import app.seguridad.oraculo.vault.identity
import app.seguridad.oraculo.vault.isBackup
import app.seguridad.oraculo.vault.mayBeVaultImport
import app.seguridad.oraculo.vault.openIdentity
import app.seguridad.oraculo.vault.writeBackup
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.security.SecureRandom

/** El oráculo: el código de la v2.1.2 (`app.seguridad.oraculo`). El mismo cuerpo que [Hoy]; solo cambian los `import`. */
object DeLa212 : Lado {
    private fun Secreto.de(): Secret = when (this) {
        is Secreto.Contrasena -> Secret.Password(texto.toCharArray())
        is Secreto.Clave -> Secret.RawKey(bytes.copyOf())
    }

    private fun Coste.de() = KdfParams(memoriaKiB, pasadas, carriles)
    private fun alg(id: Int) = Aead.of(id.toByte())
    private fun json(d: VaultData) = appJson.encodeToString(VaultData.serializer(), d)
    private fun datos(texto: String) = appJson.decodeFromString(VaultData.serializer(), texto)
    private fun dice(c: Card) = listOf(c.edPublic.toHexString(), c.kemPublic.toHexString(), c.name)

    override fun sg1Cifrar(claro: String, secreto: Secreto, alg: Int, coste: Coste, azar: SecureRandom) =
        encryptText(claro, secreto.de(), alg(alg), coste.de(), azar)

    override fun sg1Abrir(token: String, secreto: Secreto, montonKiB: Long) = decryptText(token, secreto.de(), montonKiB)
    override fun sg1Mirar(token: String) = inspectText(token)?.toString()

    override fun sgencCifrar(datos: InputStream, nombre: String, secreto: Secreto, alg: Int, coste: Coste, azar: SecureRandom): ByteArray =
        ByteArrayOutputStream().also { encryptStream(datos, it, nombre, secreto.de(), alg(alg), coste.de(), azar) }.toByteArray()

    override fun sgencAbrir(archivo: InputStream, salida: Salida, secreto: Secreto) = decryptStream(archivo, salida, secreto.de())

    override fun bovedaCrear(maestra: String, ahora: Long, coste: Coste, azar: SecureRandom, nombre: String): Abierta =
        VaultCrypto.create(maestra.toCharArray(), ahora, coste.de(), azar, nombre).let { (f, dek) -> Abierta(VaultCrypto.encodeFile(f), dek) }

    override fun bovedaClave(texto: String, maestra: String, montonKiB: Long): ByteArray =
        VaultCrypto.unlock(VaultCrypto.decodeFile(texto), maestra.toCharArray(), montonKiB)

    override fun bovedaLeer(texto: String, dek: ByteArray, copia: Boolean) = json(VaultCrypto.read(VaultCrypto.decodeFile(texto), dek, copia))

    override fun bovedaGuardar(texto: String, dek: ByteArray, datos: String, azar: SecureRandom) =
        VaultCrypto.encodeFile(VaultCrypto.write(VaultCrypto.decodeFile(texto), dek, datos(datos), azar))

    override fun bovedaTrasLaMaestra(texto: String, dek: ByteArray, maestra: String, ahora: Long, coste: Coste, azar: SecureRandom) =
        VaultCrypto.encodeFile(VaultCrypto.afterMasterUnlock(VaultCrypto.decodeFile(texto), dek, maestra.toCharArray(), ahora, coste.de(), azar))

    override fun bovedaCambiarMaestra(texto: String, dek: ByteArray, nueva: String, ahora: Long, coste: Coste, azar: SecureRandom): Abierta =
        VaultCrypto.changeMaster(VaultCrypto.decodeFile(texto), dek, nueva.toCharArray(), ahora, coste.de(), azar)
            .let { (f, d) -> Abierta(VaultCrypto.encodeFile(f), d) }

    override fun bovedaVersionQueAutentica(texto: String, dek: ByteArray) = VaultCrypto.authenticated(VaultCrypto.decodeFile(texto), dek)?.version
    override fun bovedaHuella(texto: String, ahora: Long, marca: Long) = VaultCrypto.biometricRefusal(VaultCrypto.decodeFile(texto), ahora, marca)?.name

    override fun copiaEscribir(boveda: String, adjuntos: Map<String, File>, sumas: Map<String, String>): ByteArray =
        ByteArrayOutputStream().also { writeBackup(it, boveda, adjuntos, sumas) }.toByteArray()

    override fun copiaLeer(copia: InputStream, carpeta: File): List<Any> = BackupReader().read(copia, carpeta).let { c ->
        listOf(c.version, resumen(c.vaultJson.toByteArray()), c.attachments.map { (id, f) -> "$id ${f.name} ${resumen(f.readBytes())}" })
    }

    override fun copiaDatos(texto: String, maestra: String, azar: SecureRandom): String {
        val file = VaultCrypto.decodeFile(texto)
        val leida = VaultCrypto.readAsImported(file, VaultCrypto.unlock(file, maestra.toCharArray()), copy = true, random = azar)
        checkCopyData(leida.imported)
        return json(leida.imported)
    }

    override fun copiaPorSuPrincipio(principio: ByteArray) = listOf(isBackup(principio), mayBeVaultImport(principio))

    override fun adjuntoCrear(carpeta: File, contenido: ByteArray, nombre: String, azar: SecureRandom) =
        appJson.encodeToString(AttachmentRef.serializer(), AttachmentStore(carpeta, azar).add(contenido, nombre))

    override fun adjuntoAbrir(carpeta: File, referencia: String) =
        AttachmentStore(carpeta).open(appJson.decodeFromString(AttachmentRef.serializer(), referencia))

    override fun publicas(semilla: ByteArray) = Identity(semilla).use {
        listOf(it.edPublic.toHexString(), it.kemPublic.toHexString(), fingerprint(it.edPublic, it.kemPublic))
    }

    override fun tarjetaEscribir(semilla: ByteArray, nombre: String) = Identity(semilla).use { it.cardBytes(nombre) }
    override fun tarjetaLeer(bytes: ByteArray) = dice(parseCard(bytes))
    override fun tarjetaDeTexto(texto: String) = cardAndBytesFromAnyText(texto).let { (c, b) -> dice(c) + b.toHexString() }
    override fun nombrePermitido(cp: Int) = !isForbiddenNameCodePoint(cp)
    override fun tarjetaTextos(bytes: ByteArray) = listOf(cardText(bytes), cardQr(bytes))

    override fun mensajeCifrar(texto: String, para: ByteArray, de: ByteArray?, azar: SecureRandom): String {
        val yo = de?.let { Identity(it) }
        return yo.use { encryptMessage(texto, parseCard(para), it, azar) }
    }

    override fun mensajeAbrir(token: String, yo: ByteArray) =
        Identity(yo).use { decryptMessage(token, it) }.let { listOf(it.text, it.senderEd?.toHexString()) }

    override fun archivoCifrar(datos: InputStream, nombre: String, para: ByteArray, de: ByteArray?, azar: SecureRandom): ByteArray {
        val yo = de?.let { Identity(it) }
        return ByteArrayOutputStream().also { out -> yo.use { encryptFileFor(datos, out, nombre, parseCard(para), it, azar) } }.toByteArray()
    }

    override fun archivoAbrir(archivo: InputStream, salida: Salida, yo: ByteArray) =
        Identity(yo).use { decryptFileFor(archivo, salida, it, rawName = true) }.let { listOf(it.name, it.senderEd?.toHexString()) }

    override fun textoFirmar(texto: String, yo: ByteArray) = Identity(yo).use { signText(texto, it) }
    override fun textoVerificar(bloque: String) = verifySignedText(bloque).let { listOf(it.text, it.signerEd.toHexString()) }
    override fun archivoFirmar(datos: InputStream, yo: ByteArray) = Identity(yo).use { signFile(datos, it) }
    override fun archivoVerificar(datos: InputStream, firma: ByteArray) = verifyFileSignature(datos, firma).toHexString()

    override fun identidadYContactos(datos: String): List<Any?> {
        val entradas = datos(datos).entries
        val yo = entradas.identity()?.let { e -> e.id to desenlace { e.openIdentity().use { it.edPublic.toHexString() to it.kemPublic.toHexString() } } }
        return listOf(yo) + entradas.filter { it.type == EntryType.CONTACT }.map { e -> e.id to desenlace { dice(e.contactCard()) } }
    }
}
