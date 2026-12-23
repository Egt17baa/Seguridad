// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 3.0, task P.2 (RB-4; R15-1 of the director): the screen without the core is readable with the light and the dark theme
 * because it uses Material's two default schemes, by the system's setting, and no colour of its own. Read as text; that the
 * screen comes out with both themes is seen in the emulator (scripts/emulador/fa0-08.sh). The colours are not measured.
 */
class NucleoAbiSourceTest {
    private val source: String = generateSequence(File(".").absoluteFile) { it.parentFile }
        .map { File(it, "app/src/main/java/app/seguridad/ui/NucleoAbi.kt") }.first { it.isFile }.readText()

    private val schemes = "MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme())"

    /** H-3 of the review: exact, so nothing that paints or fades comes in without changing this list. */
    private val imports = listOf(
        "android.os.Build",
        "androidx.compose.foundation.isSystemInDarkTheme",
        "androidx.compose.foundation.layout.Box",
        "androidx.compose.foundation.layout.fillMaxSize",
        "androidx.compose.foundation.layout.padding",
        "androidx.compose.foundation.layout.safeDrawingPadding",
        "androidx.compose.foundation.rememberScrollState",
        "androidx.compose.foundation.verticalScroll",
        "androidx.compose.material3.MaterialTheme",
        "androidx.compose.material3.Surface",
        "androidx.compose.material3.Text",
        "androidx.compose.material3.darkColorScheme",
        "androidx.compose.material3.lightColorScheme",
        "androidx.compose.runtime.Composable",
        "androidx.compose.ui.Alignment",
        "androidx.compose.ui.Modifier",
        "androidx.compose.ui.text.style.TextAlign",
        "androidx.compose.ui.unit.dp",
        "app.seguridad.nucleo.Nucleo",
        "app.seguridad.nucleo.textoSinNucleo",
    )

    private fun problems(text: String): List<String> {
        val code = text.replace(Regex("""(?s)/\*.*?\*/"""), "").lines().joinToString("\n") { it.substringBefore("//") }
        val found = mutableListOf<String>()
        if (schemes !in code) found += "not Material's two schemes, by the system's theme"
        for (scheme in listOf("darkColorScheme(", "lightColorScheme(")) {
            if (code.split(scheme).size != 2) found += "$scheme more or less than once"
        }
        // «color =» with any spaces; «colorScheme =» is not it.
        for (own in listOf("""\bColor\s*\(""", """\bColor\s*\.""", """\b[a-zA-Z]*[cC]olor\s*=""", """\bcolors\s*=""")) {
            Regex(own).find(code)?.let { found += "a colour of its own: ${it.value}" }
        }
        val (imported, body) = code.lines().partition { it.startsWith("import ") }
        val names = imported.map { it.removePrefix("import ").trim() }.sorted()
        if (names != imports) found += "imports: ${(names - imports.toSet()) + (imports - names.toSet())}"
        // What needs no import: a constant of this package, a full name, a second theme.
        val rest = body.joinToString("\n")
        for ((call, exact) in listOf("MaterialTheme(" to schemes, "Surface(" to "Surface(Modifier.fillMaxSize())")) {
            if (rest.split(call).size != 2 || exact !in rest) found += "$call is not only «$exact»"
        }
        for (paints in listOf("androidx.", "background", "alpha", "LocalContentColor", "provides")) if (paints in rest) found += "it uses $paints"
        return found
    }

    @Test fun theScreenWithoutTheCoreUsesMaterialsTwoSchemesAndNoColourOfItsOwn() {
        assertEquals(emptyList<String>(), problems(source))
        for ((from, to) in listOf(
            "textAlign = TextAlign.Center," to "textAlign = TextAlign.Center,\n color = Color.Black,",
            "Surface(Modifier.fillMaxSize())" to "Surface(Modifier.fillMaxSize(), contentColor = MaterialTheme.colorScheme.outline)",
            "Surface(Modifier.fillMaxSize())" to "Surface(Modifier.fillMaxSize().background(Color(0xFF000000)))",
            "if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()" to "darkColorScheme()",
            "else lightColorScheme()" to "else darkColorScheme()",
            "if (isSystemInDarkTheme())" to "if (true)",
            "lightColorScheme()" to "lightColorScheme(onSurface = Gris)",
            "Surface(Modifier.fillMaxSize())" to "Surface(Modifier.fillMaxSize().background(Gris))",
            "Surface(Modifier.fillMaxSize())" to "Surface(Modifier.fillMaxSize(), RectangleShape, Gris)",
            "Surface(Modifier.fillMaxSize())" to "CompositionLocalProvider(LocalContentColor provides Gris) { Surface(Modifier.fillMaxSize())",
            ".padding(24.dp)" to ".padding(24.dp).alpha(0.1f)",
            "Surface(Modifier.fillMaxSize())" to "MaterialTheme(esquemaPropio) { Surface(Modifier.fillMaxSize())",
        )) {
            val at = source.indexOf("fun NucleoAbiScreen")
            assertTrue(from, source.indexOf(from, at) >= 0)
            assertTrue(to, problems(source.substring(0, at) + source.substring(at).replaceFirst(from, to)).isNotEmpty())
        }
        val dp = "import androidx.compose.ui.unit.dp\n"
        assertTrue(dp in source)
        assertTrue("another import", problems(source.replace(dp, "import androidx.compose.ui.draw.blur\n$dp")).isNotEmpty())
    }
}
