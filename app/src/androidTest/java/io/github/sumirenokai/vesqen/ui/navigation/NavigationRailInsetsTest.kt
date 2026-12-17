package io.github.sumirenokai.vesqen.ui.navigation

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.WindowInsets
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.then
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsCompat.Type
import io.github.sumirenokai.vesqen.library.AudioTrack
import io.github.sumirenokai.vesqen.playback.PlaybackSnapshot
import io.github.sumirenokai.vesqen.ui.LibraryUiState
import io.github.sumirenokai.vesqen.ui.MusicAccess
import io.github.sumirenokai.vesqen.ui.VesqenAppContent
import io.github.sumirenokai.vesqen.ui.VesqenUiState
import io.github.sumirenokai.vesqen.ui.theme.VesqenMotionPolicy
import io.github.sumirenokai.vesqen.ui.theme.VesqenTheme
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

/**
 * The rail keeps its full width beside a cutout or a system bar on its own side, and the page next to
 * it does not leave that space free a second time.
 */
class NavigationRailInsetsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun cutout_beside_the_rail_in_landscape() = assertRailAndPage(Landscape, left = SideInset, type = Type.displayCutout())

    @Test fun cutout_beside_the_rail_in_portrait() = assertRailAndPage(Portrait, left = SideInset, type = Type.displayCutout())

    @Test fun cutout_beside_the_rail_with_large_text() =
        assertRailAndPage(Landscape, left = SideInset, type = Type.displayCutout(), fontScale = 2f)

    @Test fun cutout_opposite_the_rail() = assertRailAndPage(Landscape, right = SideInset, type = Type.displayCutout())

    @Test fun navigation_buttons_beside_the_rail() = assertRailAndPage(Landscape, left = SideInset, type = Type.navigationBars())

    @Test fun no_side_inset() = assertRailAndPage(Landscape, type = Type.navigationBars())

    @Test fun a_page_without_the_rail_keeps_clear_of_the_cutout_itself() {
        render(Portrait, left = SideInset, type = Type.displayCutout())
        compose.onNodeWithTag("vesqen.nav.settings").performClick()
        compose.onNodeWithTag("vesqen.settings").performScrollToNode(hasTestTag("vesqen.settings.about"))
        compose.onNodeWithTag("vesqen.settings.about").performClick()
        compose.onAllNodesWithTag("vesqen.nav.settings").assertCountEquals(0)
        val page = bounds("vesqen.about")
        assertNear("page start", SideInset, page.left)
        assertNear("page end", Portrait.width, page.right)
    }

    private fun assertRailAndPage(
        window: DpSize,
        left: Dp = 0.dp,
        right: Dp = 0.dp,
        type: Int,
        fontScale: Float = 1f,
    ) {
        render(window, left, right, type, fontScale)
        compose.onNodeWithTag("vesqen.nav.settings").performClick()
        val railEnd = left + NavigationRailWidth
        TopLevelDestinations.forEach { destination ->
            val item = bounds(destination.testTag)
            // Material's own item width; the old rail squeezed it into what the inset left over.
            assertTrue("${destination.name} is ${item.width} wide", item.width >= 79.dp)
            assertNear("${destination.name} centre", left + NavigationRailWidth / 2, item.centre)
        }
        val page = bounds("vesqen.settings")
        val pageEnd = window.width - right
        assertNear("page centre", (railEnd + pageEnd) / 2, page.centre)
        assertNear("page width", minOf(pageEnd - railEnd, 720.dp), page.width)
        // The mini-player keeps clear of system bars only, so a cutout opposite the rail does not move it.
        assertNear("mini-player centre", (railEnd + window.width) / 2, bounds("vesqen.mini-player").centre)
    }

    private fun render(
        window: DpSize,
        left: Dp = 0.dp,
        right: Dp = 0.dp,
        type: Int,
        fontScale: Float = 1f,
    ) {
        // Before Android 11 WindowInsetsCompat.Builder drops cutout insets, so the window would have none.
        assumeTrue(type != Type.displayCutout() || Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
        compose.setContent {
            // The insets are pixels of the resized window, whose density is known only inside it.
            var density by remember { mutableStateOf(Density(1f)) }
            val insets = with(density) {
                WindowInsetsCompat.Builder()
                    .setInsets(type, Insets.of(left.roundToPx(), 0, right.roundToPx(), 0))
                    .build()
            }
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.WindowInsets(insets) then
                    DeviceConfigurationOverride.ForcedSize(window) then
                    DeviceConfigurationOverride.FontScale(fontScale),
            ) {
                val windowDensity = LocalDensity.current
                SideEffect { density = windowDensity }
                VesqenTheme(darkTheme = false) {
                    VesqenAppContent(
                        state = PausedTrack,
                        onRequestMusicAccess = {},
                        onOpenAppSettings = {},
                        onOpenNotificationSettings = {},
                        onRescan = {},
                        onTrackSelected = {},
                        onPrevious = {},
                        onPlayPause = {},
                        onNext = {},
                        onSeek = { _, _ -> },
                        onCyclePlaybackOrder = {},
                        motionPolicy = VesqenMotionPolicy(reduceMotion = true),
                    )
                }
            }
        }
    }

    private fun bounds(tag: String): DpRect = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot()

    private val DpRect.centre: Dp get() = (left + right) / 2

    /** Whole pixels at the fitted density can move an edge by up to a dp. */
    private fun assertNear(what: String, expected: Dp, actual: Dp) =
        assertTrue("$what: expected $expected, was $actual", abs((expected - actual).value) <= 1f)

    private companion object {
        val Landscape = DpSize(960.dp, 600.dp)
        val Portrait = DpSize(600.dp, 960.dp)
        val SideInset = 56.dp
        val PausedTrack = AudioTrack(
            id = 1, contentUri = "content://test/1", title = "Dawn Signal", artist = "Mori", album = "Tide",
            durationMs = 245_000,
        ).let { track ->
            VesqenUiState(
                library = LibraryUiState(musicAccess = MusicAccess.GRANTED, tracks = listOf(track)),
                playback = PlaybackSnapshot(
                    isControllerReady = true, trackId = track.id, title = track.title, artist = track.artist,
                    durationMs = track.durationMs, hasPrevious = true, hasNext = true,
                ),
            )
        }
    }
}
