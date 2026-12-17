package io.github.sumirenokai.vesqen.ui.screens

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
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
import io.github.sumirenokai.vesqen.telemetry.TelemetryMetricId
import io.github.sumirenokai.vesqen.telemetry.TelemetryPowerMode
import io.github.sumirenokai.vesqen.telemetry.TelemetryReading
import io.github.sumirenokai.vesqen.telemetry.TelemetryRefreshInterval
import io.github.sumirenokai.vesqen.telemetry.TelemetrySourceId
import io.github.sumirenokai.vesqen.telemetry.TelemetryUnavailableReason
import io.github.sumirenokai.vesqen.telemetry.TelemetryUnit
import io.github.sumirenokai.vesqen.ui.chain.ChainObservationState
import io.github.sumirenokai.vesqen.ui.chain.ChainUnitDisplayMode
import io.github.sumirenokai.vesqen.ui.chain.FakeAppSegmentTelemetry
import io.github.sumirenokai.vesqen.ui.chain.FakeAppSegmentTelemetry.CapturedAtMs
import io.github.sumirenokai.vesqen.ui.theme.VesqenTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** #493: a station's facts read across one line each, and every fact keeps its own evidence. */
class ChainPathLayoutTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val library = TelemetryDataSource(TelemetrySourceId("library.metadata"))

    @Test
    fun a_fact_reads_across_one_line() {
        show()

        listOf(Metrics.SOURCE_CODEC_LABEL, Metrics.SOURCE_SAMPLE_RATE, Metrics.SOURCE_BIT_DEPTH).forEach { id ->
            scrollTo(fact(id))
            val height = node(fact(id)).getUnclippedBoundsInRoot().height
            // Three stacked lines took about 63 dp; a body line is 23 dp.
            assertTrue("${id.value} is $height high", height <= 30.dp)
        }
    }

    @Test
    fun a_shared_confidence_stands_once_beside_the_title_and_is_read_with_the_facts() {
        show()
        scrollTo(station("source"))

        node("vesqen.chain.station-evidence.source").assertTextEquals(string(R.string.chain_confidence_measured))
        composeRule.onAllNodesWithTag(note(Metrics.SOURCE_SAMPLE_RATE), useUnmergedTree = true).assertCountEquals(0)
        composeRule.onNodeWithTag(station("source"))
            .assertHasClickAction()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, string(R.string.now_notes_collapsed)))
            .assert(SemanticsMatcher("has the confidence, the names and the values in order") { merged ->
                val spoken = merged.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
                spoken.size == 8 && spoken[1] == string(R.string.chain_confidence_measured) &&
                    spoken[2] == string(R.string.chain_fact_codec) && spoken[3] == "FLAC"
            })
    }

    @Test
    fun mixed_confidence_is_named_on_every_fact_and_never_on_the_title() {
        show(
            Metrics.SOURCE_SAMPLE_RATE to TelemetryEvidence.Estimated(
                TelemetryReading.Integer(44_100, TelemetryUnit.HERTZ),
                library, CapturedAtMs, "library.cached_metadata",
            ),
            Metrics.SOURCE_BIT_DEPTH to unavailable(TelemetryUnavailableReason.SOURCE_DID_NOT_REPORT),
        )
        scrollTo(station("source"))

        composeRule.onAllNodesWithTag("vesqen.chain.station-evidence.source", useUnmergedTree = true).assertCountEquals(0)
        node(note(Metrics.SOURCE_CODEC_LABEL)).assertTextEquals(string(R.string.chain_confidence_measured))
        node(note(Metrics.SOURCE_SAMPLE_RATE)).assertTextEquals(string(R.string.chain_confidence_estimated))
        node(note(Metrics.SOURCE_BIT_DEPTH)).assertTextEquals(string(R.string.chain_unavailable_source))
    }

    @Test
    fun a_missing_fact_says_unavailable_once_whatever_the_reason() {
        show(
            Metrics.DECODER_NAME to unavailable(TelemetryUnavailableReason.TEMPORARILY_UNAVAILABLE),
            Metrics.DECODER_PATH to unavailable(TelemetryUnavailableReason.UNSUPPORTED_ANDROID_VERSION),
            Metrics.PLAYBACK_AUDIO_TRACK_SAMPLE_RATE to unavailable(TelemetryUnavailableReason.UNKNOWN),
        )
        listOf(Metrics.DECODER_NAME, Metrics.DECODER_PATH, Metrics.PLAYBACK_AUDIO_TRACK_SAMPLE_RATE).forEach { id ->
            val spoken = facts(id)
            // The confidence label and three of the reasons used to repeat the word.
            assertEquals("$spoken", 1, spoken.count { it.contains(string(R.string.unavailable), ignoreCase = true) })
            assertEquals("$spoken", 3, spoken.size)
        }
    }

    @Test
    fun opening_a_station_lists_source_method_and_time_of_each_fact() {
        show(
            Metrics.SOURCE_SAMPLE_RATE to TelemetryEvidence.Estimated(
                TelemetryReading.Integer(44_100, TelemetryUnit.HERTZ),
                library, CapturedAtMs, "library.cached_metadata",
            ),
        )
        scrollTo(station("source"))
        composeRule.onNodeWithTag(station("source")).performClick()

        val rate = facts(Metrics.SOURCE_SAMPLE_RATE)
        assertTrue("$rate", rate.any { it.contains(string(R.string.chain_source_library_metadata)) })
        assertTrue("$rate", rate.any { it.startsWith(string(R.string.chain_metric_method)) })
        assertTrue("$rate", rate.any { it.startsWith(string(R.string.chain_metric_updated)) })
        // The codec came from elsewhere and keeps its own source.
        assertTrue(facts(Metrics.SOURCE_CODEC_LABEL).none { it.contains(string(R.string.chain_source_library_metadata)) })
    }

    @Test
    fun flags_of_different_origin_are_listed_apart() {
        show(Metrics.PROCESSING_DSD_CONVERSION_ACTIVE to unavailable(TelemetryUnavailableReason.WARMING_UP))
        scrollTo(station("processing"))
        composeRule.onNodeWithTag(station("processing")).assertTextContains(string(R.string.chain_evidence_varies)).performClick()

        composeRule.onNodeWithTag(station("processing"))
            .assertTextContains(string(R.string.chain_confidence_measured))
            .assertTextContains(string(R.string.chain_unavailable_warming_up))
    }

    @Test
    fun flags_that_are_all_unavailable_do_not_differ() {
        show(*allFlags(unavailable(TelemetryUnavailableReason.TEMPORARILY_UNAVAILABLE)))
        scrollTo(station("processing"))

        // The verdict already says that reliable data is missing.
        assertEquals(listOf(processingTitle(), unknown(R.string.chain_segment_reason_missing)), stationTexts("processing"))

        composeRule.onNodeWithTag(station("processing")).performClick()
        val opened = stationTexts("processing")
        assertEquals("$opened", 0, opened.count { it == string(R.string.chain_evidence_varies) })
        assertEquals("one reason for all", 1, opened.count { it == string(R.string.chain_unavailable_temporary) })
    }

    @Test
    fun flags_that_are_all_unavailable_say_so_once_where_the_verdict_does_not() {
        val flags = allFlags(unavailable(TelemetryUnavailableReason.TEMPORARILY_UNAVAILABLE))
        show(*flags, now = CapturedAtMs + 60_000)
        scrollTo(station("processing"))

        assertEquals(
            listOf(processingTitle(), unknown(R.string.chain_segment_reason_stale), string(R.string.unavailable)),
            stationTexts("processing"),
        )
    }

    @Test
    fun paused_flags_that_are_all_unavailable_say_so_once() {
        show(*allFlags(unavailable(TelemetryUnavailableReason.NO_ACTIVE_PLAYBACK)), paused = true)
        scrollTo(station("processing"))

        assertEquals(
            listOf(processingTitle(), string(R.string.chain_segment_idle), string(R.string.unavailable)),
            stationTexts("processing"),
        )
    }

    @Test
    fun flags_that_are_partly_unavailable_differ() {
        show(Metrics.PROCESSING_SPEED to unavailable(TelemetryUnavailableReason.TEMPORARILY_UNAVAILABLE))
        scrollTo(station("processing"))

        assertEquals(
            listOf(processingTitle(), unknown(R.string.chain_segment_reason_missing), string(R.string.chain_evidence_varies)),
            stationTexts("processing"),
        )
    }

    @Test
    fun flags_of_mixed_confidence_differ_and_name_their_own_when_opened() {
        show(
            Metrics.PROCESSING_SPEED to TelemetryEvidence.Estimated(
                TelemetryReading.Decimal(100.0, TelemetryUnit.PERCENT), library, CapturedAtMs, "test.estimate",
            ),
        )
        scrollTo(station("processing"))
        assertTrue(string(R.string.chain_evidence_varies) in stationTexts("processing"))

        composeRule.onNodeWithTag(station("processing")).performClick()
        val opened = stationTexts("processing")
        assertEquals("$opened", 1, opened.count { it == string(R.string.chain_confidence_estimated) })
        assertEquals("$opened", 1, opened.count { it == string(R.string.chain_confidence_measured) })
    }

    @Test
    fun large_text_stacks_the_facts_without_clipping_or_overlap_at_320dp() {
        show(width = 320.dp, fontScale = 2f)
        ChainStation.entries.forEach { scrollTo(station(it.tag)) }
        scrollTo(station("source"))

        val codec = node("vesqen.chain.core-value.${Metrics.SOURCE_CODEC_LABEL.value}").getUnclippedBoundsInRoot()
        val rate = node("vesqen.chain.core-value.${Metrics.SOURCE_SAMPLE_RATE.value}").getUnclippedBoundsInRoot()
        assertTrue("codec=$codec rate=$rate", codec.bottom <= rate.top)
    }

    @Test
    fun every_station_is_a_48dp_target() {
        show()
        ChainStation.entries.forEach {
            scrollTo(station(it.tag))
            val height = composeRule.onNodeWithTag(station(it.tag)).getUnclippedBoundsInRoot().height
            assertTrue("${it.tag} is $height high", height >= 48.dp)
        }
    }

    @Test
    fun before_the_first_reading_a_station_has_nothing_to_open() {
        show(observation = ChainObservationState.Waiting)
        scrollTo(station("source"))

        composeRule.onNodeWithTag(station("source"))
            .assertHasNoClickAction()
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
        node("vesqen.chain.core-value.${Metrics.SOURCE_CODEC_LABEL.value}").assertTextEquals(string(R.string.chain_sampling_starting_short))
    }

    private fun show(
        vararg overrides: Pair<TelemetryMetricId, TelemetryEvidence>,
        width: Dp = 360.dp,
        fontScale: Float = 1f,
        paused: Boolean = false,
        now: Long = CapturedAtMs + 100,
        observation: ChainObservationState = ChainObservationState.Content(FakeAppSegmentTelemetry.speakerSession(overrides.toMap())),
    ) {
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                VesqenTheme {
                    Box(Modifier.width(width).fillMaxHeight()) {
                        ChainSummaryScreen(
                            playback = PlaybackSnapshot(
                                isControllerReady = true, isPlaying = !paused, showsPauseAction = !paused, trackId = 1, title = "Dawn Signal",
                                playbackStartedAtElapsedRealtimeMs = if (paused) null else 0, soundingSinceElapsedRealtimeMs = if (paused) null else 0,
                            ),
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

    private fun stationTexts(tag: String): List<String> =
        composeRule.onNodeWithTag(station(tag)).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }

    private fun processingTitle() = "03 · ${string(R.string.chain_station_processing)}"

    private fun unknown(reason: Int) = context.getString(R.string.chain_segment_unknown, string(reason))

    private fun allFlags(evidence: TelemetryEvidence): Array<Pair<TelemetryMetricId, TelemetryEvidence>> = listOf(
        Metrics.PROCESSING_SPEED, Metrics.PROCESSING_PITCH, Metrics.PROCESSING_PLAYER_VOLUME, Metrics.PROCESSING_SKIP_SILENCE,
        Metrics.PROCESSING_REPLAY_GAIN_ACTIVE, Metrics.PROCESSING_EQUALIZER_ACTIVE, Metrics.PROCESSING_LOUDNESS_ACTIVE,
        Metrics.PROCESSING_CROSSFADE_ACTIVE, Metrics.PROCESSING_APP_DSP_ACTIVE, Metrics.PROCESSING_DSD_CONVERSION_ACTIVE,
    ).map { it to evidence }.toTypedArray()

    private fun facts(id: TelemetryMetricId): List<String> {
        scrollTo(fact(id))
        return node(fact(id)).fetchSemanticsNode().let { row ->
            fun texts(of: SemanticsNode): List<String> =
                of.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + of.children.flatMap(::texts)
            texts(row)
        }
    }

    private fun scrollTo(tag: String) {
        composeRule.onNodeWithTag("vesqen.chain.summary-list", useUnmergedTree = true).performScrollToNode(hasTestTag(tag))
    }

    private fun node(tag: String): SemanticsNodeInteraction = composeRule.onNodeWithTag(tag, useUnmergedTree = true)
    private fun station(tag: String) = "vesqen.chain.station.$tag"
    private fun fact(id: TelemetryMetricId) = "vesqen.chain.core.${id.value}"
    private fun note(id: TelemetryMetricId) = "vesqen.chain.core-evidence.${id.value}"
    private fun unavailable(reason: TelemetryUnavailableReason) = TelemetryEvidence.Unavailable(reason, CapturedAtMs)
    private fun string(resource: Int) = context.getString(resource)
}
