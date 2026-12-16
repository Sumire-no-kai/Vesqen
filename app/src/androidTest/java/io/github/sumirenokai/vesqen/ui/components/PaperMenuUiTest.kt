package io.github.sumirenokai.vesqen.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.sumirenokai.vesqen.ui.theme.VesqenTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** #502: the chosen item stands out without colour, and large text neither cuts nor shrinks an item. */
class PaperMenuUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val clicks = mutableListOf<String>()

    @Test fun the_chosen_item_is_heavier_and_selected() {
        render()
        compose.onNodeWithTag("chosen").assertIsSelected()
        compose.onNodeWithTag("other").assertIsNotSelected()
        assertEquals(FontWeight.SemiBold, layoutOf(CHOSEN).layoutInput.style.fontWeight)
        assertEquals(FontWeight.Normal, layoutOf(OTHER).layoutInput.style.fontWeight)
    }

    @Test fun an_action_does_not_claim_a_selected_state() {
        render()
        compose.onNodeWithTag("action").assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Selected))
        compose.onNodeWithTag("action").performClick()
        assertEquals(listOf("action"), clicks)
    }

    @Test fun items_stay_whole_at_200_percent_text() {
        render(fontScale = 2f)
        for ((tag, label) in listOf("action" to ACTION, "chosen" to CHOSEN, "other" to OTHER)) {
            compose.onNodeWithTag(tag).assertHeightIsAtLeast(48.dp)
            val layout = layoutOf(label)
            assertEquals("Text scale of $label", 2f, layout.layoutInput.density.fontScale)
            // Not hasVisualOverflow, which also counts the unused width beside a short label.
            val widest = (0 until layout.lineCount).maxOf(layout::getLineRight)
            assertTrue("$label is cut", !layout.didOverflowHeight && widest <= layout.size.width)
        }
    }

    private fun render(fontScale: Float = 1f) = compose.setContent {
        VesqenTheme(darkTheme = false) {
            Box {
                PaperMenu(expanded = true, onDismissRequest = {}) {
                    // Inside the menu: its popup takes the window's font scale, not the override around it.
                    DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(fontScale)) {
                        Column {
                            PaperMenuItem(ACTION, onClick = { clicks += "action" }, Modifier.testTag("action"), icon = Icons.Outlined.Info)
                            PaperMenuItem(CHOSEN, onClick = {}, Modifier.testTag("chosen"), selected = true)
                            PaperMenuItem(OTHER, onClick = {}, Modifier.testTag("other"), selected = false)
                        }
                    }
                }
            }
        }
    }

    private fun layoutOf(label: String): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(label, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single()
    }

    private companion object {
        const val ACTION = "Show the alphabetical index beside the songs"
        const val CHOSEN = "Date added, newest first"
        const val OTHER = "Artist"
    }
}
