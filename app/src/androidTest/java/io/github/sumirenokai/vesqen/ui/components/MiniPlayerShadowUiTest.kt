package io.github.sumirenokai.vesqen.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import io.github.sumirenokai.vesqen.playback.PlaybackSnapshot
import io.github.sumirenokai.vesqen.ui.theme.LocalVesqenColors
import io.github.sumirenokai.vesqen.ui.theme.VesqenTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** #490: the capsule floats 4 dp above the navigation, and its shadow darkened the bar's top edge. */
class MiniPlayerShadowUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun theShadowFadesBeforeTheNavigation() {
        compose.setContent {
            VesqenTheme(darkTheme = false) {
                // At the bottom of the window, as in the app: the light is above the screen, so a shadow
                // reaches further the lower its surface is. Below the capsule is 60 dp of the bar's colour.
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                    Box(
                        modifier = Modifier.size(320.dp, 160.dp).background(LocalVesqenColors.current.navigation).testTag("stage"),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        MiniPlayer(
                            snapshot = PlaybackSnapshot(isControllerReady = true, trackId = 1, title = "Evening", artist = "Artist"),
                            currentTrack = null, onOpenNow = {}, onPrevious = {}, onPlayPause = {}, onNext = {},
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 60.dp),
                        )
                    }
                }
            }
        }
        val image = compose.onNodeWithTag("stage").captureToImage()
        val pixels = image.toPixelMap()
        val dp = image.height / 160f
        fun light(belowCapsule: Float) = pixels[image.width / 2, ((100 + belowCapsule) * dp).toInt()].luminance()
        // Past the shadow, and above the gesture bar, where some phones paint a band of their own into the window.
        val plain = light(30f)
        // Just under the line at the top of the bar, 4 dp below the capsule.
        val darkening = (plain - light(5.5f)) / plain
        assertTrue("The shadow darkens the top of the navigation by ${(darkening * 100).toInt()} %", darkening < .08f)
    }
}
