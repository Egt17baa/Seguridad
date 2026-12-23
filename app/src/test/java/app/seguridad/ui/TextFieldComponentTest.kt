// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Every text field of the app is the one of `ui/theme/TextFields.kt`. The project has no Compose UI test library nor
 * Robolectric, so it is checked in the source, as `ScreenSourcesTest` does.
 */
class TextFieldComponentTest {
    private val sources: File by lazy {
        generateSequence(File(".").absoluteFile) { it.parentFile }
            .map { File(it, "app/src/main/java/app/seguridad") }.first { it.isDirectory }
    }

    /** Code only: a comment neither passes the check nor breaks it. */
    private fun code(text: String) = text.lines()
        .filterNot { it.trimStart().let { l -> l.startsWith("//") || l.startsWith("*") || l.startsWith("/*") } }
        .joinToString("\n")

    /**
     * What puts a text field on the screen without going through `ui/theme/TextFields.kt`: Compose's text fields and the
     * components that have one inside (search bars, pickers of a date or a time), imported, with another name or with the
     * package in the call; a whole package of them imported with `*`; and the text fields of Android's views.
     */
    private val foreign = listOf(
        Regex("""androidx\.compose\.(material3|material|foundation\.text)(\.\w+)*\.(\w*TextField|\w*SearchBar\w*|(Date|DateRange|Time)(Picker|Input))\b"""),
        Regex("""import androidx\.compose\.(material3|material|foundation\.text)\.\*"""),
        Regex("""\b(\w*EditText|\w*AutoCompleteTextView|SearchView)\b"""),
    )

    private fun foreignFields(text: String): List<String> = foreign.flatMap { r -> r.findAll(code(text)).map { it.value } }

    @Test fun theRuleSeesAFieldOutsideTheComponent() {
        for (bad in listOf(
            "import androidx.compose.material3.OutlinedTextField",
            "import androidx.compose.material3.OutlinedTextField as Campo",
            "import androidx.compose.material3.TextField",
            "import androidx.compose.material3.OutlinedSecureTextField",
            "import androidx.compose.material3.*",
            "import androidx.compose.foundation.text.BasicTextField",
            "import androidx.compose.foundation.text.BasicSecureTextField",
            "import androidx.compose.foundation.text.*",
            "import androidx.compose.material3.DockedSearchBar",
            "import androidx.compose.material3.SearchBarDefaults",
            "import androidx.compose.material3.DatePicker",
            "    androidx.compose.material3.OutlinedTextField(value, onValueChange)",
            "import android.widget.EditText",
            "    AndroidView({ android.widget.EditText(it) })",
        )) assertEquals(bad, 1, foreignFields(bad).size)
        for (good in listOf(
            "import app.seguridad.ui.theme.OutlinedTextField",
            "import androidx.compose.ui.text.input.TextFieldValue",
            "import androidx.compose.material3.OutlinedTextFieldDefaults",
            "import androidx.compose.material3.Text",
            "import androidx.compose.foundation.text.KeyboardOptions",
            " * Compose's androidx.compose.material3.OutlinedTextField",
        )) assertEquals(good, emptyList<String>(), foreignFields(good))
    }

    @Test fun everyTextFieldIsTheOneOfTheApp() {
        val files = sources.walkTopDown().filter { it.extension == "kt" || it.extension == "java" }.toList()
        val found = files.filter { it.name != "TextFields.kt" }
            .flatMap { f -> foreignFields(f.readText()).map { "${f.relativeTo(sources)}: $it" } }
        assertEquals("Use app.seguridad.ui.theme.OutlinedTextField", "", found.joinToString("\n"))
        // There are fields to look at: 45 calls when this was written.
        val fields = files.filter { it.name != "TextFields.kt" }.sumOf { f -> Regex("""(?<![\w.])OutlinedTextField\(""").findAll(code(f.readText())).count() }
        assertTrue("$fields", fields >= 40)
    }

    /** Only this file uses Material's field, once for a text and once for a text with its selection. */
    @Test fun theComponentIsMaterialsField() {
        val used = foreignFields(File(sources, "ui/theme/TextFields.kt").readText())
        assertEquals(List(2) { "androidx.compose.material3.OutlinedTextField" }, used)
    }
}
