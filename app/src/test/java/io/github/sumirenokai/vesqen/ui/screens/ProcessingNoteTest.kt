package io.github.sumirenokai.vesqen.ui.screens

import io.github.sumirenokai.vesqen.R
import io.github.sumirenokai.vesqen.telemetry.TelemetryDataSource
import io.github.sumirenokai.vesqen.telemetry.TelemetryEvidence
import io.github.sumirenokai.vesqen.telemetry.TelemetryReading
import io.github.sumirenokai.vesqen.telemetry.TelemetrySourceId
import io.github.sumirenokai.vesqen.telemetry.TelemetryUnavailableReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** #493: "evidence differs by item" is a claim too, so flags that are all missing must not make it. */
class ProcessingNoteTest {
    private val source = TelemetryDataSource(TelemetrySourceId("media3.player"))
    private val measured = TelemetryEvidence.Measured(TelemetryReading.Flag(false), source, 1)
    private val estimated = TelemetryEvidence.Estimated(TelemetryReading.Flag(false), source, 1, "test.estimate")
    private val missing = TelemetryEvidence.Unavailable(TelemetryUnavailableReason.UNKNOWN, 1)

    @Test
    fun `flags that share a confidence leave it to the title`() {
        ChainPageState.entries.forEach { assertNull(note(listOf(measured, measured), it)) }
    }

    @Test
    fun `flags that differ, some of them missing or unread, say so beside a verdict`() {
        listOf(listOf(measured, estimated), listOf(measured, missing), listOf(measured, null)).forEach { flags ->
            assertEquals(R.string.chain_evidence_varies, note(flags, ChainPageState.CURRENT))
            assertEquals(R.string.chain_evidence_varies, note(flags, ChainPageState.OUT_OF_DATE))
            listOf(
                ChainPageState.LAST_PLAYBACK, ChainPageState.RESUMING, ChainPageState.STARTING, ChainPageState.INTERRUPTED,
                ChainPageState.CHANGING, ChainPageState.CHANGING_UNPLAYED,
            ).forEach {
                assertNull("nothing is judged while paused or waiting", note(flags, it))
            }
        }
    }

    @Test
    fun `flags that are all missing never differ and say unavailable only where the summary does not`() {
        listOf(listOf(missing, missing), listOf(null, null), listOf(missing, null)).forEach { flags ->
            assertNull("the verdict names the missing data", note(flags, ChainPageState.CURRENT))
            listOf(
                ChainPageState.SAMPLING, ChainPageState.RESUMING, ChainPageState.STARTING, ChainPageState.INTERRUPTED,
                ChainPageState.CHANGING, ChainPageState.CHANGING_UNPLAYED,
            ).forEach {
                assertNull("the summary waits for data", note(flags, it))
            }
            listOf(ChainPageState.OUT_OF_DATE, ChainPageState.LAST_PLAYBACK, ChainPageState.NOT_PLAYED).forEach {
                assertEquals(R.string.unavailable, note(flags, it))
            }
        }
    }

    private fun note(flags: List<TelemetryEvidence?>, state: ChainPageState) = processingNote(flags, sharedConfidenceLabel(flags), state)
}
