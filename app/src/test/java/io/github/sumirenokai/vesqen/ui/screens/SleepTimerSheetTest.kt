package io.github.sumirenokai.vesqen.ui.screens

import io.github.sumirenokai.vesqen.playback.PlaybackSnapshot
import io.github.sumirenokai.vesqen.playback.SleepTimerMode
import io.github.sumirenokai.vesqen.playback.SleepTimerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepTimerSheetTest {
    @Test fun a_started_minute_counts_as_a_whole_one() {
        assertEquals(30, sleepTimerMinutes(30 * 60_000L))
        assertEquals(30, sleepTimerMinutes(29 * 60_000L + 1))
        assertEquals(29, sleepTimerMinutes(29 * 60_000L))
        assertEquals(1, sleepTimerMinutes(1))
        assertEquals(1, sleepTimerMinutes(0))
    }

    @Test fun a_custom_time_is_a_whole_number_in_range() {
        assertEquals(1, customSleepTimerMinutes("1"))
        assertEquals(720, customSleepTimerMinutes("720"))
        listOf("", "0", "721", "-5", "1.5").forEach { assertNull(it, customSleepTimerMinutes(it)) }
    }

    private val watch = AfterTrackTimerWatch()

    @Test fun another_track_ends_the_timer_whichever_report_comes_first() {
        listOf(
            listOf(snapshot("a", afterTrack(1)), snapshot("a", off(2)), snapshot("b", off(2))),
            listOf(snapshot("a", afterTrack(1)), snapshot("b", afterTrack(1)), snapshot("b", off(2))),
        ).forEach { reports ->
            val watch = AfterTrackTimerWatch()
            assertEquals(listOf(false, false, true), reports.map(watch::endedByTrackChange))
            assertFalse("said once", watch.endedByTrackChange(snapshot("c", off(2))))
        }
    }

    @Test fun a_timer_that_paused_the_music_needs_no_word_later() {
        watch.endedByTrackChange(snapshot("a", afterTrack(1)))
        assertFalse(watch.endedByTrackChange(snapshot("a", off(2))))
        assertFalse(watch.endedByTrackChange(snapshot("a", off(2), playing = false)))
        assertFalse(watch.endedByTrackChange(snapshot("b", off(2))))
    }

    @Test fun a_timer_the_listener_turned_off_is_forgotten() {
        watch.endedByTrackChange(snapshot("a", afterTrack(1)))
        watch.forget()
        assertFalse(watch.endedByTrackChange(snapshot("a", afterTrack(1))))
        assertFalse(watch.endedByTrackChange(snapshot("b", off(2))))
    }

    @Test fun a_new_timer_is_watched_from_its_own_track() {
        watch.endedByTrackChange(snapshot("a", afterTrack(1)))
        assertFalse(watch.endedByTrackChange(snapshot("b", afterTrack(2))))
        assertFalse(watch.endedByTrackChange(snapshot("b", off(3))))
        assertTrue(watch.endedByTrackChange(snapshot("c", off(3))))
    }

    @Test fun a_countdown_replaces_it_without_a_word() {
        watch.endedByTrackChange(snapshot("a", afterTrack(1)))
        assertFalse(watch.endedByTrackChange(snapshot("a", SleepTimerState(SleepTimerMode.COUNTDOWN, 60_000, revision = 2))))
        assertFalse(watch.endedByTrackChange(snapshot("b", off(3))))
    }

    private fun afterTrack(revision: Long) =
        SleepTimerState(SleepTimerMode.END_OF_TRACK, waitingForTrackEnd = true, revision = revision)

    private fun off(revision: Long) = SleepTimerState(revision = revision)

    private fun snapshot(entry: String, timer: SleepTimerState, playing: Boolean = true) =
        PlaybackSnapshot(isPlaying = playing, trackId = 1, queueEntryId = entry, sleepTimer = timer)
}
