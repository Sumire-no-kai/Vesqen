package io.github.sumirenokai.vesqen.ui.screens

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import io.github.sumirenokai.vesqen.R
import io.github.sumirenokai.vesqen.library.AudioTrack
import io.github.sumirenokai.vesqen.playback.PlaybackSnapshot
import io.github.sumirenokai.vesqen.playback.UsbOutputStatus
import io.github.sumirenokai.vesqen.reports.FakeDeviceReporter
import io.github.sumirenokai.vesqen.ui.components.SheetHeading
import io.github.sumirenokai.vesqen.ui.components.VesqenEmptyState
import io.github.sumirenokai.vesqen.ui.theme.VesqenMotionPolicy
import io.github.sumirenokai.vesqen.ui.theme.VesqenTheme
import io.github.sumirenokai.vesqen.usage.FakeUsageStatistics
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The page margins, 24 dp on a phone, and the gaps every page shares (DESIGN.md, Spacing). */
class PageAlignmentUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var pageDensity = 1f

    private fun show(width: Dp = 360.dp, height: Dp = 760.dp, content: @Composable () -> Unit) {
        compose.setContent {
            // A requested size always fits, so every width runs on any device.
            val window = LocalWindowInfo.current.containerSize
            val density = minOf(LocalDensity.current.density, window.width / width.value, window.height / height.value)
            SideEffect { pageDensity = density }
            CompositionLocalProvider(LocalDensity provides Density(density, 1f)) {
                VesqenTheme(darkTheme = false) {
                    Box(contentAlignment = Alignment.TopStart) { Box(Modifier.requiredSize(width, height)) { content() } }
                }
            }
        }
        compose.waitForIdle()
    }

    /** What rounding to whole pixels may add, in the dp of a page that is drawn smaller to fit the device. */
    private val onePixel get() = 1.1f / pageDensity

    private fun tagged(tag: String): DpRect = compose.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot()
    private fun text(@StringRes id: Int): DpRect = text(compose.activity.getString(id))
    private fun text(value: String): DpRect = compose.onNodeWithText(value, useUnmergedTree = true).getUnclippedBoundsInRoot()
    private val DpRect.centerY get() = (top + bottom).value / 2

    @Test fun aGroupTitleStandsOnThePageMarginAsFarFromTheHeaderAsFromAnotherGroup() {
        show { AudioOutputScreen(UsbOutputStatus(), onSetUsbOutputMode = {}, onBack = {}) }
        val title = text(R.string.player_output_mode)
        assertEquals(24f, title.left.value, .5f)
        // The header is 56 dp tall.
        assertEquals(56f + 24f, title.top.value, .5f)
        assertEquals(8f, (tagged("vesqen.settings.output.system").top - title.bottom).value, .5f)
    }

    @Test fun aCheckBoxStandsWithItsTitleWhereARadioMarkDoes() {
        show { DeviceReportScreen(FakeDeviceReporter(), uploadAvailable = false, onBack = {}) }
        assertEquals(56f + 16f, text(R.string.report_intro).top.value, .5f)
        val mark = tagged("vesqen.report.check-mark.basic")
        val title = text(R.string.report_basic)
        assertEquals("The mark is on the title's line", title.centerY, mark.centerY, 1.5f)
        assertEquals(24f + 16f, mark.left.value, .5f)
        // The option that belongs to the one above starts under that one's text.
        assertEquals(title.left.value, tagged("vesqen.report.check-mark.file-names").left.value, .5f)
    }

    @Test fun theTimesBelongToTheProgressLineAndStandOnThePageMargins() {
        show { Now(PlaybackSnapshot(isControllerReady = true, trackId = 1, title = "Evening", durationMs = 200_000, queueSize = 1)) }
        val line = tagged("vesqen.now.progress").centerY
        val elapsed = text("0:00")
        val total = text("3:20")
        assertEquals(8f, elapsed.top.value - line, 1f)
        assertEquals(24f, elapsed.left.value, .5f)
        assertEquals(360f - 24f, total.right.value, .5f)
        val below = (tagged("vesqen.now.transport-dock").top - elapsed.bottom).value
        assertTrue("The buttons follow $below dp below the times", below in 16f..24.5f)
    }

    /** It used to stop 5 dp short of the times at both ends. */
    @Test fun theProgressLineStartsAndStopsWithItsTimes() {
        show { Now(PlaybackSnapshot(isControllerReady = true, trackId = 1, title = "Evening", durationMs = 200_000, queueSize = 1)) }
        val progress = compose.onNodeWithTag("vesqen.now.progress", useUnmergedTree = true).captureToImage().toPixelMap()
        val paper = progress[progress.width / 2, 1]
        for (x in listOf(1, progress.width - 2)) {
            assertTrue("The line reaches $x of ${progress.width}", progress[x, progress.height / 2] != paper)
        }
    }

    /** Chinese and Japanese break after any character, and a row with room for one of them stacked the note. */
    @Test fun theConfidenceOfALinerNoteGoesUnderTheValueInOneLine() {
        // At 400 dp the note has the row's end to itself and is one line: the height the others must have.
        val widths = (100..220 step 12) + 400
        show {
            Column {
                for (width in widths) Box(Modifier.width(width.dp)) { NotesRow("02", "PCM 24-bit" to "实测·未验证", "$width") }
            }
        }
        val notes = compose.onAllNodesWithText("实测·未验证", useUnmergedTree = true)
        val heights = widths.mapIndexed { index, width -> width to notes[index].getUnclippedBoundsInRoot().run { bottom - top } }
        // The rows stand at fractions of a pixel, so equal heights differ in their last digits.
        assertTrue("$heights", heights.all { abs((it.second - heights.last().second).value) < .5f })
    }

    /** At 1280 x 800 the title stood at the top of the window and the buttons 500 dp below it. */
    @Test fun aWideNowPageGroupsItsControlsBesideTheMiddleOfTheCover() {
        show(1280.dp, 800.dp) {
            Now(
                PlaybackSnapshot(isControllerReady = true, trackId = 1, title = "Evening", durationMs = 200_000, queueSize = 1),
                isLandscape = true,
            )
        }
        val controls = tagged("vesqen.now.landscape-controls")
        assertEquals(560f, (controls.right - controls.left).value, onePixel)
        val title = tagged("vesqen.now.title")
        val buttons = tagged("vesqen.now.transport-dock")
        assertEquals("The group stands beside the middle of the cover", tagged("vesqen.now.artwork").centerY, (title.top + buttons.bottom).value / 2, 2f)
        assertTrue("The group is ${buttons.bottom - title.top} tall", buttons.bottom - title.top < 280.dp)
    }

    /** On a tablet held upright the buttons spread over 670 dp. */
    @Test fun aTabletHeldUprightKeepsTheControlsOfNowTogether() {
        show(720.dp, 1024.dp) {
            Now(PlaybackSnapshot(isControllerReady = true, trackId = 1, title = "Evening", durationMs = 200_000, queueSize = 1))
        }
        for (tag in listOf("vesqen.now.progress", "vesqen.now.transport-dock", "vesqen.now.notes")) {
            val part = tagged(tag)
            assertEquals(tag, 560f, (part.right - part.left).value, onePixel)
            assertEquals(tag, 360f, (part.right + part.left).value / 2, onePixel)
        }
    }

    @Test fun aPageOfTextKeepsAReadableLineAndItsTitleOverIt() {
        show(1280.dp, 800.dp) { UsageStatisticsScreen(FakeUsageStatistics(), onBack = {}) }
        val body = text(R.string.usage_body)
        assertTrue("A line is ${body.right - body.left} wide", (body.right - body.left).value <= 520f + onePixel)
        assertEquals((1280f - 568f) / 2 + 24f, body.left.value, onePixel)
        assertEquals("The back arrow starts the column", (1280f - 568f) / 2 + 4f, tagged("vesqen.usage.back").left.value, onePixel)
    }

    @Test fun anEmptyNowPageLeadsToTheLibrary() {
        var browsed = 0
        show { Now(PlaybackSnapshot(), onBrowseLibrary = { browsed++ }) }
        compose.onNodeWithText(compose.activity.getString(R.string.browse_library)).performClick()
        compose.runOnIdle { assertEquals(1, browsed) }
    }

    @Test fun twoButtonsUnderAnEmptyPageAreEquallyWide() {
        show {
            VesqenEmptyState(
                title = "Title", body = "Body", actionLabel = "Go", onAction = {}, actionTestTag = "first",
                secondaryActionLabel = "Somewhere much further", secondaryActionTestTag = "second",
            )
        }
        val first = tagged("first")
        val second = tagged("second")
        assertEquals(second.left.value, first.left.value, .5f)
        assertEquals(second.right.value, first.right.value, .5f)
        assertTrue("The buttons are only as wide as the longer label needs", first.right - first.left < 300.dp)
    }

    @Test fun aSheetsTitleAndCloseIconStandOnThePageMargins() {
        show { SheetHeading("Queue", onClose = {}) }
        assertEquals(24f, text("Queue").left.value, .5f)
        // A 24 dp icon in the middle of a 48 dp button.
        val close = tagged("vesqen.sheet.close")
        assertEquals(48f, (close.right - close.left).value, .5f)
        assertEquals(360f - 24f, close.right.value - 12f, .5f)
    }

    @Composable
    private fun Now(snapshot: PlaybackSnapshot, isLandscape: Boolean = false, onBrowseLibrary: () -> Unit = {}) {
        val track = AudioTrack(
            id = 1, contentUri = "content://media/external/audio/media/1", title = snapshot.title, artist = "Artist", album = "Album",
            durationMs = snapshot.durationMs,
        )
        NowScreen(
            snapshot = snapshot, currentTrack = track, artworkTrack = null, onBackToLibrary = {}, onOpenChain = {},
            onCyclePlaybackOrder = {}, onPrevious = {}, onPlayPause = {}, onNext = {}, onSeek = { _, _ -> },
            onPlayQueueIndex = {}, onRemoveQueueItem = {}, onMoveQueueItem = { _, _ -> }, onClearQueue = {},
            onToggleOrientation = {}, showOrientationToggle = false, isLandscape = isLandscape,
            motionPolicy = VesqenMotionPolicy(reduceMotion = true), onBrowseLibrary = onBrowseLibrary,
        )
    }
}
