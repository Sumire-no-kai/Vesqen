package io.github.sumirenokai.vesqen.telemetry

import io.github.sumirenokai.vesqen.library.AudioTrack
import io.github.sumirenokai.vesqen.playback.playbackMediaFingerprint
import io.github.sumirenokai.vesqen.playback.toPlaybackMediaItem
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** #249: Chain and the device report name a DSD file's container, as they do for PCM files. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DsdTelemetryContainerTest {
    @Test
    fun `DSF and DSDIFF files carry their container into the telemetry facts`() {
        mapOf("Track.dsf" to "dsf", "Track.DFF" to "dsdiff", "Track.flac" to "flac").forEach { (fileName, container) ->
            assertEquals(fileName, container, TelemetryMediaItemExtras.read(TelemetryMediaItemExtras.from(track(fileName))).container)
        }
    }

    @Test
    fun `queue reconciliation compares the same facts a media item actually carries`() {
        val original = track("Track.AIF").copy(
            mimeType = "audio/aiff", codec = "PCM", sampleRateHz = 96_000,
            bitDepth = 24, channelCount = 2, bitrate = 4_608_000, fileSizeBytes = 4_294_967_297L,
        )
        val expected = TelemetrySourceFacts("aiff", "audio/aiff", "PCM", 96_000, 24, 2, 4_608_000, 4_294_967_297L)
        val unknown = original.copy(
            fileName = "Track", mimeType = " ", codec = "", sampleRateHz = -1,
            bitDepth = 0, channelCount = -1, bitrate = 0, fileSizeBytes = -1L,
        )
        for ((source, facts) in listOf(original to expected, unknown to TelemetrySourceFacts())) {
            val emitted = source.toPlaybackMediaItem().mediaMetadata.extras
            assertEquals(facts, TelemetryMediaItemExtras.read(emitted))
            assertEquals(facts, source.playbackMediaFingerprint().sourceFacts)
        }
    }

    private fun track(fileName: String) = AudioTrack(
        id = 1,
        contentUri = "content://media/1",
        title = "Title",
        artist = "Artist",
        album = "Album",
        durationMs = 1_000,
        fileName = fileName,
    )
}
