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

/** #493: a station's title may state a confidence only when it is true of every fact under it. */
class SharedConfidenceLabelTest {
    private val measured = measured("media3.analytics")
    private val estimated = TelemetryEvidence.Estimated(Reading, source("library.metadata"), 1, "library.cached_metadata")
    private val missing = TelemetryEvidence.Unavailable(TelemetryUnavailableReason.UNKNOWN, 1)

    @Test
    fun `facts of one confidence share its label, whatever their sources`() {
        assertEquals(R.string.chain_confidence_measured, sharedConfidenceLabel(listOf(measured, measured("media3.player"))))
        assertEquals(R.string.chain_confidence_estimated, sharedConfidenceLabel(listOf(estimated)))
    }

    @Test
    fun `different, missing and unread facts share none`() {
        assertNull(sharedConfidenceLabel(listOf(measured, estimated)))
        assertNull(sharedConfidenceLabel(listOf(measured, missing)))
        assertNull(sharedConfidenceLabel(listOf(measured, null)))
        assertNull(sharedConfidenceLabel(listOf(missing, missing)))
        assertNull(sharedConfidenceLabel(listOf(null, null)))
        assertNull(sharedConfidenceLabel(emptyList()))
    }

    @Test
    fun `a signed record is not an ordinary measurement`() {
        assertNull(sharedConfidenceLabel(listOf(measured, measured("vesqen.external_output_verification"))))
    }

    private fun measured(sourceId: String) = TelemetryEvidence.Measured(Reading, source(sourceId), 1)

    private fun source(id: String) = TelemetryDataSource(TelemetrySourceId(id))

    private companion object {
        val Reading = TelemetryReading.Text("x")
    }
}
