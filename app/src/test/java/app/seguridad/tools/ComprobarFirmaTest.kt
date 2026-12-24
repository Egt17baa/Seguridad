// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 3.0, task P.5 (B-1 and B-4 of its review): each check of scripts/publicar/comprobar-firma.py, on invented APKs and with an
 * apksigner and a zipalign that say what they are told, so it runs in every CI. The real ones, in ensayo-firma.sh.
 */
class ComprobarFirmaTest {
    @get:Rule val tmp = TemporaryFolder()

    private val repo: File = generateSequence(File(".").absoluteFile) { it.parentFile }
        .first { File(it, ".github/workflows/build-apk.yml").isFile }
    private val fingerprint = "ab".repeat(32)

    private fun le(size: Int, put: ByteBuffer.() -> Unit): ByteArray = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply(put).array()
    private fun sized(b: ByteArray) = le(4) { putInt(b.size) } + b
    private fun algorithm(b: ByteArray) = sized(le(4) { putInt(0x0103) } + sized(b))

    private val digests = algorithm(ByteArray(32) { 1 })
    private val certificates = sized(ByteArray(50) { 2 })
    private val signatures = algorithm(ByteArray(64) { 3 })

    /** The v2 block as apksigner writes it, with a hole for something more in each place. */
    private fun v2(
        digests: ByteArray = this.digests, certificates: ByteArray = this.certificates, attributes: ByteArray = byteArrayOf(), afterData: ByteArray = byteArrayOf(),
        signatures: ByteArray = this.signatures, afterSigner: ByteArray = byteArrayOf(), afterFields: ByteArray = byteArrayOf(), signers: Int = 1, last: ByteArray = byteArrayOf(),
    ): ByteArray {
        val data = sized(digests) + sized(certificates) + sized(attributes) + sized(last) + afterData
        val signer = sized(sized(data) + sized(signatures) + sized(ByteArray(40) { 4 }) + afterFields)
        return sized((1..signers).fold(byteArrayOf()) { all, _ -> all + signer }) + afterSigner
    }

