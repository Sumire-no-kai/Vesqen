package io.github.sumirenokai.vesqen.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onNodeWithContentDescription
import org.junit.Rule
import org.junit.Test

class ThinSliderUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    /** With a node under the slider, Compose moves its name there and TalkBack 17 reads only the value (iQOO 9). */
    @OptIn(ExperimentalMaterial3Api::class)
    @Test fun theKnobAndTheLineLeaveTheNameOnTheSlider() {
        compose.setContent {
            Slider(
                value = .4f,
                onValueChange = {},
                modifier = Modifier.semantics { contentDescription = "Playback progress" },
                thumb = { ThinSliderThumb(Color.Black) },
                track = { ThinSliderTrack(it, Color.Black) },
            )
        }
        compose.onNodeWithContentDescription("Playback progress", useUnmergedTree = true).onChildren().assertCountEquals(0)
    }
}
