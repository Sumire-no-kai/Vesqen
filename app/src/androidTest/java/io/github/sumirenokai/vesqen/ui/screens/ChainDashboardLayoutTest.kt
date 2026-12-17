package io.github.sumirenokai.vesqen.ui.screens

import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.platform.app.InstrumentationRegistry
import io.github.sumirenokai.vesqen.R
import io.github.sumirenokai.vesqen.playback.PlaybackSnapshot
import io.github.sumirenokai.vesqen.telemetry.FakePlaybackTelemetry
import io.github.sumirenokai.vesqen.telemetry.TelemetryDataSource
import io.github.sumirenokai.vesqen.telemetry.TelemetryEvidence
import io.github.sumirenokai.vesqen.telemetry.TelemetryMetric
import io.github.sumirenokai.vesqen.telemetry.TelemetryMetricCatalog as Metrics
import io.github.sumirenokai.vesqen.telemetry.TelemetryMetricId
import io.github.sumirenokai.vesqen.telemetry.TelemetryReading
import io.github.sumirenokai.vesqen.telemetry.TelemetrySnapshot
import io.github.sumirenokai.vesqen.telemetry.TelemetrySourceId
import io.github.sumirenokai.vesqen.telemetry.TelemetryUnavailableReason
import io.github.sumirenokai.vesqen.telemetry.TelemetryUnit
import io.github.sumirenokai.vesqen.ui.chain.ChainDashboardPreferences
import io.github.sumirenokai.vesqen.ui.chain.ChainMetricViewMode
import io.github.sumirenokai.vesqen.ui.chain.DiagnosticExportFeedback
import io.github.sumirenokai.vesqen.ui.chain.InMemoryChainDashboardPreferencesRepository
import io.github.sumirenokai.vesqen.ui.theme.VesqenTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** #499: one card per section, a metric per line, and controls that say what they open. */
class ChainDashboardLayoutTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val telemetry = FakePlaybackTelemetry(snapshot())

    private val playing = PlaybackSnapshot(
        isControllerReady = true, isPlaying = true, trackId = 1, title = "Dawn Signal", artist = "Mori",
        playbackStartedAtElapsedRealtimeMs = 0, soundingSinceElapsedRealtimeMs = 0,
    )
    private var playback by mutableStateOf(playing)

    @Test
    fun the_metrics_of_a_section_share_one_card() {
        show()

        val container = bounds(Metrics.SOURCE_CONTAINER)
        val codec = bounds(Metrics.SOURCE_CODEC_LABEL)
        assertEquals("rows of one card touch", container.bottom.value, codec.top.value, 1f)
        // The container's long English name wraps; the codec's does not.
        assertTrue("codec=$codec", codec.height <= 72.dp)
    }

    @Test
    fun the_first_screen_holds_more_than_two_whole_readings() {
        show()
        // The height left between Chain's title and the mini-player on a 360 x 800 dp phone.
        val visibleBottom = 548.dp

        val whole = listOf(Metrics.SOURCE_CONTAINER, Metrics.SOURCE_CODEC_LABEL, Metrics.SOURCE_SAMPLE_RATE, Metrics.SOURCE_BIT_DEPTH)
            .filter { id -> composeRule.onAllNodesWithTag(row(id)).fetchSemanticsNodes().isNotEmpty() && bounds(id).bottom <= visibleBottom }
        // The whole section in Chinese and English; Japanese names wrap, which costs one.
        assertTrue("whole: $whole", whole.size >= 3)
    }

    @Test
    fun the_detailed_view_tells_more_than_the_compact_one() {
        show(ChainMetricViewMode.COMPACT)
        val library = string(R.string.chain_source_library_metadata)

        metric(Metrics.SOURCE_SAMPLE_RATE)
            .assertTextContains(string(R.string.chain_confidence_estimated))
            .assert(!hasText(library, substring = true))

        composeRule.onNodeWithTag("vesqen.chain.metrics").performScrollToNode(hasTestTag("vesqen.chain.control.view"))
        composeRule.onNodeWithTag("vesqen.chain.control.view").performClick()
        composeRule.onNode(hasText(string(R.string.chain_view_detailed))).performClick()

        metric(Metrics.SOURCE_SAMPLE_RATE).assertTextContains("${string(R.string.chain_confidence_estimated)} · $library")
    }

    @Test
    fun an_open_metric_lists_its_evidence_and_stays_open_through_samples_and_scrolling() {
        show()
        val opened = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, string(R.string.now_notes_expanded))
        metric(Metrics.SOURCE_SAMPLE_RATE).performClick()
        val lines = metric(Metrics.SOURCE_SAMPLE_RATE).assert(opened).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
        listOf(R.string.chain_metric_source, R.string.chain_metric_method, R.string.chain_metric_updated).forEach { label ->
            assertEquals("$lines", 1, lines.count { it.startsWith("${string(label)} · ") })
        }

        composeRule.runOnIdle { telemetry.publish(snapshot()) }
        metric(Metrics.SOURCE_SAMPLE_RATE).assert(opened)
        composeRule.onNodeWithTag("vesqen.chain.metrics").performScrollToNode(hasTestTag("vesqen.chain.recent-events"))
        metric(Metrics.SOURCE_SAMPLE_RATE).assert(opened)
    }

    @Test
    fun resuming_greys_the_kept_values_and_moves_no_row_until_a_new_reading() {
        val paused = playing.copy(
            isPlaying = false, showsPauseAction = false, playbackStartedAtElapsedRealtimeMs = null, soundingSinceElapsedRealtimeMs = null,
        )
        show()
        val ink = valueColor()
        val top = bounds(Metrics.SOURCE_CONTAINER).top
        composeRule.onNodeWithTag("vesqen.chain.partial").assertExists()

        composeRule.runOnIdle { playback = paused }
        val grey = valueColor()
        assertNotEquals(ink, grey)

        SystemClock.sleep(20)
        val now = SystemClock.elapsedRealtime()
        listOf(
            paused.copy(showsPauseAction = true),
            playing.copy(playbackStartedAtElapsedRealtimeMs = now, soundingSinceElapsedRealtimeMs = now),
        ).forEach { step ->
            composeRule.runOnIdle { playback = step }
            composeRule.onNodeWithTag("vesqen.chain.awaiting").assertExists()
            composeRule.onAllNodesWithTag("vesqen.chain.partial").assertCountEquals(0)
            assertEquals(grey, valueColor())
            assertEquals(top.value, bounds(Metrics.SOURCE_CONTAINER).top.value, .5f)
        }

        composeRule.runOnIdle { telemetry.publish(snapshot()) }
        composeRule.onNodeWithTag("vesqen.chain.partial").assertExists()
        assertEquals(ink, valueColor())
        assertEquals(top.value, bounds(Metrics.SOURCE_CONTAINER).top.value, .5f)
    }

    @Test
    fun a_missing_metric_says_unavailable_once_with_its_reason() {
        show()

        val lines = metric(Metrics.SOURCE_BIT_DEPTH).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
        assertEquals("$lines", 1, lines.count { it.contains(string(R.string.unavailable), ignoreCase = true) })
        assertTrue("$lines", lines.any { it.startsWith(string(R.string.chain_unavailable_source)) })
    }

    @Test
    fun the_two_entries_beside_the_selectors_are_named() {
        show()

        listOf(
            "vesqen.chain.control.settings" to R.string.chain_control_sampling,
            "vesqen.chain.customize" to R.string.chain_control_layout,
        ).forEach { (tag, label) ->
            composeRule.onNodeWithTag(tag).assertHasClickAction().assertTextContains(string(label))
            assertTrue(composeRule.onNodeWithTag(tag).getUnclippedBoundsInRoot().height >= 48.dp)
        }
        composeRule.onAllNodesWithTag("vesqen.chain.control.units").assertCountEquals(0)
        composeRule.onNodeWithTag("vesqen.chain.control.settings").performClick()
        composeRule.onNodeWithTag("vesqen.chain.control.units").assertExists()
        composeRule.onNodeWithTag("vesqen.chain.control.settings").performClick()
        composeRule.onAllNodesWithTag("vesqen.chain.control.units").assertCountEquals(0)
        composeRule.onNodeWithTag("vesqen.chain.customize").performClick()
        composeRule.onNodeWithTag("vesqen.chain.customizer").assertExists()
    }

    private fun show(viewMode: ChainMetricViewMode = ChainMetricViewMode.DETAILED) {
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1f)) {
                VesqenTheme {
                    Box(Modifier.width(360.dp).height(620.dp)) {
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
        composeRule.onNodeWithTag("vesqen.chain.summary-list").performScrollToNode(hasTestTag("vesqen.chain.open-advanced"))
        composeRule.onNodeWithTag("vesqen.chain.open-advanced").performClick()
    }

    private fun metric(id: TelemetryMetricId) = composeRule.run {
        onNodeWithTag("vesqen.chain.metrics").performScrollToNode(hasTestTag(row(id)))
        onNodeWithTag(row(id))
    }

    private fun valueColor(): Color {
        val layouts = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithTag("vesqen.chain.metric-value.${Metrics.SOURCE_CONTAINER.value}", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single().layoutInput.style.color
    }

    /** Relative to the list, without scrolling. */
    private fun bounds(id: TelemetryMetricId): DpRect {
        val top = composeRule.onNodeWithTag("vesqen.chain.metrics").getUnclippedBoundsInRoot().top
        return composeRule.onNodeWithTag(row(id)).getUnclippedBoundsInRoot().let { DpRect(it.left, it.top - top, it.right, it.bottom - top) }
    }

    private fun row(id: TelemetryMetricId) = "vesqen.chain.metric.${id.value}"

    private fun string(resource: Int) = context.getString(resource)

    private companion object {
        fun snapshot(): TelemetrySnapshot {
            val now = SystemClock.elapsedRealtime()
            val library = TelemetryDataSource(TelemetrySourceId("library.metadata"))
            fun estimated(reading: TelemetryReading) =
                TelemetryEvidence.Estimated(reading, library, now, "library.cached_metadata", observedAtElapsedRealtimeMs = now)
            return TelemetrySnapshot(
                capturedAtEpochMs = now,
                capturedAtElapsedRealtimeMs = now,
                playbackSessionId = "session",
                metrics = mapOf(
                    Metrics.SOURCE_CONTAINER to estimated(TelemetryReading.Text("flac")),
                    Metrics.SOURCE_CODEC_LABEL to estimated(TelemetryReading.Text("FLAC")),
                    Metrics.SOURCE_SAMPLE_RATE to estimated(TelemetryReading.Integer(96_000, TelemetryUnit.HERTZ)),
                    Metrics.SOURCE_BIT_DEPTH to TelemetryEvidence.Unavailable(
                        TelemetryUnavailableReason.SOURCE_DID_NOT_REPORT, now, library, observedAtElapsedRealtimeMs = now,
                    ),
                ).map { (id, evidence) -> TelemetryMetric(id, Metrics.descriptor(id).section, evidence) },
            )
        }
    }
}