    private fun zip(entries: List<Pair<String, ByteArray>>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            for ((n, d) in entries) {
                z.putNextEntry(ZipEntry(n).apply { method = ZipEntry.STORED; size = d.size.toLong(); crc = CRC32().apply { update(d) }.value; time = 315_532_800_000L })
                z.write(d)
                z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private val entries = listOf("AndroidManifest.xml" to "manifest".toByteArray(), "classes.dex" to "code".toByteArray())
    private val unsigned = zip(entries)
    private val v2Id = 0x7109871a
    private val paddingId = 0x42726577
    private val good = listOf(v2Id to v2(), paddingId to ByteArray(100))

    /** [apk] with [gap] and a signing zone of [pairs] before its central directory. */
    private fun signed(
        apk: ByteArray = unsigned, pairs: List<Pair<Int, ByteArray>> = good, gap: ByteArray? = null, firstSize: Long = 0, tail: ByteArray = byteArrayOf(),
    ): ByteArray {
        val end = ByteBuffer.wrap(apk).order(ByteOrder.LITTLE_ENDIAN)
        val directory = end.getInt(apk.size - 6)
        val body = pairs.fold(byteArrayOf()) { all, (id, v) -> all + le(12) { putLong(v.size + 4L); putInt(id) } + v } + tail
        val size = body.size + 24L
        val before = apk.copyOf(directory) + (gap ?: ByteArray((4096 - directory % 4096) % 4096))
        val zone = le(8) { putLong(size + firstSize) } + body + le(8) { putLong(size) } + "APK Sig Block 42".toByteArray()
        val rest = apk.copyOfRange(directory, apk.size)
        ByteBuffer.wrap(rest).order(ByteOrder.LITTLE_ENDIAN).putInt(rest.size - 6, before.size + zone.size)
        return before + zone + rest
    }

    private fun verified(v1: Boolean = false, v2: Boolean = true, v3: Boolean = false, signers: Int = 1, certificate: String = fingerprint) = """
        Verifies
        Verified using v1 scheme (JAR signing): $v1
        Verified using v2 scheme (APK Signature Scheme v2): $v2
        Verified using v3 scheme (APK Signature Scheme v3): $v3
        Verified using v3.1 scheme (APK Signature Scheme v3.1): false
        Verified using v4 scheme (APK Signature Scheme v4): false
        Number of signers: $signers
        Signer #1 certificate SHA-256 digest: $certificate
    """.trimIndent()

    private fun check(signed: ByteArray, unsigned: ByteArray = this.unsigned, says: String = verified(), code: Int = 0, aligned: Boolean = true): Pair<Int, String> {
        val version = Regex("(?m)^buildTools=(.+)$").find(File(repo, "sdk-versions.properties").readText())!!.groupValues[1]
        fun tool(name: String, body: String) = File(tmp.root, "sdk/build-tools/$version/$name").apply {
            parentFile!!.mkdirs()
            writeText("#!/usr/bin/env bash\n$body\n")
            assertTrue(setExecutable(true))
        }
        // From Android 8 on, whatever the APK's minSdk: from 28 on, apksigner says nothing of the v2 next to a v3.
        tool("apksigner", "[ \"\${*:1:5}\" = \"verify --verbose --print-certs --min-sdk-version 26\" ] && [ \$# = 6 ] || exit 9\ncat <<'X'\n$says\nX\nexit $code")
        tool("zipalign", "[ \"$*\" = \"-c -P 16 4 \$4 \$5\" ] || [ \"$*\" = \"-c -P 16 4 \$5\" ] || exit 9\nexit ${if (aligned) 0 else 1}")
        val a = File(tmp.root, "a.apk").apply { writeBytes(unsigned) }
        val b = File(tmp.root, "b.apk").apply { writeBytes(signed) }
        val log = File(tmp.root, "log.txt")
        val p = ProcessBuilder("python3", "-I", File(repo, "scripts/publicar/comprobar-firma.py").path, "--sin-firmar", a.path, "--firmado", b.path, "--huella", fingerprint)
            .redirectErrorStream(true).redirectOutput(log).apply { environment()["ANDROID_HOME"] = File(tmp.root, "sdk").path }.start()
        assertTrue("it does not end", p.waitFor(60, TimeUnit.SECONDS))
        return p.exitValue() to log.readText()
    }

    /** It says no, for [why] and for nothing else: another check does not cover for the one that is looked at. */
    private fun refused(why: String, result: Pair<Int, String>) {
        assertEquals("$why: ${result.second}", 1, result.first)
        assertTrue("$why: ${result.second}", why in result.second)
        assertEquals("$why: ${result.second}", 1, result.second.trim().lines().size)
    }

    @Test fun onlyTheUnsignedApkPlusOneSignaturePasses() {
        check(signed()).let { (code, text) -> assertEquals(text, 0, code) }
        check(signed(pairs = good.take(1))).let { (code, text) -> assertEquals(text, 0, code) }
    }

    @Test fun nothingUnsignedFitsInTheV2Block() {
        val more = ByteArray(8) { 9 }
        for ((what, block) in listOf(
            "after the signers" to v2(afterSigner = more), "after the fields of the signer" to v2(afterFields = more), "after the signed data" to v2(afterData = more),
            "an attribute" to v2(attributes = sized(more)), "the empty piece of apksigner, not empty" to v2(last = more), "two signers" to v2(signers = 2), "no signer" to v2(signers = 0), "two digests" to v2(digests = digests + digests),
            "two signatures" to v2(signatures = signatures + signatures), "no signature" to v2(signatures = byteArrayOf()), "two certificates" to v2(certificates = certificates + certificates),
            "after the digest" to v2(digests = sized(digests.copyOfRange(4, digests.size) + more)), "after the signature" to v2(signatures = sized(signatures.copyOfRange(4, signatures.size) + more)),
            "a signature of another algorithm" to v2(signatures = signatures.clone().also { it[4] = 4 }),
            "cut" to v2().let { it.copyOf(it.size - 1) }, "empty" to byteArrayOf(),
        )) {
            val (code, text) = check(signed(pairs = listOf(v2Id to block, paddingId to ByteArray(100))))
            assertEquals("$what: $text", 1, code)
            assertTrue("$what: $text", "el bloque v2 lleva algo más que una firma" in text)
        }
    }

    @Test fun nothingElseChangesOutsideTheSignature() {
        // The same entries, and another byte where no list of them looks: the date in a local header.
        refused("bytes distintos fuera de la zona de firma", check(signed(unsigned.clone().also { it[10] = (it[10] + 1).toByte() })))
        val hole = (4096 - ByteBuffer.wrap(unsigned).order(ByteOrder.LITTLE_ENDIAN).getInt(unsigned.size - 6) % 4096) % 4096
        refused("bytes distintos fuera de la zona de firma", check(signed(gap = ByteArray(hole).also { it[3] = 1 })))
        refused("bytes distintos fuera de la zona de firma", check(signed(gap = ByteArray(hole + 4096))))
        // RP5-4 of the repaso of P.5: what the directory and the end of the ZIP say, which no list of the entries has.
        val directory = ByteBuffer.wrap(unsigned).order(ByteOrder.LITTLE_ENDIAN).getInt(unsigned.size - 6)
        for ((what, at) in listOf("the internal attributes" to directory + 36, "the number of this disk" to unsigned.size - 18,
            // RO-2 of the review of P.8: each field of the end, not only the first.
            "the disk of the directory" to unsigned.size - 16, "the entries of this disk" to unsigned.size - 13, "all the entries" to unsigned.size - 11)) {
            val (code, text) = check(signed(unsigned.clone().also { it[at] = 1 }))
            assertEquals("$what: $text", 1 to "comprobar-firma: los dos APK tienen bytes distintos fuera de la zona de firma", code to text.trim())
        }
        fun both(why: String, apk: ByteArray) {
            val (code, text) = check(signed(apk))
            assertEquals(text, 1, code)
            assertTrue("$why: $text", why in text)
        }
        both("no tienen las mismas entradas", zip(entries + ("more.txt" to byteArrayOf(1))))
        both("no tienen las mismas entradas", zip(entries.reversed()))
        both("cambian estas entradas: classes.dex", zip(listOf(entries[0], "classes.dex" to "c0de".toByteArray())))
        val v1 = zip(entries + ("META-INF/CERT.RSA" to byteArrayOf(1)))
        refused("hay entradas de una firma v1", check(signed(v1), unsigned = v1))
    }

    @Test fun theSigningZoneIsWhole() {
        refused("la zona de firma no es solo v2 y el relleno", check(signed(pairs = listOf(good[0], good[0]))))
        refused("la zona de firma no es solo v2 y el relleno", check(signed(pairs = good + (0x504b4453 to ByteArray(4)))))
        refused("la zona de firma no es solo v2 y el relleno", check(signed(pairs = good.drop(1))))
        // v3 and v3.1 next to v2, even if apksigner only spoke of v2.
        for (v3 in listOf(0xf05368c0.toInt(), 0x1b93ad61)) for (pairs in listOf(listOf(good[0], v3 to v2(), good[1]), listOf(v3 to v2()) + good)) {
            refused("la zona de firma no es solo v2 y el relleno", check(signed(pairs = pairs)))
        }
        refused("el relleno de la zona de firma lleva datos", check(signed(pairs = listOf(good[0], paddingId to ByteArray(100).also { it[7] = 1 }))))
        refused("una zona de firma con dos tamaños", check(signed(firstSize = 8)))
        refused("una zona de firma que no cuadra", check(signed(tail = ByteArray(5))))
        val (code, text) = check(unsigned)
        assertEquals(text, 1, code)
        assertTrue(text, "no es solo v2 y el relleno: no hay" in text)
        // An APK that already came signed is not the one that build leaves.
        check(signed(), unsigned = signed()).let { (c, t) -> assertEquals(t, 1, c); assertTrue(t, "el APK sin firmar ya tiene una zona de firma" in t) }
        refused("no acaba como un ZIP sin comentario", check(signed() + 1))
        refused("no acaba como un ZIP sin comentario", check(signed().also { it[it.size - 2] = 1 }))
        for (size in listOf(0L, 100L)) refused("una zona de firma que no cuadra", check(signed(tail = le(12) { putLong(size); putInt(1) })))
    }

    @Test fun whatApksignerAndZipalignSayCounts() {
        refused("apksigner no da por buena la firma", check(signed(), code = 1))
        refused("solo con v2, y lo está con: v1, v2", check(signed(), says = verified(v1 = true)))
        refused("solo con v2, y lo está con: v2, v3", check(signed(), says = verified(v3 = true)))
        refused("solo con v2, y lo está con: v3", check(signed(), says = verified(v2 = false, v3 = true)))
        refused("solo con v2, y lo está con: ninguno", check(signed(), says = verified(v2 = false)))
        refused("no tiene un solo firmante", check(signed(), says = verified(signers = 2)))
        refused("no es la clave de subida", check(signed(), says = verified(certificate = "cd".repeat(32))))
        refused("no da una sola huella", check(signed(), says = verified() + "\nSigner #2 certificate SHA-256 digest: $fingerprint"))
        refused("no dice con qué esquemas", check(signed(), says = verified().lines().filter { "v2 scheme" !in it }.joinToString("\n")))
        refused("no está alineado a 16 KB", check(signed(), aligned = false))
    }
}
