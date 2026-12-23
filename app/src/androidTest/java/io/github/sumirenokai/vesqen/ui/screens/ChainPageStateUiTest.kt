package io.github.sumirenokai.vesqen.ui.screens

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.Locales
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.platform.app.InstrumentationRegistry
import io.github.sumirenokai.vesqen.R
import io.github.sumirenokai.vesqen.playback.PlaybackSnapshot
import io.github.sumirenokai.vesqen.telemetry.TelemetryDataSource
import io.github.sumirenokai.vesqen.telemetry.TelemetryEvidence
import io.github.sumirenokai.vesqen.telemetry.TelemetryMetricCatalog as Metrics
import io.github.sumirenokai.vesqen.telemetry.TelemetryPowerMode
import io.github.sumirenokai.vesqen.telemetry.TelemetryReading
import io.github.sumirenokai.vesqen.telemetry.TelemetryRefreshInterval
import io.github.sumirenokai.vesqen.telemetry.TelemetrySnapshot
import io.github.sumirenokai.vesqen.telemetry.TelemetrySourceId
import io.github.sumirenokai.vesqen.telemetry.TelemetryUnavailableReason
import io.github.sumirenokai.vesqen.telemetry.TelemetryUnit
import io.github.sumirenokai.vesqen.ui.chain.ChainObservationState
import io.github.sumirenokai.vesqen.ui.chain.ChainUnitDisplayMode
import io.github.sumirenokai.vesqen.ui.chain.FakeAppSegmentTelemetry
import io.github.sumirenokai.vesqen.ui.chain.FakeAppSegmentTelemetry.CapturedAtMs
import io.github.sumirenokai.vesqen.ui.theme.VesqenTheme
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** #492: the summary says once whether its readings are live, kept, missing or out of date. */
class ChainPageStateUiTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val playing = PlaybackSnapshot(isControllerReady = true, isPlaying = true, trackId = 1, title = "Dawn Signal", artist = "Mori")
        .soundingSince(0)
    private val paused = playing.copy(isPlaying = false, showsPauseAction = false).soundingSince(null)

    /** Play was pressed and the sound is not on yet: buffering, or without audio focus. */
    private val requested = paused.copy(showsPauseAction = true)

    /** The sound came on after the kept sample was taken. */
    private val resumed = playing.soundingSince(CapturedAtMs + 50)
    private val session = FakeAppSegmentTelemetry.speakerSession()
    private val restored = FakeAppSegmentTelemetry.speakerSession(
        listOf(
            Metrics.DECODER_NAME, Metrics.DECODER_PATH,
            Metrics.PLAYBACK_AUDIO_TRACK_SAMPLE_RATE, Metrics.PLAYBACK_AUDIO_TRACK_ENCODING,
        ).associateWith { TelemetryEvidence.Unavailable(TelemetryUnavailableReason.SOURCE_DID_NOT_REPORT, CapturedAtMs) },
    )

    private var playback by mutableStateOf(playing)
    private var observation by mutableStateOf<ChainObservationState>(ChainObservationState.Content(session))
    private var now by mutableStateOf(CapturedAtMs + 100)

    @Test
    fun a_paused_track_says_so_once_and_promises_no_updates() {
        playback = paused
        show()

        // "Paused" used to stand above the title while a notice above it said nothing was playing.
        composeRule.onAllNodesWithText(string(R.string.paused)).assertCountEquals(0)
        composeRule.onNodeWithTag("vesqen.chain.idle").assertTextContains(string(R.string.chain_idle_title))
        scrollTo("vesqen.chain.pinned")
        composeRule.onAllNodesWithText(cadence()).assertCountEquals(0)
        scrollTo("vesqen.chain.path")
        composeRule.onNodeWithText(string(R.string.chain_last_path)).assertExists()
        composeRule.onAllNodesWithText(string(R.string.chain_current_path)).assertCountEquals(0)
    }

    @Test
    fun pausing_and_resuming_moves_neither_the_title_nor_the_cards() {
        show()
        val titleWhilePlaying = composeRule.onNodeWithTag("vesqen.chain.current-source").getUnclippedBoundsInRoot()
        val heightsWhilePlaying = cardHeights()

        composeRule.runOnIdle { playback = paused }

        assertEquals(heightsWhilePlaying, cardHeights())
        scrollTo("vesqen.chain.current-source")
        assertEquals(titleWhilePlaying.top.value, composeRule.onNodeWithTag("vesqen.chain.current-source").getUnclippedBoundsInRoot().top.value, .5f)
    }

    @Test
    fun resuming_a_played_track_claims_nothing_live_and_moves_nothing_until_a_new_reading() {
        playback = paused
        show()
        val placesWhilePaused = places()

        listOf(requested, resumed).forEach { step ->
            composeRule.runOnIdle { playback = step }

            composeRule.onNodeWithTag("vesqen.chain.awaiting").assertTextContains(string(R.string.chain_sampling_starting_short))
            assertNothingLive()
            assertEquals("no notice, no jump", placesWhilePaused, places())
            ChainPinnedReading.entries.forEach { composeRule.onNodeWithTag("vesqen.chain.pinned-value.${it.tag}", useUnmergedTree = true).assertTextEquals("—") }
            scrollTo("vesqen.chain.segment.app")
            composeRule.onNodeWithTag("vesqen.chain.segment.app").assertTextContains(string(R.string.chain_segment_waiting))
            composeRule.onNodeWithText(string(R.string.chain_last_path)).assertExists()
            scrollToTop()
        }

        composeRule.runOnIdle { observation = ChainObservationState.Content(session.takenAt(CapturedAtMs + 60)) }

        composeRule.onNodeWithTag("vesqen.chain.live").assertExists()
        composeRule.onNodeWithText(cadence()).assertExists()
        assertEquals("the first new reading fills the cards where they stand", placesWhilePaused, places())
        composeRule.onNodeWithTag("vesqen.chain.pinned-value.source", useUnmergedTree = true).assertTextEquals("FLAC")
    }

    @Test
    fun starting_a_restored_track_moves_nothing_until_its_first_reading() {
        playback = paused
        observation = ChainObservationState.Content(restored)
        show()
        val placesWhilePaused = places()

        listOf(requested, resumed).forEach { step ->
            composeRule.runOnIdle { playback = step }
            composeRule.onNodeWithTag("vesqen.chain.awaiting").assertExists()
            assertNothingLive()
            assertEquals(placesWhilePaused, places())
        }

        composeRule.runOnIdle { observation = ChainObservationState.Content(session.takenAt(CapturedAtMs + 60)) }
        composeRule.onNodeWithTag("vesqen.chain.live").assertExists()
        assertEquals("the title stays", placesWhilePaused.getValue("vesqen.chain.current-source"), places().getValue("vesqen.chain.current-source"))
    }

    @Test
    fun buffering_and_a_lost_focus_withdraw_the_live_wording_and_keep_the_values() {
        show()
        val placesWhilePlaying = places()
        fun values() = ChainPinnedReading.entries.map { reading ->
            composeRule.onNodeWithTag("vesqen.chain.pinned-value.${reading.tag}", useUnmergedTree = true)
                .fetchSemanticsNode().config[SemanticsProperties.Text].single().text
        }
        val valuesWhilePlaying = values()
        val silent = playing.copy(isPlaying = false, showsPauseAction = true, soundingSinceElapsedRealtimeMs = null)

        listOf(silent, playing.copy(soundingSinceElapsedRealtimeMs = CapturedAtMs + 50)).forEach { step ->
            composeRule.runOnIdle { playback = step }
            composeRule.onNodeWithTag("vesqen.chain.awaiting").assertExists()
            assertNothingLive()
            assertEquals(valuesWhilePlaying, values())
            assertEquals(placesWhilePlaying, places())
        }
    }

    @Test
    fun a_detail_line_no_card_of_the_row_uses_takes_no_space() {
        show()
        val heights = cardHeights()

        // Two columns: the source and the handoff have details; the speaker and the underruns have none.
        assertEquals(heights.getValue(ChainPinnedReading.SOURCE), heights.getValue(ChainPinnedReading.HANDOFF))
        assertEquals(heights.getValue(ChainPinnedReading.OUTPUT), heights.getValue(ChainPinnedReading.UNDERRUNS))
        assertTrue("$heights", heights.getValue(ChainPinnedReading.OUTPUT) < heights.getValue(ChainPinnedReading.SOURCE))
    }

    /** At 360 dp English cut "Measured · not verified" where it says what the reading is worth. */
    @Test
    fun the_evidence_on_a_pinned_card_is_never_cut_and_a_row_stays_level() {
        observation = ChainObservationState.Waiting
        show(width = 360.dp, language = "en")
        val placesWhileWaiting = places()

        // One card of the row now has a shorter evidence line than the other.
        val estimated = TelemetryEvidence.Estimated(
            TelemetryReading.Integer(0, TelemetryUnit.COUNT), TelemetryDataSource(TelemetrySourceId("test.pinned")), CapturedAtMs, methodId = "test.pinned",
        )
        composeRule.runOnIdle {
            observation = ChainObservationState.Content(FakeAppSegmentTelemetry.speakerSession(mapOf(Metrics.PLAYBACK_UNDERRUN_COUNT to estimated)))
        }

        ChainPinnedReading.entries.forEach { reading ->
            val layouts = mutableListOf<TextLayoutResult>()
            composeRule.onNodeWithTag("vesqen.chain.pinned-evidence.${reading.tag}", useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertFalse("${reading.tag}: ${layout.layoutInput.text}", layout.isLineEllipsized(layout.lineCount - 1) || layout.didOverflowHeight)
        }
        assertEquals("the first reading moves nothing", placesWhileWaiting, places())
        val heights = cardHeights()
        assertEquals(heights.getValue(ChainPinnedReading.OUTPUT), heights.getValue(ChainPinnedReading.UNDERRUNS))
        assertEquals(heights.getValue(ChainPinnedReading.SOURCE), heights.getValue(ChainPinnedReading.HANDOFF))
    }

    @Test
    fun a_restored_queue_that_has_not_played_claims_no_last_playback() {
        playback = paused
        observation = ChainObservationState.Content(restored)
        show()

        composeRule.onNodeWithTag("vesqen.chain.not-played").assertTextContains(string(R.string.chain_not_played_title))
        composeRule.onAllNodesWithTag("vesqen.chain.idle").assertCountEquals(0)
        val heights = cardHeights()
        assertEquals("Empty cards are just the label and the dash: $heights", 1, heights.values.toSet().size)
        composeRule.onAllNodesWithTag("vesqen.chain.pinned-detail.source", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("vesqen.chain.pinned-evidence.source", useUnmergedTree = true).assertCountEquals(0)
        scrollTo("vesqen.chain.path")
        composeRule.onNodeWithText(string(R.string.chain_path)).assertExists()
        composeRule.onAllNodesWithText(string(R.string.chain_last_path)).assertCountEquals(0)
    }

    @Test
    fun old_readings_stay_visible_without_live_wording() {
        show()
        scrollTo("vesqen.chain.pinned")
        composeRule.onNodeWithText(cadence()).assertExists()

        composeRule.runOnIdle { now = CapturedAtMs + 60_000 }

        composeRule.onAllNodesWithText(cadence()).assertCountEquals(0)
        composeRule.onAllNodesWithText(string(R.string.chain_data_out_of_date))[0].assertExists()
        composeRule.onNodeWithTag("vesqen.chain.pinned-value.source", useUnmergedTree = true).assertTextContains("FLAC")
        scrollTo("vesqen.chain.path")
        composeRule.onAllNodesWithText(string(R.string.chain_current_path)).assertCountEquals(0)
        scrollTo("vesqen.chain.stale")
        composeRule.onNodeWithTag("vesqen.chain.stale").assertExists()
        composeRule.onAllNodesWithTag("vesqen.chain.live").assertCountEquals(0)
    }

    @Test
    fun an_interrupted_observation_withholds_its_verdict_at_once() {
        show()
        scrollTo("vesqen.chain.segment.app")
        composeRule.onNodeWithTag("vesqen.chain.segment.app").assertTextContains(string(R.string.chain_segment_unchanged_lossless))

        // The snapshot is still young enough for the refresh interval; the observation is what ended.
        composeRule.runOnIdle { observation = ChainObservationState.Failed(session) }

        // The notice above takes room of its own and may have pushed the path off the screen.
        scrollTo("vesqen.chain.segment.app")
        composeRule.onNodeWithTag("vesqen.chain.segment.app").assertTextContains(
            context.getString(R.string.chain_segment_unknown, string(R.string.chain_segment_reason_stale)),
        )
    }

    @Test
    fun a_notice_that_appears_at_the_top_is_in_view() {
        show()
        composeRule.runOnIdle { now = CapturedAtMs + 60_000 }

        val list = composeRule.onNodeWithTag("vesqen.chain.summary-list").getUnclippedBoundsInRoot()
        val notice = composeRule.onNodeWithTag("vesqen.chain.stale").getUnclippedBoundsInRoot()
        assertTrue("notice=$notice list=$list", notice.top >= list.top)
    }

    @Test
    fun a_page_that_opens_says_collecting_above_the_track_and_its_first_readings_move_nothing() {
        observation = ChainObservationState.Waiting
        show()

        composeRule.onNodeWithTag("vesqen.chain.awaiting").assertTextContains(string(R.string.chain_sampling_starting_short))
        assertNothingLive()
        val placesWhileWaiting = places()
        ChainPinnedReading.entries.forEach { composeRule.onNodeWithTag("vesqen.chain.pinned-value.${it.tag}", useUnmergedTree = true).assertTextEquals("—") }
        scrollTo("vesqen.chain.path")
        composeRule.onNodeWithText(string(R.string.chain_path)).assertExists()

        composeRule.runOnIdle { observation = ChainObservationState.Content(session) }

        assertEquals(placesWhileWaiting, places())
        composeRule.onNodeWithTag("vesqen.chain.live").assertExists()
    }

    @Test
    fun a_failed_observation_keeps_its_retry_across_a_track_change_and_drops_the_old_readings() {
        observation = ChainObservationState.Failed(session)
        show()
        composeRule.onNodeWithText(string(R.string.chain_sampling_failed_preserved)).assertExists()

        composeRule.runOnIdle { playback = playing.copy(trackId = 2, entrySinceElapsedRealtimeMs = CapturedAtMs + 50).soundingSince(CapturedAtMs + 50) }

        composeRule.onNodeWithText(string(R.string.chain_sampling_failed_body)).assertExists()
        composeRule.onNodeWithTag("vesqen.chain.retry").assertExists()
        assertNothingLive()
        scrollTo("vesqen.chain.pinned")
        ChainPinnedReading.entries.forEach { composeRule.onNodeWithTag("vesqen.chain.pinned-value.${it.tag}", useUnmergedTree = true).assertTextEquals("—") }
    }

    private fun assertNothingLive() {
        composeRule.onAllNodesWithTag("vesqen.chain.live").assertCountEquals(0)
        composeRule.onAllNodesWithTag("vesqen.chain.partial").assertCountEquals(0)
        composeRule.onAllNodesWithTag("vesqen.chain.stale").assertCountEquals(0)
        composeRule.onAllNodesWithText(cadence()).assertCountEquals(0)
        composeRule.onAllNodesWithText(string(R.string.chain_current_path)).assertCountEquals(0)
    }

    /** Where the title and the four cards stand and how tall they are, in whole dp, on an unscrolled page. */
    private fun places(): Map<String, Pair<Int, Int>> {
        scrollToTop()
        return (listOf("vesqen.chain.current-source") + ChainPinnedReading.entries.map { "vesqen.chain.pinned.${it.tag}" }).associateWith { tag ->
            composeRule.onNodeWithTag(tag).getUnclippedBoundsInRoot().let { it.top.value.roundToInt() to it.height.value.roundToInt() }
        }
    }

    private fun scrollToTop() {
        composeRule.onNodeWithTag("vesqen.chain.summary-list").performScrollToIndex(0)
    }

    private fun TelemetrySnapshot.takenAt(elapsedRealtimeMs: Long) =
        copy(capturedAtElapsedRealtimeMs = elapsedRealtimeMs, playerCapturedAtElapsedRealtimeMs = elapsedRealtimeMs)

    private fun PlaybackSnapshot.soundingSince(elapsedRealtimeMs: Long?) =
        copy(playbackStartedAtElapsedRealtimeMs = elapsedRealtimeMs, soundingSinceElapsedRealtimeMs = elapsedRealtimeMs)

    /** In whole dp: the same height can differ by a fraction of a pixel between two places. */
    private fun cardHeights(): Map<ChainPinnedReading, Int> {
        scrollTo("vesqen.chain.pinned")
        return ChainPinnedReading.entries.associateWith {
            composeRule.onNodeWithTag("vesqen.chain.pinned.${it.tag}").getUnclippedBoundsInRoot().height.value.roundToInt()
        }
    }

    private fun cadence() = context.getString(R.string.chain_pinned_refresh, string(R.string.chain_refresh_1s))

    private fun show(width: Dp? = null, language: String? = null) {
        composeRule.setContent {
            val locales = if (language == null) LocaleList.current else LocaleList(language)
            DeviceConfigurationOverride(DeviceConfigurationOverride.Locales(locales)) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1f)) {
                    VesqenTheme {
                        Box(if (width == null) Modifier else Modifier.requiredWidth(width)) {
                            ChainSummaryScreen(
                                playback = playback,
                                observationState = observation,
                                nowElapsedRealtimeMs = now,
                                refreshInterval = TelemetryRefreshInterval.ONE_SECOND,
                                powerMode = TelemetryPowerMode.STANDARD,
                                unitDisplayMode = ChainUnitDisplayMode.AUTO,
                                onOpenAdvanced = {},
                                onUseSystemOutput = null,
                                onRetry = {},
                            )
                        }
                    }
                }
            }
        }
    }

    private fun scrollTo(tag: String) {
        composeRule.onNodeWithTag("vesqen.chain.summary-list").performScrollToNode(hasTestTag(tag))
    }

    private fun string(resource: Int) = context.getString(resource)
}
