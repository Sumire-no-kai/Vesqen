package io.github.sumirenokai.vesqen.ui.screens

import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import io.github.sumirenokai.vesqen.R
import io.github.sumirenokai.vesqen.library.AudioTrack
import io.github.sumirenokai.vesqen.playback.PlaybackSnapshot
import io.github.sumirenokai.vesqen.playback.StrictUsbQuality
import io.github.sumirenokai.vesqen.playback.UsbOutputMode
import io.github.sumirenokai.vesqen.playback.UsbOutputPhase
import io.github.sumirenokai.vesqen.playback.UsbOutputStatus
import io.github.sumirenokai.vesqen.ui.theme.VesqenMotionPolicy
import io.github.sumirenokai.vesqen.ui.theme.VesqenTheme
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** #501: the closed liner notes take one line while they fit, and never cut the output declaration. */
class NowNotesHeaderUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val systemMixed = UsbOutputStatus()
    private val requested = UsbOutputStatus(
        mode = UsbOutputMode.STRICT_BIT_PERFECT, phase = UsbOutputPhase.APPLYING, decisionCode = "strict_usb.applying", generation = 1,
    )
    private val trackNotStrict = UsbOutputStatus(
        mode = UsbOutputMode.STRICT_BIT_PERFECT, phase = UsbOutputPhase.ACTIVE, decisionCode = "strict_usb.active", generation = 1,
        playbackQuality = StrictUsbQuality.entries.first(),
    )

    @Test
    fun theNameAndTheSummaryShareOneLineWhereTheyFit() {
        val strings = show(Locale.SIMPLIFIED_CHINESE, 360.dp, 1f, systemMixed)
        val name = compose.onNodeWithText(strings(R.string.now_liner_notes), useUnmergedTree = true).getUnclippedBoundsInRoot()
        val summary = compose.onNodeWithText("FLAC 24/96 · SYSTEM MIXED", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("$summary is beside $name", summary.left >= name.right && summary.top < name.bottom && name.top < summary.bottom)
        compose.onNodeWithTag("vesqen.now.notes-toggle").assertHeightIsEqualTo(48.dp)
    }

    @Test
    fun theSummaryGoesUnderTheNameWhereTheyDoNotFit() {
        val strings = show(Locale.SIMPLIFIED_CHINESE, 320.dp, 1.3f, systemMixed)
        val name = compose.onNodeWithText(strings(R.string.now_liner_notes), useUnmergedTree = true).getUnclippedBoundsInRoot()
        val summary = compose.onNodeWithText("FLAC 24/96 · SYSTEM MIXED", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("$summary is under $name", summary.top >= name.bottom)
        assertWhole("FLAC 24/96 · SYSTEM MIXED")
    }

    @Test
    fun largeTextDropsTheFormatBeforeTheDeclaration() {
        val strings = show(Locale.SIMPLIFIED_CHINESE, 360.dp, 2f, systemMixed)
        assertWhole(strings(R.string.system_mixed))
        // A screen reader still hears the format.
        compose.onNodeWithTag("vesqen.now.notes-toggle")
            .assert(hasText(strings(R.string.now_liner_notes)))
            .assert(hasContentDescription("FLAC 24/96 · SYSTEM MIXED"))
    }

    @Test
    fun aDeclarationWithItsNegationLastIsNeverCut() {
        listOf(360.dp to 1f, 360.dp to 1.5f, 320.dp to 2f).forEach { (width, fontScale) ->
            val strings = show(Locale.JAPANESE, width, fontScale, trackNotStrict)
            assertWhole(strings(R.string.usb_track_not_strict))
        }
        // At the last size even the name gave way; a screen reader still hears it.
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = context.createConfigurationContext(Configuration().apply { setLocale(Locale.JAPANESE) }).getString(R.string.now_liner_notes)
        compose.onNodeWithTag("vesqen.now.notes-toggle").assert(hasContentDescription(name, substring = true))
    }

    @Test
    fun theLongestCodeIsWholeAtTheLargestTextOnTheNarrowestPhone() {
        val strings = show(Locale.ENGLISH, 320.dp, 2f, requested)
        assertWhole(strings(R.string.bit_perfect_requested))
        // The code just fits one line or just misses it, by the screen's density; where it misses, the name gives way.
        val name = strings(R.string.now_liner_notes)
        compose.onNodeWithTag("vesqen.now.notes-toggle")
            .assert(hasText(name) or hasContentDescription(name, substring = true))
            .assert(hasContentDescription("FLAC 24/96 · BIT-PERFECT REQUESTED", substring = true))
    }

    /**
     * On a short page the second line was cut at 130 and 150 % text. And a phone without a navigation bar has
     * no inset under the page, so at 130 % the text ended 1 dp above the screen's edge.
     */
    @Test
    fun theRowIsWholeAndClearOfTheEndOfThePageAtEveryHeightAndTextSize() {
        for (height in listOf(700.dp, 616.dp, 560.dp, 530.dp)) for (fontScale in listOf(1f, 1.3f, 1.5f, 2f)) {
            val strings = show(Locale.SIMPLIFIED_CHINESE, 360.dp, fontScale, systemMixed, height)
            val summary = if (fontScale < 2f) "FLAC 24/96 · SYSTEM MIXED" else strings(R.string.system_mixed)
            assertWhole(summary)
            val text = compose.onNodeWithText(summary, useUnmergedTree = true).getUnclippedBoundsInRoot()
            val page = compose.onNodeWithTag("vesqen.now.player-page").getUnclippedBoundsInRoot()
            assertTrue("The page $page is at most $height high", page.bottom - page.top <= height + .5.dp)
            // 6 dp, or a little less where the page only just has room for a cover (NowLayoutTest).
            assertTrue("At $height and $fontScale the text ends ${page.bottom - text.bottom} above the end of the page", page.bottom - text.bottom >= 3.dp)
        }
    }

    @Test
    fun theRowTellsAScreenReaderItsNameAndStateAndOpensTheEvidence() {
        val strings = show(Locale.SIMPLIFIED_CHINESE, 411.dp, 1f, systemMixed)
        val row = compose.onNodeWithTag("vesqen.now.notes-toggle").assertIsDisplayed().assertHasClickAction()
        row.assert(hasText(strings(R.string.now_liner_notes))).assert(hasText("FLAC 24/96 · SYSTEM MIXED"))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, strings(R.string.now_notes_collapsed)))
        compose.onAllNodesWithText(strings(R.string.chain_core_source)).assertCountEquals(0)
        row.performClick()
        row.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, strings(R.string.now_notes_expanded)))
        listOf("source", "audio-track", "route").forEach { compose.onNodeWithTag("vesqen.now.notes.$it").assertExists() }
        compose.onNodeWithTag("vesqen.now.open-chain").assertExists()
        compose.onNodeWithTag("vesqen.now.output-mode").assertExists()
    }

    private fun assertWhole(text: String) {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        assertFalse("$text is cut off: ${layout.size}", layout.didOverflowHeight)
        assertFalse("$text ends in an ellipsis", layout.isLineEllipsized(layout.lineCount - 1))
        assertEquals("$text is drawn to its end", text.length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
        val row = compose.onNodeWithTag("vesqen.now.notes-toggle").getUnclippedBoundsInRoot()
        val page = compose.onNodeWithTag("vesqen.now.player-page").getUnclippedBoundsInRoot()
        assertTrue("The row $row leaves the page $page", row.bottom <= page.bottom + .5.dp)
        val drawn = compose.onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("$text $drawn leaves its row $row", drawn.top >= row.top - .5.dp && drawn.bottom <= row.bottom + .5.dp)
    }

    /** Shows Now in [locale] and returns that language's strings. A later call replaces the content. */
    private fun show(locale: Locale, width: Dp, fontScale: Float, output: UsbOutputStatus, height: Dp = 640.dp): (Int) -> String {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val localized = base.createConfigurationContext(Configuration(base.resources.configuration).apply { setLocale(locale) })
        val track = AudioTrack(
            id = 1, contentUri = "content://media/external/audio/media/1", title = "Evening", artist = "Artist", album = "Album",
            durationMs = 200_000, codec = "FLAC", bitDepth = 24, sampleRateHz = 96_000,
        )
        compose.runOnUiThread {
            compose.activity.setContentView(
                ComposeView(compose.activity).apply {
                    setContent {
                        val density = LocalDensity.current.density
                        CompositionLocalProvider(
                            LocalContext provides localized,
                            LocalResources provides localized.resources,
                            LocalConfiguration provides localized.resources.configuration,
                            LocalDensity provides Density(density * minOf(1f, 360f / width.value), fontScale),
                        ) {
                            VesqenTheme(darkTheme = false) {
                                // The root stretches its only child to the window; inside another box the size holds.
                                Box {
                                    Box(Modifier.size(width, height)) {
                                        NowScreen(
                                            snapshot = PlaybackSnapshot(
                                                isControllerReady = true, isPlaying = true, trackId = 1, title = track.title, artist = track.artist,
                                                album = track.album, durationMs = track.durationMs, queueSize = 1, usbOutputStatus = output,
                                            ),
                                            currentTrack = track, artworkTrack = null, onBackToLibrary = {}, onOpenChain = {},
                                            onCyclePlaybackOrder = {}, onPrevious = {}, onPlayPause = {}, onNext = {},
                                            onSeek = { _, _ -> }, onPlayQueueIndex = {}, onRemoveQueueItem = {},
                                            onMoveQueueItem = { _, _ -> }, onClearQueue = {},
                                            onToggleOrientation = {}, showOrientationToggle = false, isLandscape = false,
                                            motionPolicy = VesqenMotionPolicy(reduceMotion = true),
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
            )
        }
        compose.waitForIdle()
        return localized::getString
    }
}
