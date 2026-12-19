// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.imports

import app.seguridad.crypto.KEY_BYTES
import app.seguridad.crypto.NONCE_BYTES
import app.seguridad.crypto.TAG_BYTES
import org.bouncycastle.crypto.engines.AESEngine
import org.bouncycastle.crypto.modes.GCMBlockCipher
import org.bouncycastle.crypto.params.AEADParameters
import org.bouncycastle.crypto.params.KeyParameter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/**
 * CRY-A03 for the one Bouncy Castle GCM left in the APK until part 5: the private `blockGcm` of `imports/ImportKdf.kt`
 * («Importar de otra app», AES-256-GCM). 3.0, task 1.8 moved it there from `crypto/Crypto.kt`, whose `aead` is the
 * core's; the two facts of bcprov it relies on, pinned in CryptoTest until then, are pinned here. That its output
 * buffer is wiped after a bad tag is in AegisCryptoTest and the other readers' tests (their [Secrets] counts).
 */
class ImportGcmTest {
    @Test fun `bouncy castle KeyParameter keeps its own copy of the key and getKey returns that same array`() {
        val key = ByteArray(KEY_BYTES) { (it + 1).toByte() }
        val kp = KeyParameter(key)
        assertNotSame("the copy must not be the caller's array, or wiping it would wipe the caller's key", key, kp.key)
        assertSame("getKey() must not hand out a clone each time, or wiping it would wipe nothing", kp.key, kp.key)
        assertArrayEquals(key, kp.key)
        kp.key.fill(0)
        assertTrue("KeyParameter.key is wiped", kp.key.all { it == 0.toByte() })
        assertArrayEquals(ByteArray(KEY_BYTES) { (it + 1).toByte() }, key)
    }

    @Test fun `GCMBlockCipher keeps the same array as the KeyParameter as its last key`() {
        val kp = KeyParameter(ByteArray(KEY_BYTES) { (it + 1).toByte() })
        val gcm = GCMBlockCipher.newInstance(AESEngine.newInstance())
        gcm.init(true, AEADParameters(kp, TAG_BYTES * 8, ByteArray(NONCE_BYTES), ByteArray(0)))
        val lastKey = try {
            GCMBlockCipher::class.java.getDeclaredField("lastKey").apply { isAccessible = true }.get(gcm) as ByteArray
        } catch (e: NoSuchFieldException) {
            fail("bcprov no longer has GCMBlockCipher.lastKey: check again that wiping KeyParameter.key still reaches every copy GCM keeps")
            return
        }
        assertSame("lastKey must be the array of the KeyParameter, so that one fill(0) wipes both", kp.key, lastKey)
    }

    /** The private `blockGcm` wipes its KeyParameter always, its buffer on a failure, and is the readers' only GCM. */
    @Test fun `the imports' GCM wipes its key copy and its buffer`() {
        val dir = generateSequence(File(".").absoluteFile) { it.parentFile }.first { File(it, "nucleo/Cargo.toml").isFile }
        val code = File(dir, "app/src/main/java/app/seguridad/imports/ImportKdf.kt").readText()
        val gcm = code.substringAfter("private fun blockGcm(").substringBefore("\n}\n")
        assertTrue("one KeyParameter, wiped in finally", "val kp = KeyParameter(key)" in gcm && "} finally {\n        kp.key.fill(0)" in gcm)
        val run = code.substringAfter("private fun runAead(").substringBefore("\n}\n")
        assertTrue("the buffer is wiped on any failure", "if (!done) out.fill(0)" in run)
        assertTrue("the only caller allocates through Secrets", "blockGcm(AESEngine.newInstance(), false, key, nonce, ByteArray(0), sealed) { s.bytes(it) }" in code)
        assertEquals("one GCMBlockCipher in the imports", 1, Regex("""GCMBlockCipher\.newInstance\(""").findAll(code).count())
        val readers = File(dir, "app/src/main/java/app/seguridad/imports").listFiles()!!.filter { it.name != "ImportKdf.kt" }
        for (f in readers) assertTrue("${f.name} builds no GCM of its own", "GCMBlockCipher" !in f.readText())
    }
}
