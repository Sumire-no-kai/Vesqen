package io.github.sumirenokai.vesqen.ui.theme

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The spacing and type scales of DESIGN.md, read from the UI sources so that a loose number fails here. */
class DesignScaleTest {
    @Test fun `gaps and margins come from the spacing scale`() {
        val loose = uiSources().flatMap { (path, source) ->
            SPACING_CALL.findAll(source).flatMap { call ->
                DP_LITERAL.findAll(arguments(source, call.range.last)).map { it.groupValues[1] }
                    .filter { it.toFloat() > HAIR_GAP_DP && it != TOUCH_TARGET_DP }
                    .map { "$path: ${call.groupValues[1]}(… $it.dp …)" }
            }
        }
        assertEquals("Use VesqenSpacing", emptyList<String>(), loose)
    }

    @Test fun `text sizes come from the type scale`() {
        val sizes = uiSources().flatMap { (path, source) ->
            FONT_SIZE.findAll(source).map { path to it.groupValues.drop(1).first(String::isNotEmpty) }
        }
        assertTrue("Type.kt was not read", sizes.count { it.first.endsWith("Type.kt") } >= 13)
        val loose = sizes.filterNot { it.second in TYPE_SCALE_SP }
        assertEquals("Use a size of the type scale: $TYPE_SCALE_SP", emptyList<Pair<String, String>>(), loose)
    }

    private fun uiSources(): List<Pair<String, String>> {
        val sources = File("src").listFiles().orEmpty()
            .filter { it.isDirectory && listOf("test", "androidTest").none(it.name::startsWith) }
            .flatMap { root -> root.walkTopDown().filter { it.extension == "kt" && "/vesqen/ui/" in it.invariantSeparatorsPath }.toList() }
            .map { it.invariantSeparatorsPath to it.readText().replace(LINE_COMMENT, "") }
        assertTrue("No UI sources found", sources.isNotEmpty())
        return sources
    }

    /** What stands between the parenthesis at [open] and its partner. */
    private fun arguments(source: String, open: Int): String {
        var depth = 0
        for (index in open until source.length) {
            when (source[index]) {
                '(' -> depth++
                ')' -> if (--depth == 0) return source.substring(open, index)
            }
        }
        return source.substring(open)
    }

    private companion object {
        /** Lines of one text block stand 1 or 2 dp apart, which is no step of the scale. */
        const val HAIR_GAP_DP = 2f

        /** Text that keeps clear of an icon button leaves its touch target free. */
        const val TOUCH_TARGET_DP = "48"
        val TYPE_SCALE_SP = setOf("11", "12", "13", "15", "16", "17", "19", "22", "27", "28", "32", "34")

        val LINE_COMMENT = Regex("""(?m)(?<!:)//.*$""")
        val SPACING_CALL = Regex("""\b(padding|PaddingValues|spacedBy|Spacer)\(""")
        val DP_LITERAL = Regex("""(?<![\w.])(\d+(?:\.\d+)?)\.dp\b""")

        /** `fontSize = 13.sp`, the largest size of an auto-sized text, and the sizes `Type.kt` passes to its helpers. */
        val FONT_SIZE = Regex("""\b(?:fontSize|maxFontSize) = (\d+(?:\.\d+)?)\.sp|\b(?:title|sans)\((\d+), \d+""")
    }
}
