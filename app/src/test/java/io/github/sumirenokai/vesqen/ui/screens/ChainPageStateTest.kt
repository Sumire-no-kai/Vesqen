package io.github.sumirenokai.vesqen.ui.screens

import io.github.sumirenokai.vesqen.playback.PlaybackSnapshot
import io.github.sumirenokai.vesqen.telemetry.TelemetryEvidence
import io.github.sumirenokai.vesqen.telemetry.TelemetryMetricCatalog as Metrics
import io.github.sumirenokai.vesqen.telemetry.TelemetryPowerMode
import io.github.sumirenokai.vesqen.telemetry.TelemetryRefreshInterval
import io.github.sumirenokai.vesqen.telemetry.TelemetryUnavailableReason
import io.github.sumirenokai.vesqen.ui.chain.ChainObservationState
import io.github.sumirenokai.vesqen.ui.chain.FakeAppSegmentTelemetry
import io.github.sumirenokai.vesqen.ui.chain.FakeAppSegmentTelemetry.CapturedAtMs
import org.junit.Assert.assertEquals
import org.junit.Test

/** #492: the page has one state, and only readings taken just now, during playback, count as current. */
class ChainPageStateTest {
    private val playing = PlaybackSnapshot(isControllerReady = true, isPlaying = true, trackId = 1)
    private val paused = playing.copy(isPlaying = false, showsPauseAction = false)
    private val session = FakeAppSegmentTelemetry.speakerSession()

    /** A queue restored after a restart: the library knows the file, but nothing has been decoded or sent. */
    private val restored = FakeAppSegmentTelemetry.speakerSession(
        listOf(
            Metrics.DECODER_NAME, Metrics.DECODER_PATH,
            Metrics.PLAYBACK_AUDIO_TRACK_SAMPLE_RATE, Metrics.PLAYBACK_AUDIO_TRACK_ENCODING,
        ).associateWith { TelemetryEvidence.Unavailable(TelemetryUnavailableReason.SOURCE_DID_NOT_REPORT, CapturedAtMs) },
    )

    @Test
    fun `only fresh readings of a playing track are current`() {
        assertEquals(ChainPageState.CURRENT, state(ChainObservationState.Content(session)))
        assertEquals(ChainPageState.OUT_OF_DATE, state(ChainObservationState.Content(session), now = CapturedAtMs + 2_001))
        assertEquals(ChainPageState.OUT_OF_DATE, state(ChainObservationState.Failed(session)))
    }

    @Test
    fun `nothing observed yet is sampling, playing or paused`() {
        assertEquals(ChainPageState.SAMPLING, state(ChainObservationState.Waiting))
        assertEquals(ChainPageState.SAMPLING, state(ChainObservationState.Waiting, paused))
        assertEquals(ChainPageState.SAMPLING, state(ChainObservationState.Failed(null)))
        // Play was pressed, but the session has not reported yet.
        assertEquals(ChainPageState.SAMPLING, state(ChainObservationState.Content(session.copy(playbackSessionId = null))))
    }

    @Test
    fun `a paused track shows its last playback only if it has played`() {
        assertEquals(ChainPageState.LAST_PLAYBACK, state(ChainObservationState.Content(session), paused))
        assertEquals(ChainPageState.NOT_PLAYED, state(ChainObservationState.Content(restored), paused))
        // Old or interrupted readings of a paused track are still its last playback, never live ones.
        assertEquals(ChainPageState.LAST_PLAYBACK, state(ChainObservationState.Content(session), paused, now = CapturedAtMs + 60_000))
        assertEquals(ChainPageState.LAST_PLAYBACK, state(ChainObservationState.Failed(session), paused))
    }

    private fun state(
        observation: ChainObservationState,
        playback: PlaybackSnapshot = playing,
        now: Long = CapturedAtMs + 100,
    ): ChainPageState =
        chainPageState(observation, playback, now, TelemetryRefreshInterval.ONE_SECOND, TelemetryPowerMode.STANDARD)
}
