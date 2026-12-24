package io.github.sumirenokai.vesqen.ui.navigation

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.Locales
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.then
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import io.github.sumirenokai.vesqen.ui.theme.VesqenTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The rail's labels grow with system text up to 150 % and stay whole, on one line, inside the rail. */
class NavigationRailLabelTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var language by mutableStateOf("en")
    private var selected by mutableStateOf(VesqenDestination.LIBRARY)

    @Test fun labels_stay_whole_on_one_line_at_200_percent_text() {
        render(fontScale = 2f)
        forEachLabel(::assertWholeOnOneLine)
    }

    @Test fun labels_stop_growing_at_150_percent_text() {
        render(fontScale = 2f)
        forEachLabel { what, layout -> assertEquals("$what: text size in dp", 18f, layout.textSizeDp(), 0.1f) }
    }

    @Test fun labels_are_not_reduced_at_150_percent_text() {
        render(fontScale = 1.5f)
        forEachLabel { what, layout ->
            assertWholeOnOneLine(what, layout)
            assertEquals("$what: text size in dp", 18f, layout.textSizeDp(), 0.1f)
            assertEquals("$what: text size in sp", 12f, layout.layoutInput.style.fontSize.value, 0f)
        }
    }

    @Test fun the_mark_stands_whole_under_each_label_at_default_text() = assertMarksAreWhole(fontScale = 1f)

    @Test fun the_mark_stands_whole_under_each_label_at_200_percent_text() = assertMarksAreWhole(fontScale = 2f)

    /** The rail shows its selection as the bar does: a 16 × 2 dp mark under the label. */
    private fun assertMarksAreWhole(fontScale: Float) {
        render(fontScale)
        TopLevelDestinations.forEach { destination ->
            val item = compose.onNodeWithTag(destination.testTag).getUnclippedBoundsInRoot()
            val label = compose.onNode(labelOf(destination), useUnmergedTree = true).getUnclippedBoundsInRoot()
            val mark = compose.onNodeWithTag("${destination.testTag}.mark", useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertEquals("$destination: mark width", 16f, mark.width.value, 0.5f)
            assertEquals("$destination: mark height", 2f, mark.height.value, 0.5f)
            assertEquals("$destination: mark centre", label.center().value, mark.center().value, 0.6f)
            assertTrue("$destination: mark at ${mark.top}, label ends at ${label.bottom}", mark.top >= label.bottom)
            assertTrue("$destination: mark ends at ${mark.bottom}, item at ${item.bottom}", mark.bottom <= item.bottom)
        }
    }

    private fun DpRect.center() = (left + right) / 2

    private fun render(fontScale: Float) = compose.setContent {
        key(language) {
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.Locales(LocaleList(language)) then
                    DeviceConfigurationOverride.FontScale(fontScale),
            ) {
                VesqenTheme(darkTheme = false) {
                    VesqenNavigation(
                        selectedDestination = selected,
                        onDestinationSelected = {},
                        useNavigationRail = true,
                        modifier = Modifier.fillMaxHeight(),
                    )
                }
            }
        }
    }

    /** Every label in every language, also while its own tab is selected and the label is semibold. */
    private fun forEachLabel(check: (what: String, layout: TextLayoutResult) -> Unit) {
        Labels.forEach { (tag, labels) ->
            TopLevelDestinations.forEach { current ->
                compose.runOnIdle { language = tag; selected = current }
                compose.onNodeWithTag(current.testTag).assertIsSelected()
                TopLevelDestinations.forEachIndexed { index, destination ->
                    val layout = label(destination)
                    assertEquals("The label shown for $destination in $tag", labels[index], layout.layoutInput.text.text)
                    check("$tag ${labels[index]}${if (destination == current) " selected" else ""}", layout)
                }
            }
        }
    }

    private fun label(destination: VesqenDestination): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNode(labelOf(destination), useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single()
    }

    private fun labelOf(destination: VesqenDestination) =
        SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult) and hasAnyAncestor(hasTestTag(destination.testTag))

    private fun assertWholeOnOneLine(what: String, layout: TextLayoutResult) {
        val width = layout.multiParagraph.maxIntrinsicWidth / layout.layoutInput.density.density
        assertEquals("$what: lines, needs $width dp", 1, layout.lineCount)
        // Not hasVisualOverflow, which is also true here for a short label that fits.
        assertFalse("$what ends in an ellipsis, needs $width dp", layout.isLineEllipsized(0))
        assertTrue("$what needs $width dp", width <= NavigationRailWidth.value)
    }

    private fun TextLayoutResult.textSizeDp(): Float =
        with(layoutInput.density) { layoutInput.style.fontSize.toPx() / density }

    private companion object {
        /** In the order of [TopLevelDestinations]. */
        val Labels = mapOf(
            "en" to listOf("Library", "Now", "Chain", "Settings"),
            "zh-CN" to listOf("曲库", "正在播放", "链路", "设置"),
            "zh-Hant" to listOf("音樂庫", "正在播放", "鏈路", "設定"),
            "ja" to listOf("ライブラリ", "再生中", "経路", "設定"),
        )
    }
}
