package io.github.sumirenokai.vesqen.ui.screens

import io.github.sumirenokai.vesqen.R
import io.github.sumirenokai.vesqen.lyrics.LyricLine
import io.github.sumirenokai.vesqen.lyrics.Lyrics
import io.github.sumirenokai.vesqen.lyrics.LyricsAdjustmentResult
import io.github.sumirenokai.vesqen.lyrics.LyricsSource
import io.github.sumirenokai.vesqen.lyrics.TrackLyrics
import io.github.sumirenokai.vesqen.lyrics.UnreadableReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class LyricsTimingTest {
    @Test fun only_lyrics_with_times_can_be_adjusted() {
        val synced = TrackLyrics.Found(LyricsSource.Imported, Lyrics.Synced(listOf(LyricLine(1_000, "a"))))
        assertSame(synced, synced.withTimes())
        listOf(
            null,
            TrackLyrics.Found(LyricsSource.Imported, Lyrics.Plain(listOf("a"))),
            TrackLyrics.None(folderHint = false),
            TrackLyrics.Unreadable(UnreadableReason.Encoding),
        ).forEach { assertNull("$it", it.withTimes()) }
    }

    @Test fun every_adjustment_that_was_not_saved_says_so() {
        val said = LyricsAdjustmentResult.entries.associateWith(::lyricsTimingFailure)
        assertEquals(setOf(LyricsAdjustmentResult.APPLIED), said.filterValues { it == null }.keys)
        assertEquals(
            setOf(LyricsAdjustmentResult.LYRICS_CHANGED, LyricsAdjustmentResult.UNAVAILABLE),
            said.filterValues { it == R.string.lyrics_timing_changed }.keys,
        )
    }
}
