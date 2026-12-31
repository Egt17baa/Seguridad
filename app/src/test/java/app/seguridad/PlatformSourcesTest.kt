// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Android-only code that the JVM cannot run, checked in its source (audit 1.3.0, batch F1). The behaviour itself is in
 * the owner's phone test (README).
 */
class PlatformSourcesTest {
    private fun main(path: String): String {
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            val f = File(dir, "app/src/main/java/app/seguridad/$path")
            if (f.isFile) return f.readText()
            dir = dir.parentFile
        }
        error("$path not found")
    }

    /** Code only: comments say what it does, but they must not make the check pass. */
    private fun code(path: String) = main(path).lines().filterNot { it.trimStart().let { l -> l.startsWith("//") || l.startsWith("*") || l.startsWith("/*") } }.joinToString("\n")

    /**
     * 1.4.2, the owner's phone test (F-5): «Activar huella» with the phone turned did nothing. The phone's fingerprint
     * dialog is portrait-only: it turned the screen upright and back, each turn re-created the activity, and a
     * re-creation ends the enable (M-4). The main activity handles a turn or a resize itself (Compose redraws), so the
     * prompt and the enable go on. Theme, language and the rest still re-create it.
     */
    @Test fun `turning the phone does not re-create the main activity`() {
        var dir: File? = File(".").absoluteFile
        while (dir != null && !File(dir, "app/src/main/AndroidManifest.xml").isFile) dir = dir.parentFile
        val manifest = File(dir, "app/src/main/AndroidManifest.xml").readText()
        val main = Regex("""<activity\s+android:name="\.MainActivity"[^>]*>""").find(manifest)?.value ?: error("MainActivity")
        val changes = Regex("""android:configChanges="([^"]*)"""").find(main)?.groupValues?.get(1)?.split('|')?.toSet() ?: emptySet()
        assertEquals(setOf("orientation", "screenSize", "screenLayout", "smallestScreenSize"), changes)
    }

    /**
     * 2.0, audit B-2 (the owner's decision, 21-11-2026): the launcher activity has an empty task affinity, so another
     * app's activity with Clavero's package name as its affinity can never join Clavero's task (a fake «Contraseña
     * maestra» screen on Android 8 to 10). Only MainActivity: neither <application> nor any other activity has one.
     */
    @Test fun theLauncherActivityHasAnEmptyTaskAffinity() {
        var dir: File? = File(".").absoluteFile
        while (dir != null && !File(dir, "app/src/main/AndroidManifest.xml").isFile) dir = dir.parentFile
        val manifest = File(dir, "app/src/main/AndroidManifest.xml").readText()
            .replace(Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL), "")
        val main = Regex("""<activity\s+android:name="\.MainActivity"[^>]*>""").find(manifest)?.value ?: error("MainActivity")
        assertEquals(listOf(""), Regex("""android:taskAffinity="([^"]*)"""").findAll(main).map { it.groupValues[1] }.toList())
        val application = Regex("""<application\b[^>]*>""").find(manifest)?.value ?: error("application")
        assertFalse("<application> has no taskAffinity", "taskAffinity" in application)
        val others = Regex("""<activity(?:-alias)?\b[^>]*>""").findAll(manifest).map { it.value }.filterNot { it == main }.toList()
        assertTrue("another activity", others.isNotEmpty())
        for (a in others) assertFalse(a, "taskAffinity" in a)
        assertEquals(1, Regex("""taskAffinity""").findAll(manifest).count())
    }

    /**
     * 3.0, part 1 (task 1.1 bis, the director's ruling of 9-12-2026, option (b)): androidx.window, which Compose UI pulls
     * in, would add two optional <uses-library> entries (androidx.window.extensions and androidx.window.sidecar), and with
     * them the phone maker's window library would load into Clavero's process. The app's manifest removes both with
     * tools:node="remove", so B-2 stays the only difference from 1.4.3, and check-manifest.sh fails on any <uses-library>
     * left in the final manifest (also required="false", also in a debug APK).
     */
    @Test fun theWindowLibrariesAreRemovedAndTheCheckRefusesAnyUsesLibrary() {
        var dir: File? = File(".").absoluteFile
        while (dir != null && !File(dir, "app/src/main/AndroidManifest.xml").isFile) dir = dir.parentFile
        val manifest = File(dir, "app/src/main/AndroidManifest.xml").readText()
            .replace(Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL), "")
        assertTrue("tools namespace", """xmlns:tools="http://schemas.android.com/tools"""" in manifest)
        val usesLibrary = Regex("""<uses-library\b[^>]*>""").findAll(manifest).map { it.value.replace(Regex("""\s+"""), " ") }.toList()
        assertEquals(
            listOf(
                """<uses-library android:name="androidx.window.extensions" tools:node="remove" />""",
                """<uses-library android:name="androidx.window.sidecar" tools:node="remove" />""",
            ),
            usesLibrary,
        )
        val application = manifest.substringAfter("<application").substringBefore("</application>")
        for (u in usesLibrary) assertTrue("$u inside <application>", u.substringBefore(" tools:") in application.replace(Regex("""\s+"""), " "))
        val script = File(dir, "scripts/check-manifest.sh").readText()
        assertTrue("check-manifest.sh refuses any uses-library", "E: uses-library" in script && "uses-library en el manifiesto final" in script)
        // Task 1.1 bis, review M-5 (the director's ruling of 9-12-2026): <uses-native-library> too, in both places the
        // script reads the tree, and the message says so.
        assertEquals("both greps match uses-native-library", 2, Regex.escape("'^ *E: uses-(native-)?library( |\$)'").let { Regex(it).findAll(script).count() })
        assertTrue("the message names uses-native-library", "cuenta también uses-native-library" in script)
        assertFalse("the source manifest has no <uses-native-library>", "<uses-native-library" in manifest)
    }

    /**
     * 2.0, audit B-3: deleting a vault forgets its fingerprint for good: [BiometricVault.forget] drops the wrapped key
     * (written at once, commit) and the Keystore key, then deletes that vault's preferences file, never the first
     * vault's, which also keeps what is known about this phone's StrongBox. The app passes it to the container.
     */
    @Test fun deletingAVaultDeletesItsFingerprintPreferences() {
        val src = code("android/BiometricVault.kt")
        val forget = src.substringAfter("suspend fun forget(context: Context, vaultId: String)").substringBefore("\n    }\n")
        val commit = forget.indexOf(".edit(commit = true) {")
        val delete = forget.indexOf("deleteSharedPreferences(perVaultName(PREFS, vaultId))")
        assertTrue(forget, commit >= 0 && delete > commit)
        // Recheck m-6: for the first vault, whose file stays, what forgets the fingerprint is what that edit removes.
        val removed = forget.substring(commit).substringAfter("{").substringBefore("}")
        for (key in listOf("KEY_IV", "KEY_BLOB", "KEY_IN_STRONGBOX")) assertTrue("removes $key: $removed", "remove($key)" in removed)
        assertTrue("queue.run(" in forget && "NonCancellable" in forget)
        assertTrue("never the first vault's", Regex("""if \(vaultId != PRIMARY_VAULT_ID\)[^\n]*deleteSharedPreferences""").containsMatchIn(forget))
        assertTrue("deleteKey(vaultId)" in forget)
        assertTrue("forgetBiometric = { id -> BiometricVault.forget(this, id) }" in code("SeguridadApp.kt"))
    }

    /**
     * 2.0, audit B-1: every NavController (one per open vault, `key(vault)` in AppNavHost) reads the activity's intent
     * for a deep link, extras included. MainActivity replaces whoever-started-it's intent with a plain launcher one in
     * onCreate, before setContent, and never takes a new one; nothing in the app handles a deep link itself.
     */
    @Test fun theNavigationNeverSeesTheLaunchIntent() {
        val src = code("MainActivity.kt")
        val onCreate = src.substringAfter("override fun onCreate(").substringBefore("override fun ")
        val assign = onCreate.indexOf("intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClass(this, MainActivity::class.java)")
        val superCall = onCreate.indexOf("super.onCreate(savedInstanceState)")
        val content = onCreate.indexOf("setContent {")
        assertTrue("the plain intent, after super.onCreate and before setContent", superCall >= 0 && assign > superCall && content > assign)
        assertFalse("override fun onNewIntent" in src)
        var dir: File? = File(".").absoluteFile
        while (dir != null && !File(dir, "app/src/main/java/app/seguridad").isDirectory) dir = dir.parentFile
        val handlers = File(dir, "app/src/main/java").walk().filter { it.isFile && it.name.endsWith(".kt") && "handleDeepLink(" in it.readText() }.map { it.name }.toList()
        assertEquals(emptyList<String>(), handlers)
    }

    /**
     * 1.4.2, the owner's request: every file picker says which place it is ([PickerPlace]), so it opens where it was
     * used last; «Importar de otra app» is the place kept only while the app runs; the folder of the automatic copies
     * opens on that folder; deleting the vault forgets every place.
     */
    @Test fun `every file picker opens where it was used last`() {
        var dir: File? = File(".").absoluteFile
        while (dir != null && !File(dir, "app/src/main/java/app/seguridad").isDirectory) dir = dir.parentFile
        val calls = File(dir, "app/src/main/java/app/seguridad").walk().filter { it.isFile && it.name.endsWith(".kt") }.flatMap { f ->
            Regex("""rememberDocumentPicker\(([^\n]*)""").findAll(f.readText()).map { f.name to it.groupValues[1] }
        }.filterNot { (_, args) -> args.isBlank() }.toList()
        // 2.0, task 2: +1, «Importar como bóveda
        // nueva» (VaultPickerScreen.kt, PickerPlace.IMPORT_COPY). 2.1, task 2 of the QR de wifi: +1, «Elegir imagen» in
        // «Añadir → Red WiFi» (VaultEntryScreen.kt, PickerPlace.QR_IMAGE, in memory only). 3.0, task 3.7: −2, those
        // of VaultUpgrade.kt, with the file.
        assertEquals(30, calls.size)
        for ((file, args) in calls) assertTrue("$file: $args", Regex("""place = (PickerPlace\.[A-Z_]+|null)""").containsMatchIn(args))
        assertTrue("place = PickerPlace.IMPORT_OTHER" in code("ui/screens/ImportScreen.kt"))
        val settings = code("ui/screens/SettingsScreen.kt")
        assertTrue("OpenDocumentTree(), place = null" in settings && "picker.launchOrError(folderStart(from ?: settings.targets.lastOrNull()?.uri))" in settings)
        val vault = code("ui/screens/VaultScreen.kt")
        // Final review of 2.1.2, B1-1: forgotten inside destroyActive (its before), only of the vault still active.
        assertTrue(vault.indexOf("pickerPlaces(context)?.forgetAll()") in 0 until vault.indexOf("container.destroyActive(store, before)"))
        // The places kept only in memory go at every lock and unlock (code review of 1.4.2).
        assertTrue(".drop(1).collect { pickerPlaces.forgetSession() }" in code("AppContainer.kt"))
    }

    /**
     * 1.4.2 (F-5): the notice of an interrupted «Activar huella» is marked as seen only once it was shown. Marked first,
     * a second re-creation while it was on screen lost it.
     */
    @Test fun `the interrupted-enable notice is marked seen after it is shown`() {
        val src = code("ui/screens/VaultScreen.kt")
        val show = src.indexOf("snackbar.showSnackbar(message)")
        val seen = src.indexOf("BiometricVault.interruptionShown(message)")
        assertTrue(show >= 0 && seen > show)
        // Code review of 1.4.2: cancelled by leaving the list it still counts as seen, but not by a re-creation.
        val fin = src.indexOf("} finally {", show)
        assertTrue(fin in show until seen)
        assertTrue("if (activity?.isChangingConfigurations != true) BiometricVault.interruptionShown(message)" in src)
    }

    /**
     * 1.4.1, the owner's phone test: deleting an entry went back twice. Its detail screen
     * leaves when the entry is gone (LockedNotice, the same as a lock), and it also called onBack after the delete, so a
     * second popBackStack took the vault list too (a blank screen, or Herramientas). The entry going away is what leaves,
     * once, as the contact screen does.
     */
    @Test fun `deleting an entry goes back once, when the entry is gone`() {
        val src = code("ui/screens/VaultEntryScreen.kt")
        assertTrue("if (entry == null) return LockedNotice(onBack)" in src)
        // 2.0, task 3: to the trash, through «Deshacer».
        assertTrue("undo.moveToTrash(setOf(entry.id), since)" in src)
        assertFalse("a second onBack after the delete", Regex("""undo\.moveToTrash\(setOf\(entry\.id\), since\)\s*onBack\(\)""").containsMatchIn(src))
    }

    /**
     * 1.4.1, F-1 hardened: a «back» pops only the screen that asks for it, and only while that screen is on top. A screen
     * that leaves by itself (LockedNotice) and also has a button that goes back can never pop the screen under it, the
     * vault list or the start destination (the blank screen, or another tab, of F-1).
     */
    @Test fun `back pops only the screen that asks, while it is on top`() {
        val src = code("ui/AppNavHost.kt")
        assertTrue("backOnce reads the entry that composes it", "LocalLifecycleOwner.current as? NavBackStackEntry" in src)
        assertTrue("and pops only while it is the current one", "if (nav.currentBackStackEntry === entry) {" in src)
        // A call while another screen is on top waits until this one is on top again (the 1.4.1 audit, finding 1).
        assertTrue("a waiting back", "if (pending && top === entry) {" in src && "nav.currentBackStackEntryFlow.collect" in src)
        val guard = src.indexOf("private fun backOnce(")
        assertTrue("every popBackStack is in backOnce", guard > 0 && Regex("""popBackStack\(""").findAll(src).all { it.range.first > guard })
        assertFalse("no shared, unguarded back", Regex("""\bval back\b""").containsMatchIn(src))
        assertFalse("every screen gets backOnce(nav)", Regex("""(onBack|onDone) = back\b""").containsMatchIn(src))
    }

    /**
     * 1.4.1, F-4 (the owner): after deleting «Beta» from «Alfa, Beta, Gamma», the vault list is back where it was, at
     * «Alfa, Gamma», not at the top. The search, the type and tag filters and the scroll position live in the list's
     * ViewModel (never in saved state: the search can name an entry), so opening, editing or deleting an entry keeps
     * them, and a lock of the vault drops them.
     */
    @Test fun `the vault list keeps its search, filters and place after an entry, and drops them on lock`() {
        // 2.0, task 4: the list (its ViewModel, rows and filters) is in VaultList.kt.
        val src = code("ui/screens/VaultList.kt")
        assertTrue("the list's own ViewModel", "internal class EntryListViewModel(" in src)
        assertTrue("viewModel { EntryListViewModel(store, totpOnly) }" in code("ui/screens/VaultScreen.kt"))
        // The place as two numbers, never the LazyListState (it holds the list's last layout; the 1.4.1 audit, finding 2).
        assertTrue("the scroll position is the ViewModel's", "LazyListState(list.firstIndex, list.firstOffset)" in src)
        assertTrue("and goes back to it", "list.firstIndex = listState.firstVisibleItemIndex" in src)
        assertFalse("no LazyListState kept in the ViewModel", Regex("""var listState by""").containsMatchIn(src))
        // Round 3, RT-28: what is gone is worked out off the main thread (listTags in compute); the effect only takes it away.
        assertTrue("a gone tag filter is dropped", "val tags = if (result.goneFilterTags.isEmpty()) f.tags else f.tags - result.goneFilterTags" in src)
        assertTrue("and a gone folder", "val folder = f.folderId?.takeIf { id -> folders.any { it.id == id } }" in src)
        for (v in listOf("query", "filter")) assertTrue(v, "var $v by mutableStateOf(" in src)
        assertFalse("no search in local state", Regex("""var query by remember""").containsMatchIn(src))
        // 2.0, task 6: nor of its rows, nor of «Ver en grande».
        val saved = src + code("ui/screens/VaultOrganize.kt") + code("ui/screens/EntryRow.kt") + code("ui/screens/BigPasswordScreen.kt")
        assertFalse("nothing of the list in saved state", Regex("""rememberSaveable|SavedStateHandle""").containsMatchIn(saved))
        // From the vault's own state, in the ViewModel: a lock while another tab is shown drops them too.
        assertTrue("a lock drops them", "store.state.collect { if (it !is VaultState.Unlocked) reset() }" in src)
        assertFalse("not only while the list is on screen", "list.reset()" in src)
        // The search and the filters run off the main thread, each run cancelling the one before; a lock drops the result.
        // RT-25, part a (round 2 of the fixes of the attack): with running out of memory caught there, as NO_MEMORY.
        assertTrue(
            Regex("""withContext\(Dispatchers\.Default\) \{\s*try \{\s*beforeListCompute\(\)\s*compute\(data, qf\.first, qf\.second\)\s*\} catch \(e: OutOfMemoryError\) \{\s*cache = null\s*ListResult\.NO_MEMORY""").containsMatchIn(src) &&
                ".collectLatest {" in src,
        )
        // 2.0, review m-5 of task 6 (focus 4): the selection is pruned to what is shown after each result, and
        // «Seleccionar todo» takes what is shown, nothing else.
        assertTrue(Regex("""if \(store\.state\.value is VaultState\.Unlocked\) \{\s*_result\.value = r(?:\s*//[^\n]*)*\s*selection\.retainVisible\(r\.shown\)""").containsMatchIn(src))
        assertTrue("onSelectAll = { list.selection.selectAll(result.shown) }" in src)
        assertEquals(1, Regex("""\.selectAll\(""").findAll(src).count())
        assertTrue(Regex("""fun reset\(\) \{[^}]*cache = null\s+_result.value = ListResult.EMPTY""").containsMatchIn(src))
        // Review M-4: the place goes back to the ViewModel only while the vault is open (a lock already reset it).
        assertTrue(Regex("""onDispose \{\s*if \(store\.state\.value is VaultState\.Unlocked\) \{\s*list\.firstIndex""").containsMatchIn(src))
        // Review I-2: a save opens what it wrote, never decrypting the vault again on the caller's thread.
        val store = code("vault/VaultStore.kt")
        assertTrue("commit(next, key, since, mustSave = !bookkeeping, read = saved)" in store)
        // Branch review, A m-3: and sorted there too. 3.0 (R14-18): a new vault is not read back either.
        assertTrue("withContext(compute) { new.data.sortedForShow() }" in store)
        assertFalse("VaultCrypto.read(next" in store)
    }

    /**
     * 2.0, review C-1 of task 4: in the lazy lists made from the vault's data (the list, its chips, the dialogs) every
     * row of data has the key [lazyKey] gives (a kind, «:» and the id), and no fixed row has a «:» in its key. So a tag
     * called «colors» or a view whose id is «manage» never repeats a key, which closes the app at every opening.
     */
    @Test fun `C-1 the keys of the vault's lazy rows never meet the fixed ones`() {
        // Re-review M-9: every screen, and a call to items( that spans several lines too.
        val dataKey = Regex("""\bitems(?:Indexed)?\((?:(?!\bitems(?:Indexed)?\()[\s\S]){0,400}?key = \{([^}]*)\}""")
        val fixedKey = Regex("""\bitem\([^)]*?key = "([^"]*)"""")
        // The tools' grid: its rows are the app's own routes, never data of the vault.
        val ownRows = setOf("ToolsScreen.kt")
        var dir: File? = File(".").absoluteFile
        while (dir != null && !File(dir, "app/src/main/java/app/seguridad/ui/screens").isDirectory) dir = dir.parentFile
        val screens = File(dir!!, "app/src/main/java/app/seguridad/ui/screens").listFiles()!!.filter { it.name.endsWith(".kt") }
        assertTrue(screens.size > 10)
        var checked = 0
        for (f in screens) {
            val src = code("ui/screens/${f.name}")
            val fixed = fixedKey.findAll(src).map { it.groupValues[1] }.toList()
            for (k in fixed) assertFalse("${f.name}: $k", ':' in k)
            if (fixed.isEmpty() || f.name in ownRows) continue
            val dataKeys = dataKey.findAll(src).map { it.groupValues[1].trim() }.toList()
            assertTrue(f.name, dataKeys.isNotEmpty())
            for (k in dataKeys) assertTrue("${f.name}: $k", k.startsWith("lazyKey("))
            checked++
        }
        assertTrue("VaultList.kt and VaultOrganize.kt at least", checked >= 2)
        assertTrue("internal fun lazyKey(kind: Char, id: String): String = \"\$kind:\$id\"" in code("ui/screens/VaultList.kt"))
    }

    @Test fun `COV2-4 the window and every dialog are marked accessibility data sensitive on Android 14+`() {
        val src = code("android/SecureWindow.kt")
        val marks = Regex("""setAccessibilityDataSensitive\(View\.ACCESSIBILITY_DATA_SENSITIVE_YES\)""").findAll(src).count()
        assertTrue("secureWindow() and FilterObscuredTouches() must both set it", marks >= 2)
        assertTrue("guarded by API 34", "Build.VERSION_CODES.UPSIDE_DOWN_CAKE" in src)
    }

    /**
     * F-1 of the final audit (owner decision, 24-11-2026): from Android 14 the window asks Android not to pass the taps on
     * the app to the wallpaper's app, whatever the look, in secureWindow() (once, before any content). Nothing turns them
     * back on, and the switch of «Transparente» (applyWindowLook) does not touch them.
     */
    @Test fun `F-1 the window never passes its taps to the wallpaper on Android 14+`() {
        val secure = code("android/SecureWindow.kt")
        val fn = secure.substringAfter("fun Activity.secureWindow() {").substringBefore("\n}\n")
        val call = "window.attributes = window.attributes.apply { setWallpaperTouchEventsEnabled(false) }"
        assertTrue(fn, "cutWallpaperTouches()" in fn)
        val cut = secure.substringAfter("private fun Activity.cutWallpaperTouches() {").substringBefore("\n}\n")
        val guard = cut.indexOf("if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {")
        assertTrue(cut, guard >= 0 && guard < cut.indexOf(call))
        // Nothing in the app turns them back on, and the wallpaper's switch leaves them alone.
        for ((path, src) in mainDir("")) {
            assertFalse(path, Regex("""setWallpaperTouchEventsEnabled\(\s*true""").containsMatchIn(src))
            if (!path.endsWith("android/SecureWindow.kt")) assertFalse(path, "WallpaperTouchEvents" in src)
        }
        val apply = code("ui/theme/WallpaperWindow.kt").substringAfter("fun applyWindowLook(").substringBefore("\n}\n")
        assertFalse(apply, "WallpaperTouch" in apply || "window.attributes" in apply)
        // Before setContent, as FLAG_SECURE.
        val activity = code("MainActivity.kt")
        assertTrue(activity.indexOf("secureWindow()") in 0 until activity.indexOf("setContent {"))
    }

    @Test fun `COV2-3 MainActivity tells the vault when another app has the focus in multi-window`() {
        val src = code("MainActivity.kt")
        assertTrue("onTopResumedActivityChanged" in src)
        assertTrue("isInMultiWindowMode" in src)
        assertTrue("container.leftForAnotherApp()" in src)
        assertTrue("container.backFromAnotherApp()" in src)
    }

    @Test fun `COV2-3 M3 PIN y codigos hears the multi-window away signal for its whole entry`() {
        val src = code("ui/screens/CodesScreen.kt")
        assertTrue("session.otherAppFocused(" in src)
        assertTrue("session.otherAppLeft(" in src)
        assertTrue("awayInOtherApp" in code("ui/AppNavHost.kt"))
    }

    @Test fun `COV1-1 the text, file and leak tools follow the PIN y codigos rule, in a ViewModel`() {
        val src = code("ui/screens/SecurityToolsScreen.kt")
        // One ViewModel per tool, each watching the time away, the other app and the vault, and the screen's lifecycle.
        for (vm in listOf("TextCryptoViewModel", "FileCryptoViewModel", "BreachViewModel")) assertTrue(vm, "class $vm(" in src)
        assertEquals(3, Regex("""watchAway\(session\.guard, store, lockAfterMs, awayInOtherApp\)""").findAll(src).count())
        assertEquals(3, Regex("""GuardEffects\(s\.guard, lockAfterMs\)""").findAll(src).count())
        // Nothing of theirs in saved state (F6 round 1, M2: not even the decrypted copy's path any more).
        assertEquals(0, Regex("""rememberSaveable""").findAll(src).count())
        val wiring = code("ui/screens/ScreenGuardWiring.kt")
        assertTrue("guard.otherAppFocused(" in wiring && "guard.otherAppLeft(" in wiring && "guard.vaultStateIs(" in wiring)
        assertTrue("Lifecycle.Event.ON_STOP" in wiring && "Lifecycle.Event.ON_START" in wiring && "onDispose" in wiring)
        // The QR inspector hears the multi-window signal too (F1 open point).
        val qr = code("ui/screens/QrInspectScreen.kt")
        assertTrue("away.otherAppFocused(" in qr && "away.otherAppLeft(" in qr)
        assertTrue(Regex("""QrInspectScreen\([^)]*awayInOtherApp""").containsMatchIn(code("ui/AppNavHost.kt")))
    }

    /** COV1-1, one place (code review of 1.4.2): the tools that wipe what was typed say it with [AwayNote], every case folded. */
    @Test fun `the away note says the short line and folds every case`() {
        val src = code("ui/screens/MoreInfo.kt").substringAfter("internal fun AwayNote(")
        assertTrue("Text(TOOLS_AWAY_WIPE_SHORT" in src.substringBefore("MoreInfo {"))
        assertTrue("Text(TOOLS_AWAY_WIPE_NOTE" in src.substringAfter("MoreInfo {"))
        assertEquals(3, Regex("""AwayNote\(\)""").findAll(code("ui/screens/SecurityToolsScreen.kt")).count())
    }

    @Test fun `F6 M1 every text field of the three tools counts as use of the screen`() {
        val src = code("ui/screens/SecurityToolsScreen.kt")
        val parts = listOf(
            src.substringAfter("private fun SecretInput(").substringBefore("private fun hasSecret("),
            src.substringAfter("fun TextCryptoScreen(").substringBefore("private fun SeedHelper("),
            src.substringAfter("fun BreachScreen("),
        )
        var fields = 0
        for (part in parts) {
            for (m in Regex("""onValueChange = \{[^\n]*""").findAll(part)) {
                fields++
                assertTrue(m.value, "guard.typed()" in m.value)
            }
            for (m in Regex("""PasswordField\([^\n]*""").findAll(part)) {
                fields++
                assertTrue(m.value, "guard.typed()" in m.value)
            }
            for (m in Regex("""SeedHelper\(bip39[^\n]*""").findAll(part)) assertTrue(m.value, "guard.typed()" in m.value)
        }
        assertEquals("input ×2, password, key, and «¿Filtrada?»", 5, fields)
        assertEquals(2, Regex("""guard = s\.guard""").findAll(src).count()) // SecretInput in «Cifrar texto» and «Cifrar archivos»
        assertTrue("used(SystemClock.elapsedRealtime())" in code("ui/screens/ScreenGuardWiring.kt"))
    }

    @Test fun `F6 M2 and M7 the decrypted copy is the session's, and the file's name is read on IO`() {
        val src = code("ui/screens/SecurityToolsScreen.kt")
        val screen = src.substringAfter("fun FileCryptoScreen(").substringBefore("@Composable\nprivate fun StrengthBar")
        val callback = screen.substringAfter("val saveDecrypted = ").substringBefore("val ready = vm.decrypted")
        assertTrue("s.takePending()" in callback && "s.isCurrent(copy.run)" in callback)
        assertTrue("No se ha guardado: vuelve a descifrar el archivo." in main("ui/screens/SecurityToolsScreen.kt"))
        assertTrue("onDiscard = { deleteLater(appContext, it) }" in src)
        assertFalse("displayName(" in screen)
        assertTrue(Regex("""withContext\(Dispatchers\.IO\) \{ runCatching \{ displayName\(appContext, uri\) \}""").findAll(src + code("ui/screens/HashLabScreen.kt")).count() >= 2)
    }

    /**
     * 3.0, end of part 1 (RB-3 of the review of task 1.8 bis, everywhere): a row that chooses or marks something is one control
     * for TalkBack, with its name and its state. So no radio button has a click of its own, and no checkbox or switch has one
     * inside a clickable row: the row is selectable or toggleable.
     */
    @Test fun `a row that chooses or marks is one control for TalkBack`() {
        fun problems(src: String): List<String> {
            val lines = src.lines()
            return lines.indices.mapNotNull { i ->
                val control = Regex("""(?<!\w)(RadioButton|Checkbox|Switch)\((?!\))""").find(lines[i])?.groupValues?.get(1) ?: return@mapNotNull null
                val call = lines.drop(i).take(6).joinToString("\n")
                if (Regex("""on(Click|CheckedChange) = null""").containsMatchIn(call.substringBefore("\n"))) return@mapNotNull null
                val inClickableRow = lines.subList(maxOf(0, i - 4), i).any { ".clickable" in it }
                if (control == "RadioButton" || inClickableRow) lines[i].trim() else null
            }
        }
        val found = mainDir("ui/").flatMap { (path, _) -> problems(code(path.substringAfter("app/seguridad/"))).map { "$path: $it" } }
        assertEquals(emptyList<String>(), found)
        assertEquals("it sees one", 1, problems("Row(Modifier.clickable { a = !a }) {\n    Checkbox(checked = a, onCheckedChange = { a = it })").size)
        for ((file, rows) in mapOf("PkActionsScreen.kt" to ".selectable(selected = c.id == contactId, role = Role.RadioButton)", "VaultOrganize.kt" to ".selectable(selected = to == option, role = Role.RadioButton)")) {
            assertTrue(file, rows in code("ui/screens/$file") && ".selectableGroup()" in code("ui/screens/$file"))
        }
        for (file in listOf("VaultPickerScreen.kt", "VaultScreen.kt", "VaultList.kt")) {
            assertTrue(file, Regex("""\.toggleable\(value = [\w.]+, role = Role\.Checkbox\)""").containsMatchIn(code("ui/screens/$file")))
        }
    }

    /** 3.0, task 1.8 bis: the picker shows only what is offered for new things, and what encrypts goes through the same rule. */
    @Test fun `the cipher picker offers the list for new things and both tools encrypt with one of it`() {
        val src = code("ui/screens/SecurityToolsScreen.kt")
        // The only list of all six is the text that says what is detected when decrypting.
        assertEquals(1, Regex("""\bAead\s*\.\s*(entries|values)\b""").findAll(src).count())
        assertTrue("se detecta solo (\${Aead.entries.joinToString(" in src)
        val picker = src.substringAfter("private fun AlgorithmPicker(").substringBefore("@Composable")
        assertTrue("OFFERED_CIPHERS.forEach { a ->" in picker)
        assertTrue("val chosen = offeredOrAes(alg)" in picker)
        // RB-3 of the review of task 1.8 bis: one control per cipher for TalkBack, the whole row, with its name and its state.
        assertTrue("Column(Modifier.selectableGroup()) {" in picker)
        assertTrue(".selectable(selected = a == chosen, role = Role.RadioButton) { onChange(a) }" in picker)
        assertTrue("RadioButton(selected = a == chosen, onClick = null)" in picker)
        assertFalse("clickable" in picker)
        assertTrue("cipherNote(a, forFiles)?.let {" in picker)
        // Each tool says which one it is: only «Cifrar archivos» speaks of large files.
        val text = src.substringAfter("fun TextCryptoScreen(").substringBefore("private fun SeedHelper(")
        val file = src.substringAfter("fun FileCryptoScreen(").substringBefore("private fun StrengthBar")
        assertTrue("AlgorithmPicker(s.alg, forFiles = false)" in text)
        assertTrue("AlgorithmPicker(vm.alg, forFiles = true)" in file)
        assertEquals("its definition and the two tools", 3, Regex("""\bAlgorithmPicker\(""").findAll(src).count())
        assertEquals(
            listOf("val algNow = offeredOrAes(s.alg)", "val algNow = offeredOrAes(alg)"),
            src.lines().map { it.trim() }.filter { Regex("""\bva[lr] algNow\b""").containsMatchIn(it) },
        )
    }

    @Test fun `F6 N5 to N7 the decrypted copy is deleted on IO, the name read is shown, a late success is not`() {
        val src = code("ui/screens/SecurityToolsScreen.kt")
        val vm = src.substringAfter("private class FileCryptoViewModel(").substringBefore("@Composable\nfun FileCryptoScreen(")
        // N5: every deletion in the ViewModel goes through deleteNow (IO, NonCancellable) or deleteLater (the app's scope).
        assertEquals(1, Regex("""\.delete\(\)""").findAll(vm).count())
        assertTrue("withContext(NonCancellable + Dispatchers.IO) { file.delete() }" in vm)
        // N7: a success after a wipe is not shown.
        assertTrue("if (session.isCurrent(run) || !message.first) session.message = message" in vm)
        // N6: «Comprobando el archivo…» also while the name is read.
        assertTrue("if (checking || (source != null && vm.sourceName == null))" in src)
    }

    @Test fun `COV1-2 Laboratorio de hashes cancels the run before, and its button is off while one runs`() {
        val src = code("ui/screens/HashLabScreen.kt")
        assertTrue("job?.cancel()" in src)
        assertTrue("file.finish(mine, hash)" in src)
        assertTrue("digest(chosen, counting) {" in src && "ensureActive()" in src)
        assertTrue("withContext(Dispatchers.IO)" in src)
        assertTrue("enabled = !f.busy" in src)
        assertTrue("TextButton(onClick = vm::cancel)" in src)
        // The HMAC key, the message and the text never reach saved state.
        assertEquals(0, Regex("""rememberSaveable""").findAll(src).count())
        assertTrue("override fun onCleared()" in src && "session.wipe()" in src)
        // Every copy goes through the clearing helper.
        assertFalse("setPrimaryClip" in src || "LocalClipboard" in src)
        assertTrue("copySensitive(context, value)" in src)
        assertTrue("HASH_LAB_NO_MATCH" in src && "No se pudo leer" in main("tools/hashlab/HashLabTexts.kt"))
        // The failure is shown by the screen, not only defined; so is «Lo que no protege».
        assertTrue("if (f.failed) Text(HASH_LAB_FILE_FAILED" in src)
        assertTrue("Text(HASH_LAB_NOT_PROTECTED," in src && "Text(HASH_LAB_NOT_PROTECTED_TITLE" in src)
        // Important 1: the guard of «Cifrar texto» (vault lock, other app, time away) and its note.
        assertTrue("watchAway(session.guard, store, lockAfterMs, awayInOtherApp)" in src)
        assertTrue("GuardEffects(s.guard, lockAfterMs)" in src && "ToolColumn(HASH_LAB_TITLE, onBack, s.guard)" in src)
        assertTrue("AwayNote {" in src && "session.guard.typed()" in src)
        assertTrue("HashLabScreen(vault, lockAfterMs = lockAfterMs, awayInOtherApp = container.awayInOtherApp" in code("ui/AppNavHost.kt"))
        // The over-limit note sits under each field, the algorithm change never re-reads a file, and progress is the last run's.
        assertEquals(6, Regex("""TooLongNote\(""").findAll(src).count()) // the definition and one note per field
        assertTrue("HashLabSession(ComposeCells, SystemClock.elapsedRealtime()) { job?.cancel(); job = null }" in src)
        // Branch review C, M-1: only the run started last writes its progress and size; the session refuses an older one,
        // also after a wipe (HashLabSessionTest).
        assertTrue("session.progress(mine, n)" in src && "session.sized(mine, size)" in src && "val mine = session.startFile()" in src)
    }

    @Test fun `Laboratorio clasico has the guard of the other tools, bounded fields and the clearing copy`() {
        val src = code("ui/screens/ClassicLabScreen.kt")
        // Typed text never reaches saved state; the ViewModel wipes it on being cleared.
        assertEquals(0, Regex("""rememberSaveable""").findAll(src).count())
        assertTrue("override fun onCleared()" in src && "session.wipe()" in src)
        // The guard of «Cifrar texto» (vault lock, other app, time away) and its note, wired from the navigation.
        assertTrue("watchAway(session.guard, store, lockAfterMs, awayInOtherApp)" in src)
        assertTrue("GuardEffects(s.guard, lockAfterMs)" in src && "ToolColumn(CLASSIC_TITLE, onBack, s.guard)" in src)
        assertTrue("AwayNote {" in src && "session.guard.typed()" in src)
        assertTrue("ClassicLabScreen(vault, lockAfterMs = lockAfterMs, awayInOtherApp = container.awayInOtherApp" in code("ui/AppNavHost.kt"))
        // Every field is bounded, and every copy goes through the clearing helper.
        assertTrue("MAX_CLASSIC_CHARS" in src && "MAX_CLASSIC_KEY_CHARS" in src && "vm.limited(" in src)
        // M-3: no field refuses a paste silently, and the rotors and reflector are in the wiped session (M-4).
        assertFalse("vm.limited(null" in src)
        // N-4: the over-limit note goes with a tab change and with leaving the screen.
        assertTrue("fun chooseTab(i: Int) {\n        tab = i\n        refused = null" in src && "onDispose { vm.clearRefused() }" in src)
        assertEquals(5, Regex("""KeyTooLong\(vm, ClassicLabViewModel\.Field""").findAll(src).count())
        assertTrue("s.rotors" in src && "s.reflector" in src && "vm.rotors" !in src)
        assertFalse("setPrimaryClip" in src || "LocalClipboard" in src)
        assertTrue("copySensitive(context, value)" in src)
        // The visible notice, word for word, and the entry in Herramientas.
        assertTrue("Text(CLASSIC_NOTICE)" in src)
        assertTrue("Son cifrados históricos, rotos desde hace décadas: no protegen nada. Sirven para aprender cómo funcionaban." in main("tools/classic/ClassicTexts.kt"))
        assertTrue("Tool(\"tools/classic\"" in code("tools/ToolCatalog.kt")) // 2.0, task 10: the list moved out of ui/
    }

    @Test fun `Repartir un secreto has the guard of the other tools, runs off the main thread and copies with clearing`() {
        val src = code("ui/screens/SecretShareScreen.kt")
        // Nothing secret reaches saved state; the ViewModel wipes the session on being cleared, and a wipe stops the run.
        assertEquals(0, Regex("""rememberSaveable""").findAll(src).count())
        assertTrue("override fun onCleared()" in src && "session.wipe()" in src)
        assertTrue("val session: SecretShareSession = SecretShareSession(ComposeCells, SystemClock.elapsedRealtime()) { runs.stop() }" in src)
        assertTrue("private val runs: SecretShareRuns = SecretShareRuns(session, viewModelScope)" in src)
        // The guard of «Cifrar texto» (vault lock, other app, time away) and its note, wired from the navigation.
        assertTrue("watchAway(session.guard, store, lockAfterMs, awayInOtherApp)" in src)
        assertTrue("GuardEffects(s.guard, lockAfterMs)" in src && "ToolColumn(SHARE_TITLE, onBack, s.guard)" in src)
        assertTrue("AwayNote {" in src && "session.guard.typed()" in src)
        assertTrue("SecretShareScreen(vault, lockAfterMs = lockAfterMs, awayInOtherApp = container.awayInOtherApp" in code("ui/AppNavHost.kt"))
        assertTrue("composable(\"tools/share-secret\")" in code("ui/AppNavHost.kt"))
        assertTrue("Tool(\"tools/share-secret\", \"🧩\", SHARE_TITLE, SHARE_SUBTITLE)" in code("tools/ToolCatalog.kt"))
        // PBKDF2 off the main thread (SecretShareRuns, tested in SecretShareRunsTest), each run on a snapshot of the form.
        assertTrue("val r = splitRequest(s.secretInput, isPhrase = !hexInput, s.passphrase, s.groupThreshold, s.groups, words)" in src)
        assertTrue("val r = combineRequest(s.typedParts, s.passphrase)" in src)
        assertTrue("runs.split({ check -> slip.splitSecret(master, pass, r.groupThreshold, r.groups, check = check) })" in src)
        assertTrue("runs.combine({ check -> slip.combineShares(r.parts, pass, check) }) { pass.fill('\\u0000') }" in src)
        assertTrue("master.fill(0)" in src)
        assertFalse("Dispatchers.Default" in src)
        assertTrue("work: CoroutineDispatcher = Dispatchers.Default" in main("tools/slip39/SecretShareRuns.kt"))
        // The word lists are read on IO.
        assertTrue("withContext(Dispatchers.IO)" in src && "\"slip39_english.txt\"" in src)
        // Every field is bounded, and every copy goes through the clearing helper.
        for (max in listOf("SHARE_MAX_SECRET_CHARS", "SHARE_MAX_PARTS_CHARS", "SLIP39_MAX_PASSPHRASE_CHARS", "SHARE_MAX_NUMBER_CHARS")) {
            assertTrue(max, "vm.limited(SecretShareViewModel.Field." in src && max in src)
        }
        assertFalse("setPrimaryClip" in src || "LocalClipboard" in src)
        assertEquals(2, Regex("""copySensitive\(context, value\)""").findAll(src).count())
        // The warning in its own card before the parts, and what the tool does not protect.
        assertTrue(src.indexOf("Text(SHARE_WARNING)") in 0 until src.indexOf("val parts = s.parts ?: return"))
        assertTrue("Text(SHARE_NOT_PROTECTED)" in src && "Text(SHARE_RESULT_NOTE" in src)
        // Review I-1: the phrase of the recovered bytes carries its note, between the phrase and «Copiar».
        assertTrue("Output(context, phrase, note = SHARE_RESULT_PHRASE_NOTE)" in src)
        val output = src.substringAfter("private fun Output(").substringBefore("\n}\n")
        assertTrue(output, output.indexOf("note?.let { Text(it") in 0 until output.indexOf("copySensitive(context, value)"))
        assertTrue(
            ("\"Esta es la frase BIP-39 de estos bytes. Si las partes vienen de una cartera, el secreto es su semilla y esta frase \" +\n" +
                "        \"daría otra cartera distinta: usa la frase solo si repartiste una frase BIP-39.\"") in main("tools/slip39/SecretShareTexts.kt"),
        )
        val texts = main("tools/slip39/SecretShareTexts.kt")
        assertTrue(
            ("\"Estas partes no son una copia SLIP-39 de cartera. Metidas en una cartera de hardware como recuperación SLIP-39 \" +\n" +
                "        \"darían otra cartera distinta. Recomponlas en Clavero o con una herramienta SLIP-0039 que devuelva la entropía.\"") in texts,
        )
        // checkAssets fails the build if the list is not in the APK.
        var dir: File? = File(".").absoluteFile
        while (dir != null && !File(dir, "app/build.gradle.kts").isFile) dir = dir.parentFile
        val gradle = File(dir, "app/build.gradle.kts").readText()
        val anchor = "val checkAssets = tasks.register(\"checkAssets\")"
        assertTrue("app/build.gradle.kts must declare $anchor", anchor in gradle)
        val task = gradle.substringAfter(anchor).substringBefore("tasks.named(\"check\")")
        assertTrue(task, "\"slip39_english.txt\"" in task.substringAfter("val wordLists = listOf(").substringBefore(")"))
    }

    @Test fun `Comprobar una copia has the guard of the other tools, stops its run and changes neither the vault nor a copy`() {
        val src = code("ui/screens/BackupCheckScreen.kt")
        // Nothing secret reaches saved state; the ViewModel wipes the session on being cleared, and a wipe stops the run.
        assertEquals(0, Regex("""rememberSaveable""").findAll(src).count())
        assertTrue("override fun onCleared()" in src && "session.wipe()" in src)
        assertTrue("val session: BackupCheckSession = BackupCheckSession(ComposeCells, SystemClock.elapsedRealtime()) { stopAll() }" in src)
        assertTrue("private val runs: BackupCheckRuns = BackupCheckRuns(session, viewModelScope, lockEpoch = { store.lockEpoch }) { report, since ->" in src)
        // 2.0, task 8: the one thing it keeps in the vault, the date of the check of a copy of it (compared in the store with
        // the vault's own tag, refused after a lock since the run started): a bookkeeping save, no copy, no setting.
        assertTrue("store.recordBackupChecked(report.vaultTag, since)" in src)
        assertEquals(1, Regex("""store\.recordBackupChecked""").findAll(src).count())
        // The guard of «Cifrar texto» (vault lock, other app, time away) and its note, wired from the navigation.
        assertTrue("watchAway(session.guard, store, lockAfterMs, awayInOtherApp)" in src)
        assertTrue("GuardEffects(s.guard, lockAfterMs)" in src && "ToolColumn(BACKUP_CHECK_TITLE, onBack, s.guard)" in src)
        assertTrue("AwayNote {" in src && "session.guard.typed()" in src && "Text(BACKUP_CHECK_STOPS_NOTE" in src)
        // What the check does not prove, always on screen.
        assertTrue("Text(BACKUP_CHECK_NOT_PROVEN," in src)
        // The password leaves the field as a CharArray the run owns and zeroes (BackupCheckSessionTest).
        assertTrue("val master = session.password.toCharArray()" in src && "session.password = \"\"" in src && "runs.start(master)" in src)
        assertTrue("master?.fill('\\u0000')" in code("vault/BackupCheckSession.kt") && "password.fill('\\u0000')" in code("vault/BackupCheckSession.kt"))
        // checkBackup on IO, in cacheDir/comprobar/ (one folder per run, BackupCheckTest).
        assertTrue("withContext(Dispatchers.IO)" in src && "checkBackup(it.buffered(), pw, dir)" in src && "File(appContext.cacheDir, BACKUP_CHECK_DIR)" in src)
        // A lock of the vault and leaving the app (not a rotation) stop the run going on.
        assertTrue("if (wasOpen && !open) runs.stop()" in src)
        assertTrue("LifecycleEventEffect(Lifecycle.Event.ON_STOP) { if (activity?.isChangingConfigurations != true) vm.leftApp() }" in src)
        // The screen reads the vault's state and its lock count and, for the picker, touches it (the idle count and the
        // A11 clock mark, as «Importar copia»); none of its files changes the vault, a setting, the fingerprint or a copy.
        assertEquals(setOf("state", "lockEpoch", "touch", "recordBackupChecked"), Regex("""\bstore\.(\w+)""").findAll(src).map { it.groupValues[1] }.toSet())
        // m3: the picker as «Importar copia»'s (VaultBackup.kt): the vault stays open while it is on top, the time away
        // counts from the tap, and the flag goes back if the picker never opened (MainActivity.onStart takes it back).
        // The four steps in this order, whatever the spacing and line breaks.
        val flat = src.replace(Regex("""\s+"""), " ")
        assertTrue(
            flat,
            ("VaultLock.keepOpenOnce = true store.touch() pickerError = pick.launchOrError(arrayOf(\"*/*\")) " +
                "if (pickerError != null) VaultLock.keepOpenOnce = false") in flat,
        )
        val importer = code("ui/screens/VaultBackup.kt").substringAfter("import = {").substringBefore("changeMaster = ")
        assertTrue(importer, "VaultLock.keepOpenOnce = true" in importer && "store.touch()" in importer && "importer.launchOrError(arrayOf(\"*/*\"))" in importer)
        assertEquals(1, Regex("""store\.touch\(\)""").findAll(src).count())
        assertEquals(1, Regex("""keepOpenOnce = true""").findAll(src).count())
        assertTrue("VaultLock.keepOpenOnce = false" in code("MainActivity.kt").substringAfter("override fun onStart()").substringBefore("override fun "))
        val files = listOf(src, code("vault/BackupCheck.kt"), code("vault/BackupCheckSession.kt"))
        val writes = listOf(
            "importReplace", "exportBackup", "upsert(", "addAll(", "addAttachment", "removeAttachment", "changeMaster", "destroy(",
            "VaultStore(", "SettingsStore", "settings", ".update(", "openOutputStream", "writeBackup", "BiometricVault", "autoBackup",
            "AutoBackup", "writeText", "writeBytes", "vault.bin",
        )
        for (file in files) for (w in writes) assertFalse(w, w in file)
        for (w in listOf("keepOpenOnce", "touch()")) for (file in files.drop(1)) assertFalse(w, w in file)
        assertFalse("VaultStore" in code("vault/BackupCheck.kt") || "VaultStore" in code("vault/BackupCheckSession.kt"))
        // The row in Ajustes, the route, and the leftovers of a run cut short go at start.
        assertTrue("onClick = onCheckBackup" in code("ui/screens/SettingsScreen.kt") && "Text(BACKUP_CHECK_TITLE)" in code("ui/screens/SettingsScreen.kt"))
        assertTrue("composable(\"settings/check-backup\")" in code("ui/AppNavHost.kt"))
        assertTrue("BackupCheckScreen(vault, lockAfterMs = lockAfterMs, awayInOtherApp = container.awayInOtherApp, onBack = backOnce(nav))" in code("ui/AppNavHost.kt"))
        assertTrue("removeBackupCheckLeftovers(File(cacheDir, BACKUP_CHECK_DIR))" in code("Arranque.kt") && "borrarRestos(cacheDir, container.shareTemp)" in code("SeguridadApp.kt"))
        assertTrue("const val BACKUP_CHECK_TITLE = \"Comprobar una copia\"" in main("vault/BackupCheckTexts.kt"))
        // The import uses the same checks (BackupCheck.kt), so they cannot drift apart.
        val store = code("vault/VaultStore.kt")
        // RT-21, part a: in [VaultCrypto.afterMasterUnlockWithData]'s prepare, on the data about to be written.
        // Round 2, point 8 (R5): one function of checks for both, on what the import would seal.
        assertTrue("checkCopyData(data)" in store && "attachmentInCopy(it, backup.first)" in store)
        assertTrue("VaultCrypto.readAsImported(incoming, dek, copy = true).also { checkCopyData(it.imported) }" in code("vault/BackupCheck.kt"))
    }

    /** Ruling R3: no other product's brand in a user-visible text; the licence's attribution lives on the Licencias screen. */
    @Test fun `no wallet brand appears in the app's texts outside the licences`() {
        var dir: File? = File(".").absoluteFile
        var root: File? = null
        while (dir != null && root == null) {
            File(dir, "app/src/main/java").takeIf { it.isDirectory }?.let { root = it }
            dir = dir.parentFile
        }
        val brands = Regex("(?i)trezor|keystone|satoshilabs")
        val found = root!!.walkTopDown().filter { it.isFile && it.extension == "kt" && it.name != "LicensesScreen.kt" }
            .filter { brands.containsMatchIn(it.readText()) }.map { it.name }.toList()
        assertEquals(emptyList<String>(), found)
        assertTrue("SatoshiLabs" in main("ui/screens/LicensesScreen.kt"))
    }

    @Test fun `HERR-1 Limpiar foto passes its cancellation to the readers`() {
        val src = code("ui/screens/PhotoCleanScreen.kt")
        assertTrue("PhotoCleaner.inspect(bytes, check)" in src && "PhotoCleaner.clean(bytes, check)" in src)
    }

    @Test fun `ANDROID-1 a deleted share copy has its URI permission revoked`() {
        assertTrue("revokeUriPermission" in code("android/ImageShare.kt"))
        assertTrue("revokeSharedCopy" in code("SeguridadApp.kt"))
    }

    /**
     * [src] with every comment and the inside of every string literal turned into spaces: same length and same line
     * breaks, so an index found in [src] is the same here, and a parenthesis or brace inside a text is not counted.
     */
    private fun blank(src: String): String {
        val out = StringBuilder(src)
        var i = 0
        fun clear(from: Int, to: Int) { for (k in from until to) if (out[k] != '\n') out[k] = ' ' }
        while (i < src.length) {
            when {
                src.startsWith("//", i) -> { val e = src.indexOf('\n', i).let { if (it < 0) src.length else it }; clear(i, e); i = e }
                src.startsWith("/*", i) -> {
                    var depth = 0
                    var j = i
                    while (j < src.length) {
                        if (src.startsWith("/*", j)) { depth++; j += 2 } else if (src.startsWith("*/", j)) { depth--; j += 2; if (depth == 0) break } else j++
                    }
                    clear(i, j); i = j
                }
                src.startsWith("\"\"\"", i) -> { val e = src.indexOf("\"\"\"", i + 3).let { if (it < 0) src.length else it + 3 }; clear(i + 3, e - 3); i = e }
                src[i] == '"' -> {
                    var j = i + 1
                    while (j < src.length && src[j] != '"') j += if (src[j] == '\\') 2 else 1
                    clear(i + 1, j); i = j + 1
                }
                src[i] == '\'' -> {
                    var j = i + 1
                    while (j < src.length && src[j] != '\'') j += if (src[j] == '\\') 2 else 1
                    clear(i + 1, j); i = j + 1
                }
                else -> i++
            }
        }
        return out.toString()
    }

    /** The index just past the bracket that closes the one at [open] in blanked code [b]. */
    private fun closing(b: String, open: Int): Int {
        val o = b[open]
        val c = if (o == '(') ')' else '}'
        var depth = 0
        for (k in open until b.length) {
            if (b[k] == o) depth++ else if (b[k] == c) { depth--; if (depth == 0) return k + 1 }
        }
        error("Unbalanced ${o} at $open")
    }

    /** The call at [at] (its name) up to the end of its arguments and of a trailing lambda, in blanked code [b]. */
    private fun callRange(b: String, at: Int): IntRange {
        val paren = b.indexOf('(', at)
        var end = closing(b, paren)
        var k = end
        while (k < b.length && b[k].isWhitespace()) k++
        if (k < b.length && b[k] == '{') end = closing(b, k)
        return at until end
    }

    /** Whether [index] of [src] is inside the content lambda of a call to [call]. */
    private fun insideCall(src: String, call: String, index: Int): Boolean {
        val b = blank(src)
        return Regex("""\b$call\b""").findAll(b).any { m ->
            val start = m.range.first
            if (start >= index || b.lastIndexOf("fun ", start).let { it >= 0 && b.substring(it + 4, start).isBlank() }) return@any false
            var k = m.range.last + 1
            while (k < b.length && b[k].isWhitespace()) k++
            if (k < b.length && b[k] == '(') { k = closing(b, k); while (k < b.length && b[k].isWhitespace()) k++ }
            k < b.length && b[k] == '{' && index in k until closing(b, k)
        }
    }

    @Test fun `ANDROID-3 every dialog and menu window of the app filters obscured touches`() {
        val root = mainDir()
        val window = Regex("""\b(AlertDialog|BasicAlertDialog|Dialog|DropdownMenu|ExposedDropdownMenu|ModalBottomSheet|Popup|DatePickerDialog)\(""")
        val missing = mutableListOf<String>()
        var windows = 0
        root.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { f ->
            val src = f.readText()
            val b = blank(src)
            for (m in window.findAll(b)) {
                val before = b.substring(b.lastIndexOf('\n', m.range.first) + 1, m.range.first)
                if (before.trimStart().startsWith("import") || before.trimEnd().endsWith("fun")) continue
                windows++
                val range = callRange(b, m.range.first)
                if ("FilterObscuredTouches()" !in b.substring(range.first, range.last + 1)) {
                    missing += "${f.name}:${src.substring(0, m.range.first).count { it == '\n' } + 1} ${m.groupValues[1]}"
                }
            }
        }
        assertTrue("Too few dialogs found: $windows", windows >= 15)
        assertTrue("Windows without FilterObscuredTouches():\n" + missing.joinToString("\n"), missing.isEmpty())
    }

    private fun mainDir(): File {
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            val f = File(dir, "app/src/main/java/app/seguridad")
            if (f.isDirectory) return f
            dir = dir.parentFile
        }
        error("app/src/main/java/app/seguridad not found")
    }

    @Test fun `the source helpers see through texts and comments`() {
        val src = "AlertDialog(text = { Text(\"a ) b\") /* ) */ }) // )\nNoCopy(Modifier) { Field(\"x\") }\nOther { \"y\" }"
        assertEquals(src.length, blank(src).length)
        assertEquals(0 until src.indexOf(" // )"), callRange(blank(src), 0))
        assertTrue(insideCall(src, "NoCopy", src.indexOf("\"x\"")))
        assertFalse(insideCall(src, "NoCopy", src.indexOf("\"y\"")))
    }

    @Test fun `TECLADO-1 NoCopy filters the new text menu and keeps the old toolbar`() {
        val src = main("ui/theme/Components.kt")
        val b = blank(src)
        val noCopy = callRange(b, b.indexOf("fun NoCopy("))
        val body = b.substring(noCopy.first, noCopy.last + 1)
        assertTrue("the new menu (Compose foundation 1.9+)", "filterTextContextMenuComponents(" in body)
        assertTrue("with the tested allow-list", "keptInNoCopyMenu" in code("ui/theme/Components.kt"))
        assertTrue("the old menu", "LocalTextToolbar provides" in body)
        assertTrue("F4 review M1: keyboard copy and cut", "onPreviewKeyEvent" in body && "isCopyOrCutKey(" in body)
    }

    @Test fun `TECLADO-2 the plain texts of Cifrar para and Firmar and every password field are inside NoCopy`() {
        val pk = main("ui/screens/PkActionsScreen.kt")
        for (label in listOf("\"Texto a cifrar\"", "\"Texto a firmar\"")) {
            val at = pk.indexOf(label)
            assertTrue("$label not found", at >= 0)
            assertTrue("$label outside NoCopy", insideCall(pk, "NoCopy", at))
        }
        // The master password (create, unlock, the contacts prompt) and every other PasswordField, also after «Ver».
        val comp = main("ui/theme/Components.kt")
        val field = comp.indexOf("OutlinedTextField(", comp.indexOf("fun PasswordField("))
        assertTrue(field > 0)
        assertTrue("PasswordField outside NoCopy", insideCall(comp, "NoCopy", field))
    }

    @Test fun `TECLADO-3 a copy found on reopening is cleared by its time, also when the app was closed before`() {
        val src = code("android/Clipboard.kt")
        assertTrue("ownCopyClearDelay(" in src)
        // F4 review M3: both timers use the same rule.
        assertEquals(2, Regex("""wipeOwnCopy\(""").findAll(src).count())
        // F4 re-review N1: the clip's text is read only inside the check, which runs only under our label.
        val clip = main("android/Clipboard.kt")
        val read = clip.indexOf("cm.primaryClip?.getItemAt")
        assertTrue(read > 0)
        assertTrue("the text read must be inside wipeOwnCopy's check", insideCall(clip, "wipeOwnCopy", read))
        assertEquals("one read of the clip's content", 1, Regex("""\.primaryClip\b""").findAll(code("android/Clipboard.kt").substringBefore("fun readClipboardText")).count())
        // F4 review M2: the process-wide timer must not hold the Activity.
        val b = blank(main("android/Clipboard.kt"))
        val stale = callRange(b, b.indexOf("fun clearStaleCopy("))
        val body = b.substring(stale.first, stale.last + 1)
        assertTrue("applicationContext.getSystemService(ClipboardManager" in body)
        assertFalse(Regex("""[^.]context\.getSystemService""").containsMatchIn(body))
        assertTrue("clearStaleCopy(this)" in code("MainActivity.kt"))
    }

    /**
     * 3.0, R34-2: every phone of the 3.0 has EXTRA_IS_SENSITIVE, so a copy is always marked before it reaches the clipboard,
     * and the A14 notice (Android 8 to 12) is gone: no dialog, no copy kept waiting, no setting.
     */
    @Test fun `A14 a secret is copied at once, always marked as sensitive`() {
        val src = code("android/Clipboard.kt")
        assertTrue("    copyMarked(context, text)\n    onCopied?.invoke()\n" in src)
        val body = src.substringAfter("private fun copyMarked(").substringBefore("\n}")
        val mark = body.indexOf("    clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }\n")
        assertTrue(body, mark > 0 && mark < body.indexOf("    cm.setPrimaryClip(clip)\n"))
        assertEquals("one way into the clipboard for a secret", 1, Regex("""setPrimaryClip\(""").findAll(src).count())
        // A 2FA code is worked out at the copy, and what follows it runs only if there was one.
        assertTrue("copySensitive(context, produce() ?: return, onCopied)" in src)
        val left = mainDir().walkTopDown().filter { it.isFile && it.extension == "kt" }
            .filter { Regex("(?i)clipboard_?(history_?)?notice|copyOrAskNotice|A14\\b").containsMatchIn(it.readText()) }.map { it.name }.toList()
        assertEquals(emptyList<String>(), left)
    }

    @Test fun `COV2-5 the clipboard texts come from ToolTexts and say this phone only`() {
        val tools = code("ui/screens/ToolsScreen.kt")
        assertTrue("clipboardAboutText(settings.clipboard.seconds)" in tools)
        assertFalse("lo que copias se borra del portapapeles a los" in tools)
        val settings = code("ui/screens/SettingsScreen.kt")
        assertTrue("Hint(CLIPBOARD_CLEAR_HINT)" in settings)
        assertFalse("Solo se borra si sigue" in settings)
    }

    @Test fun `CRY-B01 the app's client checks the chain Android validated, and fails closed without the server's name`() {
        assertTrue("trustedChainOf = { androidTrustedChain(it) }" in code("SeguridadApp.kt"))
        assertTrue("secureClient(appVersion, trustedChainOf)" in code("AppContainer.kt"))
        val src = code("android/TrustedChain.kt")
        assertTrue("X509TrustManagerExtensions(system)" in src)
        assertTrue("checkServerTrusted(chain, authType, host)" in src)
        assertTrue(Regex("""if \(host == null\) throw CertificateException\(""").containsMatchIn(src))
        // Review round 1, minor 1: a system trust manager it cannot take refuses every connection; the app does not close.
        assertTrue(Regex("""catch \(e: IllegalArgumentException\) \{\s*return \{ _, _, _ -> throw CertificateException\(""").containsMatchIn(src))
    }

    @Test fun `Importar de otra app holds what it read in a ViewModel, reads the file once and drops all on lock or back`() {
        val src = code("ui/screens/ImportScreen.kt")
        val flat = src.replace(Regex("""\s+"""), " ")
        // Nothing read, typed or planned reaches saved state; leaving the screen wipes it; a wipe stops what runs.
        assertEquals(0, Regex("""rememberSaveable""").findAll(src).count())
        assertTrue("override fun onCleared()" in src && "session.wipe()" in src)
        assertTrue("val session: ImportSession = ImportSession(ComposeCells, SystemClock.elapsedRealtime()) { stopAll() }" in src)
        // The guard of the other tools, plus any lock of the vault (not only the «PIN y códigos» rule).
        assertTrue("watchAway(session.guard, store, lockAfterMs, awayInOtherApp)" in src && "GuardEffects(s.guard, lockAfterMs)" in src)
        assertTrue("store.state.collect { session.vaultStateIs(it is VaultState.Unlocked) }" in flat)
        assertTrue("session.guard.typed()" in src && "Text(IMPORT_WIPE_NOTE" in src)
        assertTrue("usedFor(s.guard)" in flat && "touchesVault(store)" in src && "VaultIdleLock(store)" in src)
        // Owner's decision (a): at most one byte past the limit, on IO, cancellable; (b): the document is opened once.
        assertTrue(".readAtMost(IMPORT_MAX_BYTES + 1)" in flat && "withContext(Dispatchers.IO)" in src)
        assertEquals(1, Regex("""openInputStream\(""").findAll(src).count())
        assertTrue("StopOnCancel(raw) { reading.ensureActive() }" in src && "check()" in src)
        // R11b: the reader off the main thread, and OutOfMemoryError caught around that one call only.
        assertEquals(1, Regex("""\breadImport\(""").findAll(src).count())
        assertEquals(1, Regex("""OutOfMemoryError""").findAll(src).count())
        assertTrue(flat, "val read = { try { readImport(bytes, pw) } catch (e: OutOfMemoryError) { null } }" in flat)
        // R38: with a password the read may derive a key, one large derivation at a time in the app (KdfLock).
        assertTrue(flat, "if (pw == null) withContext(Dispatchers.Default) { read() } else KdfLock.derive(Dispatchers.Default, read)" in flat)
        // The password is a CharArray zeroed however the read ends; one KDF at a time (SingleRun), released when it ends.
        assertTrue("pw?.fill('\\u0000')" in src && "IMPORT_KDF_RUN.start()" in src && "ticket?.release()" in src)
        assertTrue("bytes?.fill(0)" in code("imports/ImportSession.kt") || "it.fill(0)" in code("imports/ImportSession.kt"))
        // The plan only from one snapshot (entries and revision read together, as planImport does, kept for the
        // estimate); the confirmation only through ImportFlow, which a back does not cut (a lock before the save
        // cancels it, ruling R37: VaultStoreImportTest and AutoBackupImportCopyTest).
        // Round 3, RT-27 (authorised by the controller, consulta del punto 3): the plan through its wrapper of no memory.
        assertTrue("val snap = store.importSnapshot()" in src && "planMergeOrNoMemory(read, snap.entries, snap.revision)" in src)
        assertEquals(1, Regex("""planMergeOrNoMemory\(""").findAll(src).count())
        assertEquals("the revision only from the snapshot", 1, Regex("""\.revision\b""").findAll(src).count())
        assertTrue("ImportFlow(" in src && "store.applyImport(plan, default, overrides, sinceLock = since)" in src && "withContext(NonCancellable)" in src)
        // Ruling R66: both saves (confirm and copyTo) record the lock epoch when saving starts and pass it on.
        assertEquals(2, Regex("""val since = store\.lockEpoch""").findAll(src).count())
        assertEquals(2, Regex("""applyImport\(plan, default, overrides, sinceLock = since\)""").findAll(src).count())
        assertTrue("copyBeforeImport()" in src)
        // Both pickers as «Importar copia»: the vault stays open while one is on top; the flag goes back if none opened.
        assertTrue(flat, ("VaultLock.keepOpenOnce = true store.touch() pickerError = pick.launchOrError(arrayOf(\"*/*\")) " +
            "if (pickerError != null) VaultLock.keepOpenOnce = false") in flat)
        assertTrue(flat, ("VaultLock.keepOpenOnce = true store.touch() pickerError = createCopy.launchOrError(importCopyFileName(LocalDateTime.now())) " +
            "if (pickerError != null) VaultLock.keepOpenOnce = false") in flat)
        // M-3: both pickers are registered before the locked return (a result after process death still arrives, and a
        // created document is then deleted); a file picked while locked is not read.
        val screen = src.substringAfter("fun ImportScreen(")
        val lockedReturn = screen.indexOf("if (state !is VaultState.Unlocked) {")
        assertTrue(lockedReturn > 0)
        for (picker in listOf("val pick = rememberDocumentPicker(", "val createCopy = rememberDocumentPicker(")) {
            assertTrue(picker, screen.indexOf(picker) in 0 until lockedReturn)
        }
        assertTrue("if (uri != null && store.state.value is VaultState.Unlocked) vm.pick(uri)" in src)
        // Round 2, minor 1: the estimate's fallback claims nothing about the tags.
        assertTrue("PreviewEstimate(0L, null, 0)" in src && "emptySet()" !in src)
        // M-5: «Elegir otro archivo» on the password step opens the picker, as on the other steps.
        assertTrue(flat, "OutlinedButton(onClick = { vm.cancel() launchPick() }" in flat)
        // R18: the vault's tag chips are lazy.
        assertTrue("LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(result.tags, key = { lazyKey('t', it) })" in code("ui/screens/VaultList.kt").replace(Regex("""\s+"""), " "))
        // A document created for the copy and not used (refused, failed) is deleted, never left empty.
        assertTrue("discardDocumentNow(appContext, uri)" in src)
        // «Quitar el archivo exportado»: the document picked in this run, once, after an import; the provider asked first.
        assertEquals(1, Regex("""DocumentsContract\.deleteDocument\(""").findAll(src).count())
        assertTrue("FLAG_SUPPORTS_DELETE" in src && "DocumentsContract.isDocumentUri(" in src && "session.takeRemovable()" in src)
        // Owner's decision (c): what comes from the file is plain text; never a link, an intent, HTML or an annotation.
        for (file in listOf(src, code("imports/ImportSession.kt"))) {
            for (w in listOf("openUri", "UriHandler", "Linkify", "LinkAnnotation", "ACTION_VIEW", "fromHtml", "AnnotatedString", "ClickableText", "startActivity", "Log.")) {
                assertFalse(w, w in file)
            }
        }
        assertTrue(Regex("""plainReportText\(""").findAll(src).count() >= 5)
        // The entry in the vault's menu, next to «Importar copia», and its route.
        val vault = code("ui/screens/VaultScreen.kt")
        assertTrue(vault.indexOf("Text(IMPORT_TITLE)") > vault.indexOf("Text(\"Importar copia\")"))
        assertTrue("composable(\"vault/import\")" in code("ui/AppNavHost.kt"))
        assertTrue(
            "ImportScreen(vault, container.autoBackup::copyBeforeImport, lockAfterMs = lockAfterMs, awayInOtherApp = container.awayInOtherApp, onBack = backOnce(nav))" in
                code("ui/AppNavHost.kt"),
        )
    }

    /**
     * Ruling R9: a title, user, URL, service, account or tag is stored as it was read or typed, and SHOWN through
     * plainReportText (controls become spaces, bidi and invisible characters go) wherever it appears: the lists, the
     * entry's header and fields, the dialogs that name it, the 2FA QR, «Salud» and the contacts. Editing fields keep
     * the stored text.
     */
    @Test fun `R9 every title, user, URL, service, account and tag shown goes through plainReportText`() {
        val pins = mapOf(
            "ui/screens/VaultList.kt" to listOf(
                "label = { Text(\"#\${plainReportText(t)}\", color = tagTextColor(tagColors[t])) }",
                // 2.0, task 4: the views, the folders' crumb and the dragged entry.
                "label = { Text(\"👁 \${plainReportText(v.name)}\") }",
                "folderCrumb(folderPath(folders, id).map { plainReportText(it.name) })",
                "Text(plainReportText(d.entry.title, 40)",
                // 2.0, task 6: the confirmations of the trash and the messages that name an entry.
                "TrashConfirm(moveToTrashTitle(plainReportText(e.title))",
                "moveSelectedToTrashTitle(shown.size, plainReportText(shown.first().title))",
                "message(duplicatedText(plainReportText(it.title)))",
            ),
            // 2.0, task 6: «Ver en grande» names its entry.
            "ui/screens/BigPasswordScreen.kt" to listOf("plainReportText(entry!!.title) to it"),
            // 2.0, task 6: the row of the list (its title, line, folder and tags; the menu names it).
            "ui/screens/EntryRow.kt" to listOf(
                "val title = plainReportText(e.title)",
                "Text(title, maxLines = 1",
                "if (sub.isNotBlank()) Text(plainReportText(sub)",
                "Text(\"📁 \" + plainReportText(it.name, 30)",
                "e.tags.take(3).forEach { t -> Text(\"#\${plainReportText(t)}\"",
                "contentDescription = rowMenuLabel(title)",
                "copyPasswordOffer(plainReportText(entry.title))",
            ),
            "ui/screens/VaultOrganize.kt" to listOf(
                "\"📁 \${plainReportText(f.name)} (\${counts[f.id] ?: 0})\"",
                "moveToTitle(plainReportText(e.title))",
                "folderDeleteTitle(plainReportText(f.name))",
                "\"#\${plainReportText(t)} · ",
                "Text(\"👁 \${plainReportText(v.name)}\"",
            ),
            "ui/screens/VaultEntryScreen.kt" to listOf(
                "BackScaffold(\"\${typeIcon(entry.type)} \${plainReportText(entry.title)}\", onBack, snackbarHost",
                "Field(\"Usuario\", entry.username, plain = true,",
                "Field(\"Web\", entry.url, plain = true,",
                "folderCrumb(path.map { plainReportText(it.name) })",
                // Round 2, informative 2: through fieldShownText (EntryFields.kt), which marks only a wifi's name.
                "Text(if (shown) fieldShownText(value, plain, marked) else",
                "entry.tags.map { \"#\${plainReportText(it)}\" }",
                "Text(moveToTrashTitle(plainReportText(entry.title)))",
                "\${plainReportText(entries.single().title)}",
                "entries.joinToString(\", \") { plainReportText(it.title) }",
                "store.duplicate(entry.id, since)?.let { it.id to plainReportText(it.title) }",
            ),
            // 2.0, task 3: the trash and the versions of an entry.
            "ui/screens/TrashScreen.kt" to listOf(
                "Text(\"\${typeIcon(e.type)} \${plainReportText(e.title)}\", maxLines = 2",
                "Text(trashDeleteForeverTitle(plainReportText(e.title)))",
            ),
            "ui/screens/EntryHistoryScreen.kt" to listOf(
                "BackScaffold(\"\$HISTORY_TITLE · \${plainReportText(entry.title)}\", onBack)",
                "Text(\"\${typeIcon(e.type)} \${plainReportText(e.title)}\")",
                // Branch review, C m-3: with the copy that ends the offer of «Copiar contraseña».
                "Field(\"Usuario\", e.username, plain = true, onCopied = onCopied)",
                "Field(\"Web\", e.url, plain = true, onCopied = onCopied)",
                "Text(historyClearTitle(plainReportText(entry.title)))",
            ),
            // 2.0, task 5: the names of the fields (a copy brings any), the expiry line and the duplicate's title.
            "ui/screens/EntryFields.kt" to listOf(
                "plain -> plainReportText(value, value.length)",
                "Field(plainReportText(f.name, 100), shownValue(entry.type, f)",
                "val name = plainReportText(f.name, 100)",
                "expiryLine(item.copy(what = plainReportText(item.what, 100)), today)",
            ),
            "ui/screens/OtpQrScreen.kt" to listOf("Text(plainReportText(listOf(totp.issuer, totp.account).filter { it.isNotBlank() }.joinToString(\" · \"))"),
            // 2.0, task 9: the network's name over its QR. RT-24: with the marks of what draws nothing (visibleText, as the
            // inspector), which also neutralises controls and direction marks.
            "ui/screens/WifiQrScreen.kt" to listOf("Text(visibleText(shown.ssid)"),
            "ui/screens/HealthScreen.kt" to listOf("Text(plainReportText(title).ifEmpty { \"(sin título)\" }"),
            "ui/screens/ContactsScreen.kt" to listOf("Text(plainReportText(shownContactTitle(e.title)), maxLines = 1"),
            "ui/screens/ContactDetailScreen.kt" to listOf("Text(plainReportText(shownContactTitle(entry.title)), style"),
            "ui/screens/PkActionsScreen.kt" to listOf("Text(plainReportText(shownContactTitle(c.title)), maxLines = 1"),
            // M-6: the texts built in vault/ that name a stored contact.
            "vault/ContactsView.kt" to listOf(
                "Ya lo tienes: \${plainReportText(shownContactTitle(check.entry.title))}",
                "misma clave de cifrado que \${plainReportText(shownContactTitle(check.entry.title))}",
                "tu contacto «\${plainReportText(check.entry.title)}»",
            ),
            "vault/PkActions.kt" to listOf(
                "senderContactText(sender.entry.verified, addressedToMe, plainReportText(sender.entry.title))",
                "fileSignatureUnverifiedText(plainReportText(sender.entry.title))",
            ),
        )
        for ((file, snippets) in pins) {
            val src = code(file)
            for (s in snippets) assertTrue("$file: $s", s in src)
        }
        // The TOTP header of the entry, twice (a code shown, a code this app does not calculate).
        assertEquals(2, Regex(Regex.escape("Text(plainReportText(listOf(t.issuer, t.account).filter { it.isNotBlank() }.joinToString(\" · \"))")).findAll(code("ui/screens/VaultEntryScreen.kt")).count())
        // Nowhere in the UI a stored title, user or URL, or a 2FA's names, straight into a Text or a title.
        val raw = Regex("""(Text\(|BackScaffold\()[^\n]*?\b(e|entry|it|item|existing)\.(title|username|url)\b|Text\(listOf\(\w+\.issuer""")
        val bad = mainDir().resolve("ui").walkTopDown().filter { it.isFile && it.extension == "kt" }.flatMap { f ->
            code("ui/" + f.relativeTo(mainDir().resolve("ui")).invariantSeparatorsPath).lines().filter { raw.containsMatchIn(it) && "plainReportText(" !in it }.map { "${f.name}: ${it.trim()}" }
        }.toList()
        assertEquals(emptyList<String>(), bad)
    }

    /**
     * 2.0, review of task 5: «Duplicar» once per tap (M-5); the list's notice counted again each day (M-7); the clocks
     * and the «➕» are decoration TalkBack does not read (M-8, R-1, as `ScanQrLabel`); the CVV and the PIN with the
     * keyboard of digits, still masked (M-9); one expiry per entry in the editor and when saving (M-4).
     */
    @Test fun `task 5 review, the minor ones of the screens`() {
        val card = code("ui/screens/VaultEntryScreen.kt")
        assertTrue("OutlinedButton(enabled = !duplicating, onClick = {" in card && "if (duplicating) return@OutlinedButton" in card)
        assertTrue(Regex("""finally \{\s*duplicating = false""").containsMatchIn(card))
        assertTrue("val expiresAt = entryExpiresAt(type, form.expiresText.value).getOrElse {" in card)
        val list = code("ui/screens/VaultList.kt")
        assertTrue("cache?.takeIf { it.data === data && it.day == today }" in list)
        assertTrue("Text(\"⏰ \", Modifier.clearAndSetSemantics { }" in list)
        val fields = code("ui/screens/EntryFields.kt")
        assertTrue("Text(\"⏰ \", Modifier.clearAndSetSemantics { }" in fields)
        assertTrue("DecoratedLabel(\"➕\", FIELD_ADD)" in fields && "Text(\"\$emoji \", Modifier.clearAndSetSemantics { })" in fields)
        assertTrue("t.secret && t.kind == FieldKind.NUMBER -> SecretNumberField(value, set, label = t.label)" in fields)
        assertTrue("keyboardType = KeyboardType.NumberPassword" in fields && "PasswordVisualTransformation()" in fields && "NoCopy(Modifier.fillMaxWidth())" in fields)
        assertTrue("if (hasOwnExpiry(type)) DateField(expires, { expires = it }, ENTRY_EXPIRES)" in fields)
    }

    /** The arguments of each call to [name] in [src], up to its closing parenthesis (strings without parentheses). */
    private fun calls(src: String, name: String): List<String> {
        val out = ArrayList<String>()
        var i = src.indexOf("$name(")
        while (i >= 0) {
            var depth = 0
            var j = i + name.length
            while (j < src.length) {
                when (src[j]) {
                    '(' -> depth++
                    ')' -> if (--depth == 0) break
                }
                j++
            }
            out += src.substring(i, j + 1)
            i = src.indexOf("$name(", j)
        }
        return out
    }

    /**
     * Branch review B, I-1 (MASVS-STORAGE-2): every field of the «Laboratorio de hashes» and the «Laboratorio clásico»
     * can hold a secret (their sessions wipe them by the «PIN y códigos» rule, and their texts say nothing is kept on
     * the phone), so each uses the keyboard that neither suggests nor learns, as «Cifrar texto» and «Repartir un
     * secreto»; the HMAC key is a [app.seguridad.ui.theme.PasswordField], hidden too.
     */
    @Test fun `I-1 the labs and the other secret fields use the keyboard that does not learn`() {
        assertTrue(
            "val SECRET_TEXT_KEYBOARD = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password)" in
                code("ui/theme/Components.kt"),
        )
        for ((file, fields) in listOf("ui/screens/HashLabScreen.kt" to 4, "ui/screens/ClassicLabScreen.kt" to 6)) {
            val found = calls(code(file), "OutlinedTextField")
            assertEquals(file, fields, found.size)
            for (f in found) {
                assertTrue("$file: $f", "keyboardOptions = SECRET_TEXT_KEYBOARD," in f)
                // Shown as typed: the keyboard type alone masks nothing, and nothing else is changed.
                assertFalse("$file: $f", "visualTransformation" in f)
            }
        }
        assertEquals(1, Regex("""PasswordField\(\s*s\.hmacKey,""").findAll(code("ui/screens/HashLabScreen.kt")).count())
        assertEquals(2, Regex("""keyboardOptions = SECRET_TEXT_KEYBOARD,""").findAll(code("ui/screens/SecretShareScreen.kt")).count())
        assertTrue("keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password)," in code("ui/screens/SecurityToolsScreen.kt"))
    }

    /**
     * 2.0, task 5 bis: the blur (RenderEffect) only in ui/theme/Glass.kt, inside one function, called only by the panel that
     * blurs. Which panels blur (bars, dialogs, never the rows) is GlassContrastTest's; this is the part the JVM cannot run.
     * 3.0, R34-2: without the version check of Android 12, below what the app needs.
     */
    @Test fun blurOnlyInOneFunctionOfGlass() {
        val blurApi = Regex("""\b(BlurEffect|RenderEffect|renderEffect|setRenderEffect)\b|\.blur\(""")
        val users = mainDir().walkTopDown().filter { it.isFile && it.extension == "kt" }
            .filter { f -> blurApi.containsMatchIn(blank(f.readText()).lines().filterNot { it.trimStart().startsWith("import") }.joinToString("\n")) }
            .map { it.name }.toList()
        assertEquals(listOf("Glass.kt"), users)
        val glass = blank(main("ui/theme/Glass.kt"))
        val name = "blurredBackdrop"
        val fn = Regex("""private fun $name\(""").find(glass) ?: error("no $name")
        // The function: from its name to the brace that closes its body (its signature has no braces).
        val body = fn.range.first until closing(glass, glass.indexOf('{', fn.range.last))
        val outside = blurApi.findAll(glass).filter { it.range.first !in body }
            .filterNot { glass.substring(glass.lastIndexOf('\n', it.range.first) + 1, it.range.first).trimStart().startsWith("import") }.toList()
        assertTrue("blur API outside $name: ${outside.map { it.value }}", outside.isEmpty())
        val calls = Regex("""\b$name\(""").findAll(glass).filter { it.range.first !in body }.toList()
        assertEquals("$name is called once", 1, calls.size)
        assertTrue("val layer = if (ready) blurredBackdrop(this, look, backdrop, at) else null" in code("ui/theme/Glass.kt"))
        // lookFor gives the blur to every look that is not opaque, and the activity gives it the phone's version (Android 14).
        assertTrue("blur = !opaque," in code("ui/theme/Glass.kt"))
        assertTrue("sdk = Build.VERSION.SDK_INT" in code("ui/theme/Theme.kt"))
    }

    /**
     * B-1 of the review of the block before part 3: the key of the fingerprint (CRY-A02, D-5) asks for a strong biometric on
     * every use, never the phone's PIN, and dies when a finger is enrolled. The three calls with their exact values, once each,
     * in the only key of the app, and none of the calls that would undo them.
     */
    @Test fun theFingerprintKeyKeepsItsThreeConditions() {
        val all = mainDir().walkTopDown().filter { it.isFile && it.extension in setOf("kt", "java") }.map { blank(it.readText()) }.toList()
        assertEquals(1, all.sumOf { Regex("""KeyGenParameterSpec\.Builder\(|KeyProtection\.Builder\(""").findAll(it).count() })
        val vault = code("android/BiometricVault.kt")
        assertEquals(emptyList<String>(), fingerprintKeyProblems(vault))
        assertEquals(1, all.count { fingerprintKeyProblems(it).isEmpty() })
        for ((from, to) in listOf(
            "setUserAuthenticationRequired(true)" to "setUserAuthenticationRequired(false)",
            "KeyProperties.AUTH_BIOMETRIC_STRONG)" to "KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)",
            "setInvalidatedByBiometricEnrollment(true)" to "setInvalidatedByBiometricEnrollment(false)",
            "setUserAuthenticationParameters(0, " to "setUserAuthenticationParameters(30, ",
            ".setInvalidatedByBiometricEnrollment(true)" to "",
            "if (strongBox) setIsStrongBoxBacked(true)" to "setUserAuthenticationRequired(false)",
            "if (strongBox) setIsStrongBoxBacked(true)" to "setUserAuthenticationValidityDurationSeconds(30)",
        )) {
            assertTrue(from, from in vault)
            assertTrue(to, fingerprintKeyProblems(vault.replace(from, to)).isNotEmpty())
        }
    }

    /** The calls that say when the key can be used, other than the three of [theFingerprintKeyKeepsItsThreeConditions]. */
    private fun fingerprintKeyProblems(code: String): List<String> {
        val calls = Regex("""\bset(?:UserAuthentication\w*|InvalidatedByBiometricEnrollment)\s*\(([^()]*)\)""").findAll(code)
            .map { it.value.replace(Regex("""\s+"""), " ") }.toList()
        val expected = listOf(
            "setUserAuthenticationRequired(true)", "setInvalidatedByBiometricEnrollment(true)",
            "setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)",
        )
        return if (calls == expected) emptyList() else listOf("the calls of the key: $calls")
    }

    /**
     * 3.0, R34-2: the app needs Android 13, so nothing in app/src/main compares the phone's version with 33 or less, nor asks
     * for an API of then, nor has a resource folder for it. Only the comparisons of Android 14 or later stay
     * (SecureWindow.kt, «Transparente»). What this cannot read (another operand, `in`, `when`) is refused, not let through.
     */
    @Test fun noBranchForAnAndroidTheAppIsNotInstalledOn() {
        val found = mainDir().walkTopDown().filter { it.isFile && it.extension in setOf("kt", "java") }
            .flatMap { f -> oldVersionBranches(blank(f.readText())).map { "${f.name}: $it" } }.toList()
        assertTrue(found.joinToString("\n"), found.isEmpty())
        val res = File(mainDir(), "../../../res").canonicalFile
        val folders = res.list().orEmpty().toList()
        assertTrue(folders.toString(), "values" in folders)
        val old = folders.filter { d -> Regex("""-v(\d+)$""").find(d)?.let { it.groupValues[1].toInt() <= 33 } == true }
        assertTrue(old.toString(), old.isEmpty())
        // The guard sees each way of writing one, and lets the ones of Android 14 through.
        for (bad in listOf(
            "if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) a()", "if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) a()",
            "if (SDK_INT > 32) a()", "val old = sdk < 33", "if (28 <= Build.VERSION.SDK_INT) a()", "if (VERSION_CODES.P > Build.VERSION.SDK_INT) a()",
            "if (Build.VERSION.SDK_INT ==\n 33) a()", "if (Build.VERSION.SDK_INT >= OTHER) a()", "if (Build.VERSION.SDK_INT in 26..40) a()",
            "if (Build.VERSION.SDK_INT !in 26..40) a()", "when (Build.VERSION.SDK_INT) { }", "@RequiresApi(Build.VERSION_CODES.P)", "@RequiresApi(31)",
        )) assertEquals(bad, 1, oldVersionBranches(bad).size)
        for (good in listOf(
            "if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) a()", "if (Build.VERSION.SDK_INT < TRANSPARENT_MIN_SDK) a()",
            "if (Build.VERSION.SDK_INT >= 34) a()", "val new = sdk >= TRANSPARENT_MIN_SDK", "a(sdk = Build.VERSION.SDK_INT, b)", "@RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)",
        )) assertEquals(good, emptyList<String>(), oldVersionBranches(good))
    }

    /**
     * The comparisons of SDK_INT, or of a parameter `sdk` that takes it, in [code] (without comments or texts) that are not with
     * Android 14 or later. Its limit (I-3 of the review): it reads names, not values. The version kept under another name
     * (`val v = Build.VERSION.SDK_INT; if (v < 31)`), given to a function whose parameter is not called `sdk`, or compared by a
     * function (`SDK_INT.compareTo(31)`, `minOf`) is not seen.
     */
    private fun oldVersionBranches(code: String): List<String> {
        val sdk = """(?:[\w.]+\.)?\b(?:SDK_INT|sdk)\b"""
        val operand = """[\w.]+"""
        val compared = Regex("""$sdk\s*(?:[<>]=?|[!=]=)\s*($operand)|($operand)\s*(?:[<>]=?|[!=]=)\s*$sdk""")
        val asked = Regex("""@(?:RequiresApi|TargetApi)\(\s*(?:\w+\s*=\s*)?($operand)""")
        val unread = Regex("""$sdk\s*!?in\b|when\s*\([^)]*\bSDK_INT\b""")
        val old = (compared.findAll(code) + asked.findAll(code))
            .filter { m -> androidVersion(m.groupValues.drop(1).first { it.isNotEmpty() }).let { it == null || it <= 33 } }
        return (old + unread.findAll(code)).map { it.value }.toList()
    }

    /**
     * The names [androidVersion] knows, written here: jvm-check compiles this class without Android's classes and without ui/.
     * WallpaperWindowTest ties TRANSPARENT_MIN_SDK to 34.
     */
    private val androidVersions = mapOf(
        "O" to 26, "O_MR1" to 27, "P" to 28, "Q" to 29, "R" to 30, "S" to 31, "S_V2" to 32, "TIRAMISU" to 33,
        "UPSIDE_DOWN_CAKE" to 34, "VANILLA_ICE_CREAM" to 35, "BAKLAVA" to 36,
    )

    /** The API level [operand] names: a number, a Build.VERSION_CODES of the table or the constant of «Transparente»; null for anything else. */
    private fun androidVersion(operand: String): Int? = operand.toIntOrNull() ?: when {
        operand == "TRANSPARENT_MIN_SDK" -> 34
        "VERSION_CODES." in operand -> androidVersions[operand.substringAfterLast('.')]
        else -> null
    }

    /**
     * 2.0, review M-8 of task 5 bis: a pressed panel ([app.seguridad.ui.theme.SectionCard]) glows only while Android has
     * animations on; which glow is GlassContrastTest's, that the card asks the system is checked here.
     */
    @Test fun `the press glow of a panel follows Android's animations setting`() {
        val components = code("ui/theme/Components.kt")
        assertTrue("LocalRippleConfiguration provides panelRipple(animationsOn)" in components)
        assertTrue(insideCall(main("ui/theme/Components.kt"), "CompositionLocalProvider", main("ui/theme/Components.kt").indexOf("Card(\n                onClick = onClick")))
        // Re-review N-2: a still mark while pressed, with the card's own presses.
        assertTrue("modifier = m.pressSignal(interaction, shape, animationsOn)" in components && "interactionSource = interaction," in components)
        // Re-review N-1: the system is read as state, on start and on every return to the app, never on a recomposition.
        assertFalse("areAnimatorsEnabled" in components)
        assertTrue("LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { on = ValueAnimator.areAnimatorsEnabled() }" in code("ui/theme/Glass.kt"))
        assertTrue("LocalAnimationsOn provides animationsOnSetting()" in code("ui/theme/Theme.kt"))
        // Re-review N-3 (2.0, task 6: on any number of lines): no other pressable card, surface or glass panel than those of
        // Components.kt (SectionCard and RowPanel), so every pressable panel follows the rule.
        val found = mainDir().walkTopDown().filter { it.isFile && it.extension == "kt" }
            .flatMap { f -> pressablePanels(blank(f.readText())).map { f.name } }.toList()
        assertEquals(listOf("Components.kt"), found.distinct())
        // The glass is drawn only by the theme's own panels: a screen never paints one of its own around a click.
        val glassOutside = mainDir().walkTopDown().filter { it.isFile && it.extension == "kt" && it.parentFile.name != "theme" }
            .filter { Regex("""\.glass\(""").containsMatchIn(blank(it.readText())) }.map { it.name }.toList()
        assertEquals(emptyList<String>(), glassOutside)
    }

    /**
     * 2.0, task 6: the rows of the vault list are glass panels that never blur ([PanelLevel.CARD][app.seguridad.ui.theme.PanelLevel]),
     * with the same press glow and the same still mark without animations as SectionCard; EntryRow uses that panel.
     */
    @Test fun `the rows of the list are panels with the press rule of SectionCard`() {
        val components = code("ui/theme/Components.kt")
        val b = blank(main("ui/theme/Components.kt"))
        val row = b.substring(b.indexOf("fun RowPanel("), b.indexOf("fun RowPanel(").let { b.indexOf("\n}\n", it) })
        assertTrue(row, "LocalRippleConfiguration provides panelRipple(animationsOn)" in row)
        assertTrue(row, ".pressSignal(interaction, RowShape, animationsOn)" in row)
        assertTrue(row, "interactionSource = interaction" in row && "indication = ripple()" in row)
        assertTrue(row, ".glass(PanelLevel.CARD, RowShape)" in row)
        // Review m-3: the still mark outside the clip, as SectionCard's, and a selected row is not marked like a press.
        assertTrue(row, row.indexOf(".pressSignal(interaction, RowShape, animationsOn)") in 0 until row.indexOf(".clip(RowShape)"))
        assertFalse(row, Regex("""border\(\s*2\.dp,\s*MaterialTheme\.colorScheme\.primary""").containsMatchIn(row))
        assertTrue(row, "background(MaterialTheme.colorScheme.secondaryContainer, RowShape)" in row)
        assertTrue("fun RowPanel(" in components)
        val entryRow = code("ui/screens/EntryRow.kt")
        assertTrue(Regex("""\bRowPanel\(""").containsMatchIn(entryRow))
        // The row's presses are RowPanel's only: no clickable of its own around it (the 2FA code inside has its own).
        assertFalse(Regex("""\.combinedClickable\b""").containsMatchIn(blank(main("ui/screens/EntryRow.kt"))))
    }

    /**
     * 2.0, review I-1 of task 6: a message of the list can name an entry, a tag or a folder. At the lock the one on screen
     * goes, and those still waiting die with the open vault's content (their scope is inside VaultGate's), so none comes
     * up over «Bóveda bloqueada».
     */
    @Test fun `the list's messages go at the lock`() {
        val src = main("ui/screens/VaultScreen.kt")
        val c = code("ui/screens/VaultScreen.kt")
        assertTrue("LaunchedEffect(unlocked) { if (!unlocked) snackbar.currentSnackbarData?.dismiss() }" in c)
        assertTrue(insideCall(src, "VaultGate", src.indexOf("val vaultScope = rememberCoroutineScope()")))
        assertTrue("val message: (String) -> Unit = { text -> vaultScope.launch { snackbar.showSnackbar(text) } }" in c)
        assertTrue(insideCall(src, "VaultGate", src.indexOf("EntryList(\n")))
        assertFalse("no message of the list from the screen's own scope", Regex("""\bscope\.launch \{ snackbar\.showSnackbar\(text\) \}""").containsMatchIn(c))
    }

    /**
     * 2.0, review m-1 of task 6: «Copiar contraseña» is offered on the return from outside the app (MainActivity marks the
     * leaving), never on a screen's own resume (composed, or reached inside the app).
     */
    @Test fun `the copy in two steps offers on the return from outside the app`() {
        assertTrue("if (!VaultLock.keepOpenOnce && !isChangingConfigurations) container.twoStepCopy.markLeft()" in code("MainActivity.kt"))
        val row = code("ui/screens/EntryRow.kt")
        val offer = row.substring(row.indexOf("fun PasswordOfferOnReturn("))
        assertFalse(offer, "ON_RESUME" in offer || "LifecycleEventEffect" in offer)
        assertTrue(offer, "twoStep.takeReturnOffer()" in offer && "twoStep.changes.collectAsStateWithLifecycle()" in offer)
        assertTrue(offer, "if (changes == atStart) return@LaunchedEffect" in offer)
    }

    /** The calls to a card, a surface or a glass panel in blanked code [b] that can be pressed: where each starts. */
    private fun pressablePanels(b: String): List<Int> {
        val panel = Regex("""\b(Card|ElevatedCard|OutlinedCard|Surface|GlassPanel)\(""")
        val press = Regex("""\bonClick\s*=|\.(clickable|combinedClickable|selectable|toggleable)\b""")
        return panel.findAll(b).filter { m ->
            val open = m.range.last
            press.containsMatchIn(b.substring(open, closing(b, open)))
        }.map { it.range.first }.toList()
    }

    /** Review N-3 of task 5 bis: the check above sees a press on any line of the call, which the one-line one did not. */
    @Test fun `the pressable panel check reads calls on several lines`() {
        val multi = "Card(\n    modifier = Modifier\n        .fillMaxWidth()\n        .clickable { open() },\n) { Text(\"x\") }"
        assertEquals(listOf(0), pressablePanels(blank(multi)))
        val named = "Surface(\n    color = Color.Red,\n    onClick = { open() },\n) { }"
        assertEquals(listOf(0), pressablePanels(blank(named)))
        val glass = "GlassPanel(\n  Modifier\n    .combinedClickable(onClick = {}, onLongClick = {}),\n) { }"
        assertEquals(listOf(0), pressablePanels(blank(glass)))
        // Not a press: a click inside the content (a button in the card) or in a text.
        val inside = "Card(Modifier.fillMaxWidth()) { TextButton(onClick = {}) { Text(\".clickable onClick =\") } }"
        assertEquals(emptyList<Int>(), pressablePanels(blank(inside)))
    }

    /** 2.0, review M-2 of task 5 bis: the highlight is white fading out, as ThemeSurfaces.kt measures it (not black at 0). */
    @Test fun `the highlight of a panel fades white`() {
        val src = code("ui/theme/Glass.kt")
        val highlight = src.substring(src.indexOf("val highlight = Brush.verticalGradient("), src.indexOf("val edge ="))
        // 2.1, Aspecto: «Vidrio» fades it out at 0.7 of the height instead of 0.5, from the same white.
        assertTrue(highlight, "0f to Color.White.copy(alpha = colors.highlightAlpha)" in highlight && "(if (strong) 0.7f else 0.5f) to Color.White.copy(alpha = 0f)" in highlight)
        assertFalse(highlight, "Transparent" in highlight)
    }

    /** 2.0, task 5 bis: the theme's state is the look only: no secret, no vault, no key reaches it. */
    @Test fun theThemeStateHasNoSecret() {
        val banned = Regex("""import app\.seguridad\.crypto\.|\b(VaultStore|VaultEntry|VaultData|Secret|AppContainer)\b""")
        for (f in listOf("ui/theme/Theme.kt", "ui/theme/Palettes.kt", "ui/theme/Glass.kt", "ui/screens/AppearanceScreen.kt")) {
            val hit = banned.find(code(f))
            assertTrue("$f: ${hit?.value}", hit == null)
        }
        // What Settings keeps of the look: enums, booleans and two tone numbers.
        val settings = code("settings/Settings.kt")
        for (field in listOf("val style: ThemeStyle = ThemeStyle.GLASS", "val palette: PaletteId = PaletteId.NIGHT", "val custom: CustomPalette? = null",
            "val reduceTransparency: Boolean = false", "val highContrast: Boolean = false")) {
            assertTrue(field, field in settings)
        }
        assertTrue("data class CustomPalette(val accentHue: Int, val backgroundHue: Int, val glass: GlassLevel)" in code("settings/Appearance.kt"))
    }

    /**
     * Task 8, round 4: the texts of an A6 outcome come only from a6Text (vault/A6Text.kt): no other main source picks the
     * success sentence; and «Hacer una copia ahora» with the vault locked asks for no copy (it would live in memory only)
     * and promises none (i-3).
     */
    @Test fun `the A6 texts come from one function, and a copy by hand needs the vault open`() {
        var dir: File? = File(".").absoluteFile
        while (dir != null && !File(dir, "app/src/main/java/app/seguridad").isDirectory) dir = dir.parentFile
        val users = File(dir, "app/src/main/java/app/seguridad").walk().filter { it.isFile && it.name.endsWith(".kt") }
            .filter { f -> Regex("""\bAUTO_BACKUP_REPLACED(_SEVERAL)?\b""").containsMatchIn(f.readText().lines().filterNot { it.trimStart().startsWith("*") || it.trimStart().startsWith("//") }.joinToString("\n")) }
            .map { it.name }.toSet()
        assertEquals(setOf("A6Text.kt", "AutoBackup.kt", "ToolTexts.kt"), users)
        // Round 5 (m-4): every sentence of an A6 outcome, and one post of it, and the dialog shows the text posted.
        fun usersOf(name: String) = File(dir, "app/src/main/java/app/seguridad").walk().filter { it.isFile && it.name.endsWith(".kt") }
            .filter { f -> Regex("""\b$name\(""").containsMatchIn(f.readText().lines().filterNot { it.trimStart().startsWith("*") || it.trimStart().startsWith("//") }.joinToString("\n")) }
            .map { it.name }.toSet()
        assertEquals(setOf("A6Text.kt"), usersOf("a6PartialText"))
        assertEquals(setOf("A6Text.kt"), usersOf("a6UnlistedInDoneText"))
        assertEquals(setOf("A6Text.kt", "AutoBackup.kt", "ToolTexts.kt"), usersOf("autoBackupUnlistedText"))
        assertEquals(setOf("AutoBackup.kt"), usersOf("a6Text") - "A6Text.kt")
        // Round 6: whether to speak, and what the dialog of the change shows of its own request, in one place each.
        assertEquals(setOf("AutoBackup.kt"), usersOf("a6Decide") - "A6Text.kt")
        assertEquals(setOf("SettingsScreen.kt"), usersOf("a6DialogView") - "A6Text.kt")
        assertTrue("summary?.takeIf { it.request == state.answerRequest }" in code("ui/screens/SettingsScreen.kt"))
        assertEquals(1, Regex("""\boutcome\.post\(""").findAll(code("vault/AutoBackup.kt")).count())
        assertTrue("ReplaceOutcomeDialog(shown.text ?: shown.error.orEmpty()" in code("ui/AppNavHost.kt"))
        val auto = code("vault/AutoBackup.kt")
        assertFalse("AUTO_BACKUP_REPLACED_SEVERAL else AUTO_BACKUP_REPLACED" in auto)
        val settings = code("ui/screens/SettingsScreen.kt")
        assertTrue("is VaultState.Unlocked -> autoBackup.request(t.uri)" in settings)
        assertTrue("VaultState.Locked -> scope.launch { snackbar.showSnackbar(AUTO_BACKUP_NOW_NEEDS_OPEN) }" in settings)
        assertEquals(1, Regex("""autoBackup\.request\(t\.uri\)""").findAll(settings).count())
        assertFalse("se hará en cuanto la abras" in settings)
    }

    /**
     * 2.0, task 9: the wifi QR. What it draws (the code's text and its image) lives in the screen's ViewModel, never in
     * saved state; the ViewModel follows the vault with no composition, so a lock in the background drops the image, and
     * the screen closes. The image is drawn only after a tap, hidden again when the app stops, and its description is a
     * fixed text (never the password). Only the entry's id goes in the route.
     */
    @Test fun `task 9 the wifi QR screen keeps its image in a ViewModel and closes on lock`() {
        val src = code("ui/screens/WifiQrScreen.kt")
        assertEquals(0, Regex("""rememberSaveable|SavedStateHandle|Bundle""").findAll(src).count())
        val vm = src.substringAfter("private class WifiQrViewModel(").substringBefore("\n}\n")
        assertTrue("viewModelScope.launch { store.state.collect { follow(it) } }" in vm)
        assertTrue("override fun onCleared()" in vm && "drawn.value = null" in vm)
        // A lock (no open vault) or the entry gone closes, and closing drops the image and the network first.
        assertTrue("if (entry == null) {\n            close()\n            return\n        }" in vm)
        assertTrue("private fun close() {\n        hide()\n        config = null\n        shown.value = null\n        closed.value = true" in vm)
        assertTrue(vm.substringAfter("fun hide() {").substringBefore("\n    }").contains("drawn.value = null"))
        assertTrue(vm.substringAfter("override fun onCleared() {").substringBefore("\n    }").contains("drawn.value = null"))
        val screen = src.substringAfter("fun WifiQrScreen(")
        assertTrue("VaultIdleLock(store)" in screen && ".touchesVault(store)" in screen)
        assertTrue("if (vm.closed.value) {\n        LaunchedEffect(Unit) { onBack() }" in screen)
        assertTrue("LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.hide() }" in screen)
        assertTrue("contentDescription = WIFI_QR_IMAGE" in screen)
        // The texts on screen: the title, the lines of wifiQrLines (the first in the colour of a warning, and alone when
        // no code can be drawn), and the two buttons; ZXing's refusal in place of the image.
        assertTrue("BackScaffold(WIFI_QR_TITLE, onBack)" in screen)
        assertTrue("Text(shown.lines.first(), color = NegativeColor)\n            if (!shown.canDraw) return@Column" in screen)
        assertTrue("failed != null -> Text(failed, color = NegativeColor)" in screen)
        assertTrue("OutlinedButton(onClick = vm::hide) { Text(WIFI_QR_HIDE) }" in screen && "else -> Button(onClick = vm::show) { Text(WIFI_QR_SHOW) }" in screen)
        val drawing = src.substringAfter("internal fun wifiQrDrawing(").substringBefore("\n}\n")
        assertTrue("catch (e: WriterException) {\n        WifiQrDrawing.Problem(WIFI_QR_TOO_BIG)" in drawing)
        assertTrue("catch (e: Exception) {\n        WifiQrDrawing.Problem(WIFI_QR_FAILED)" in drawing)
        assertEquals(1, Regex("""contentDescription = """).findAll(screen).count())
        val nav = code("ui/AppNavHost.kt")
        assertTrue("composable(\"vault/entry/{id}/wifi-qr\")" in nav)
        assertTrue("WifiQrScreen(vault, entry.arguments?.getString(\"id\").orEmpty(), onBack = backOnce(nav))" in nav)
        // «Enseñar QR» only on a wifi entry.
        assertTrue("if (entry.type == EntryType.WIFI) OutlinedButton(onClick = onShowWifiQr) { Text(WIFI_QR_OPEN) }" in code("ui/screens/VaultEntryScreen.kt"))
    }

    /**
     * 2.0, task 9: «Añadir a la bóveda» of a wifi QR in the inspector hands the text over as the 2FA one does (never in
     * the route), to the vault's own form behind the vault's gate, which fills it and saves only with «Guardar». The
     * hidden full text says what it hides by the kind of QR, not by whether a password was read.
     */
    @Test fun `task 9 the inspector hands a wifi code to the form, never saves it`() {
        val src = code("ui/screens/QrInspectScreen.kt")
        assertTrue("QrAction.ADD_WIFI -> { QrHandoff.put(QrTarget.WIFI, v.text); onAddWifi() }" in src)
        assertTrue("QrAction.ADD_WIFI -> Button(onClick = onAction, modifier = Modifier.fillMaxWidth()) { Text(QR_ADD_TO_VAULT) }" in src)
        val vm = src.substringAfter("private class QrWifiImportViewModel(").substringBefore("\n}\n")
        assertTrue("val pending = QrPendingText(QrTarget.WIFI)" in vm && "pending.clear()" in vm)
        val screen = src.substringAfter("fun QrWifiImportScreen(")
        assertTrue("store, id = null, initialType = EntryType.WIFI, onDone = done, wifiQrText = vm.pending.text," in screen)
        assertTrue("VaultGate(store" in screen)
        assertFalse("upsert" in screen || "addAll" in screen)
        assertTrue("Text(v.hiddenLine.orEmpty()" in src)
        assertFalse("QR_TEXT_HIDDEN_OTP" in src)
        assertTrue("composable(\"tools/qr/wifi\") { QrWifiImportScreen(vault, onDone = backOnce(nav)) }" in code("ui/AppNavHost.kt"))
        val form = code("ui/screens/VaultEntryScreen.kt")
        assertTrue("form.takeHandOver(wifiQrText)?.let(form::applyWifiQr)" in form)
    }

    /**
     * 2.0, task 9, ronda 1 (I-1): leaving the app drops the QR texts waiting at the vault's gate, from the same place
     * and under the same rule as the lock on leaving (MainActivity.onStop), before it; both import screens go back to
     * the inspector when that happened.
     */
    @Test fun `task 9 leaving the app drops the pending QR texts, from onStop`() {
        val stop = code("MainActivity.kt").substringAfter("override fun onStop()").substringBefore("\n    }")
        val drop = stop.indexOf("if (!isChangingConfigurations) container.leftApp(VaultLock.keepOpenOnce)")
        assertTrue(drop >= 0 && drop < stop.indexOf("container.lockOnLeave()"))
        val src = code("ui/screens/QrInspectScreen.kt")
        for (screen in listOf("fun QrTotpImportScreen(", "fun QrWifiImportScreen(")) {
            val body = src.substringAfter(screen).substringBefore("\n}\n")
            // Ronda 2 (n-1): read as a state, so a return to the app recomposes the screen and it goes back at once.
            assertTrue(screen, "val left by vm.pending.leftState.collectAsStateWithLifecycle()" in body)
            val left = body.indexOf("if (left) {\n        LaunchedEffect(Unit) { done() }")
            assertTrue(screen, left >= 0 && left < body.indexOf("if (state is VaultState.Unlocked)"))
            assertFalse(screen, "vm.pending.left" in body.replace("vm.pending.leftState", ""))
        }
    }

    /** 2.0, task 9: nothing joins a network. No wifi API, no intent to the system's settings, no new permission or component. */
    @Test fun `task 9 no way to join a network and no new permission`() {
        val wifiApi = Regex("""WifiManager|WifiNetworkSuggestion|WifiNetworkSpecifier|WifiConfiguration|android\.net\.wifi|ACTION_WIFI|WIFI_ADD_NETWORKS|ACTION_WIRELESS_SETTINGS""")
        val bad = mainDir().walkTopDown().filter { it.isFile && it.extension == "kt" }.filter { wifiApi.containsMatchIn(it.readText()) }.map { it.name }.toList()
        assertEquals(emptyList<String>(), bad)
        var dir: File? = File(".").absoluteFile
        var manifest: File? = null
        while (dir != null && manifest == null) {
            manifest = File(dir, "app/src/main/AndroidManifest.xml").takeIf { it.isFile }
            dir = dir.parentFile
        }
        val m = manifest!!.readText()
        assertEquals(
            listOf("android.permission.INTERNET", "android.permission.CAMERA"),
            Regex("""<uses-permission android:name="([^"]+)"""").findAll(m).map { it.groupValues[1] }.toList(),
        )
        assertEquals(1, Regex("""android:exported="true"""").findAll(m).count())
    }

    /**
     * Re-review of the branch, C i-3: the notice of «Bóvedas» (now a result and a notice joined, C n-1) scrolls, as the
     * dialog after a change of master password does; nothing of it in saved state.
     */
    @Test fun theVaultsNoticeScrolls() {
        val nav = code("ui/AppNavHost.kt")
        val dialog = nav.substring(nav.indexOf("if (showing == OpeningItem.VAULTS_NOTICE)"), nav.indexOf("val replacing by container.autoBackup.replacing"))
        assertTrue(dialog, Regex("""FilterObscuredTouches\(\)\s*Column\(Modifier\.verticalScroll\(rememberScrollState\(\)\)\) \{ Text\(shown\) \}""").containsMatchIn(dialog))
        assertFalse(dialog, "rememberSaveable" in dialog)
    }

    /**
     * 2.1, QR de wifi (task 2): «Añadir → Red WiFi» reads a network's code with the camera or from an image, as the
     * inspector does (one reader of images for both, [readQrFromImage]), and hands it to the session with the start of the
     * reading, so a late result fills only the form it started in. Nothing of the code in saved state, copied or handed to
     * the inspector (R-5); the image picker is remembered in memory only (O-5).
     */
    @Test fun `2_1 the wifi form reads a QR with the camera or an image and never keeps it`() {
        val src = code("ui/screens/VaultEntryScreen.kt")
        val screen = src.substringAfter("fun VaultEntryEditScreen(")
        assertTrue("existing == null && type == EntryType.WIFI" in screen)
        assertTrue("place = PickerPlace.QR_IMAGE" in screen)
        assertTrue("readQrFromImage(context, uri)" in screen)
        assertTrue("form.wifiReadFailed(" in screen)
        // Review of the branch, M-3: the start of a reading is kept in the session when the camera or the picker opens
        // (one beginWifiRead in each onClick), and a result only takes it back (one finishWifiRead in each callback): it
        // cannot take a new one when it arrives. Nothing of it in the ViewModel of the screen.
        assertEquals(2, Regex("""form\.beginWifiRead\(WifiReadKind\.(CAMERA|IMAGE)\)""").findAll(screen).count())
        assertEquals(2, Regex("""form\.finishWifiRead\(WifiReadKind\.(CAMERA|IMAGE)\)""").findAll(screen).count())
        assertFalse("startWifiRead" in src || "wifiScanSince" in src || "wifiPickSince" in src)
        // N-M1 of the director's recheck: the two «could not open» go under the buttons, through the session.
        assertEquals(2, Regex("""form\.wifiReadNotOpened\(WifiReadKind\.(CAMERA|IMAGE), """).findAll(screen).count())
        assertTrue("form.wifiReadNotOpened(WifiReadKind.CAMERA, QR_CAMERA_FAILED)" in screen)
        assertTrue("form.wifiReadNotOpened(WifiReadKind.IMAGE, it)" in screen)
        // N-I1: the name with its marks right above the inspector's alert (as RT-24 in WifiQrScreen); N-M3: the reading's
        // message is a polite live region, so TalkBack announces it.
        assertTrue("form.wifiNameAlert()?.let { (name, alert) ->" in screen)
        assertTrue(Regex("""Text\(name[^\n]*\)\s*Text\(alert, color = NegativeColor\)""").containsMatchIn(screen))
        assertTrue("form.wifiReadMessage.value?.let { Text(it, color = NegativeColor, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }" in screen)
        // N-M2: the bytes of a photo over the limit are set to zero before it is refused.
        assertTrue("if (bytes.size > MAX_IMAGE_BYTES) {\n        bytes.fill(0)\n        throw ImageTooBig()\n    }" in code("ui/screens/PhotoCleanScreen.kt"))
        // M-2: an image picked with a stale start is not read.
        assertTrue("if (!form.wifiReadBegan(since)) return@rememberDocumentPicker" in screen)
        // I-2: the reading's message under the two buttons, apart from «Guardar»'s error.
        assertTrue("form.wifiReadMessage" in screen && "form.wifiNameAlert()" in screen)
        assertTrue(screen.indexOf("wifiReadMessage") > screen.indexOf("Text(QR_PICK_IMAGE)") && screen.indexOf("wifiReadMessage") < screen.indexOf("TemplateFieldsEditor(form, type)"))
        assertTrue("QR_NO_CAMERA_PERMISSION" in screen && "QR_CAMERA_FAILED" in screen && "QR_READING_IMAGE" in screen)
        assertTrue("form::confirmWifiReplace" in screen && "form::cancelWifiReplace" in screen && "Text(WIFI_SCAN_REPLACE)" in screen)
        assertTrue("WIFI_SCAN_REPLACE_TITLE_TYPED" in screen && "WIFI_SCAN_REPLACE_TITLE_FILLED" in screen && "WIFI_SCAN_REPLACE_TEXT" in screen)
        // Two scanners, one launcher each: the 2FA one and the wifi one.
        assertEquals(2, Regex("""rememberLauncherForActivityResult\(ScanContract\(\)\)""").findAll(screen).count())
        // Both buttons keep the vault open while the camera or the picker is on top (with the 2FA scanner, three).
        assertEquals(3, Regex("""VaultLock\.keepOpenOnce = true""").findAll(screen).count())
        assertEquals(0, Regex("""rememberSaveable|SavedStateHandle|Bundle""").findAll(src).count())
        assertFalse("copySensitive" in screen || "QrHandoff" in screen || "Log." in screen)
        val qr = code("ui/screens/QrInspectScreen.kt")
        assertTrue("readQrFromImage(context, uri)" in qr)
        assertFalse("decodeQrFromImage" in qr || "readPhoto(" in qr)
        val read = code("ui/screens/QrImageRead.kt")
        for (s in listOf("withContext(Dispatchers.IO) { readPhoto(context, uri).also { bytes = it } }", "withContext(Dispatchers.Default)", "finally {\n        bytes?.fill(0)", "QR_NOT_FOUND", "QR_IMAGE_TOO_BIG", "QR_IMAGE_TOO_LARGE", "QR_IMAGE_DAMAGED", "catch (e: OutOfMemoryError)", "catch (e: CancellationException)")) {
            assertTrue(s, s in read)
        }
    }

    /** Every Kotlin file under app/src/main/java/app/seguridad/[dir], with its path. */
    private fun mainDir(dir: String): List<Pair<String, String>> {
        var d: File? = File(".").absoluteFile
        while (d != null) {
            val f = File(d, "app/src/main/java/app/seguridad/$dir")
            if (f.isDirectory) return f.walkTopDown().filter { it.isFile && it.extension == "kt" }.map { it.path to it.readText() }.toList()
            d = d.parentFile
        }
        error("$dir not found")
    }

    /**
     * 2.1, Aspecto (O-A2 and the design): the styles are drawn with gradients, translucency, edges and the blur only. No
     * refraction shader, no sensors, nothing that follows the finger or the scroll and nothing that animates on its own in
     * the theme; and no API that gives the wallpaper's image anywhere in the app (O-A3): «Transparente» lets the system
     * draw it behind the window.
     */
    @Test fun `2_1 the styles are still drawings and the app never reads the wallpaper`() {
        for ((path, src) in mainDir("ui/theme")) {
            // 2.1.1, task 2: the one exception is the capsule's strip, which only takes the taps on it so that none reaches
            // what is under it (O-4, FloatingBarTest); nothing it draws follows the finger.
            val checked = if (path.endsWith("FloatingBar.kt")) {
                assertEquals(1, Regex("""\.pointerInput\(""").findAll(src).count())
                src.replace("import androidx.compose.ui.input.pointer.pointerInput\n", "").replace(".pointerInput(Unit) { swallowTaps() }", "")
            } else {
                src
            }
            for (api in listOf("RuntimeShader", "SensorManager", "pointerInput", "rememberInfiniteTransition")) assertFalse("$api in $path", api in checked)
        }
        assertFalse(Regex("""animate\w*AsState""").containsMatchIn(main("ui/theme/Glass.kt")))
        // Branch review M-3: nor by the name of its service.
        for ((path, src) in mainDir("")) {
            for (api in listOf("WallpaperManager", "WALLPAPER_SERVICE", "\"wallpaper\"")) assertFalse("$api in $path", api in src)
        }
    }

    /**
     * Review m-4 of task 2: what each style draws. «Vidrio»'s shadow is cut out of the panel (ClipOp.Difference) and drawn
     * before the fill; «Transparente» draws its layer at [app.seguridad.ui.theme.Look.layerAlpha]; «Degradado» stops before
     * the blobs.
     */
    @Test fun `2_1 the shadow, the layer and the gradient are drawn as designed`() {
        val src = code("ui/theme/Glass.kt")
        val shadow = src.indexOf("clipPath(clip, ClipOp.Difference)")
        assertTrue(shadow >= 0 && shadow < src.indexOf("drawOutline(outline, fill)"))
        assertTrue("drawRect(gradient, size = area, alpha = look.layerAlpha)" in src)
        // Review of task 5 (minor 3): the rule is drawsBlobs, which AspectoCapturesTest checks for every style.
        val gradientStop = src.indexOf("if (!drawsBlobs(look)) return")
        assertTrue(gradientStop >= 0 && gradientStop < src.indexOf("for (b in bg.blobs)"))
        assertTrue("look.style != ThemeStyle.GRADIENT" in src.substringAfter("internal fun drawsBlobs(look: Look)").substringBefore("\n"))
        assertTrue("if (litEdge(look))" in src)
    }

    /**
     * Review I-1 of task 2 (M-1): a tag colour is only painted on a panel. Each use of tagTextColor is one of these, and a
     * new one fails here until it is checked: a row of the list (RowPanel), the tag colours dialog (AlertDialog) and the
     * unselected tag chips of the list's filters, whose container in a translucent style is a card panel's fill.
     */
    @Test fun `2_1 every tag colour is painted on a panel`() {
        val uses = mainDir("").flatMap { (path, src) ->
            val code = src.lines().filterNot { it.trimStart().let { l -> l.startsWith("//") || l.startsWith("*") || l.startsWith("/*") } }.joinToString("\n")
            Regex("""tagTextColor\(""").findAll(code).map { path.substringAfter("app/seguridad/") }.toList()
        }.groupingBy { it }.eachCount()
        assertEquals(mapOf("ui/screens/EntryRow.kt" to 1, "ui/screens/VaultOrganize.kt" to 2, "ui/screens/VaultList.kt" to 2), uses)
        val row = code("ui/screens/EntryRow.kt")
        assertTrue(row.indexOf("RowPanel(") in 0 until row.indexOf("color = tagTextColor(tagColors[t])"))
        val organize = code("ui/screens/VaultOrganize.kt").substringAfter("private fun TagColorsDialog(")
        assertTrue(organize.indexOf("AlertDialog(") in 0 until organize.indexOf("tagTextColor(current)"))
        val chips = code("ui/screens/VaultList.kt").substringAfter("item(key = \"tags\")").substringBefore("item(key = \"colors\")")
        assertTrue(chips, "label = { Text(\"#\${plainReportText(t)}\", color = tagTextColor(tagColors[t])) }" in chips)
        // Review I-3 of task 2: the panel is the chip's own container (a wrapper would sit outside its 48 dp touch target).
        assertTrue(chips, "colors = FilterChipDefaults.filterChipColors(containerColor = tagChipContainer())," in chips)
        assertFalse(chips, "tagChipPanel" in chips || "glass(" in chips || "modifier =" in chips)
        assertFalse("tagChipPanel" in main("ui/theme/Components.kt"))
        val helper = code("ui/theme/Components.kt").substringAfter("fun tagChipContainer(): Color {").substringBefore("\n}\n")
        assertEquals(
            listOf(
                "val look = LocalLook.current",
                "return if (look.translucent) look.colors.panelColor(PanelLevel.CARD).copy(alpha = look.alpha(PanelLevel.CARD, blurNow = false)) else Color.Transparent",
            ),
            helper.trim().lines().map { it.trim() },
        )
    }

    /**
     * 2.1, Aspecto (task 3; O-A3, O-A4, B-2): «Transparente» asks Android to draw the wallpaper behind the activity's own
     * window, at run time, never blurred (owner, 24-11-2026: the blur behind a window needs a translucent one, which O-A4
     * forbids) and never in multi-window (branch review I-1). The window stays secure (secureWindow() before any content,
     * and the wallpaper's switch never touches FLAG_SECURE), no window or theme of the app is see-through to other apps,
     * nothing reads the wallpaper's image and the manifest asks for nothing new.
     */
    @Test fun `2_1 the window shows the wallpaper at run time and stays secure`() {
        val activity = code("MainActivity.kt")
        val content = activity.indexOf("setContent {")
        assertTrue(activity.indexOf("secureWindow()") in 0 until content)
        assertTrue(activity.indexOf("val opaqueBackground = themeWindowBackground(this)") in 0 until content)
        assertTrue("val multiWindow = multiWindowNow(this)" in activity)
        assertTrue("SeguridadTheme(settings, multiWindow = multiWindow) {" in activity)
        assertTrue("val windowLook = windowLookFor(currentLook)" in activity)
        assertTrue("DisposableEffect(windowLook) {" in activity)
        assertTrue("applyWindowLook(window, windowLook, opaqueBackground)" in activity)
        val window = code("ui/theme/WallpaperWindow.kt")
        val apply = window.substringAfter("fun applyWindowLook(").substringBefore("\n}\n")
        assertFalse(apply, "FLAG_SECURE" in apply || "setFlags" in apply)
        assertTrue(apply, "window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)" in apply)
        assertTrue(apply, "window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)" in apply)
        assertTrue(apply, "window.setBackgroundDrawable(opaqueBackground)" in apply)
        // code-review (2.1): the theme's background, never the decor view's (which Android may have wrapped).
        assertFalse("decorView.background" in activity)
        assertTrue("obtainStyledAttributes(intArrayOf(android.R.attr.windowBackground))" in window)
        // The multi-window listener is taken away in the very effect that adds it.
        val multi = window.substringAfter("fun multiWindowNow(activity: ComponentActivity): Boolean {").substringBefore("\n}\n")
        val effect = multi.substringAfter("DisposableEffect(activity) {")
        assertTrue(multi, "activity.addOnMultiWindowModeChangedListener(listener)" in effect)
        assertTrue(multi, "onDispose { activity.removeOnMultiWindowModeChangedListener(listener) }" in effect)
        assertTrue(effect.indexOf("addOnMultiWindowModeChangedListener") < effect.indexOf("onDispose {"))
        // The theme and the window both come from lookFor with multiWindow (WallpaperWindowTest checks they agree).
        assertTrue("multiWindow = multiWindow," in code("ui/theme/Theme.kt"))
        // Owner decision (24-11-2026): nothing blurs behind the window, anywhere in the app.
        for ((path, src) in mainDir("")) {
            for (api in listOf("setBackgroundBlurRadius", "CrossWindowBlur", "crossWindowBlur", "wallpaperBlur", "FLAG_BLUR_BEHIND", "setBlurBehindRadius")) {
                assertFalse("$api in $path", api in src)
            }
        }
        var dir: File? = File(".").absoluteFile
        while (dir != null && !File(dir, "app/src/main/AndroidManifest.xml").isFile) dir = dir.parentFile
        val mainSrc = File(dir, "app/src/main")
        for (f in mainSrc.walkTopDown().filter { it.isFile && it.extension in setOf("kt", "xml") }) {
            val text = f.readText()
            for (bad in listOf("windowIsTranslucent", "Theme.Translucent", "setTranslucent", "WallpaperManager", "windowShowWallpaper")) {
                assertFalse("$bad in ${f.path}", bad in text)
            }
        }
        val manifest = File(mainSrc, "AndroidManifest.xml").readText()
        assertFalse("SHOW_WALLPAPER" in manifest || "Wallpaper" in manifest)
        assertEquals(
            listOf("android.permission.INTERNET", "android.permission.CAMERA"),
            Regex("""<uses-permission android:name="([^"]+)"""").findAll(manifest).map { it.groupValues[1] }.toList(),
        )
    }

    /**
     * 2.1.1, task 3 (design, option B; review m-4 of task 2): «Sólido» keeps the bar of 2.1 (Material's, in the Scaffold's
     * bottom slot) and every other style the floating capsule, drawn over the content as a sibling of the NavHost in a Box
     * of the Scaffold's content (no Scaffold slot and no consumeWindowInsets above it, so its own navigation-bar inset is
     * the one capsuleSpace() counts). The NavHost always takes the bottom padding (navHostPadding): the content ends above
     * either bar. The capsule's five tabs navigate as the bar's do (one lambda for both, through the leave guard), with no
     * description on their icons (the label is read), and nothing above the capsule takes a drag (it only swallows downs).
     */
    @Test fun solidKeepsMaterialsBarAndTheOthersTheCapsule() {
        val src = code("ui/AppNavHost.kt")
        val b = blank(src)
        val scaffold = callRange(b, b.indexOf("Scaffold("))
        val body = src.substring(scaffold.first, scaffold.last + 1)
        val bottom = body.substringAfter("bottomBar = {").substringBefore("NavigationBarItem(")
        assertTrue(bottom, "if (!look.floatingBar) {" in bottom && "NavigationBar {" in bottom)
        assertTrue("val look = currentLook" in src)
        assertTrue(body, "val padding = navHostPadding(scaffoldPadding, look.floatingBar, capsuleSpace(), LocalLayoutDirection.current)" in body)
        assertTrue(body, "Box(Modifier.fillMaxSize()) {" in body)
        assertTrue(body, "NavHost(nav, startDestination = \"vault\", modifier = Modifier.padding(padding).consumeWindowInsets(padding))" in body)
        // The capsule comes after the whole NavHost call (a sibling over it), inside the Box, only when the bar floats.
        val navHost = callRange(b, b.indexOf("NavHost(nav,"))
        val capsule = b.indexOf("FloatingNavigationBar(")
        assertTrue(capsule > navHost.last)
        assertTrue(src.substring(navHost.last + 1, capsule).contains("if (look.floatingBar) {"))
        assertTrue(src.substring(capsule).startsWith("FloatingNavigationBar(Modifier.align(Alignment.BottomCenter)) {"))
        assertEquals(1, Regex("""consumeWindowInsets\(""").findAll(body).count())
        assertEquals(1, Regex("""\bNavigationBar \{""").findAll(b).count())
        assertEquals(1, Regex("""\bFloatingNavigationBar\(""").findAll(b).count())
        // The same five tabs and the same navigation, for the bar and the capsule.
        val item = src.substring(capsule, callRange(b, capsule).last + 1)
        assertTrue(item, "FloatingNavigationItem(\n" in item)
        assertTrue(item, "selected = currentTab == tab.route," in item && "onClick = { goToTab(tab) }," in item)
        assertTrue(item, "icon = { Icon(tab.icon, contentDescription = null) }," in item && "label = tab.label," in item)
        assertTrue(body, "onClick = { goToTab(tab) }," in body.substringAfter("NavigationBarItem("))
        val go = src.substringAfter("val goToTab: (Tab) -> Unit = { tab ->").substringBefore("\n    }\n")
        assertTrue(go, "leaveGuard.leave {" in go && "popUpTo(nav.graph.findStartDestination().id) { saveState = true }" in go)
        assertTrue(go, "launchSingleTop = true" in go && "restoreState = true" in go)
        // Nothing above the capsule takes a drag: a drag that starts on it reaches no ancestor (review m-4 of task 2).
        for (path in listOf("ui/AppNavHost.kt", "MainActivity.kt", "ui/NoLearningInput.kt", "ui/theme/Theme.kt")) {
            val c = code(path)
            for (api in listOf("pointerInput", "draggable", "scrollable(", "nestedScroll", "Pager", "detectDrag", "detectTransform", "swipeable")) {
                assertFalse("$api in $path", api in c)
            }
        }
    }

    /**
     * Audit FA-02 (2.1.2): V-1 is wired in SafBackupTarget (Android only, so jvm-check never compiles it). [create] keeps
     * only the string [app.seguridad.vault.documentOfTree] took, after createDocument and before Created; [rename] checks
     * the new URI before it keeps it. A change that drops either call fails here.
     */
    @Test fun safBackupTargetPassesEveryNewUriThroughDocumentOfTree() {
        val c = code("android/SafBackupTarget.kt")
        val create = c.substringAfter("override suspend fun create(name: String): BackupFile {").substringBefore("\n    }\n")
        val made = create.indexOf("DocumentsContract.createDocument(")
        val check = create.indexOf("if (!documentOfTree(tree.toString(), checked)) throw FileNotFoundException()")
        val kept = create.indexOf("return Created(Uri.parse(checked))")
        assertTrue(create, made >= 0 && check > made && kept > check)
        assertTrue(create, "val checked = doc.toString()" in create)
        assertEquals(create, 1, Regex("""Created\(""").findAll(create).count())
        val rename = c.substringAfter("override fun rename(to: String) {").substringBefore("\n        }\n\n")
        val renamed = rename.indexOf("DocumentsContract.renameDocument(")
        val guard = rename.indexOf("if (!documentOfTree(tree.toString(), renamed)) {")
        val thrown = rename.indexOf("throw FileNotFoundException()")
        val assigned = rename.indexOf("doc = Uri.parse(renamed)")
        assertTrue(rename, renamed >= 0 && guard > renamed && thrown > guard && assigned > thrown)
        assertEquals(rename, 1, Regex("""\bdoc = """).findAll(rename).count())
        // Exactly these two calls: one per URI the provider gives back.
        assertEquals(c, 2, Regex("""documentOfTree\(""").findAll(c).count())
    }

    /**
     * 3.3 bis (R84, R85): [app.seguridad.android.SafBackupTarget] never gives as whole a list the provider says it is not: any
     * of the three notices throws in `list`, and so does a row with no id or no name (R91). The names, to write the copy, are
     * taken as they come; `delete` only needs to see the id, whole or not, and throws when it does not (R91-5).
     */
    @Test fun laListaDeLaCarpetaMiraLosTresAvisosYBorrarLaUsa() {
        val c = code("android/SafBackupTarget.kt")
        assertTrue(c, "override fun list(prefix: String): List<BackupEntry> = children(whole = true).filter { it.name.startsWith(prefix) }" in c)
        assertTrue(c, "override fun nombres(prefix: String): Set<String> = children(whole = false)" in c)
        val delete = c.substringAfter("override fun delete(id: String) {").substringBefore("\n    }\n")
        val visto = delete.indexOf("if (children(whole = false).none { it.id == id }) throw IOException()")
        assertTrue(delete, visto >= 0 && delete.indexOf("DocumentsContract.deleteDocument(") > visto)
        assertTrue(c, "if (whole && c.extras.saysNotWhole()) throw IOException()" in c)
        val filas = c.substringAfter("while (c.moveToNext()) {").substringBefore("add(BackupEntry(id, name))").lines().map { it.trim() }.filter { it.isNotEmpty() }
        assertEquals(
            listOf("val id = c.getString(0)", "val name = c.getString(1)", "if (id == null || name == null) {", "if (whole) throw IOException()", "continue", "}"),
            filas,
        )
        assertEquals("only the list of what is there has to be whole", 1, c.split("children(whole = true)").size - 1)
        val avisos = c.substringAfter("private fun Bundle?.saysNotWhole(): Boolean =").substringBefore("\n\n").filterNot { it.isWhitespace() }
        assertEquals(
            "this!=null&&(getBoolean(DocumentsContract.EXTRA_LOADING)||containsKey(DocumentsContract.EXTRA_ERROR)||containsKey(DocumentsContract.EXTRA_INFO))",
            avisos,
        )
        // Only the name of the copy comes from [nombres]: nothing is deleted nor forgotten with it.
        assertEquals(1, Regex("""\.nombres\(""").findAll(code("vault/AutoBackup.kt")).count())
    }

    /**
     * 3.3 bis (R84, I-1): on Android `\\d` takes the digits of every script, and on the JVM of the tests only 0 to 9: a regular
     * expression of the app says `[0-9]`. No exceptions; `\\s` stays.
     */
    @Test fun nadieUsaClasesUnicodeParaCifras() {
        var dir: File? = File(".").absoluteFile
        while (dir != null && !File(dir, "app/src/main/java/app/seguridad").isDirectory) dir = dir.parentFile
        val archivos = File(dir, "app/src/main").walk().filter { it.isFile && it.extension in setOf("kt", "java") }.toList()
        assertTrue("${archivos.size}", archivos.size > 100)
        val cifras = Regex("""\\[dD]|\\[pP]\{(Is|general_category=|gc=)?(Nd|Digit|digit)\}|\[:digit:]""")
        assertTrue(listOf("""\d""", """\\d{8}""", """\D""", """\p{Nd}""", """\p{IsDigit}""").all { cifras.containsMatchIn(it) })
        val usos = archivos.flatMap { f -> f.readLines().mapIndexedNotNull { i, l -> if (cifras.containsMatchIn(l)) "${f.name}:${i + 1}" else null } }
        assertEquals(emptyList<String>(), usos)
    }

    /**
     * 3.0, the round of the branch review of part 1 (RBB-1 and RBB-4; R14-17 and R14-19): the view models that call the core
     * catch any failure, in this order, with fixed texts: one out of `viewModelScope.launch` closes the app. The name of
     * the exception's code never reaches the screen, and a failure inside the core does not blame the connection.
     */
    @Test fun `3_0 a failure of the core never closes «Cifrar texto» nor blames the connection`() {
        val c = code("ui/screens/SecurityToolsScreen.kt")
        val run = c.substringAfter("val result = KdfLock.derive(Dispatchers.Default) {").substringBefore("} finally {")
        val order = listOf("} catch (e: CryptoFailure) {", "} catch (e: CancellationException) {", "} catch (e: Exception) {", "} catch (e: OutOfMemoryError) {").map { run.indexOf(it) }
        assertTrue("$order", order.all { it >= 0 } && order == order.sorted())
        assertEquals("throw e", run.substring(order[1], order[2]).substringAfter("{").trim())
        assertEquals(
            "if (s.isCurrent(run)) s.error = if (encryptNow) \"No se pudo cifrar el texto.\" else \"No se pudo descifrar el texto.\"",
            run.substring(order[2], order[3]).substringAfter("{").trim(),
        )
        assertEquals("if (s.isCurrent(run)) s.error = KDF_NO_MEMORY_NOW", run.substring(order[3]).substringAfter("{").trim())
        val check = c.substringAfter("val n = pwned.times(pw)").substringBefore("} finally {")
        val nucleo = check.indexOf("} catch (e: NucleoException) {\n                false to \"No se pudo comprobar.\"\n")
        val red = check.indexOf("} catch (e: Exception) {\n                false to \"No se pudo comprobar. Revisa la conexión.\"\n")
        assertTrue("$nucleo $red", nucleo >= 0 && red > nucleo)
    }
}
