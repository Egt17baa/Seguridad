// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo.formatos

import app.seguridad.core.appJson
import app.seguridad.crypto.Aead
import app.seguridad.crypto.KdfParams
import app.seguridad.crypto.Secret
import app.seguridad.crypto.decryptStream
import app.seguridad.crypto.decryptText
import app.seguridad.crypto.encryptStream
import app.seguridad.crypto.encryptText
import app.seguridad.crypto.inspectText
import app.seguridad.crypto.pk.Card
import app.seguridad.crypto.pk.Identity
import app.seguridad.crypto.pk.cardAndBytesFromAnyText
import app.seguridad.crypto.pk.cardBytes
import app.seguridad.crypto.pk.cardQr
import app.seguridad.crypto.pk.cardText
import app.seguridad.crypto.pk.decryptFileFor
import app.seguridad.crypto.pk.decryptMessage
import app.seguridad.crypto.pk.encryptFileFor
import app.seguridad.crypto.pk.encryptMessage
import app.seguridad.crypto.pk.fingerprint
import app.seguridad.crypto.pk.isForbiddenNameCodePoint
import app.seguridad.crypto.pk.parseCard
import app.seguridad.crypto.pk.signFile
import app.seguridad.crypto.pk.signText
import app.seguridad.crypto.pk.verifyFileSignature
import app.seguridad.crypto.pk.verifySignedText
import app.seguridad.vault.AttachmentRef
import app.seguridad.vault.AttachmentStore
import app.seguridad.vault.BackupReader
import app.seguridad.vault.EntryType
import app.seguridad.vault.VaultCrypto
import app.seguridad.vault.VaultData
import app.seguridad.vault.checkCopyData
import app.seguridad.vault.contactCard
import app.seguridad.vault.identity
import app.seguridad.vault.isBackup
import app.seguridad.vault.mayBeVaultImport
import app.seguridad.vault.openIdentity
import app.seguridad.vault.writeBackup
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.security.SecureRandom

/** El código de hoy (`app/src/main`), sobre el núcleo de Rust hasta donde ha llegado. */
object Hoy : Lado {
    private fun <T> Secreto.presta(f: (Secret) -> T): T = when (this) {
        is Secreto.Contrasena -> prestada(texto) { f(Secret.Password(it)) }
        is Secreto.Clave -> prestados(bytes) { f(Secret.RawKey(it)) }
    }

    private fun Coste.de() = KdfParams(memoriaKiB, pasadas, carriles)
    private fun alg(id: Int) = Aead.of(id.toByte())
    private fun json(d: VaultData) = appJson.encodeToString(VaultData.serializer(), d)
    private fun datos(texto: String) = appJson.decodeFromString(VaultData.serializer(), texto)
    private fun <T> conIdentidad(semilla: ByteArray, f: (Identity) -> T): T = prestados(semilla) { s -> Identity(s).use(f) }
    private fun dice(c: Card) = listOf(c.edPublic.toHexString(), c.kemPublic.toHexString(), c.name)

    override fun sg1Cifrar(claro: String, secreto: Secreto, alg: Int, coste: Coste, azar: SecureRandom) =
        secreto.presta { encryptText(claro, it, alg(alg), coste.de(), azar) }

    override fun sg1Abrir(token: String, secreto: Secreto, montonKiB: Long) = secreto.presta { decryptText(token, it, montonKiB) }
    override fun sg1Mirar(token: String) = inspectText(token)?.toString()

    override fun sgencCifrar(datos: InputStream, nombre: String, secreto: Secreto, alg: Int, coste: Coste, azar: SecureRandom, salida: Salida): ByteArray {
        secreto.presta { encryptStream(datos, salida, nombre, it, alg(alg), coste.de(), azar) }
        return salida.toByteArray()
    }

    override fun sgencAbrir(archivo: InputStream, salida: Salida, secreto: Secreto) = secreto.presta { decryptStream(archivo, salida, it) }

    override fun bovedaCrear(maestra: String, ahora: Long, coste: Coste, azar: SecureRandom, nombre: String): Abierta =
        prestada(maestra) { VaultCrypto.create(it, ahora, coste.de(), azar, nombre) }.let { (f, dek) -> Abierta(VaultCrypto.encodeFile(f), dek) }

    override fun bovedaClave(texto: String, maestra: String, montonKiB: Long): ByteArray =
        prestada(maestra) { VaultCrypto.unlock(VaultCrypto.decodeFile(texto), it, montonKiB) }

