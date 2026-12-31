// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.imports

import app.seguridad.crypto.TotpSecret
import app.seguridad.vault.EntryType
import app.seguridad.vault.VaultData
import app.seguridad.vault.VaultEntry
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.4.0, Task 9: what the «Importar de otra app» screen holds ([ImportSession], the ViewModel's pure state). Lock and back
 * drop the read data and the password; a late result is dropped; an encrypted file gets one password attempt (R13); the
 * default choice is «Saltar»; overrides go by [ImportedItem.index]; «Quitar el archivo exportado» once, only after an
 * import.
 */
class ImportStateTest {
    private val uri = Any()

    private fun login(index: Int, title: String, user: String = "", folders: List<String> = emptyList()) =
        ImportedItem(index, importedEntry(EntryType.LOGIN, title, username = user, password = "clave-$index"), folders)

    private fun note(index: Int, title: String) = ImportedItem(index, importedEntry(EntryType.NOTE, title, notes = "texto $index"), emptyList())

    private fun totp(index: Int, secret: String) =
        ImportedItem(index, importedEntry(EntryType.TOTP, "Código $index", totp = TotpSecret(secret, issuer = "Emisor")), emptyList())

    private fun saved(id: String, title: String, user: String = "", tags: List<String> = emptyList()) =
        VaultEntry(id, EntryType.LOGIN, title, username = user, password = "p", createdAt = 1, updatedAt = 1, tags = tags)

    private val existing = listOf(saved("a", "Banco", "ana", tags = listOf("casa")), saved("b", "Correo", "ana"))

    /** Items 0 and 3 are new; 5 and 2 match the vault (so their positions in plan.duplicates are not their indexes). */
    private val read = ImportRead(
        ImportFormat.BITWARDEN,
        listOf(
            login(0, "Tienda", folders = listOf("Compras")),
            login(5, "Correo", "ana", folders = listOf("Trabajo")),
            login(2, "Banco", "ana", folders = listOf("Casa", "Dinero")),
            note(3, "Wifi"),
            totp(4, "JBSWY3DPEHPK3PXP"),
        ),
        listOf(Skipped(1, "Llave", SkipReason.PASSKEY)),
        becameNotes = 1,
    )

    private fun plan() = planMerge(read, existing, revision = 9)

    private fun est(over: Long) = PreviewEstimate(over, emptySet(), 0)

    /** A session at an encrypted file (Task 10 reads them: ruling R13a ended). */
    private fun withPasswords() = ImportSession()

    /** A session at the preview of [read], with its run. */
    private fun atPreview(): Pair<ImportSession, Long> {
        val s = ImportSession()
        val run = s.begin(uri)
        val bytes = byteArrayOf(1, 2, 3)
        assertTrue(s.hold(run, bytes))
        assertSame(read, s.onRead(run, ReadResult.Ok(read)))
        s.onPlan(run, plan(), existing)
        assertEquals(ImportStep.Preview, s.step)
        return s to run
    }

    @Test fun startsAtThePickStepHoldingNothing() {
        val s = ImportSession()
        assertEquals(ImportStep.Pick, s.step)
        assertNull(s.plan)
        assertNull(s.error)
        assertFalse(s.busy)
    }

    @Test fun aNewPickReadsAndDropsWhatWasShownBefore() {
        val (s, _) = atPreview()
        val run = s.begin(uri)
        assertEquals(ImportStep.Reading, s.step)
        assertTrue(s.busy)
        assertNull(s.plan)
    }

    @Test fun needsPasswordGoesToThePasswordStepAndKeepsTheBytesForTheRetry() {
        val s = withPasswords()
        val run = s.begin(uri)
        val bytes = byteArrayOf(7, 7, 7)
        assertTrue(s.hold(run, bytes))
        assertNull(s.onRead(run, ReadResult.NeedsPassword(ImportFormat.AEGIS)))
        assertEquals(ImportStep.Password(ImportFormat.AEGIS), s.step)
        assertSame(bytes, s.bytesFor(run))
        assertArrayEquals(byteArrayOf(7, 7, 7), bytes)
    }

    @Test fun aWrongPasswordSaysSoAndLetsTheUserTryAgain() {
        val s = withPasswords()
        val run = s.begin(uri)
        val bytes = byteArrayOf(7, 7, 7)
        s.hold(run, bytes)
        s.onRead(run, ReadResult.NeedsPassword(ImportFormat.BITWARDEN))
        s.password = "contraseña"
        val (taken, pw) = s.takePassword()!!
        assertEquals(run, taken)
        assertEquals("contraseña", String(pw))
        assertEquals("", s.password) // The field empties at once; the caller zeroes the CharArray.
        assertEquals(ImportStep.Reading, s.step)
        // One wrong attempt: its text, back at the password step with the bytes kept for the next one.
        assertNull(s.onRead(run, ReadResult.Failed(IMPORT_WRONG_PASSWORD)))
        assertEquals(ImportStep.Password(ImportFormat.BITWARDEN), s.step)
        assertEquals(IMPORT_WRONG_PASSWORD, s.error)
        assertSame(bytes, s.bytesFor(run))
        assertArrayEquals(byteArrayOf(7, 7, 7), bytes)
        // Nothing is tried again on its own: only when the user types and taps «Abrir».
        assertNull(s.takePassword())
        s.password = "la buena"
        val (again, pw2) = s.takePassword()!!
        assertEquals(run, again)
        assertEquals("la buena", String(pw2))
        assertNull(s.error)
        assertSame(read, s.onRead(run, ReadResult.Ok(read)))
        assertArrayEquals(byteArrayOf(0, 0, 0), bytes)
        assertNull(s.bytesFor(run))
    }

    @Test fun aPasswordAttemptThatStillNeedsAPasswordNeverLoops() {
        val s = withPasswords()
        val run = s.begin(uri)
        val bytes = byteArrayOf(7, 7, 7)
        s.hold(run, bytes)
        s.onRead(run, ReadResult.NeedsPassword(ImportFormat.AEGIS))
        s.password = "x"
        s.takePassword()!!
        // A reader that asks again after being given a password is broken: said once, the file dropped.
        assertNull(s.onRead(run, ReadResult.NeedsPassword(ImportFormat.AEGIS)))
        assertEquals(ImportStep.Pick, s.step)
        assertEquals(IMPORT_BROKEN, s.error)
        assertArrayEquals(byteArrayOf(0, 0, 0), bytes)
        assertNull(s.takePassword())
    }

    @Test fun anyOtherFailureOfAnAttemptDropsTheFile() {
        for (message in listOf(IMPORT_KDF_TOO_BIG, IMPORT_BROKEN, IMPORT_ENCRYPTED_TOO_BIG)) {
            val s = withPasswords()
            val run = s.begin(uri)
            val bytes = byteArrayOf(4, 4)
            s.hold(run, bytes)
            s.onRead(run, ReadResult.NeedsPassword(ImportFormat.TWOFAS))
            s.password = "x"
            s.takePassword()!!
            assertNull(s.onRead(run, ReadResult.Failed(message)))
            assertEquals(ImportStep.Pick, s.step)
            assertEquals(message, s.error)
            assertArrayEquals(byteArrayOf(0, 0), bytes)
        }
    }

    @Test fun aWrongPasswordWithoutAnAttemptIsAFailureLikeAnyOther() {
        // Only an attempt goes back to the password step: the same text from a read without a password drops the file.
        val s = withPasswords()
        val run = s.begin(uri)
        s.hold(run, byteArrayOf(1))
        s.onRead(run, ReadResult.Failed(IMPORT_WRONG_PASSWORD))
        assertEquals(ImportStep.Pick, s.step)
    }

    @Test fun cancelWhileThePasswordIsCheckedDropsTheLateResult() {
        val s = withPasswords()
        val run = s.begin(uri)
        val bytes = byteArrayOf(3, 3)
        s.hold(run, bytes)
        s.onRead(run, ReadResult.NeedsPassword(ImportFormat.AEGIS))
        s.password = "x"
        s.takePassword()!!
        s.cancel()
        assertEquals(ImportStep.Pick, s.step)
        assertArrayEquals(byteArrayOf(0, 0), bytes)
        // The derivation could not be cut: its result arrives later and is dropped.
        assertNull(s.onRead(run, ReadResult.Ok(read)))
        assertNull(s.onRead(run, ReadResult.Failed(IMPORT_WRONG_PASSWORD)))
        assertEquals(ImportStep.Pick, s.step)
        assertNull(s.error)
        assertNull(s.plan)
    }

    @Test fun noPasswordIsTakenEmptyOrOutsideThePasswordStep() {
        val s = withPasswords()
        assertNull(s.takePassword())
        val run = s.begin(uri)
        s.hold(run, byteArrayOf(1))
        s.onRead(run, ReadResult.NeedsPassword(ImportFormat.TWOFAS))
        assertNull(s.takePassword())
    }

    @Test fun aLockDropsTheReadDataAndThePassword() {
        val s = withPasswords()
        val run = s.begin(uri)
        val bytes = byteArrayOf(9, 9)
        s.hold(run, bytes)
        s.fileName = "export.json"
        s.onRead(run, ReadResult.NeedsPassword(ImportFormat.AEGIS))
        s.password = "secreto"
        s.vaultStateIs(unlocked = true)
        assertEquals("secreto", s.password)
        s.vaultStateIs(unlocked = false)
        assertEquals(ImportStep.Pick, s.step)
        assertEquals("", s.password)
        assertNull(s.fileName)
        assertArrayEquals(byteArrayOf(0, 0), bytes)
        assertNull(s.bytesFor(run))
        assertNull(s.takePassword())
    }

    @Test fun aLockAtThePreviewDropsThePlanAndTheChoices() {
        val (s, run) = atPreview()
        s.choose(5, DuplicateChoice.REPLACE)
        s.vaultStateIs(unlocked = false)
        assertEquals(ImportStep.Pick, s.step)
        assertNull(s.plan)
        assertEquals(emptyMap<Int, DuplicateChoice>(), s.overrides)
        assertEquals(DuplicateChoice.SKIP, s.default)
        assertNull(s.startSaving())
        assertFalse(s.isRun(run))
    }

    @Test fun backDropsEverything() {
        val (s, run) = atPreview()
        var stopped = 0
        val wiped = ImportSession(onWipe = { stopped++ })
        wiped.wipe()
        assertEquals(1, stopped)
        s.wipe() // What onCleared does when the screen is left.
        assertEquals(ImportStep.Pick, s.step)
        assertNull(s.plan)
        assertEquals(emptyList<Skipped>(), s.skipped)
        assertFalse(s.isRun(run))
    }

    @Test fun theDefaultChoiceIsSkip() {
        val (s, _) = atPreview()
        assertEquals(DuplicateChoice.SKIP, s.default)
        assertEquals(DuplicateChoice.SKIP, s.choiceOf(5))
        assertEquals(DuplicateChoice.SKIP, s.choiceOf(2))
    }

    @Test fun okZeroesTheBytesAndAPlanShowsThePreview() {
        val s = ImportSession()
        val run = s.begin(uri)
        val bytes = byteArrayOf(4, 5, 6)
        s.hold(run, bytes)
        assertSame(read, s.onRead(run, ReadResult.Ok(read)))
        assertArrayEquals(byteArrayOf(0, 0, 0), bytes)
        assertEquals(ImportStep.Reading, s.step) // The plan is built next.
        s.onPlan(run, plan(), existing)
        assertEquals(ImportStep.Preview, s.step)
        assertEquals(listOf(5, 2), s.plan!!.duplicates.map { it.item.index })
        assertEquals(read.skipped, s.skipped)
    }

    @Test fun aNullPlanMeansTheVaultLockedAndDropsAll() {
        val s = ImportSession()
        val run = s.begin(uri)
        s.hold(run, byteArrayOf(1))
        s.onRead(run, ReadResult.Ok(read))
        s.onPlan(run, null, emptyList())
        assertEquals(ImportStep.Pick, s.step)
        assertNull(s.plan)
    }

    @Test fun aFailureShowsItsMessageAndZeroesTheBytes() {
        val s = ImportSession()
        val run = s.begin(uri)
        val bytes = byteArrayOf(3, 3)
        s.hold(run, bytes)
        assertNull(s.onRead(run, ReadResult.Failed(IMPORT_UNKNOWN)))
        assertEquals(ImportStep.Pick, s.step)
        assertEquals(IMPORT_UNKNOWN, s.error)
        assertArrayEquals(byteArrayOf(0, 0), bytes)
    }

    @Test fun noResultAtAllIsTooMuchData() {
        // R11b: the screen catches an OutOfMemoryError around readImport only and hands over null.
        val s = ImportSession()
        val run = s.begin(uri)
        val bytes = byteArrayOf(3)
        s.hold(run, bytes)
        assertNull(s.onRead(run, null))
        assertEquals(IMPORT_JSON_TOO_MANY_VALUES, s.error)
        assertArrayEquals(byteArrayOf(0), bytes)
    }

    @Test fun aReadThatCouldNotStartSaysSo() {
        val s = ImportSession()
        val run = s.begin(uri)
        s.readFailed(run, IMPORT_READ_FAILED)
        assertEquals(ImportStep.Pick, s.step)
        assertEquals(IMPORT_READ_FAILED, s.error)
    }

    @Test fun aLateResultIsDroppedAndItsBytesZeroed() {
        val s = ImportSession()
        val first = s.begin(uri)
        val second = s.begin(uri)
        val late = byteArrayOf(8, 8)
        assertFalse(s.hold(first, late))
        assertArrayEquals(byteArrayOf(0, 0), late)
        assertNull(s.onRead(first, ReadResult.Ok(read)))
        s.onPlan(first, plan(), existing)
        assertEquals(ImportStep.Reading, s.step)
        s.readFailed(first, IMPORT_READ_FAILED)
        assertNull(s.error)
        assertTrue(s.isRun(second))
    }

    @Test fun cancelStopsTheReadAndDropsItsBytes() {
        val s = ImportSession()
        val run = s.begin(uri)
        val bytes = byteArrayOf(2, 2)
        s.hold(run, bytes)
        s.cancel()
        assertEquals(ImportStep.Pick, s.step)
        assertArrayEquals(byteArrayOf(0, 0), bytes)
        assertFalse(s.isRun(run))
    }

    @Test fun overridesAreKeyedByTheItemIndex() {
        val (s, _) = atPreview()
        s.choose(5, DuplicateChoice.REPLACE)
        assertEquals(mapOf(5 to DuplicateChoice.REPLACE), s.overrides)
        assertEquals(DuplicateChoice.REPLACE, s.choiceOf(5))
        assertEquals(DuplicateChoice.SKIP, s.choiceOf(2))
        // Not an index of a duplicate: nothing changes.
        s.choose(0, DuplicateChoice.KEEP_BOTH)
        assertEquals(mapOf(5 to DuplicateChoice.REPLACE), s.overrides)
        // The option for all: every duplicate follows it.
        s.chooseAll(DuplicateChoice.KEEP_BOTH)
        assertEquals(DuplicateChoice.KEEP_BOTH, s.default)
        assertEquals(emptyMap<Int, DuplicateChoice>(), s.overrides)
        assertEquals(DuplicateChoice.KEEP_BOTH, s.choiceOf(5))
    }

    @Test fun previewCountsFollowTheChoices() {
        val p = plan()
        val skip = previewCounts(p, DuplicateChoice.SKIP, emptyMap())
        assertEquals(mapOf(EntryType.LOGIN to 1, EntryType.NOTE to 1, EntryType.TOTP to 1), skip.added)
        assertEquals(0, skip.replaced)
        assertEquals(2, skip.skippedDuplicates)
        val mixed = previewCounts(p, DuplicateChoice.SKIP, mapOf(5 to DuplicateChoice.KEEP_BOTH, 2 to DuplicateChoice.REPLACE))
        assertEquals(mapOf(EntryType.LOGIN to 2, EntryType.NOTE to 1, EntryType.TOTP to 1), mixed.added)
        assertEquals(1, mixed.replaced)
        assertEquals(0, mixed.skippedDuplicates)
        assertEquals(4, mixed.addedTotal)
    }

    @Test fun theEstimateGivesTheNewTagsOfWhatEnters() {
        // M-1: from the merged entries; the tags of duplicates kept or replaced count, «casa» is already in the vault.
        val p = plan()
        assertEquals(setOf(ORIGIN_TAG_BITWARDEN, "compras"), previewEstimate(p, DuplicateChoice.SKIP, emptyMap(), existing, VaultData(), 1L).newTags)
        assertEquals(
            setOf(ORIGIN_TAG_BITWARDEN, "compras", "trabajo"),
            previewEstimate(p, DuplicateChoice.SKIP, mapOf(5 to DuplicateChoice.KEEP_BOTH), existing, VaultData(), 1L).newTags,
        )
        assertEquals(
            setOf(ORIGIN_TAG_BITWARDEN, "compras", "trabajo", "dinero"),
            previewEstimate(p, DuplicateChoice.REPLACE, emptyMap(), existing, VaultData(), 1L).newTags,
        )
        assertEquals(0L, previewEstimate(p, DuplicateChoice.KEEP_BOTH, emptyMap(), existing, VaultData(), 1L).overBytes)
    }

    @Test fun theSessionShowsTheTagsOfTheEstimateForTheChoicesShown() {
        val (s, _) = atPreview()
        assertNull(s.newTags)
        s.estimated(s.plan!!, s.default, s.overrides, PreviewEstimate(0, setOf("a"), 3))
        assertEquals(setOf("a"), s.newTags)
        assertEquals(3, s.foldersNotTags)
        s.chooseAll(DuplicateChoice.REPLACE)
        assertNull(s.newTags)
        assertEquals(0, s.foldersNotTags)
    }

    /**
     * Ruling R71 (audit F-1): a 2FA whose key is in a vault login (R67) cannot be replaced: «Reemplazar» for all leaves
     * it at «Saltar», its own «Reemplazar» changes nothing, and with only that «Importar» stays off.
     */
    @Test fun aDuplicateThatCannotBeReplacedIsNeverReplaced() {
        val login = VaultEntry("l", EntryType.LOGIN, "Banco", username = "ana", password = "p", createdAt = 1, updatedAt = 1,
            totp = TotpSecret("JBSWY3DPEHPK3PXP"))
        val only = ImportRead(ImportFormat.AEGIS, listOf(totp(0, "JBSWY3DPEHPK3PXP")), emptyList(), 0)
        val s = ImportSession()
        val run = s.begin(uri)
        assertTrue(s.hold(run, byteArrayOf(1)))
        assertSame(only, s.onRead(run, ReadResult.Ok(only)))
        s.onPlan(run, planMerge(only, listOf(login), revision = 1), listOf(login))
        assertFalse(s.plan!!.duplicates.single().replaceable)
        s.chooseAll(DuplicateChoice.REPLACE)
        s.estimated(s.plan!!, s.default, s.overrides, est(0))
        assertEquals(DuplicateChoice.SKIP, s.choiceOf(0))
        assertEquals(PreviewCounts(emptyMap(), replaced = 0, skippedDuplicates = 1), s.counts)
        assertFalse(s.canConfirm)
        s.choose(0, DuplicateChoice.REPLACE)
        assertEquals(DuplicateChoice.SKIP, s.choiceOf(0))
        assertFalse(s.canConfirm)
    }

    @Test fun anEstimateWithoutTagsNamesNone() {
        // Round 2, minor 1: after an unexpected error the tags are unknown, never «ninguna etiqueta nueva».
        val (s, _) = atPreview()
        s.estimated(s.plan!!, s.default, s.overrides, PreviewEstimate(0, null, 0))
        assertNull(s.newTags)
        assertTrue(s.canConfirm)
    }

    @Test fun tappingTheChoiceAlreadyMadeKeepsTheEstimate() {
        // I-1: no state changes, so no new estimate would come; «Importar» must stay as it was.
        val (s, _) = atPreview()
        s.estimated(s.plan!!, s.default, s.overrides, est(0))
        assertTrue(s.canConfirm)
        s.chooseAll(DuplicateChoice.SKIP)
        assertTrue(s.canConfirm)
        s.choose(5, DuplicateChoice.SKIP)
        assertTrue(s.canConfirm)
        s.choose(5, DuplicateChoice.REPLACE)
        s.estimated(s.plan!!, s.default, s.overrides, est(0))
        s.choose(5, DuplicateChoice.REPLACE)
        assertTrue(s.canConfirm)
        assertEquals(0L, s.overBytes)
    }

    @Test fun confirmWaitsForTheEstimateOfTheChoicesShownAndRunsOnce() {
        val (s, run) = atPreview()
        assertFalse(s.canConfirm)
        assertNull(s.startSaving())
        // An estimate made for other choices than those shown now is ignored.
        s.estimated(s.plan!!, DuplicateChoice.REPLACE, emptyMap(), est(0))
        assertFalse(s.canConfirm)
        s.estimated(s.plan!!, s.default, s.overrides, est(0))
        assertTrue(s.canConfirm)
        // A change of choice asks for a new estimate.
        s.chooseAll(DuplicateChoice.KEEP_BOTH)
        assertFalse(s.canConfirm)
        s.estimated(s.plan!!, s.default, s.overrides, est(0))
        assertEquals(run, s.startSaving())
        assertEquals(ImportStep.Saving, s.step)
        assertTrue(s.busy)
        assertNull(s.startSaving()) // A second tap does nothing.
    }

    @Test fun aVaultThatWouldNotFitCannotBeConfirmed() {
        val (s, _) = atPreview()
        s.estimated(s.plan!!, s.default, s.overrides, est(2048))
        assertFalse(s.canConfirm)
        assertEquals(2048L, s.overBytes)
    }

    @Test fun nothingToImportCannotBeConfirmed() {
        val s = ImportSession()
        val run = s.begin(uri)
        s.hold(run, byteArrayOf(1))
        val onlyDuplicate = ImportRead(ImportFormat.BITWARDEN, listOf(login(0, "Banco", "ana")), emptyList(), 0)
        s.onRead(run, ReadResult.Ok(onlyDuplicate))
        s.onPlan(run, planMerge(onlyDuplicate, existing, 1), existing)
        s.estimated(s.plan!!, s.default, s.overrides, est(0))
        assertFalse(s.canConfirm)
        s.choose(0, DuplicateChoice.REPLACE)
        s.estimated(s.plan!!, s.default, s.overrides, est(0))
        assertTrue(s.canConfirm)
    }

    private fun saving(): Pair<ImportSession, Long> {
        val (s, _) = atPreview()
        s.estimated(s.plan!!, s.default, s.overrides, est(0))
        return s to s.startSaving()!!
    }

    @Test fun importedShowsTheResultAndOffersToRemoveTheFileOnce() {
        val (s, run) = saving()
        assertNull(s.takeRemovable()) // Never before an import.
        s.onOutcome(run, ImportOutcome.Imported(ApplyResult.Done(added = 3, replaced = 1), "seguridad-antes-de-importar-x.sgbak"), inAutoFolder = true)
        assertEquals(ImportStep.Done(3, 1, "seguridad-antes-de-importar-x.sgbak", inAutoFolder = true), s.step)
        assertNull(s.plan) // The plan held the file's passwords: gone.
        assertEquals(read.skipped, s.skipped)
        assertEquals(RemoveState.OFFERED, s.removal)
        assertSame(uri, s.takeRemovable())
        assertEquals(RemoveState.REMOVING, s.removal)
        assertNull(s.takeRemovable()) // Only once.
        s.onRemoved(RemoveResult.REMOVED)
        assertEquals(RemoveState.REMOVED, s.removal)
    }

    @Test fun aRefusedRemovalIsNeverAskedAgain() {
        val (s, run) = saving()
        s.onOutcome(run, ImportOutcome.Imported(ApplyResult.Done(1, 0), "copia"), inAutoFolder = false)
        s.declineRemoval()
        assertEquals(RemoveState.DECLINED, s.removal)
        assertNull(s.takeRemovable())
    }

    @Test fun aRemovalThatFailsOrIsNotSupportedSaysSo() {
        val (s, run) = saving()
        s.onOutcome(run, ImportOutcome.Imported(ApplyResult.Done(1, 0), "copia"), inAutoFolder = true)
        s.takeRemovable()
        s.onRemoved(RemoveResult.UNSUPPORTED)
        assertEquals(RemoveState.UNSUPPORTED, s.removal)
        val (t, run2) = saving()
        t.onOutcome(run2, ImportOutcome.Imported(ApplyResult.Done(1, 0), "copia"), inAutoFolder = true)
        t.takeRemovable()
        t.onRemoved(RemoveResult.FAILED)
        assertEquals(RemoveState.FAILED, t.removal)
    }

    @Test fun aCopyThatFailedGoesBackToThePreviewWithItsText() {
        val (s, run) = saving()
        s.onOutcome(run, ImportOutcome.CopyFailed(IMPORT_COPY_WRITE_FAILED), inAutoFolder = true)
        assertEquals(ImportStep.Preview, s.step)
        assertEquals(IMPORT_COPY_WRITE_FAILED, s.error)
        assertNull(s.takeRemovable())
    }

    @Test fun aStalePlanSaysTheVaultChangedAndStartsAgain() {
        val (s, run) = saving()
        s.onOutcome(run, ImportOutcome.NotApplied(ApplyResult.Stale), inAutoFolder = true)
        assertEquals(ImportStep.Pick, s.step)
        assertEquals(IMPORT_VAULT_CHANGED, s.error)
        assertNull(s.plan)
    }

    @Test fun aVaultTooBigSaysHowMuchIsLeftOver() {
        val (s, run) = saving()
        s.onOutcome(run, ImportOutcome.NotApplied(ApplyResult.TooBig(overBytes = 3L * 1024 * 1024 / 2)), inAutoFolder = true)
        assertEquals(ImportStep.Preview, s.step)
        assertEquals(importTooBigText(3L * 1024 * 1024 / 2, 0), s.error)
        // M-2: not again with the same choices; a change and a new estimate open it again.
        assertFalse(s.canConfirm)
        assertNull(s.startSaving())
        s.chooseAll(DuplicateChoice.KEEP_BOTH)
        s.estimated(s.plan!!, s.default, s.overrides, est(0))
        assertTrue(s.canConfirm)
    }

    /** 2.0: «Reemplazar» that would pass the 64 KiB of an entry: back to the preview with its own text, to choose again. */
    @Test fun aReplacePastTheEntryLimitSaysSoAndKeepsThePreview() {
        val (s, run) = saving()
        s.onOutcome(run, ImportOutcome.NotApplied(ApplyResult.EntryTooBig), inAutoFolder = true)
        assertEquals(ImportStep.Preview, s.step)
        assertEquals(IMPORT_REPLACE_TOO_BIG, s.error)
        assertEquals(
            "Al reemplazar, una entrada pasaría de 64 KB. Elige «Conservar los dos» o «Saltar» para ella. No se ha importado nada.",
            IMPORT_REPLACE_TOO_BIG,
        )
        assertTrue(s.plan != null)
    }

    @Test fun aWipeWhileSavingSaysTheImportMayHaveHappened() {
        // M-4: the save is not cut; the screen, still shown, must not look as if nothing happened.
        val (s, run) = saving()
        s.wipe()
        assertEquals(ImportStep.Pick, s.step)
        assertEquals(IMPORT_WIPED_WHILE_SAVING, s.error)
        s.onOutcome(run, ImportOutcome.Imported(ApplyResult.Done(1, 0), "copia"), inAutoFolder = true)
        assertEquals(IMPORT_WIPED_WHILE_SAVING, s.error)
        // A wipe at any other step leaves no message.
        val (t, _) = atPreview()
        t.wipe()
        assertNull(t.error)
    }

    @Test fun encryptedExportsAreReadNow() {
        // R13a ended with Task 10: the first NeedsPassword asks for the password.
        val s = ImportSession()
        val run = s.begin(uri)
        s.hold(run, byteArrayOf(5, 5))
        assertNull(s.onRead(run, ReadResult.NeedsPassword(ImportFormat.AEGIS)))
        assertEquals(ImportStep.Password(ImportFormat.AEGIS), s.step)
        assertNull(s.error)
    }

    @Test fun aSaveThatFailedEndsWithItsMessage() {
        val (s, run) = saving()
        s.onOutcome(run, ImportOutcome.SaveFailed("copia.sgbak"), inAutoFolder = true)
        assertEquals(ImportStep.Ended(IMPORT_SAVE_FAILED), s.step)
        assertNull(s.plan)
        assertNull(s.takeRemovable())
    }

    /** 3.0, task 3.3: the text of a failure of the core gets to the screen whole. */
    @Test fun unFalloInternoAcabaConSuTextoEntero() {
        for (sabido in app.seguridad.nucleo.Sabido.entries) {
            val (s, run) = saving()
            val texto = app.seguridad.nucleo.textoDeInterno(sabido)
            s.onOutcome(run, ImportOutcome.SaveFailed("copia.sgbak", texto), inAutoFolder = true)
            assertEquals(ImportStep.Ended(texto), s.step)
        }
    }

    @Test fun anOutcomeAfterAWipeIsDropped() {
        val (s, run) = saving()
        s.vaultStateIs(unlocked = false)
        s.onOutcome(run, ImportOutcome.Imported(ApplyResult.Done(1, 0), "copia"), inAutoFolder = true)
        assertEquals(ImportStep.Pick, s.step)
        assertNull(s.takeRemovable())
    }

    @Test fun withoutAFolderThePlaceIsAskedAndCancellingImportsNothing() {
        val (s, run) = saving()
        assertNull(s.copyPlaceChosen()) // Only once asked.
        s.needsCopyPlace(run)
        assertEquals(ImportStep.ChooseCopyPlace, s.step)
        assertFalse(s.busy)
        s.copyPlaceCancelled()
        assertEquals(ImportStep.Preview, s.step)
        assertEquals(IMPORT_COPY_CANCELLED, s.error)
        assertNull(s.copyPlaceChosen())
        // Asked again, then chosen: saving, once.
        s.estimated(s.plan!!, s.default, s.overrides, est(0))
        val again = s.startSaving()!!
        s.needsCopyPlace(again)
        assertEquals(again, s.copyPlaceChosen())
        assertEquals(ImportStep.Saving, s.step)
        assertNull(s.copyPlaceChosen())
    }

    @Test fun theCopyChosenByHandHasTheNameOfTheImportCopies() {
        assertEquals("seguridad-antes-de-importar-20261104-090507.sgbak", importCopyFileName(java.time.LocalDateTime.of(2026, 11, 4, 9, 5, 7)))
    }

    @Test fun theTextsSayHowMuchAndHowMany() {
        assertEquals("La bóveda resultante no cabría en una copia: sobran unos 1,5 MB. No se ha importado nada.", importTooBigText(3L * 1024 * 1024 / 2, 0))
        assertEquals("La bóveda resultante no cabría en una copia: sobran unos 3 KB. No se ha importado nada.", importTooBigText(2049, 0))
        assertEquals("La bóveda resultante no cabría en una copia: sobran 2 archivos. No se ha importado nada.", importTooBigText(0, 2))
        assertEquals("Ha entrado 1 entrada nueva.", importDoneText(1, 0))
        assertEquals("Han entrado 3 entradas nuevas. Se ha actualizado 1 entrada de la bóveda.", importDoneText(3, 1))
        assertEquals("No ha entrado ninguna entrada nueva. Se han actualizado 2 entradas de la bóveda.", importDoneText(0, 2))
        assertEquals("Entran 3 entradas nuevas: 1 acceso, 1 nota y 1 código 2FA.", previewEntersText(mapOf(EntryType.LOGIN to 1, EntryType.NOTE to 1, EntryType.TOTP to 1)))
        assertEquals("Entran 2 entradas nuevas: 2 accesos.", previewEntersText(mapOf(EntryType.LOGIN to 2)))
        assertEquals("No entra ninguna entrada nueva.", previewEntersText(emptyMap()))
        assertEquals("Etiquetas nuevas: #a, #b", importNewTagsText(listOf("a", "b")))
        val many = importNewTagsText((1..25).map { "t$it" })
        assertTrue(many, many.endsWith("#t20 y 5 más."))
        assertFalse("#t21" in many)
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Round 3 of the fixes of the attack, RT-27: running out of memory working out the plan or the estimate.
    // ---------------------------------------------------------------------------------------------------------------

    /** The plan ran out of memory: back to «Elegir» with IMPORT_NO_MEMORY, nothing held and nothing saved. */
    @Test fun aPlanWithoutMemoryHoldsNothingAndSaysSo() {
        val s = ImportSession()
        val run = s.begin(uri)
        val bytes = byteArrayOf(1, 2, 3)
        s.hold(run, bytes)
        s.onRead(run, ReadResult.Ok(read))
        s.planNoMemory(run)
        assertEquals(ImportStep.Pick, s.step)
        assertEquals(IMPORT_NO_MEMORY, s.error)
        assertNull(s.plan)
        assertTrue(s.existing.isEmpty() && s.skipped.isEmpty() && s.fileName == null && s.password.isEmpty())
        assertArrayEquals(byteArrayOf(0, 0, 0), bytes)
        assertFalse(s.canConfirm)
        assertNull(s.startSaving())
    }

    /** A lock or «Cancelar» while the plan was worked out: the late «no memory» is dropped, its text never shows. */
    @Test fun aLockOrACancelMeanwhileNeverShowsTheText() {
        for (stop in listOf<(ImportSession) -> Unit>({ it.vaultStateIs(false) }, { it.cancel() })) {
            val s = ImportSession()
            val run = s.begin(uri)
            s.hold(run, byteArrayOf(1))
            s.onRead(run, ReadResult.Ok(read))
            stop(s)
            s.planNoMemory(run)
            assertEquals(ImportStep.Pick, s.step)
            assertEquals(null, s.error)
        }
        // Another file picked meanwhile: the old run's «no memory» does not touch the new one.
        val s = ImportSession()
        val old = s.begin(uri)
        s.hold(old, byteArrayOf(1))
        s.onRead(old, ReadResult.Ok(read))
        val next = s.begin(uri)
        s.planNoMemory(old)
        assertEquals(ImportStep.Reading, s.step)
        assertEquals(null, s.error)
        assertTrue(s.isRun(next))
    }

    /** The estimate ran out of memory: its text, «Importar» off; an old estimate's «no memory» does not mark the one shown. */
    @Test fun anEstimateWithoutMemoryKeepsImportOffAndAnOldOneDoesNotMarkTheCurrent() {
        val (s, _) = atPreview()
        // For other choices than those shown: ignored.
        s.estimateNoMemory(s.plan!!, DuplicateChoice.REPLACE, emptyMap())
        assertFalse(s.estimateNoMemory)
        s.estimateNoMemory(s.plan!!, s.default, s.overrides)
        assertTrue(s.estimateNoMemory)
        assertNull(s.overBytes)
        assertFalse(s.canConfirm)
        assertNull(s.startSaving())
        assertEquals(ImportStep.Preview, s.step)
    }

    /** Changing an option tries again (the flag goes, a new estimate is asked for); a lock drops it with the rest. */
    @Test fun changingAnOptionTriesAgain() {
        val (s, _) = atPreview()
        s.estimateNoMemory(s.plan!!, s.default, s.overrides)
        assertTrue(s.estimateNoMemory)
        s.chooseAll(DuplicateChoice.KEEP_BOTH)
        assertFalse(s.estimateNoMemory)
        assertNull(s.overBytes)
        s.estimated(s.plan!!, s.default, s.overrides, est(0))
        assertTrue(s.canConfirm)
        s.estimateNoMemory(s.plan!!, s.default, s.overrides)
        s.vaultStateIs(false)
        assertFalse(s.estimateNoMemory)
        assertEquals(ImportStep.Pick, s.step)
    }

    /** The two wrappers: null when out of memory (made by hand), and the same as planMerge and previewEstimate otherwise. */
    @Test fun theWrappersGiveNullWithoutMemory() {
        try {
            beforeImportWork = { throw OutOfMemoryError() }
            assertNull(kotlinx.coroutines.runBlocking { planMergeOrNoMemory(read, existing, 9) })
            assertNull(previewEstimateOrNoMemory(plan(), DuplicateChoice.SKIP, emptyMap(), existing, VaultData(), 1L))
        } finally {
            beforeImportWork = {}
        }
        assertEquals(plan(), kotlinx.coroutines.runBlocking { planMergeOrNoMemory(read, existing, 9) })
        assertEquals(previewEstimate(plan(), DuplicateChoice.SKIP, emptyMap(), existing, VaultData(), 1L), previewEstimateOrNoMemory(plan(), DuplicateChoice.SKIP, emptyMap(), existing, VaultData(), 1L))
    }
}
