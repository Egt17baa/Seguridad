// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class KeyPlacementTest {
    @Test
    fun theUnwrappedKeyIsWipedWhateverOnKeyThrows() {
        // MN (T9 of §2.5): onKey owns the key once it returns; if it throws, nobody holds this copy.
        val kept = ByteArray(32) { 7 }
        var got: ByteArray? = null
        var failed = 0
        handOverKey(kept, onKey = { got = it }, onFailed = { failed++ })
        assertTrue(got === kept)
        assertTrue("Handed over: left as it is", kept.all { it == 7.toByte() })
        assertEquals(0, failed)

        val thrown = ByteArray(32) { 7 }
        handOverKey(thrown, onKey = { throw IllegalStateException("x") }, onFailed = { failed++ })
        assertTrue(thrown.all { it == 0.toByte() })
        assertEquals(1, failed)

        val error = ByteArray(32) { 7 }
        try {
            handOverKey(error, onKey = { throw OutOfMemoryError("x") }, onFailed = { failed++ })
            fail("An Error goes on")
        } catch (e: OutOfMemoryError) {
            // Expected.
        }
        assertTrue("Wiped before the Error goes on", error.all { it == 0.toByte() })
        assertEquals(1, failed)
    }

    @Test
    fun strongBoxOnlyWhenPresentAndNewEnoughAndNotFailed() {
        for (has in listOf(false, true)) for (sdk in listOf(27, 28)) for (failed in listOf(false, true)) {
            val expected = if (has && sdk >= 28 && !failed) KeyLevel.STRONGBOX else KeyLevel.TEE
            assertEquals("has=$has sdk=$sdk failed=$failed", expected, firstAttempt(has, sdk, failed))
        }
        // Newer versions keep trying StrongBox; older ones never do, whatever the phone says.
        assertEquals(KeyLevel.STRONGBOX, firstAttempt(hasStrongBox = true, sdk = 37, strongBoxFailedBefore = false))
        assertEquals(KeyLevel.TEE, firstAttempt(hasStrongBox = true, sdk = 26, strongBoxFailedBefore = false))
    }

    @Test
    fun hintOnlyOnceAndOnlyForTeeWithStrongBox() {
        assertTrue(shouldOfferStrongBoxHint(hasStrongBox = true, current = KeyLevel.TEE, strongBoxFailedBefore = false, hintShown = false))
        // Already shown once.
        assertFalse(shouldOfferStrongBoxHint(hasStrongBox = true, current = KeyLevel.TEE, strongBoxFailedBefore = false, hintShown = true))
        // StrongBox failed on this phone: re-enabling would land in the TEE again.
        assertFalse(shouldOfferStrongBoxHint(hasStrongBox = true, current = KeyLevel.TEE, strongBoxFailedBefore = true, hintShown = false))
        // No StrongBox on this phone.
        assertFalse(shouldOfferStrongBoxHint(hasStrongBox = false, current = KeyLevel.TEE, strongBoxFailedBefore = false, hintShown = false))
        // Already in StrongBox, or nothing known about the key (no key, unreadable KeyInfo).
        for (level in listOf(KeyLevel.STRONGBOX, KeyLevel.SOFTWARE, KeyLevel.UNKNOWN)) {
            assertFalse("$level", shouldOfferStrongBoxHint(hasStrongBox = true, current = level, strongBoxFailedBefore = false, hintShown = false))
        }
    }

    @Test
    fun doFinalFailureFallsBackOnce() {
        assertEquals(KeyLevel.TEE, nextAfterFailure(KeyLevel.STRONGBOX, cancelled = false))
        assertNull(nextAfterFailure(KeyLevel.TEE, cancelled = false))
        assertNull(nextAfterFailure(KeyLevel.STRONGBOX, cancelled = true))
        assertNull(nextAfterFailure(KeyLevel.TEE, cancelled = true))
        // Never attempted, so nothing to fall back from.
        assertNull(nextAfterFailure(KeyLevel.SOFTWARE, cancelled = false))
        assertNull(nextAfterFailure(KeyLevel.UNKNOWN, cancelled = false))
        // The fallback chain ends after one step: StrongBox, then the TEE, then stop.
        assertNull(nextAfterFailure(nextAfterFailure(KeyLevel.STRONGBOX, cancelled = false)!!, cancelled = false))
    }

    @Test
    fun strongBoxIsMarkedFailedOnlyOnEvidence() {
        for (kind in StrongBoxFailure.entries) for (retry in RetryOutcome.entries) {
            val expected = when (kind) {
                // The Keystore refused the StrongBox key or its cipher: evidence at once, whatever follows.
                StrongBoxFailure.KEY_SETUP -> true
                // A prompt error, no CryptoObject or a doFinal failure: StrongBox is to blame only if the TEE then works.
                StrongBoxFailure.AUTH_OR_FINAL -> retry == RetryOutcome.STORED
            }
            assertEquals("$kind $retry", expected, shouldMarkStrongBoxFailed(kind, retry))
        }
        // Home or an app switch during the first prompt, then the TEE retry stopped by the guard: nothing is recorded.
        assertFalse(shouldMarkStrongBoxFailed(StrongBoxFailure.AUTH_OR_FINAL, RetryOutcome.PENDING))
        assertFalse(shouldMarkStrongBoxFailed(StrongBoxFailure.AUTH_OR_FINAL, RetryOutcome.FAILED))
    }

    @Test
    fun promptErrorsAreClassifiedByBiometricPromptCode() {
        // Values of androidx.biometric.BiometricPrompt.ERROR_* (1.1.0, the platform's BiometricConstants).
        val cancel = setOf(10, 13) // USER_CANCELED, NEGATIVE_BUTTON
        val hardware = setOf(1, 2, 8) // HW_UNAVAILABLE, UNABLE_TO_PROCESS, VENDOR
        // TIMEOUT, NO_SPACE, CANCELED, LOCKOUT, LOCKOUT_PERMANENT, NO_BIOMETRICS, HW_NOT_PRESENT, NO_DEVICE_CREDENTIAL,
        // SECURITY_UPDATE_REQUIRED, and anything unknown: the user or the environment, not the key's hardware.
        for (code in -1..20) {
            val expected = when (code) {
                in cancel -> PromptErrorKind.CANCEL
                in hardware -> PromptErrorKind.HARDWARE
                else -> PromptErrorKind.OTHER
            }
            assertEquals("code $code", expected, promptErrorKind(code))
        }
        assertEquals(PromptErrorKind.OTHER, promptErrorKind(PROMPT_ERROR_CANCELED))
        assertEquals(PromptErrorKind.OTHER, promptErrorKind(PROMPT_ERROR_LOCKOUT))
        assertEquals(PromptErrorKind.CANCEL, promptErrorKind(PROMPT_ERROR_NEGATIVE_BUTTON))
    }

    @Test
    fun unlockBlamesStrongBoxOnlyWhereTheKeyIsUsed() {
        // The key is used at Cipher.init and doFinal; a missing CryptoObject means the key's operation was lost.
        assertTrue(unlockBlamesStrongBox(UnlockFailure.INIT))
        assertTrue(unlockBlamesStrongBox(UnlockFailure.NO_CRYPTO_OBJECT))
        assertTrue(unlockBlamesStrongBox(UnlockFailure.DO_FINAL))
        // Any prompt error, the sensor's HW_UNAVAILABLE, UNABLE_TO_PROCESS and VENDOR included: the 1.2.2 message, nothing
        // recorded, the fingerprint stays on.
        assertFalse(unlockBlamesStrongBox(UnlockFailure.PROMPT_ERROR))
        assertEquals(PromptErrorKind.HARDWARE, promptErrorKind(PROMPT_ERROR_VENDOR))
    }

    @Test
    fun beforeApi31SecureHardwareIsStrongBoxOnlyIfCreatedThere() {
        // KeyInfo before Android 12 only says «inside secure hardware»: StrongBox comes from how the key was created.
        assertEquals(KeyLevel.STRONGBOX, legacyKeyLevel(insideSecureHardware = true, createdInStrongBox = true))
        assertEquals(KeyLevel.TEE, legacyKeyLevel(insideSecureHardware = true, createdInStrongBox = false))
        // Out of secure hardware is software, whatever was asked for.
        assertEquals(KeyLevel.SOFTWARE, legacyKeyLevel(insideSecureHardware = false, createdInStrongBox = true))
        assertEquals(KeyLevel.SOFTWARE, legacyKeyLevel(insideSecureHardware = false, createdInStrongBox = false))
    }

    @Test
    fun labels() {
        assertEquals("Chip de seguridad (StrongBox)", keyLevelLabel(KeyLevel.STRONGBOX))
        assertEquals("Zona aislada del procesador (TEE)", keyLevelLabel(KeyLevel.TEE))
        assertEquals("Software: el móvil no protege esta clave con hardware", keyLevelLabel(KeyLevel.SOFTWARE))
        assertEquals(KEY_LOCATION_UNKNOWN, keyLevelLabel(KeyLevel.UNKNOWN))
        // Every label is checked by ToolTextsTest (annex wording, forbidden words).
        for (level in KeyLevel.entries) assertTrue("$level", keyLevelLabel(level) in ALL_TOOL_TEXTS)
    }

    @Test
    fun theInterruptedNoticeOnlyWhenARecreationLeftNothingStored() {
        // M-4 (1.4.0, review I1): doFinal and the prefs write run on the queue's thread and may still finish after the
        // activity was re-created. The notice says «nothing was stored», so it is decided once the operation ended.
        assertTrue("re-created, nothing stored: tap again", shouldSayEnableInterrupted(recreated = true, stored = false))
        assertFalse("re-created after the key was stored: the fingerprint is on", shouldSayEnableInterrupted(recreated = true, stored = true))
        assertFalse("not re-created (activity closed, or ended normally)", shouldSayEnableInterrupted(recreated = false, stored = false))
        assertFalse(shouldSayEnableInterrupted(recreated = false, stored = true))
    }
}
