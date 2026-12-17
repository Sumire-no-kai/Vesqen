package io.github.sumirenokai.vesqen.ui.screens

import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import io.github.sumirenokai.vesqen.R
import io.github.sumirenokai.vesqen.playback.PlaybackSnapshot
import io.github.sumirenokai.vesqen.telemetry.FakePlaybackTelemetry
import io.github.sumirenokai.vesqen.telemetry.TelemetryEvidence
import io.github.sumirenokai.vesqen.telemetry.TelemetryMetricCatalog as Metrics
import io.github.sumirenokai.vesqen.telemetry.TelemetryMetricId
import io.github.sumirenokai.vesqen.telemetry.TelemetryReading
import io.github.sumirenokai.vesqen.telemetry.TelemetrySnapshot
import io.github.sumirenokai.vesqen.telemetry.TelemetryUnit
import io.github.sumirenokai.vesqen.ui.chain.ChainDashboardPreferences
import io.github.sumirenokai.vesqen.ui.chain.ChainMetricViewMode
import io.github.sumirenokai.vesqen.ui.chain.DiagnosticExportFeedback
import io.github.sumirenokai.vesqen.ui.chain.FakeAppSegmentTelemetry
import io.github.sumirenokai.vesqen.ui.chain.FakeAppSegmentTelemetry.measured
import io.github.sumirenokai.vesqen.ui.chain.InMemoryChainDashboardPreferencesRepository
import io.github.sumirenokai.vesqen.ui.theme.VesqenTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** #492: from one track to the first reading of the next, the page waits without moving or mixing the two. */
class ChainTrackChangeTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val telemetry by lazy { FakePlaybackTelemetry(reading("first", "FLAC", 44_100)) }
    private var playback by mutableStateOf(track(1, since = 0))

    /** The fixture's evidence is stamped one minute after boot; a fresh emulator has to wait for that. */
    @Before
    fun waitForFixtureTime() = SystemClock.sleep((61_000 - SystemClock.elapsedRealtime()).coerceAtLeast(0))

    @Test
    fun the_summary_holds_its_place_and_drops_the_old_readings_until_the_new_track_is_read() {
        show()
        val before = places(SummaryTags)
        assertTrue("$before", before.keys.containsAll(SummaryTags))

        change()

        assertEquals(before, places(SummaryTags))
        assertWaiting(R.string.chain_sampling_starting_short)
        ChainPinnedReading.entries.forEach { composeRule.onNodeWithTag("vesqen.chain.pinned-value.${it.tag}", useUnmergedTree = true).assertTextEquals("—") }
        composeRule.onNodeWithTag("vesqen.chain.core-value.source.codec_label", useUnmergedTree = true).assertTextEquals("—")

        composeRule.runOnIdle { telemetry.publish(reading("second", "ALAC", 48_000)) }
        composeRule.onNodeWithTag("vesqen.chain.live").assertExists()
        composeRule.onNodeWithTag("vesqen.chain.pinned-value.source", useUnmergedTree = true).assertTextContains("ALAC")
        composeRule.onNodeWithTag("vesqen.chain.core-value.source.codec_label", useUnmergedTree = true).assertTextEquals("ALAC")
        assertEquals(before, places(SummaryTags))
    }

    /** An opened station keeps its room too: closing it would pull the stations below up. */
    @Test
    fun an_opened_station_holds_its_place_through_the_change() {
        show()
        listOf("source", "processing").forEachIndexed { index, station ->
            composeRule.onNodeWithTag("vesqen.chain.station.$station").performSemanticsAction(SemanticsActions.OnClick)
            composeRule.waitForIdle()
            val before = places(SummaryTags)

            change(to = 2L + index)

            assertEquals(station, before, places(SummaryTags))
            assertWaiting(R.string.chain_sampling_starting_short)
            composeRule.runOnIdle { telemetry.publish(reading("read-$index", "FLAC", 44_100)) }
            composeRule.onNodeWithTag("vesqen.chain.live").assertExists()
            assertEquals(station, before, places(SummaryTags))
        }
    }

    @Test
    fun a_skip_while_paused_holds_the_page_and_still_says_paused() {
        playback = track(1, since = null)
        show()
        val before = places(SummaryTags)

        change(playing = false)

        assertEquals(before, places(SummaryTags))
        assertWaiting(R.string.paused)
    }

    @Test
    fun the_dashboard_holds_its_place_and_drops_the_old_readings_until_the_new_track_is_read() = dashboardHolds(ChainMetricViewMode.DETAILED)

    @Test
    fun the_dashboard_s_charts_hold_their_place_until_the_new_track_is_read() = dashboardHolds(ChainMetricViewMode.CHART)

    private fun dashboardHolds(viewMode: ChainMetricViewMode) {
        show(dashboard = true, viewMode)
        val before = places(DashboardTags)
        assertTrue("$before", before.keys.containsAll(DashboardTags))

        change()

        assertEquals(before, places(DashboardTags))
        assertWaiting(R.string.chain_sampling_starting_short)
        composeRule.onNodeWithTag("vesqen.chain.metric-value.source.codec_label", useUnmergedTree = true).assertTextEquals("—")

        composeRule.runOnIdle { telemetry.publish(reading("second", "ALAC", 48_000)) }
        composeRule.onNodeWithTag("vesqen.chain.metric-value.source.codec_label", useUnmergedTree = true).assertTextContains("ALAC")
        assertEquals(before, places(DashboardTags))
    }

    /** Another track comes on; nothing has been read of it yet. */
    private fun change(to: Long = 2, playing: Boolean = true) {
        SystemClock.sleep(20)
        val now = SystemClock.elapsedRealtime()
        composeRule.runOnIdle { playback = track(to, since = now.takeIf { playing }, entrySince = now) }
        composeRule.waitForIdle()
    }

    /** The line above the title is the only statement: no notice, and nothing read of the first track. */
    private fun assertWaiting(line: Int) {
        composeRule.onNodeWithTag("vesqen.chain.awaiting").assertTextContains(context.getString(line))
        composeRule.onAllNodesWithTag("vesqen.chain.live").assertCountEquals(0)
        composeRule.onAllNodesWithTag("vesqen.chain.stale").assertCountEquals(0)
        assertEquals("no value of the first track under the second's title", emptyList<String>(), textsOf("FLAC", "44.1", "c2.android"))
    }

    /** Playing [since] then, or paused without it. */
    private fun track(id: Long, since: Long?, entrySince: Long = 0) = PlaybackSnapshot(
        isControllerReady = true, isPlaying = since != null, trackId = id, queueEntryId = "entry-$id", title = "Track $id", artist = "Mori",
        playbackStartedAtElapsedRealtimeMs = since, soundingSinceElapsedRealtimeMs = since, entrySinceElapsedRealtimeMs = entrySince,
    )

    private fun reading(session: String, codec: String, rate: Long): TelemetrySnapshot {
        val now = SystemClock.elapsedRealtime()
        fun hertz() = measured(TelemetryReading.Integer(rate, TelemetryUnit.HERTZ))
        return FakeAppSegmentTelemetry.speakerSession(
            mapOf<TelemetryMetricId, TelemetryEvidence>(
                Metrics.SOURCE_CODEC_LABEL to measured(TelemetryReading.Text(codec)),
                Metrics.SOURCE_SAMPLE_RATE to hertz(),
                Metrics.DECODER_INPUT_SAMPLE_RATE to hertz(),
                Metrics.PLAYBACK_AUDIO_TRACK_SAMPLE_RATE to hertz(),
            ),
        ).copy(
            capturedAtEpochMs = now, capturedAtElapsedRealtimeMs = now, playerCapturedAtElapsedRealtimeMs = now, playbackSessionId = session,
        )
    }

    private fun show(dashboard: Boolean = false, viewMode: ChainMetricViewMode = ChainMetricViewMode.DETAILED) {
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1f)) {
                VesqenTheme {
                    // Tall enough that every item is composed and has a place.
                    Box(Modifier.width(360.dp).requiredHeight(2_400.dp)) {
                        ChainScreen(
                            snapshot = playback,
                            playbackTelemetry = telemetry,
                            preferencesRepository = InMemoryChainDashboardPreferencesRepository(ChainDashboardPreferences(viewMode = viewMode)),
                            diagnosticRecorder = null,
                            diagnosticExportFeedback = DiagnosticExportFeedback.NONE,
                            onRequestDiagnosticExport = {},
                            onClearDiagnosticExportFeedback = {},
                            onBack = null,
                            onBrowseLibrary = {},
                        )
                    }
                }
            }
        }
        if (dashboard) composeRule.onNodeWithTag("vesqen.chain.open-advanced").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    /** Where each of [tags] stands and how tall it is, in pixels. */
    private fun places(tags: List<String>): Map<String, Pair<Int, Int>> = tags.mapNotNull { tag ->
        composeRule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.let { tag to (it.positionInRoot.y.toInt() to it.size.height) }
    }.toMap()

    private fun textsOf(vararg parts: String): List<String> {
        fun texts(node: SemanticsNode): List<String> =
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + node.children.flatMap(::texts)
        return texts(composeRule.onNodeWithTag("vesqen.chain", useUnmergedTree = true).fetchSemanticsNode()).filter { text -> parts.any { it in text } }
    }

    private companion object {
        val SummaryTags = listOf("vesqen.chain.current-source", "vesqen.chain.summary", "vesqen.chain.pinned") +
            ChainPinnedReading.entries.map { "vesqen.chain.pinned.${it.tag}" } + "vesqen.chain.path" +
            ChainStation.entries.map { "vesqen.chain.station.${it.tag}" } + "vesqen.chain.open-advanced"
        val DashboardTags = listOf("vesqen.chain.current-source", "vesqen.chain.dashboard-controls", "vesqen.chain.recent-events") +
            listOf(
                Metrics.SOURCE_CODEC_LABEL, Metrics.SOURCE_SAMPLE_RATE, Metrics.SOURCE_BIT_DEPTH, Metrics.DECODER_NAME,
                Metrics.PLAYBACK_AUDIO_TRACK_SAMPLE_RATE, Metrics.ROUTE_SELECTED_SYSTEM_TYPE,
            ).map { "vesqen.chain.metric.${it.value}" }
    }
}
