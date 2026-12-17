package io.github.sumirenokai.vesqen.ui.navigation

import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.Locales
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.then
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.sumirenokai.vesqen.ui.theme.VesqenTheme
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * The compact bar shows every label and the whole selection mark in each language. Chinese and
 * Japanese labels use the phone's own font, whose lines are taller than those of Instrument Sans.
 *
 * Positions are read before clipping: a mark cut off by the bar would otherwise report only the part
 * that is still visible.
 */
class CompactNavigationLabelTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var language by mutableStateOf("en")
    private var selected by mutableStateOf(VesqenDestination.LIBRARY)

    @Test fun labels_and_mark_are_whole_at_default_text() = assertLabelsAndMarkAreWhole(fontScale = 1f)

    @Test fun labels_and_mark_are_whole_at_120_percent_text() = assertLabelsAndMarkAreWhole(fontScale = 1.2f)

    @Test fun labels_and_mark_are_whole_at_130_percent_text() = assertLabelsAndMarkAreWhole(fontScale = 1.3f)

    @Test fun labels_and_mark_are_whole_at_200_percent_text() = assertLabelsAndMarkAreWhole(fontScale = 2f)

    private fun assertLabelsAndMarkAreWhole(fontScale: Float) {
        compose.setContent {
            key(language) {
                DeviceConfigurationOverride(
                    DeviceConfigurationOverride.Locales(LocaleList(language)) then
                        DeviceConfigurationOverride.FontScale(fontScale),
                ) {
                    VesqenTheme(darkTheme = false) {
                        Box(Modifier.width(360.dp)) {
                            VesqenNavigation(
                                selectedDestination = selected,
                                onDestinationSelected = {},
                                useNavigationRail = false,
                            )
                        }
                    }
                }
            }
        }
        Languages.forEach { tag ->
            TopLevelDestinations.forEach { current ->
                compose.runOnIdle { language = tag; selected = current }
                compose.onNodeWithTag(current.testTag).assertIsSelected()
                compose.onNodeWithTag(BarTag).assertHeightIsEqualTo(CompactNavigationBarContentHeight)
                TopLevelDestinations.forEach {
                    compose.onNodeWithTag(it.testTag).assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
                    assertLabelIsWhole(tag, it)
                }
                assertMarkIsWhole(tag, current)
            }
        }
    }

    private fun assertLabelIsWhole(tag: String, destination: VesqenDestination) {
        val layout = label(destination).textLayout()
        val what = "$tag ${layout.layoutInput.text}"
        assertEquals("The label shown for $destination in $tag", labelText(tag, destination), layout.layoutInput.text.text)
        assertEquals("$what: lines", 1, layout.lineCount)
        assertFalse("$what ends in an ellipsis", layout.isLineEllipsized(0))
        val bar = compose.onNodeWithTag(BarTag).fetchSemanticsNode()
        val label = label(destination).fetchSemanticsNode()
        assertTrue("$what ends ${label.bottom - bar.bottom} px below the bar", label.bottom <= bar.bottom)
    }

    private fun assertMarkIsWhole(tag: String, destination: VesqenDestination) {
        val what = "The mark of $destination in $tag"
        val bar = compose.onNodeWithTag(BarTag).fetchSemanticsNode()
        val label = label(destination).fetchSemanticsNode()
        val mark = compose.onNodeWithTag("${destination.testTag}.mark", useUnmergedTree = true).fetchSemanticsNode()
        val whole = with(compose.density) { IntSize(16.dp.roundToPx(), 2.dp.roundToPx()) }
        assertEquals("$what: size in px", whole, mark.size)
        assertTrue("$what starts ${label.bottom - mark.top} px above the end of its label", label.bottom <= mark.top)
        assertTrue("$what ends ${mark.bottom - bar.bottom} px below the bar", mark.bottom <= bar.bottom)
    }

    private fun label(destination: VesqenDestination): SemanticsNodeInteraction = compose.onNode(
        SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult) and
            hasAnyAncestor(hasTestTag(destination.testTag)),
        useUnmergedTree = true,
    )

    private fun SemanticsNodeInteraction.textLayout(): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single()
    }

    private fun labelText(tag: String, destination: VesqenDestination): String {
        val configuration = Configuration(compose.activity.resources.configuration)
        configuration.setLocale(Locale.forLanguageTag(tag))
        return compose.activity.createConfigurationContext(configuration).getString(destination.labelRes)
    }

    private val SemanticsNode.top: Float get() = positionInRoot.y
    private val SemanticsNode.bottom: Float get() = positionInRoot.y + size.height

    private companion object {
        const val BarTag = "vesqen.navigation.compact"
        val Languages = listOf("en", "zh-CN", "zh-Hant", "ja")
    }
}
