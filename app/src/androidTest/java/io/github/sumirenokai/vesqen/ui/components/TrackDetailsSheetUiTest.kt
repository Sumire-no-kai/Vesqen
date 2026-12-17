package io.github.sumirenokai.vesqen.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import io.github.sumirenokai.vesqen.R
import io.github.sumirenokai.vesqen.library.AudioTrack
import io.github.sumirenokai.vesqen.library.TrackFullInfo
import io.github.sumirenokai.vesqen.library.TrackTags
import io.github.sumirenokai.vesqen.ui.theme.VesqenTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** #494: the sheet opened from Now leads with the facts; the Library's keeps its actions first. */
class TrackDetailsSheetUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val longTitle = "黎明前的海岸线与旧港灯塔 Signal Before Dawn（2026 現場録音版）終わりのない夜の航路と、遠い灯台へ向かう最後の渡し船のための長い組曲 Extended Harbour Suite for the Last Ferry"
    private var track by mutableStateOf(
        AudioTrack(
            id = 5, contentUri = "content://media/external/audio/media/5", title = longTitle, artist = "Artist", album = "Album",
            durationMs = 200_000, codec = "FLAC", sampleRateHz = 96_000, bitDepth = 24, fileName = "a.flac",
        ),
    )
    private var favoriteTaps = 0

    @Test
    fun fromNowFavoriteIsAHeartBesideCloseThatShowsItsState() {
        show(fromNow = true)
        val header = compose.onNodeWithTag("vesqen.track-details.header").getUnclippedBoundsInRoot()
        val close = compose.onNodeWithContentDescription(context.getString(R.string.close)).getUnclippedBoundsInRoot()
        val heart = compose.onNodeWithTag("vesqen.track-details.favorite")
            .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
            .assertIsOff().assert(hasContentDescription(context.getString(R.string.favorite)))
        val bounds = heart.getUnclippedBoundsInRoot()
        assertTrue("$bounds is beside Close $close in $header", bounds.right <= close.left + .5.dp && bounds.top >= header.top - .5.dp && bounds.bottom <= header.bottom + .5.dp)
        // No row of its own.
        compose.onAllNodesWithText(context.getString(R.string.favorite)).assertCountEquals(0)

        heart.performClick()
        assertEquals(1, favoriteTaps)
        compose.onNodeWithTag("vesqen.track-details.favorite")
            .assertIsOn().assert(hasContentDescription(context.getString(R.string.remove_favorite)))
    }

    @Test
    fun fromNowTheFormatComesBeforeTheLyricsActions() {
        show(fromNow = true)
        val rate = compose.onNodeWithText(context.getString(R.string.detail_sample_rate), useUnmergedTree = true).getUnclippedBoundsInRoot()
        val import = compose.onNodeWithTag("vesqen.track-details.import-lyrics").getUnclippedBoundsInRoot()
        val remove = compose.onNodeWithTag("vesqen.track-details.remove-lyrics").getUnclippedBoundsInRoot()
        assertTrue("Sample rate $rate is above Import lyrics $import", rate.bottom <= import.top)
        assertTrue("Remove lyrics $remove follows Import lyrics $import in one list", remove.top - import.bottom <= 2.dp)
        compose.onNodeWithTag("vesqen.track-details.remove-lyrics").performScrollTo().assertIsDisplayed()
    }

    /** "192.0 kHz" here was "192 kHz" in Now and on Chain, and one decimal made 11.025 kHz 11.0. */
    @Test
    fun theSampleRateReadsAsItDoesEverywhereElse() {
        for ((hertz, text) in listOf(192_000 to "192 kHz", 44_100 to "44.1 kHz", 11_025 to "11.025 kHz")) {
            track = track.copy(sampleRateHz = hertz)
            show(fromNow = true)
            compose.onNodeWithText(text, useUnmergedTree = true).assertExists()
        }
    }

    @Test
    fun theLibrarySheetKeepsItsActionsFirst() {
        show(fromNow = false)
        compose.onAllNodesWithTag("vesqen.track-details.favorite").assertCountEquals(0)
        compose.onNodeWithText(context.getString(R.string.play_this_track)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.favorite)).performClick()
        assertEquals(1, favoriteTaps)
        val queue = compose.onNodeWithTag("vesqen.track-details.add-to-queue").getUnclippedBoundsInRoot()
        val rate = compose.onNodeWithText(context.getString(R.string.detail_sample_rate), useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("Add to queue $queue is above the sample rate $rate", queue.bottom <= rate.top)
    }

    @Test
    fun aLongTitleIsShownWholeWithoutASingleCharacterOnItsLastLine() {
        listOf(longTitle, "黎明前的海岸线与旧港灯塔下的一夜潮声").forEach { title ->
            track = track.copy(title = title)
            show(fromNow = true)
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNode(androidx.compose.ui.test.hasText(title) and hasAnyAncestor(hasTestTag("vesqen.track-details")), useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            val last = layout.lineCount - 1
            assertFalse("The title ends in an ellipsis", layout.isLineEllipsized(last))
            assertEquals(title.length, layout.getLineEnd(last, visibleEnd = true))
            if (last > 0) assertTrue("The last line holds one character", layout.getLineEnd(last) - layout.getLineStart(last) > 1)
        }
    }

    private var content by mutableStateOf<Boolean?>(null)
    private var started = false

    private fun show(fromNow: Boolean) {
        content = fromNow
        if (!started) {
            started = true
            compose.setContent {
                VesqenTheme(darkTheme = false) {
                    val toggle = { favoriteTaps++; track = track.copy(isFavorite = !track.isFavorite) }
                    when (content) {
                        true -> TrackDetailsSheet(
                            track = track, onDismiss = {}, onPlay = null, onToggleFavorite = toggle,
                            onImportLyrics = {}, onRemoveLyrics = {}, loadFullInfo = { NoInfo },
                        )
                        false -> TrackDetailsSheet(
                            track = track, onDismiss = {}, onPlay = {}, onToggleFavorite = toggle, onPlayNext = {}, onAddToQueue = {},
                            onImportLyrics = {}, loadFullInfo = { NoInfo },
                        )
                        null -> Unit
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private companion object {
        val NoInfo = TrackFullInfo(tags = TrackTags())
    }
}
