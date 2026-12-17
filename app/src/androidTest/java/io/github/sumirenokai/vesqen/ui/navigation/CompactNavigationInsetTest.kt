package io.github.sumirenokai.vesqen.ui.navigation

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.WindowInsets
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import io.github.sumirenokai.vesqen.ui.theme.LocalVesqenColors
import io.github.sumirenokai.vesqen.ui.theme.VesqenTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test

/** The bar's colour stopped above the gesture bar, where the page's slightly darker paper showed. */
class CompactNavigationInsetTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun theBarsColourReachesTheEndOfTheWindow() {
        var bar = 0
        var page = 0
        compose.setContent {
            val inset = with(LocalDensity.current) { 24.dp.roundToPx() }
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, inset)).build()
            DeviceConfigurationOverride(DeviceConfigurationOverride.WindowInsets(insets)) {
                VesqenTheme(darkTheme = false) {
                    bar = LocalVesqenColors.current.navigation.toArgb()
                    page = MaterialTheme.colorScheme.background.toArgb()
                    Box(Modifier.width(320.dp).background(MaterialTheme.colorScheme.background).testTag("stage").padding(top = 8.dp)) {
                        VesqenNavigation(VesqenDestination.LIBRARY, onDestinationSelected = {}, useNavigationRail = false)
                    }
                }
            }
        }
        val top = with(compose.density) { 8.dp.roundToPx() }
        val pixels = compose.onNodeWithTag("stage").captureToImage().toPixelMap()
        fun colour(y: Int) = Integer.toHexString(pixels[2, y].toArgb())
        assertEquals("under the gesture bar", Integer.toHexString(bar), colour(pixels.height - 2))
        assertEquals("beside the items", Integer.toHexString(bar), colour(pixels.height / 3))
        // Half of the 1 dp line lies on the page, where the bar does not cover it.
        assertEquals("above the line", Integer.toHexString(page), colour(top / 2))
        assertNotEquals("the line on the bar's upper edge", Integer.toHexString(page), colour(top - 1))
    }
}
