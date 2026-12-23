package io.github.sumirenokai.vesqen.ui.screens

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.Locales
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.sumirenokai.vesqen.library.AudioTrack
import io.github.sumirenokai.vesqen.playback.PlaybackSnapshot
import io.github.sumirenokai.vesqen.ui.theme.VesqenMotionPolicy
import io.github.sumirenokai.vesqen.ui.theme.VesqenTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The room Now's fixed rows keep at large text and in landscape. */
class NowPageRoomUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var page by mutableStateOf(Page())

    private data class Page(
        val language: String = "zh-CN",
        val width: Dp = 360.dp,
        val height: Dp = 720.dp,
        val fontScale: Float = 1f,
        val landscape: Boolean = false,
        val position: Int = 4,
        val queueSize: Int = 24,
    )

    /** At 200 % text "第 4 / 24 首" lost its last character, and English its total. */
    @Test fun theQueuePositionIsNeverCut() {
        show()
        for (language in listOf("zh-CN", "zh-Hant", "ja", "en")) for ((width, fontScale) in listOf(360.dp to 1f, 360.dp to 1.5f, 360.dp to 2f, 320.dp to 2f)) {
            for ((position, queueSize) in listOf(4 to 24, 1_234 to 5_678)) {
                page = Page(language, width, 640.dp, fontScale, position = position, queueSize = queueSize)
                compose.waitForIdle()
                val node = compose.onNodeWithTag("vesqen.now.queue-position", useUnmergedTree = true).assertIsDisplayed()
                val layouts = mutableListOf<TextLayoutResult>()
                node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                val layout = layouts.single()
                val text = layout.layoutInput.text.text
                assertEquals("$page: $text is one line", 1, layout.lineCount)
                assertEquals("$page: $text is drawn to its end", text.length, layout.getLineEnd(0, visibleEnd = true))
                assertTrue("$page: $text leaves its room", layout.getLineRight(0) - layout.getLineLeft(0) <= layout.size.width + 1f)
                assertTrue("$page: $text", text.contains("$position") && text.contains("$queueSize"))
                // The short form is only for the eye.
                val spoken = node.fetchSemanticsNode().config.getOrElseNullable(SemanticsProperties.ContentDescription) { null }?.single() ?: text
                assertFalse("$page: a screen reader hears $spoken", spoken == "$position / $queueSize")
            }
        }
    }

    @Test fun theQueuePositionIsWrittenOutWhereItFits() {
        show()
        val node = compose.onNodeWithTag("vesqen.now.queue-position", useUnmergedTree = true).fetchSemanticsNode()
        assertEquals("第 4 / 24 首", node.config[SemanticsProperties.Text].single().text)
    }

    /** The play button ended 1 dp above the line over the liner notes. */
    @Test fun landscapeKeepsTheTransportClearOfTheLineUnderIt() {
        show()
        for ((width, height) in listOf(800.dp to 360.dp, 640.dp to 320.dp, 915.dp to 411.dp)) {
            page = Page(width = width, height = height, landscape = true)
            compose.waitForIdle()
            val gap = bounds("vesqen.now.notes-toggle").top - bounds("vesqen.now.play-pause").bottom
            assertTrue("At $width x $height the play button ends $gap above the row", gap >= 12.dp)
        }
    }

    @Test fun landscapeGivesTheRoomUnderTheTransportBackToLargeText() {
        show()
        for (fontScale in listOf(1f, 1.5f, 2f)) {
            page = Page(width = 640.dp, height = 320.dp, fontScale = fontScale, landscape = true)
            compose.waitForIdle()
            val controls = bounds("vesqen.now.landscape-controls")
            val notes = bounds("vesqen.now.notes-toggle")
            assertTrue("At $fontScale the row $notes leaves $controls", notes.bottom <= controls.bottom + .5.dp && notes.bottom - notes.top >= 47.5.dp)
            assertTrue("At $fontScale the transport covers the row", bounds("vesqen.now.play-pause").bottom <= notes.top + .5.dp)
        }
    }

    private fun bounds(tag: String) = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot()

    private fun show() {
        val track = AudioTrack(
            id = 1, contentUri = "content://media/external/audio/media/1", title = "Evening", artist = "Artist", album = "Album",
            durationMs = 200_000, codec = "FLAC", bitDepth = 24, sampleRateHz = 96_000,
        )
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.Locales(LocaleList(page.language))) {
                val window = LocalWindowInfo.current.containerSize
                val density = minOf(LocalDensity.current.density, window.width / page.width.value, window.height / page.height.value)
                CompositionLocalProvider(LocalDensity provides Density(density, page.fontScale)) {
                    VesqenTheme(darkTheme = false) {
                        Box(contentAlignment = Alignment.TopStart) {
                            Box(Modifier.requiredSize(page.width, page.height)) {
                                NowScreen(
                                    snapshot = PlaybackSnapshot(
                                        isControllerReady = true, isPlaying = true, trackId = 1, title = track.title, artist = track.artist,
                                        album = track.album, durationMs = track.durationMs, queueIndex = page.position - 1, queueSize = page.queueSize,
                                    ),
                                    currentTrack = track, artworkTrack = null, onBackToLibrary = {}, onOpenChain = {},
                                    onCyclePlaybackOrder = {}, onPrevious = {}, onPlayPause = {}, onNext = {},
                                    onSeek = { _, _ -> }, onPlayQueueIndex = {}, onRemoveQueueItem = {},
                                    onMoveQueueItem = { _, _ -> }, onClearQueue = {},
                                    onToggleOrientation = {}, showOrientationToggle = false, isLandscape = page.landscape,
                                    motionPolicy = VesqenMotionPolicy(reduceMotion = true),
                                )
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }
}
