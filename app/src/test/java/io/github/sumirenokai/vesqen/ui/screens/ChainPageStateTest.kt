package io.github.sumirenokai.vesqen.ui.screens

import io.github.sumirenokai.vesqen.playback.PlaybackSnapshot
import io.github.sumirenokai.vesqen.telemetry.TelemetryEvidence
import io.github.sumirenokai.vesqen.telemetry.TelemetryMetricCatalog as Metrics
import io.github.sumirenokai.vesqen.telemetry.TelemetryPowerMode
import io.github.sumirenokai.vesqen.telemetry.TelemetryRefreshInterval
import io.github.sumirenokai.vesqen.telemetry.TelemetrySnapshot
import io.github.sumirenokai.vesqen.telemetry.TelemetryUnavailableReason
import io.github.sumirenokai.vesqen.ui.chain.ChainObservationState
import io.github.sumirenokai.vesqen.ui.chain.FakeAppSegmentTelemetry
import io.github.sumirenokai.vesqen.ui.chain.FakeAppSegmentTelemetry.CapturedAtMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** #492: the page has one state, and only readings taken just now, during playback, count as current. */
class ChainPageStateTest {
    private val playing = PlaybackSnapshot(isControllerReady = true, isPlaying = true, trackId = 1).startedAt(CapturedAtMs - 1_000)
    private val paused = playing.copy(isPlaying = false, showsPauseAction = false).startedAt(null)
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
    }

    @Test
    fun `readings without a session are of no playback, even after Play`() {
        val observation = ChainObservationState.Content(restored.copy(playbackSessionId = null))
        assertEquals(ChainPageState.NOT_PLAYED, state(observation, paused))
        assertEquals(ChainPageState.STARTING, state(observation))
    }

    @Test
    fun `a paused track shows its last playback only if it has played`() {
        assertEquals(ChainPageState.LAST_PLAYBACK, state(ChainObservationState.Content(session), paused))
        assertEquals(ChainPageState.NOT_PLAYED, state(ChainObservationState.Content(restored), paused))
        // Old or interrupted readings of a paused track are still its last playback, never live ones.
        assertEquals(ChainPageState.LAST_PLAYBACK, state(ChainObservationState.Content(session), paused, now = CapturedAtMs + 60_000))
        assertEquals(ChainPageState.LAST_PLAYBACK, state(ChainObservationState.Failed(session), paused))
    }

    /** A pause at 59 s, Play at 60.05 s, the sound at 60.08 s; the kept sample is from 60 s. */
    @Test
    fun `resuming the same track waits for a reading taken since`() {
        val requested = paused.copy(showsPauseAction = true)
        val resumed = playing.copy(playbackStartedAtElapsedRealtimeMs = CapturedAtMs + 80, soundingSinceElapsedRealtimeMs = CapturedAtMs + 80)
        listOf(
            restored to listOf(ChainPageState.NOT_PLAYED, ChainPageState.STARTING, ChainPageState.STARTING),
            session to listOf(ChainPageState.LAST_PLAYBACK, ChainPageState.RESUMING, ChainPageState.RESUMING),
        ).forEach { (kept, expected) ->
            val observation = ChainObservationState.Content(kept)
            assertEquals(expected, listOf(paused, requested, resumed).map { state(observation, it) })
            // A sample taken while still buffering is not of the sound either.
            assertEquals(expected[1], state(ChainObservationState.Content(kept.takenAt(CapturedAtMs + 60)), requested))
        }
        assertEquals(
            ChainPageState.CURRENT,
            state(ChainObservationState.Content(session.takenAt(CapturedAtMs + 80)), resumed),
        )
    }

    @Test
    fun `buffering and a lost audio focus keep this playback's readings without calling them current`() {
        // Playing since before the sample, then no sound at all, then sound again.
        val silent = playing.copy(isPlaying = false, showsPauseAction = true, soundingSinceElapsedRealtimeMs = null)
        val back = playing.copy(soundingSinceElapsedRealtimeMs = CapturedAtMs + 50)
        assertEquals(
            listOf(ChainPageState.CURRENT, ChainPageState.INTERRUPTED, ChainPageState.INTERRUPTED),
            listOf(playing, silent, back).map { state(ChainObservationState.Content(session), it) },
        )
        // Samples go on while focus is away; they still describe no sound.
        assertEquals(ChainPageState.INTERRUPTED, state(ChainObservationState.Content(session.takenAt(CapturedAtMs + 40)), silent))
        assertEquals(ChainPageState.CURRENT, state(ChainObservationState.Content(session.takenAt(CapturedAtMs + 60)), back))
    }

    @Test
    fun `a page opened during playback takes a replayed sample only if it is of this playback`() {
        val replayed = ChainObservationState.Content(session)
        assertEquals(ChainPageState.CURRENT, state(replayed, playing.startedAt(CapturedAtMs - 1)))
        assertEquals(ChainPageState.RESUMING, state(replayed, playing.startedAt(CapturedAtMs + 1)))
        // Without a time nothing is known of when the sound came on, so nothing is claimed.
        assertEquals(ChainPageState.RESUMING, state(replayed, playing.startedAt(null)))
    }

    @Test
    fun `failed and old observations stay apart from waiting`() {
        val resumed = playing.startedAt(CapturedAtMs + 80)
        assertEquals(ChainPageState.OUT_OF_DATE, state(ChainObservationState.Failed(session), resumed))
        assertEquals(ChainPageState.OUT_OF_DATE, state(ChainObservationState.Content(session), resumed, now = CapturedAtMs + 2_001))
        // Reconnecting: whether the track still plays is unknown, so its readings stay without a claim.
        assertEquals(ChainPageState.INTERRUPTED, state(ChainObservationState.Content(session), PlaybackSnapshot(trackId = 1)))
    }

    @Test
    fun `after a track change no state is of the track before until the player is read again`() {
        val next = playing.copy(trackId = 2, entrySinceElapsedRealtimeMs = CapturedAtMs + 10).startedAt(CapturedAtMs + 10)
        val buffering = next.copy(isPlaying = false, showsPauseAction = true, soundingSinceElapsedRealtimeMs = null)
        val content = ChainObservationState.Content(session)
        assertEquals(ChainPageState.CHANGING, state(content, next))
        assertEquals(ChainPageState.CHANGING, state(content, buffering))
        // However long the first reading takes, the old ones never turn into this track's out-of-date ones.
        assertEquals(ChainPageState.CHANGING, state(content, next, now = CapturedAtMs + 60_000))
        assertEquals(ChainPageState.CURRENT, state(ChainObservationState.Content(session.takenAt(CapturedAtMs + 10)), next))
        assertEquals("readings of the new track do age", ChainPageState.OUT_OF_DATE, state(ChainObservationState.Content(session.takenAt(CapturedAtMs + 10)), next, now = CapturedAtMs + 60_000))
    }

    @Test
    fun `a capture that spans the change or the resume still holds the facts from before it`() {
        val spanning = ChainObservationState.Content(
            session.copy(capturedAtElapsedRealtimeMs = CapturedAtMs + 40, playerCapturedAtElapsedRealtimeMs = CapturedAtMs),
        )
        val since = CapturedAtMs + 20
        assertEquals(ChainPageState.CHANGING, state(spanning, playing.copy(trackId = 2, entrySinceElapsedRealtimeMs = since).startedAt(since)))
        assertEquals(ChainPageState.RESUMING, state(spanning, playing.startedAt(since)))
    }

    @Test
    fun `a skip while paused keeps the layout of what the page showed`() {
        val next = paused.copy(trackId = 2, entrySinceElapsedRealtimeMs = CapturedAtMs + 10)
        assertEquals(ChainPageState.CHANGING, state(ChainObservationState.Content(session), next))
        assertEquals(ChainPageState.CHANGING_UNPLAYED, state(ChainObservationState.Content(restored), next))
        assertEquals(ChainPageState.NOT_PLAYED, state(ChainObservationState.Content(restored.takenAt(CapturedAtMs + 10)), next))
    }

    /** The observation has ended, so no reading of the new track will come without a retry. */
    @Test
    fun `a failed observation keeps its notice across a track change, without the old readings`() {
        val next = playing.copy(trackId = 2, entrySinceElapsedRealtimeMs = CapturedAtMs + 10).startedAt(CapturedAtMs + 10)
        val failed = ChainObservationState.Failed(session)
        val state = state(failed, next)
        assertEquals(ChainPageState.CHANGING, state)
        assertTrue(chainNeedsNotice(failed, state))
    }

    @Test
    fun `only states that need a retry put a notice on the page`() {
        ChainPageState.entries.forEach { state ->
            assertEquals(state.name, state == ChainPageState.OUT_OF_DATE, chainNeedsNotice(ChainObservationState.Content(session), state))
        }
        assertFalse("the first readings", chainNeedsNotice(ChainObservationState.Waiting, ChainPageState.SAMPLING))
        assertTrue(chainNeedsNotice(ChainObservationState.Failed(null), ChainPageState.SAMPLING))
    }

    private fun PlaybackSnapshot.startedAt(elapsedRealtimeMs: Long?) =
        copy(playbackStartedAtElapsedRealtimeMs = elapsedRealtimeMs, soundingSinceElapsedRealtimeMs = elapsedRealtimeMs)

    private fun TelemetrySnapshot.takenAt(elapsedRealtimeMs: Long) =
        copy(capturedAtElapsedRealtimeMs = elapsedRealtimeMs, playerCapturedAtElapsedRealtimeMs = elapsedRealtimeMs)

    private fun state(
        observation: ChainObservationState,
        playback: PlaybackSnapshot = playing,
        now: Long = CapturedAtMs + 100,
    ): ChainPageState =
        chainPageState(observation, playback, now, TelemetryRefreshInterval.ONE_SECOND, TelemetryPowerMode.STANDARD)
}
