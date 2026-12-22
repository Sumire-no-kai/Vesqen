package io.github.sumirenokai.vesqen.ui.screens

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.sumirenokai.vesqen.R
import io.github.sumirenokai.vesqen.library.AudioTrack
import io.github.sumirenokai.vesqen.lyrics.LyricLine
import io.github.sumirenokai.vesqen.lyrics.Lyrics
import io.github.sumirenokai.vesqen.lyrics.LyricsAdjustmentAction
import io.github.sumirenokai.vesqen.lyrics.LyricsAdjustmentResult
import io.github.sumirenokai.vesqen.lyrics.LyricsSource
import io.github.sumirenokai.vesqen.lyrics.TrackLyrics
import io.github.sumirenokai.vesqen.lyrics.withUserAdvance
import io.github.sumirenokai.vesqen.playback.PlaybackSnapshot
import io.github.sumirenokai.vesqen.ui.theme.VesqenMotionPolicy
import io.github.sumirenokai.vesqen.ui.theme.VesqenTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** #324: the timing controls under the lyrics, against a store that saves per track. */
class LyricsTimingUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val synced = Lyrics.Synced(listOf(LyricLine(1_000, "one"), LyricLine(5_000, "two"), LyricLine(9_000, "three")))
    private val saved = mutableMapOf<Long, Long>()
    private var revision by mutableLongStateOf(0L)
    private var trackId by mutableLongStateOf(1L)
    private var shown by mutableStateOf(true)
    private var plainTrack: Long? = null
    private var result = LyricsAdjustmentResult.APPLIED
    private var gate: CompletableDeferred<Unit>? = null
    private val seeks = mutableListOf<Long>()

    @Test fun steps_add_up_and_reset_goes_back_to_the_file() {
        show()
        open()
        status(R.string.lyrics_timing_none)
        node("reset").assertIsNotEnabled()
        node("advance").performClick()
        node("advance").performClick()
        status(R.string.lyrics_timing_earlier, "1.0")
        node("delay").performClick()
        status(R.string.lyrics_timing_earlier, "0.5")
        node("reset").assertIsEnabled().performClick()
        status(R.string.lyrics_timing_none)
        node("delay").performClick()
        status(R.string.lyrics_timing_later, "0.5")
        compose.runOnIdle { assertTrue("the sound stays where it is", seeks.isEmpty()) }
    }

    @Test fun a_step_that_was_not_saved_says_so_and_keeps_the_saved_timing() {
        show()
        open()
        node("advance").performClick()
        compose.runOnIdle { result = LyricsAdjustmentResult.FAILED }
        node("advance").performClick()
        node("failure").assertTextEquals(string(R.string.lyrics_timing_failed))
        status(R.string.lyrics_timing_earlier, "0.5")
        compose.runOnIdle { result = LyricsAdjustmentResult.APPLIED }
        node("advance").performClick()
        compose.onAllNodesWithTag("vesqen.now.lyrics-timing.failure").assertCountEquals(0)
        status(R.string.lyrics_timing_earlier, "1.0")
    }

    @Test fun taps_made_for_one_track_do_not_reach_the_next() {
        val waiting = CompletableDeferred<Unit>()
        gate = waiting
        show()
        open()
        node("advance").performClick()
        node("advance").performClick()
        compose.runOnIdle { trackId = 2 }
        compose.waitForIdle()
        waiting.complete(Unit)
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(mapOf(1L to 1_000L), saved.toMap()) }
        status(R.string.lyrics_timing_none)
    }

    @Test fun a_tap_beside_the_buttons_keeps_the_lyrics() {
        show()
        open()
        compose.onNodeWithTag("vesqen.now.lyrics-timing").performTouchInput { click(Offset(8f, 8f)) }
        compose.onNodeWithTag("vesqen.now.lyrics").assertIsDisplayed()
        node("close").performClick()
        compose.onAllNodesWithTag("vesqen.now.lyrics-timing").assertCountEquals(0)
        compose.onNodeWithTag("vesqen.now.lyrics").assertIsDisplayed()
    }

    @Test fun lyrics_without_times_offer_no_adjustment_and_close_the_controls() {
        plainTrack = 2
        show()
        open()
        compose.runOnIdle { trackId = 2 }
        compose.onAllNodesWithTag("vesqen.now.lyrics-timing").assertCountEquals(0)
        compose.onNodeWithTag("vesqen.now.more").performClick()
        compose.onAllNodesWithTag("vesqen.now.adjust-lyrics-time").assertCountEquals(0)
    }

    @Test fun back_on_the_cover_the_controls_are_closed_for_good() {
        show()
        open()
        compose.runOnIdle { shown = false }
        compose.waitForIdle()
        compose.runOnIdle { shown = true }
        compose.onNodeWithTag("vesqen.now.lyrics").assertIsDisplayed()
        compose.onAllNodesWithTag("vesqen.now.lyrics-timing").assertCountEquals(0)
    }

    @Test fun a_small_window_with_200_percent_text_reaches_every_button() {
        show(width = 320.dp, height = 640.dp, fontScale = 2f)
        open()
        listOf("reset", "close", "advance", "delay").forEach { tag ->
            node(tag).performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        }
        compose.onNodeWithTag("vesqen.now.lyrics").assertIsDisplayed()
    }

    private fun show(width: Dp = 360.dp, height: Dp = 720.dp, fontScale: Float = 1f) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
            VesqenTheme {
                Box(Modifier.size(width, height)) {
                    val track = track(trackId)
                    NowScreen(
                        snapshot = PlaybackSnapshot(
                            isControllerReady = true,
                            trackId = track.id,
                            title = track.title,
                            durationMs = track.durationMs,
                            queueSize = 1,
                        ),
                        currentTrack = track,
                        artworkTrack = track,
                        onBackToLibrary = {},
                        onOpenChain = {},
                        onCyclePlaybackOrder = {},
                        onPrevious = {},
                        onPlayPause = {},
                        onNext = {},
                        onSeek = { position, _ -> seeks += position },
                        onPlayQueueIndex = {},
                        onRemoveQueueItem = {},
                        onMoveQueueItem = { _, _ -> },
                        onClearQueue = {},
                        onToggleOrientation = {},
                        showOrientationToggle = false,
                        isLandscape = false,
                        motionPolicy = VesqenMotionPolicy(reduceMotion = true),
                        lyrics = NowLyricsState(shown = shown, sourcesRevision = revision),
                        loadLyrics = ::load,
                        onToggleLyrics = { shown = !shown },
                        adjustLyricsTime = ::adjust,
                    )
                }
            }
        }
    }

    private fun load(track: AudioTrack): TrackLyrics {
        if (track.id == plainTrack) return TrackLyrics.Found(LyricsSource.Imported, Lyrics.Plain(listOf("one")))
        val advance = saved[track.id] ?: 0L
        return TrackLyrics.Found(
            source = LyricsSource.Imported,
            lyrics = synced.withUserAdvance(advance),
            trackId = track.id,
            contentRevision = "content",
            userAdvanceMs = advance,
        )
    }

    private suspend fun adjust(track: AudioTrack, lyrics: TrackLyrics.Found, action: LyricsAdjustmentAction): LyricsAdjustmentResult {
        gate?.await()
        assertEquals(track.id, lyrics.trackId)
        if (result != LyricsAdjustmentResult.APPLIED) return result
        val current = saved[track.id] ?: 0L
        saved[track.id] = when (action) {
            LyricsAdjustmentAction.ADVANCE -> current + 500
            LyricsAdjustmentAction.DELAY -> current - 500
            LyricsAdjustmentAction.RESET -> 0
        }
        revision++
        return result
    }

    private fun open() {
        compose.onNodeWithTag("vesqen.now.more").performClick()
        compose.onNodeWithTag("vesqen.now.adjust-lyrics-time").performClick()
        compose.onNodeWithTag("vesqen.now.lyrics-timing").assertIsDisplayed()
    }

    private fun node(tag: String) = compose.onNodeWithTag("vesqen.now.lyrics-timing.$tag")
    private fun string(id: Int) = compose.activity.getString(id)
    private fun status(id: Int, seconds: String? = null) {
        val decimal = java.text.DecimalFormatSymbols.getInstance(compose.activity.resources.configuration.locales[0]).decimalSeparator
        val text = if (seconds == null) string(id) else compose.activity.getString(id, seconds.replace('.', decimal))
        node("status").assertTextEquals(text)
    }

    private fun track(id: Long) = AudioTrack(
        id = id,
        contentUri = "content://media/external/audio/media/$id",
        title = "Track $id",
        artist = "Artist",
        album = "Album",
        durationMs = 60_000,
        fileName = "Track $id.flac",
    )
}
