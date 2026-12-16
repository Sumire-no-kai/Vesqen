package io.github.sumirenokai.vesqen.ui.screens

import io.github.sumirenokai.vesqen.library.isSupportedDsdRate
import io.github.sumirenokai.vesqen.playback.DsdOutputRateMode
import io.github.sumirenokai.vesqen.playback.dsdOutputRate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** #496: the DSD table on Audio output states what the conversion rule does, for every rate that plays. */
class DsdRateTableTest {
    @Test
    fun `every playable rate has one line with the rule's results`() {
        for (mode in DsdOutputRateMode.entries) {
            val rows = dsdRateRows(mode)
            for (multiple in PLAYABLE) {
                assertTrue("DSD$multiple plays", isSupportedDsdRate(multiple * 44_100) && isSupportedDsdRate(multiple * 48_000))
                val row = rows.single { multiple in it.first..it.last }
                assertEquals("$mode DSD$multiple, 44.1 kHz family", dsdOutputRate(multiple * 44_100, mode), row.family44Hz)
                assertEquals("$mode DSD$multiple, 48 kHz family", dsdOutputRate(multiple * 48_000, mode), row.family48Hz)
            }
        }
    }

    @Test
    fun `the table ends where playback does`() {
        assertFalse(isSupportedDsdRate(PLAYABLE.first() / 2 * 44_100))
        assertFalse(isSupportedDsdRate(PLAYABLE.last() * 2 * 44_100))
        for (mode in DsdOutputRateMode.entries) {
            assertEquals(PLAYABLE.first(), dsdRateRows(mode).first().first)
            assertEquals(PLAYABLE.last(), dsdRateRows(mode).last().last)
        }
    }

    /** The lines the owner approved; a change to the conversion rule shows up here as a copy change. */
    @Test
    fun `the lines as shown`() {
        assertEquals(listOf(DsdRateRow(64, 512, 88_200, 96_000)), dsdRateRows(DsdOutputRateMode.UNIFORM))
        assertEquals(
            listOf(DsdRateRow(64, 64, 88_200, 96_000), DsdRateRow(128, 512, 176_400, 192_000)),
            dsdRateRows(DsdOutputRateMode.MULTIPLE),
        )
        assertEquals(listOf("DSD64", "DSD128–512"), dsdRateRows(DsdOutputRateMode.MULTIPLE).map(DsdRateRow::label))
    }

    private companion object {
        val PLAYABLE = listOf(64, 128, 256, 512)
    }
}
