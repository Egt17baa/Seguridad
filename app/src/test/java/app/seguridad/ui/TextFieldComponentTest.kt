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

    /** The only file that may use Material's field, by its path: a file with the same name elsewhere may not. */
    private val component = "ui/theme/TextFields.kt"

    private fun path(f: File) = f.relativeTo(sources).invariantSeparatorsPath

    /** A string (kept, with what looks like a comment inside it) or a comment (removed). */
    private val stringOrComment = Regex(
        listOf(
            "\"\"\".*?\"\"\"", // a raw string
            "\"[^\"\\\\\\n]*+(?:\\\\.[^\"\\\\\\n]*+)*+\"", // a string
            """'(?:\\.[^'\n]*+|[^'\\\n])'""", // a character
            """//[^\n]*+""",
            """/\*.*?\*/""",
        ).joinToString("|"),
        RegexOption.DOT_MATCHES_ALL,
    )

    /**
     * Code only: each comment goes, not the line it is on, so it neither passes the check nor breaks it nor hides the code
     * next to it. A name with its package is put together: no backticks, and no spaces or line breaks round its dots.
     */
    private fun code(text: String) = stringOrComment
        .replace(text) { if (it.value.startsWith("/")) " " else it.value }
        .replace("`", "").replace(Regex("""\s*\.\s*"""), ".")

    /**
     * What puts a text field on the screen without going through `ui/theme/TextFields.kt`: Compose's text fields and the
     * components that have one inside (search bars, pickers of a date or a time), imported, with another name or with the
     * package in the call; a whole package of them imported with `*`; and Android's views that have one inside.
     */
    private val foreign = listOf(
        Regex("""androidx\.compose\.(material3|material|foundation\.text)(\.\w+)*\.(\w*TextField|\w*SearchBar\w*|(Date|DateRange|Time)(Picker|Input))\b"""),
        Regex("""import androidx\.compose\.(material3|material|foundation\.text)\.\*"""),
        Regex("""\b(\w*EditText|\w*AutoCompleteTextView|SearchView|NumberPicker|\w*WebView)\b"""),
    )

    /** What puts any view of Android inside a screen: refused too, but for the files of [withAndroidView]. */
    private val androidView = Regex("""\b(AndroidView\w*|AndroidFragment)\b""")

    /** The files that may use one, by their path, and why: it holds no text field. None today. */
    private val withAndroidView = emptyMap<String, String>()

    private fun foreignFields(text: String): List<String> = foreign.flatMap { r -> r.findAll(code(text)).map { it.value } }

    /** What is wrong in the file [path] with the content [text]. */
    private fun wrong(path: String, text: String): List<String> =
        (if (path == component) emptyList() else foreignFields(text)) +
            (if (path in withAndroidView) emptyList() else androidView.findAll(code(text)).map { it.value }.toList())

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
            "import android.widget.NumberPicker",
            "import android.webkit.WebView",
            "import androidx.compose.ui.viewinterop.AndroidView",
            "    androidx.compose.ui.viewinterop.AndroidViewBinding(Hoja::inflate)",
            "    androidx.compose.material3\n        .TextField(value, onValueChange)",
            "    androidx.compose.material3 . TextField(value, onValueChange)",
            "    androidx.compose.`material3`.TextField(value, onValueChange)",
            "    /* x */ androidx.compose.material3.TextField(value, onValueChange)",
            "    androidx.compose.material3./* x */TextField(value, onValueChange)",
            "    /* x\n    y */ androidx.compose.material3.TextField(value, onValueChange)",
            "    open(\"https://ejemplo.org\"); androidx.compose.material3.TextField(value, onValueChange)",
        )) assertEquals(bad, 1, wrong("ui/screens/Pantalla.kt", bad).size)
        for (good in listOf(
            "import app.seguridad.ui.theme.OutlinedTextField",
            "import androidx.compose.ui.text.input.TextFieldValue",
            "import androidx.compose.material3.OutlinedTextFieldDefaults",
            "import androidx.compose.material3.Text",
            "import androidx.compose.foundation.text.KeyboardOptions",
            "/**\n * Compose's androidx.compose.material3.OutlinedTextField\n */",
            "    val a = 1 // no AndroidView here",
        )) assertEquals(good, emptyList<String>(), wrong("ui/screens/Pantalla.kt", good))
        // The exception is that file, not its name.
        val field = "import androidx.compose.material3.OutlinedTextField"
        assertEquals(emptyList<String>(), wrong("ui/theme/TextFields.kt", field))
        assertEquals(1, wrong("ui/screens/TextFields.kt", field).size)
    }

    @Test fun everyTextFieldIsTheOneOfTheApp() {
        val files = sources.walkTopDown().filter { it.extension == "kt" || it.extension == "java" }.toList()
        val found = files.flatMap { f -> wrong(path(f), f.readText()).map { "${path(f)}: $it" } }
        assertEquals("Use app.seguridad.ui.theme.OutlinedTextField", "", found.joinToString("\n"))
        // There are fields to look at: 45 calls when this was written.
        val fields = files.filter { path(it) != component }.sumOf { f -> Regex("""(?<![\w.])OutlinedTextField\(""").findAll(code(f.readText())).count() }
        assertTrue("$fields", fields >= 40)
    }

    /** Only this file uses Material's field, once for a text and once for a text with its selection. */
    @Test fun theComponentIsMaterialsField() {
        val used = foreignFields(File(sources, component).readText())
        assertEquals(List(2) { "androidx.compose.material3.OutlinedTextField" }, used)
    }
}
