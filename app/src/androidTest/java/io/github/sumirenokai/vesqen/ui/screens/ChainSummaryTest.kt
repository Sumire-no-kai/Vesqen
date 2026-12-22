package io.github.sumirenokai.vesqen.ui.screens

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.test.platform.app.InstrumentationRegistry
import io.github.sumirenokai.vesqen.R
import io.github.sumirenokai.vesqen.playback.PlaybackSnapshot
import io.github.sumirenokai.vesqen.playback.UsbOutputFailure
import io.github.sumirenokai.vesqen.playback.UsbOutputMode
import io.github.sumirenokai.vesqen.playback.UsbOutputPhase
import io.github.sumirenokai.vesqen.playback.UsbOutputStatus
import io.github.sumirenokai.vesqen.telemetry.TelemetryDataSource
import io.github.sumirenokai.vesqen.telemetry.TelemetryEvent
import io.github.sumirenokai.vesqen.telemetry.TelemetryEventKind
import io.github.sumirenokai.vesqen.telemetry.TelemetryEventSeverity
import io.github.sumirenokai.vesqen.telemetry.TelemetryEvidence
import io.github.sumirenokai.vesqen.telemetry.TelemetryMetricCatalog as Metrics
import io.github.sumirenokai.vesqen.telemetry.TelemetryMetricId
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
import io.github.sumirenokai.vesqen.ui.chain.FakeAppSegmentTelemetry.measured
import io.github.sumirenokai.vesqen.ui.chain.formatTelemetryReading
import io.github.sumirenokai.vesqen.ui.chain.telemetryEvidenceSource
import io.github.sumirenokai.vesqen.ui.theme.VesqenMotion
import io.github.sumirenokai.vesqen.ui.theme.VesqenTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * #72 in the Chain summary: each segment states only what its evidence supports. The summary is
 * rendered with a fixed clock so a slow device cannot turn the fixture stale mid-test.
 */
class ChainSummaryTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val playing = PlaybackSnapshot(
        isControllerReady = true,
        isPlaying = true,
        trackId = 1,
        title = "Dawn Signal",
        artist = "Mori",
        album = "Quiet Rooms",
        durationMs = 245_000,
        playbackStartedAtElapsedRealtimeMs = 0,
        soundingSinceElapsedRealtimeMs = 0,
    )

    @Test
    fun a_complete_session_reads_as_live_until_a_shown_value_goes_missing() {
        var snapshot by mutableStateOf(FakeAppSegmentTelemetry.speakerSession())
        show(snapshotProvider = { snapshot })
        // Facts that do not apply to the speaker, such as the Bluetooth codec, are not missing.
        composeRule.onNodeWithTag("vesqen.chain.live").assertExists()

        composeRule.runOnIdle {
            snapshot = FakeAppSegmentTelemetry.speakerSession(
                mapOf(Metrics.DECODER_NAME to unavailable(TelemetryUnavailableReason.TEMPORARILY_UNAVAILABLE)),
            )
        }
        composeRule.onNodeWithTag("vesqen.chain.partial").assertExists()
        composeRule.onAllNodesWithTag("vesqen.chain.live").assertCountEquals(0)
    }

    @Test
    fun an_untouched_lossless_stream_is_unchanged_in_vesqens_part_only() {
        show(FakeAppSegmentTelemetry.snapshot())

        segment(AppSegment).assertTextContains(string(R.string.chain_segment_unchanged_lossless), substring = true)
        // Off Bluetooth the system's part only marks the boundary; the declaration card covers it.
        segment(SystemSegment).assertTextEquals(string(R.string.chain_segment_system))
        processing().assertTextContains(string(R.string.chain_processing_none), substring = true)
    }

    @Test
    fun a_changed_speed_is_named_in_the_verdict_and_at_the_processing_station() {
        show(snapshot(Metrics.PROCESSING_SPEED to TelemetryReading.Decimal(125.0, TelemetryUnit.PERCENT)))
        val speed = string(R.string.chain_condition_speed)

        segment(AppSegment).assertTextContains(context.getString(R.string.chain_segment_modified, speed), substring = true)
        processing().assertTextContains(context.getString(R.string.chain_processing_changed, speed), substring = true)
    }

    @Test
    fun a_converted_dsd_file_is_a_change_and_the_source_station_names_its_rate() {
        show(
            snapshot(
                Metrics.SOURCE_SAMPLE_RATE to TelemetryReading.Integer(2_822_400, TelemetryUnit.HERTZ),
                Metrics.PROCESSING_DSD_CONVERSION_ACTIVE to TelemetryReading.Flag(true),
            ),
        )
        val conversion = string(R.string.chain_condition_dsd_conversion)

        segment(AppSegment).assertTextContains(context.getString(R.string.chain_segment_modified, conversion), substring = true)
        processing().assertTextContains(context.getString(R.string.chain_processing_changed, conversion), substring = true)
        segment(SourceStation).assertTextContains(context.getString(R.string.chain_dsd_converted, "DSD64"))
    }

    @Test
    fun a_pcm_file_has_no_dsd_note() {
        show(FakeAppSegmentTelemetry.snapshot())
        scrollTo("vesqen.chain.path.source")
        composeRule.onAllNodesWithTag(DsdNote, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun bluetooth_is_lossy_or_unknown_in_the_systems_part_without_changing_vesqens() {
        show(snapshot(Metrics.ROUTE_SELECTED_SYSTEM_TYPE to TelemetryReading.Text("bluetooth_a2dp")))

        segment(SystemSegment).assertTextContains(string(R.string.chain_segment_bluetooth), substring = true)
        segment(AppSegment).assertTextContains(string(R.string.chain_segment_unchanged_lossless), substring = true)
    }

    @Test
    fun a_settling_track_change_or_old_data_withholds_the_verdict() {
        val changed = TelemetryEvent(
            sequence = 1,
            kind = TelemetryEventKind.MEDIA_ITEM_CHANGED,
            severity = TelemetryEventSeverity.INFO,
            occurredAtEpochMs = CapturedAtMs - 500,
            code = "test.event",
        )
        var snapshot by mutableStateOf(FakeAppSegmentTelemetry.snapshot(recentEvents = listOf(changed)))
        var now by mutableStateOf(CapturedAtMs + 100)
        show(snapshotProvider = { snapshot }, nowProvider = { now })
        segment(AppSegment).assertTextContains(unknown(R.string.chain_segment_reason_transition), substring = true)

        composeRule.runOnIdle {
            snapshot = FakeAppSegmentTelemetry.snapshot()
            // Two missed one-second samples make the snapshot too old to judge.
            now = CapturedAtMs + 2_001
        }
        segment(AppSegment).assertTextContains(unknown(R.string.chain_segment_reason_stale), substring = true)
    }

    @Test
    fun the_last_playback_is_not_judged_and_pinned_metrics_wait_for_playback() {
        show(FakeAppSegmentTelemetry.snapshot(), playback = playing.copy(isPlaying = false, showsPauseAction = false))

        segment(AppSegment).assertTextContains(string(R.string.chain_segment_idle), substring = true)
        processing().assertTextContains(string(R.string.chain_segment_idle), substring = true)
        scrollTo("vesqen.chain.pinned")
        ChainPinnedReading.entries.forEach { reading ->
            pinned("value", reading).assertTextEquals("—")
            pinned("evidence", reading).assert(noText)
        }
        // The encoding sent to Android gave its row a detail line while playing; the line stays, blank.
        pinned("detail", ChainPinnedReading.HANDOFF).assert(noText)
        // Only the line above the track says that nothing is playing; the cards do not repeat it.
        composeRule.onAllNodes(hasText(string(R.string.chain_idle_title)) and hasAnyAncestor(hasTestTag("vesqen.chain.pinned")))
            .assertCountEquals(0)
    }

    @Test
    fun pinned_cards_sum_up_the_source_the_handoff_the_output_and_underruns() {
        show(
            snapshot(
                Metrics.SOURCE_CODEC_LABEL to TelemetryReading.Text("FLAC"),
                Metrics.SOURCE_BIT_DEPTH to TelemetryReading.Integer(16, TelemetryUnit.BITS),
                Metrics.SOURCE_SAMPLE_RATE to TelemetryReading.Integer(44_100, TelemetryUnit.HERTZ),
                Metrics.PLAYBACK_UNDERRUN_COUNT to TelemetryReading.Integer(0, TelemetryUnit.COUNT),
            ),
        )

        scrollTo("vesqen.chain.pinned")
        pinned("value", ChainPinnedReading.SOURCE).assertTextEquals("FLAC")
        pinned("detail", ChainPinnedReading.SOURCE).assertTextEquals(
            "${reading(TelemetryReading.Integer(16, TelemetryUnit.BITS))} · ${reading(TelemetryReading.Integer(44_100, TelemetryUnit.HERTZ))}",
        )
        pinned("value", ChainPinnedReading.HANDOFF).assertTextEquals(reading(TelemetryReading.Integer(44_100, TelemetryUnit.HERTZ)))
        pinned("detail", ChainPinnedReading.HANDOFF).assertTextEquals("pcm-float")
        pinned("value", ChainPinnedReading.OUTPUT).assertTextEquals(string(R.string.chain_pinned_output_speaker))
        pinned("value", ChainPinnedReading.UNDERRUNS).assertTextEquals(reading(TelemetryReading.Integer(0, TelemetryUnit.COUNT)))
        ChainPinnedReading.entries.forEach { pinned("evidence", it).assertTextEquals(string(R.string.chain_confidence_measured)) }
    }

    @Test
    fun on_the_own_usb_output_the_cards_read_what_vesqen_sends_to_the_dac() {
        val status = UsbOutputStatus(
            mode = UsbOutputMode.STRICT_BIT_PERFECT,
            phase = UsbOutputPhase.ACTIVE,
            deviceName = "JBL Flip 7",
            decisionCode = "direct_usb.active",
            generation = 1,
        )
        show(
            snapshot(
                Metrics.USB_DIRECT_WIRE_SAMPLE_RATE to TelemetryReading.Integer(48_000, TelemetryUnit.HERTZ),
                Metrics.USB_DIRECT_WIRE_BIT_DEPTH to TelemetryReading.Integer(24, TelemetryUnit.BITS),
                Metrics.USB_DIRECT_PROTOCOL to TelemetryReading.Text("uac1"),
                Metrics.USB_DIRECT_SYNC_TYPE to TelemetryReading.Text("adaptive"),
                Metrics.USB_DIRECT_UNDERRUNS to TelemetryReading.Integer(2, TelemetryUnit.COUNT),
                Metrics.PLAYBACK_UNDERRUN_COUNT to TelemetryReading.Integer(0, TelemetryUnit.COUNT),
            ),
            playback = playing.copy(usbOutputStatus = status),
        )

        scrollTo("vesqen.chain.pinned")
        // Nothing goes to Android here, so the card says where the audio goes instead.
        composeRule.onNodeWithText(string(R.string.chain_pinned_handoff_direct)).assertExists()
        composeRule.onAllNodesWithText(string(R.string.chain_pinned_handoff)).assertCountEquals(0)
        pinned("value", ChainPinnedReading.HANDOFF).assertTextEquals(reading(TelemetryReading.Integer(48_000, TelemetryUnit.HERTZ)))
        pinned("detail", ChainPinnedReading.HANDOFF).assertTextEquals(reading(TelemetryReading.Integer(24, TelemetryUnit.BITS)))
        pinned("value", ChainPinnedReading.OUTPUT).assertTextEquals("JBL Flip 7")
        pinned("detail", ChainPinnedReading.OUTPUT).assertTextEquals(
            "${reading(TelemetryReading.Text("uac1"))} · ${reading(TelemetryReading.Text("adaptive"))}",
        )
        pinned("value", ChainPinnedReading.UNDERRUNS).assertTextEquals(reading(TelemetryReading.Integer(2, TelemetryUnit.COUNT)))
    }

    @Test
    fun on_the_own_usb_output_the_verdict_names_the_zero_padding_and_station_four_reads_the_wire() {
        val status = UsbOutputStatus(
            mode = UsbOutputMode.STRICT_BIT_PERFECT,
            phase = UsbOutputPhase.ACTIVE,
            deviceName = "JBL Flip 7",
            decisionCode = "direct_usb.active",
            generation = 1,
        )
        val noTrack = unavailable(TelemetryUnavailableReason.SOURCE_DID_NOT_REPORT)
        show(
            snapshotWith(
                Metrics.PLAYBACK_AUDIO_TRACK_SAMPLE_RATE to noTrack,
                Metrics.PLAYBACK_AUDIO_TRACK_CHANNEL_MASK to noTrack,
                Metrics.PLAYBACK_AUDIO_TRACK_ENCODING to noTrack,
                Metrics.ROUTE_SELECTED_SYSTEM_TYPE to measured(TelemetryReading.Text("bluetooth_a2dp")),
                // The 16-bit, 44.1 kHz stereo FLAC of FakeAppSegmentTelemetry, sent to the DAC as 24 bits.
                Metrics.USB_DIRECT_WIRE_SAMPLE_RATE to measured(TelemetryReading.Integer(44_100, TelemetryUnit.HERTZ)),
                Metrics.USB_DIRECT_WIRE_BIT_DEPTH to measured(TelemetryReading.Integer(24, TelemetryUnit.BITS)),
                Metrics.USB_DIRECT_WIRE_CHANNELS to measured(TelemetryReading.Integer(2, TelemetryUnit.COUNT)),
            ),
            playback = playing.copy(usbOutputStatus = status),
        )

        // No Media3 fade-in on this output, and the padding is said in so many words (owner, 2026-11-10).
        segment(AppSegment).assertTextContains(
            context.getString(
                R.string.chain_segment_with_note,
                string(R.string.chain_segment_unchanged_lossless_direct),
                context.getString(R.string.chain_segment_zero_padded, 16, 24),
            ),
        )
        composeRule.onAllNodesWithText(string(R.string.chain_segment_unchanged_lossless), substring = true).assertCountEquals(0)

        scrollTo("vesqen.chain.path.audio-track")
        composeRule.onNodeWithText("04 · ${string(R.string.chain_pinned_handoff_direct)}", useUnmergedTree = true).assertExists()
        composeRule.onAllNodesWithText("04 · ${string(R.string.chain_station_audio_track)}", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onNodeWithTag("vesqen.chain.core-value.${Metrics.USB_DIRECT_WIRE_BIT_DEPTH.value}", useUnmergedTree = true)
            .assertTextEquals(reading(TelemetryReading.Integer(24, TelemetryUnit.BITS)))
        composeRule.onAllNodesWithTag("vesqen.chain.core.${Metrics.PLAYBACK_AUDIO_TRACK_ENCODING.value}", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("vesqen.chain.path.route").assertCountEquals(0)
        composeRule.onAllNodesWithTag(SystemSegment).assertCountEquals(0)
    }

    @Test
    fun a_lossy_source_is_described_by_its_bit_rate() {
        show(
            snapshot(
                Metrics.SOURCE_CODEC_LABEL to TelemetryReading.Text("MP3"),
                Metrics.SOURCE_AVERAGE_BITRATE to TelemetryReading.Integer(320_000, TelemetryUnit.BITS_PER_SECOND),
                Metrics.SOURCE_SAMPLE_RATE to TelemetryReading.Integer(44_100, TelemetryUnit.HERTZ),
            ),
        )

        scrollTo("vesqen.chain.pinned")
        pinned("value", ChainPinnedReading.SOURCE).assertTextEquals("MP3")
        pinned("detail", ChainPinnedReading.SOURCE).assertTextEquals(
            "${reading(TelemetryReading.Integer(320_000, TelemetryUnit.BITS_PER_SECOND))} · " +
                reading(TelemetryReading.Integer(44_100, TelemetryUnit.HERTZ)),
        )
    }

    @Test
    fun the_output_card_names_the_reported_bluetooth_codec() {
        show(
            snapshot(
                Metrics.ROUTE_SELECTED_SYSTEM_TYPE to TelemetryReading.Text("bluetooth"),
                Metrics.ROUTE_BLUETOOTH_CODEC to TelemetryReading.Text("LDAC"),
                Metrics.ROUTE_BLUETOOTH_CONFIGURATION to TelemetryReading.Text("96000hz,32bit,stereo,ldac_990kbps"),
            ),
        )

        scrollTo("vesqen.chain.pinned")
        pinned("value", ChainPinnedReading.OUTPUT).assertTextEquals("LDAC")
        pinned("detail", ChainPinnedReading.OUTPUT).assertTextEquals(
            listOf(
                context.getString(R.string.chain_unit_khz, "96"),
                context.getString(R.string.chain_unit_bits, "32"),
                context.getString(R.string.chain_unit_kbps, "990"),
            ).joinToString(" · "),
        )
    }

    @Test
    fun without_a_selected_route_type_the_anticipated_bluetooth_route_shows_the_codec() {
        // Android 11–13 name the selected route without its type (#136 R4).
        show(
            FakeAppSegmentTelemetry.snapshot(
                mapOf(
                    Metrics.ROUTE_SELECTED_SYSTEM_TYPE to unavailable(TelemetryUnavailableReason.NOT_EXPOSED_BY_PLATFORM),
                    Metrics.ROUTE_ANTICIPATED_TYPE to measured(TelemetryReading.Text("bluetooth_a2dp")),
                    Metrics.ROUTE_BLUETOOTH_CODEC to measured(TelemetryReading.Text("LDAC")),
                    Metrics.ROUTE_BLUETOOTH_CONFIGURATION to measured(TelemetryReading.Text("96000hz,32bit,stereo,ldac_990kbps")),
                    Metrics.ROUTE_BLUETOOTH_CONFIGURED_BITRATE to TelemetryEvidence.Estimated(
                        TelemetryReading.Integer(990_000, TelemetryUnit.BITS_PER_SECOND),
                        TelemetryDataSource(TelemetrySourceId("android.bluetooth_codec_report")),
                        CapturedAtMs,
                        "bluetooth.ldac_quality_nominal_bitrate",
                    ),
                ),
            ),
        )

        val reported = listOf(
            "LDAC",
            context.getString(R.string.chain_unit_khz, "96"),
            context.getString(R.string.chain_unit_bits, "32"),
        ).joinToString(" · ")
        // No confidence label in the system part, so the estimated kbps stays out of it.
        segment(SystemSegment).assertTextContains(context.getString(R.string.chain_segment_bluetooth_reported, reported), substring = true)
        scrollTo("vesqen.chain.pinned")
        pinned("value", ChainPinnedReading.OUTPUT).assertTextEquals("LDAC")
        // The card shows the LDAC tier's nominal kbps, an estimate (PRD F6.5.2).
        pinned("evidence", ChainPinnedReading.OUTPUT).assertTextEquals(string(R.string.chain_confidence_estimated))
    }

    @Test
    fun without_a_selected_route_type_the_output_card_uses_the_anticipated_speaker() {
        show(
            FakeAppSegmentTelemetry.snapshot(
                mapOf(
                    Metrics.ROUTE_SELECTED_SYSTEM_TYPE to unavailable(TelemetryUnavailableReason.NOT_EXPOSED_BY_PLATFORM),
                    Metrics.ROUTE_ANTICIPATED_TYPE to measured(TelemetryReading.Text("built_in_speaker")),
                ),
            ),
        )

        scrollTo("vesqen.chain.pinned")
        pinned("value", ChainPinnedReading.OUTPUT).assertTextEquals(string(R.string.chain_pinned_output_speaker))
    }

    @Test
    fun an_unnamed_vendor_codec_shows_its_settings_without_asking_to_reconnect() {
        show(
            snapshotWith(
                Metrics.ROUTE_SELECTED_SYSTEM_TYPE to measured(TelemetryReading.Text("bluetooth")),
                Metrics.ROUTE_BLUETOOTH_CODEC to unavailable(TelemetryUnavailableReason.NOT_EXPOSED_BY_PLATFORM),
                Metrics.ROUTE_BLUETOOTH_CONFIGURATION to measured(TelemetryReading.Text("96000hz,24bit,stereo")),
            ),
        )

        val summary = listOf(
            string(R.string.bluetooth_codec_unnamed),
            context.getString(R.string.chain_unit_khz, "96"),
            context.getString(R.string.chain_unit_bits, "24"),
        ).joinToString(" · ")
        segment(SystemSegment).assertTextContains(context.getString(R.string.chain_segment_bluetooth_reported, summary), substring = true)
        composeRule.onAllNodesWithText(string(R.string.chain_segment_bluetooth_reconnect), substring = true).assertCountEquals(0)
        scrollTo("vesqen.chain.pinned")
        pinned("value", ChainPinnedReading.OUTPUT).assertTextEquals(string(R.string.chain_pinned_output_bluetooth))
        pinned("detail", ChainPinnedReading.OUTPUT).assertTextEquals(summary)
    }

    @Test
    fun le_audio_is_not_told_to_reconnect_for_a_codec_report_it_never_gets() {
        show(
            snapshotWith(
                Metrics.ROUTE_SELECTED_SYSTEM_TYPE to measured(TelemetryReading.Text("bluetooth")),
                Metrics.ROUTE_ANTICIPATED_TYPE to measured(TelemetryReading.Text("ble_headset")),
                Metrics.ROUTE_BLUETOOTH_CODEC to unavailable(TelemetryUnavailableReason.NOT_APPLICABLE),
            ),
        )

        segment(SystemSegment).assertTextContains(string(R.string.chain_segment_bluetooth), substring = true)
        composeRule.onAllNodesWithText(string(R.string.chain_segment_bluetooth_reconnect), substring = true).assertCountEquals(0)
        scrollTo("vesqen.chain.pinned")
        // Neither card of the row has a detail, so the row has no line for one.
        pinned("detail", ChainPinnedReading.OUTPUT).assertDoesNotExist()
    }

    @Test
    fun pinned_metrics_state_the_cadence_lower_power_really_uses() {
        show(FakeAppSegmentTelemetry.snapshot(), powerMode = TelemetryPowerMode.LOW_POWER)

        scrollTo("vesqen.chain.pinned")
        composeRule.onNodeWithText(
            context.getString(R.string.chain_pinned_refresh, string(R.string.chain_refresh_2s)),
        ).assertExists()
    }

    @Test
    fun pinned_values_keep_their_size_with_large_text() {
        show(FakeAppSegmentTelemetry.snapshot(), fontScale = 1.3f)

        scrollTo("vesqen.chain.pinned")
        val layouts = mutableListOf<TextLayoutResult>()
        pinned("value", ChainPinnedReading.HANDOFF)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        // A line taller than its box overflows at every size, and autosize then falls back to 12 sp.
        assertTrue("fontSize=${layout.layoutInput.style.fontSize}", layout.layoutInput.style.fontSize.value >= 24f)
        assertFalse(layout.hasVisualOverflow)
    }

    @Test
    fun a_strict_failure_offers_system_output_while_it_can_be_chosen() {
        var requests = 0
        var playback by mutableStateOf(
            playing.copy(
                usbOutputStatus = UsbOutputStatus(
                    mode = UsbOutputMode.STRICT_BIT_PERFECT,
                    phase = UsbOutputPhase.FAILED,
                    failure = UsbOutputFailure.NO_USB_AUDIO_DEVICE,
                    generation = 1,
                ),
            ),
        )
        show(playbackProvider = { playback }, onUseSystemOutput = { requests++ })

        composeRule.onNodeWithTag("vesqen.chain.use-system").assertIsEnabled().performClick()
        composeRule.runOnIdle {
            assertEquals(1, requests)
            playback = playback.copy(canSetUsbOutputMode = false)
        }
        composeRule.onNodeWithTag("vesqen.chain.use-system").assertIsNotEnabled()
        composeRule.runOnIdle { playback = playback.copy(usbOutputStatus = UsbOutputStatus(), canSetUsbOutputMode = true) }
        composeRule.onAllNodesWithTag("vesqen.chain.use-system").assertCountEquals(0)
    }

    @Test
    fun tapping_a_station_reveals_its_evidence_one_station_at_a_time() {
        show(FakeAppSegmentTelemetry.snapshot())
        val flags = listOf(
            Metrics.PROCESSING_SPEED, Metrics.PROCESSING_PITCH, Metrics.PROCESSING_PLAYER_VOLUME,
            Metrics.PROCESSING_SKIP_SILENCE, Metrics.PROCESSING_REPLAY_GAIN_ACTIVE, Metrics.PROCESSING_EQUALIZER_ACTIVE,
            Metrics.PROCESSING_LOUDNESS_ACTIVE, Metrics.PROCESSING_CROSSFADE_ACTIVE, Metrics.PROCESSING_APP_DSP_ACTIVE,
            Metrics.PROCESSING_DSD_CONVERSION_ACTIVE,
        )
        val source = telemetryEvidenceSource(context, measured(TelemetryReading.Text("fixture")))
        val audioTrack = "vesqen.chain.station.audio-track"

        flags.forEach { composeRule.onAllNodesWithTag(processingFlag(it), useUnmergedTree = true).assertCountEquals(0) }
        processing().performClick()
        flags.forEach { composeRule.onNodeWithTag(processingFlag(it), useUnmergedTree = true).assertExists() }

        scrollTo(audioTrack)
        composeRule.onNodeWithTag(audioTrack).assert(!hasText(source, substring = true)).performClick()
        composeRule.onNodeWithTag(audioTrack).assertTextContains(source, substring = true)
        flags.forEach { composeRule.onAllNodesWithTag(processingFlag(it), useUnmergedTree = true).assertCountEquals(0) }
    }

    /** B §7: the station's room unfolds over 400 ms and folds back in the same time. */
    @Test
    fun evidence_unfolds_and_folds_instead_of_jumping() {
        show(FakeAppSegmentTelemetry.speakerSession())
        val decoder = "vesqen.chain.station.decoder"
        scrollTo(decoder)
        fun height() = composeRule.onNodeWithTag(decoder).fetchSemanticsNode().size.height
        val closed = height()
        composeRule.mainClock.autoAdvance = false

        composeRule.onNodeWithTag(decoder).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.mainClock.advanceTimeBy(VesqenMotion.EvidenceExpandMillis / 5L)
        val opening = height()
        composeRule.mainClock.advanceTimeBy(2L * VesqenMotion.EvidenceExpandMillis)
        val open = height()
        assertTrue("$closed, $opening, $open", opening in (closed + 1) until open)

        composeRule.onNodeWithTag(decoder).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.mainClock.advanceTimeBy(VesqenMotion.EvidenceExpandMillis / 5L)
        val closing = height()
        assertTrue("$closed, $closing, $open", closing in (closed + 1) until open)
        composeRule.mainClock.advanceTimeBy(2L * VesqenMotion.EvidenceExpandMillis)
        assertEquals(closed, height())
    }

    @Test
    fun evidence_toggles_say_whether_their_evidence_is_open() {
        show(FakeAppSegmentTelemetry.speakerSession())
        val decoder = "vesqen.chain.station.decoder"
        fun state(resource: Int) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, string(resource))

        processing().assert(state(R.string.now_notes_collapsed)).performClick()
        processing().assert(state(R.string.now_notes_expanded))
        scrollTo(decoder)
        composeRule.onNodeWithTag(decoder).assert(state(R.string.now_notes_collapsed)).performClick()
        composeRule.onNodeWithTag(decoder).assert(state(R.string.now_notes_expanded))
    }

    private fun show(
        snapshot: TelemetrySnapshot = FakeAppSegmentTelemetry.snapshot(),
        playback: PlaybackSnapshot = playing,
        powerMode: TelemetryPowerMode = TelemetryPowerMode.STANDARD,
        snapshotProvider: () -> TelemetrySnapshot = { snapshot },
        nowProvider: () -> Long = { CapturedAtMs + 100 },
        playbackProvider: () -> PlaybackSnapshot = { playback },
        onUseSystemOutput: () -> Unit = {},
        fontScale: Float? = null,
    ) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale ?: density.fontScale)) {
                VesqenTheme {
                    ChainSummaryScreen(
                        playback = playbackProvider(),
                        observationState = ChainObservationState.Content(snapshotProvider()),
                        nowElapsedRealtimeMs = nowProvider(),
                        refreshInterval = TelemetryRefreshInterval.ONE_SECOND,
                        powerMode = powerMode,
                        unitDisplayMode = ChainUnitDisplayMode.AUTO,
                        onOpenAdvanced = {},
                        onUseSystemOutput = onUseSystemOutput,
                        onRetry = {},
                    )
                }
            }
        }
    }

    private fun snapshot(vararg readings: Pair<TelemetryMetricId, TelemetryReading>): TelemetrySnapshot =
        FakeAppSegmentTelemetry.snapshot(readings.associate { (id, reading) -> id to measured(reading) })

    private fun snapshotWith(vararg evidence: Pair<TelemetryMetricId, TelemetryEvidence>): TelemetrySnapshot =
        FakeAppSegmentTelemetry.snapshot(evidence.toMap())

    private fun unavailable(reason: TelemetryUnavailableReason) = TelemetryEvidence.Unavailable(reason, CapturedAtMs)

    private fun pinned(part: String, reading: ChainPinnedReading): SemanticsNodeInteraction =
        composeRule.onNodeWithTag("vesqen.chain.pinned-$part.${reading.tag}", useUnmergedTree = true)

    private val noText = SemanticsMatcher.keyNotDefined(SemanticsProperties.Text)

    private fun reading(value: TelemetryReading): String = formatTelemetryReading(context, value)

    private fun scrollTo(tag: String) {
        composeRule.onNodeWithTag("vesqen.chain.summary-list").performScrollToNode(hasTestTag(tag))
    }

    private fun segment(tag: String): SemanticsNodeInteraction {
        scrollTo(tag)
        return composeRule.onNodeWithTag(tag)
    }

    private fun processing(): SemanticsNodeInteraction = segment("vesqen.chain.station.processing")

    private fun processingFlag(id: TelemetryMetricId) = "vesqen.chain.processing.${id.value}"

    private fun string(resource: Int) = context.getString(resource)

    private fun unknown(reason: Int) = context.getString(R.string.chain_segment_unknown, string(reason))

    private companion object {
        const val AppSegment = "vesqen.chain.segment.app"
        const val SystemSegment = "vesqen.chain.segment.system"
        const val SourceStation = "vesqen.chain.station.source"
        const val DsdNote = "vesqen.chain.source.dsd-converted"
    }
}