    override fun bovedaLeer(texto: String, dek: ByteArray, copia: Boolean) = json(prestados(dek) { VaultCrypto.read(VaultCrypto.decodeFile(texto), it, copia) })

    override fun bovedaGuardar(texto: String, dek: ByteArray, datos: String, azar: SecureRandom) =
        VaultCrypto.encodeFile(prestados(dek) { VaultCrypto.write(VaultCrypto.decodeFile(texto), it, datos(datos), azar) })

    override fun bovedaTrasLaMaestra(texto: String, dek: ByteArray, maestra: String, ahora: Long, coste: Coste, azar: SecureRandom) =
        VaultCrypto.encodeFile(prestados(dek) { d -> prestada(maestra) { VaultCrypto.afterMasterUnlock(VaultCrypto.decodeFile(texto), d, it, ahora, coste.de(), azar) } })

    override fun bovedaCambiarMaestra(texto: String, dek: ByteArray, nueva: String, ahora: Long, coste: Coste, azar: SecureRandom): Abierta =
        prestados(dek) { d -> prestada(nueva) { VaultCrypto.changeMaster(VaultCrypto.decodeFile(texto), d, it, ahora, coste.de(), azar) } }
            .let { (f, d) -> Abierta(VaultCrypto.encodeFile(f), d) }

    override fun bovedaVersionQueAutentica(texto: String, dek: ByteArray) = prestados(dek) { VaultCrypto.authenticated(VaultCrypto.decodeFile(texto), it)?.version }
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

    override fun publicas(semilla: ByteArray) = conIdentidad(semilla) {
        listOf(it.edPublic.toHexString(), it.kemPublic.toHexString(), fingerprint(it.edPublic, it.kemPublic))
    }

    override fun tarjetaEscribir(semilla: ByteArray, nombre: String) = conIdentidad(semilla) { it.cardBytes(nombre) }
    override fun tarjetaLeer(bytes: ByteArray) = dice(parseCard(bytes))
    override fun tarjetaDeTexto(texto: String) = cardAndBytesFromAnyText(texto).let { (c, b) -> dice(c) + b.toHexString() }
    override fun nombrePermitido(cp: Int) = !isForbiddenNameCodePoint(cp)
    override fun tarjetaTextos(bytes: ByteArray) = listOf(cardText(bytes), cardQr(bytes))

    override fun mensajeCifrar(texto: String, para: ByteArray, de: ByteArray?, azar: SecureRandom): String {
        val tarjeta = parseCard(para)
        return if (de == null) encryptMessage(texto, tarjeta, null, azar) else conIdentidad(de) { encryptMessage(texto, tarjeta, it, azar) }
    }

    override fun mensajeAbrir(token: String, yo: ByteArray) =
        conIdentidad(yo) { decryptMessage(token, it) }.let { listOf(it.text, it.senderEd?.toHexString()) }

    override fun archivoCifrar(datos: InputStream, nombre: String, para: ByteArray, de: ByteArray?, azar: SecureRandom, salida: Salida): ByteArray {
        val tarjeta = parseCard(para)
        if (de == null) encryptFileFor(datos, salida, nombre, tarjeta, null, azar) else conIdentidad(de) { encryptFileFor(datos, salida, nombre, tarjeta, it, azar) }
        return salida.toByteArray()
    }

    override fun archivoAbrir(archivo: InputStream, salida: Salida, yo: ByteArray) =
        conIdentidad(yo) { decryptFileFor(archivo, salida, it, rawName = true) }.let { listOf(it.name, it.senderEd?.toHexString()) }

    override fun textoFirmar(texto: String, yo: ByteArray) = conIdentidad(yo) { signText(texto, it) }
    override fun textoVerificar(bloque: String) = verifySignedText(bloque).let { listOf(it.text, it.signerEd.toHexString()) }
    override fun archivoFirmar(datos: InputStream, yo: ByteArray) = conIdentidad(yo) { signFile(datos, it) }
    override fun archivoVerificar(datos: InputStream, firma: ByteArray) = verifyFileSignature(datos, firma).toHexString()

    override fun identidadYContactos(datos: String): List<Any?> {
        val entradas = datos(datos).entries
        val yo = entradas.identity()?.let { e -> e.id to desenlace { e.openIdentity().use { it.edPublic.toHexString() to it.kemPublic.toHexString() } } }
        return listOf(yo) + entradas.filter { it.type == EntryType.CONTACT }.map { e -> e.id to desenlace { dice(e.contactCard()) } }
    }
}
