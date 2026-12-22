// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * AU2-2 (audit of part 1, zone 2): a `catch` of an `Exception` that wipes a key or takes back something half done never
 * sees an `Error` (out of memory, which the core also throws). So each `try` with such a `catch` also has one of
 * `Throwable`, which does the same and throws it again. It reads the text of the code: a `catch` that cleans up through a
 * function not listed in [cleans], or outside the `catch`, is not seen here.
 */
class ErrorCleanupSourceTest {
    private val main = listOf(File("src/main/java"), File("../app/src/main/java"), File("app/src/main/java")).first { it.isDirectory }

    private val head = Regex("""catch \(\w+: ([\w.]+)\) \{""")

    /** Kinds of `catch` that let an `Error` go by. One of a single failure (CryptoFailure, say) says why it is another case. */
    private val partial = setOf("Exception", "CancellationException", "IOException", "RuntimeException")

    private val cleans = Regex("""\bfill\((0|'\\u0000')\)|\bdiscard\w*\(|\bdeleteNow\(|\bdeleteRecursively\(|\bdelete\(\)|\bputBack\(|\bundo\(|\breturnMoved\(""")

    /** Each chain of catches of [src] that cleans up in a partial one and has none of Throwable: the line it starts at. */
    private fun holes(src: String): List<Int> {
        val out = ArrayList<Int>()
        var from = 0
        while (true) {
            val first = head.find(src, from) ?: return out
            val kinds = ArrayList<String>()
            var cleaning = false
            var m: MatchResult? = first
            var end = first.range.first
            while (m != null) {
                val close = closing(src, m.range.last)
                kinds += m.groupValues[1]
                if (m.groupValues[1] in partial && cleans.containsMatchIn(src.substring(m.range.last, close))) cleaning = true
                end = close + 1
                m = head.matchAt(src, end + src.substring(end).takeWhile { it.isWhitespace() }.length)
            }
            if (cleaning && "Throwable" !in kinds) out += src.substring(0, first.range.first).count { it == '\n' } + 1
            from = first.range.last + 1 // Also the chains inside this one's blocks.
            if (kinds.size > 1) from = nested(src, first, end)
        }
    }

    /** Goes on after a chain already read whole; a `try` inside one of its blocks would be missed, so there must be none that cleans. */
    private fun nested(src: String, first: MatchResult, end: Int): Int {
        val inside = Regex("""\btry \{""").findAll(src.substring(first.range.last, end)).count()
        return if (inside == 0) end else first.range.last + 1
    }

    /** The brace that closes the one at [open]. */
    private fun closing(src: String, open: Int): Int {
        var depth = 0
        for (i in open until src.length) {
            if (src[i] == '{') depth++
            if (src[i] == '}' && --depth == 0) return i
        }
        return src.length - 1
    }

    /** The code of [f] without its line comments. */
    private fun code(f: File) = f.readLines().joinToString("\n") { it.replace(Regex("""(^|\s)(//|\*|/\*).*"""), "") }

    @Test fun everyCleanUpOfAnExceptionAlsoRunsForAnError() {
        val found = main.walkTopDown().filter { it.extension == "kt" }.sortedBy { it.path }
            .flatMap { f -> holes(code(f)).map { "${f.relativeTo(main).invariantSeparatorsPath}:$it" } }.toList()
        assertEquals(emptyList<String>(), found)
    }

    @Test fun theDetectorSeesAHole() {
        assertEquals(listOf(2), holes("try {\n} catch (e: Exception) {\n    key.fill(0)\n    throw e\n}"))
        assertEquals(listOf(1), holes("try { } catch (e: CancellationException) { discardDocumentNow(c, d); throw e } catch (e: Exception) { x() }"))
        assertTrue(holes("try { } catch (e: Exception) { key.fill(0); throw e } catch (e: Throwable) { key.fill(0); throw e }").isEmpty())
        assertTrue(holes("try { } catch (e: Throwable) { key.fill(0); throw e }").isEmpty())
        assertTrue(holes("try { } catch (e: Exception) { false }").isEmpty())
    }
}
