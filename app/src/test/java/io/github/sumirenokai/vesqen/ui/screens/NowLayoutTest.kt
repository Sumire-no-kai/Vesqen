package io.github.sumirenokai.vesqen.ui.screens

import androidx.compose.ui.unit.dp
import io.github.sumirenokai.vesqen.library.AudioTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NowLayoutTest {
    @Test
    fun tallPhoneShowsACoverAsWideAsTheContentAndTheShrunkCoverWithNotes() {
        // A 360 dp phone with 24 dp side margins has 312 dp of content width.
        val layout = nowPortraitLayout(700.dp, 312.dp, 1f)
        assertFalse(layout.compact)
        assertEquals(312.dp, layout.artwork)
        assertTrue(layout.notesArtwork in 96.dp..164.dp)
    }

    @Test
    fun theUsbVolumeBarTakesItsHeightFromTheCover() {
        // A short phone, where height limits the cover: one more 48 dp row under the transport.
        val without = nowPortraitLayout(640.dp, 312.dp, 1f)
        val with = nowPortraitLayout(640.dp, 312.dp, 1f, volumeBar = true)
        assertEquals(without.artwork - 48.dp, with.artwork)
        // With room to spare the cover keeps its size.
        assertEquals(312.dp, nowPortraitLayout(800.dp, 312.dp, 1f, volumeBar = true).artwork)
    }

    @Test
    fun coverNeverExceedsTheSpecifiedSizes() {
        val layout = nowPortraitLayout(2_000.dp, 600.dp, 1f)
        assertEquals(360.dp, layout.artwork)
        assertEquals(164.dp, layout.notesArtwork)
    }

    @Test
    fun coverFollowsWhicheverOfHeightAndWidthIsTighter() {
        // A short phone: the height budget limits the cover below the content width.
        val short = nowPortraitLayout(560.dp, 312.dp, 1f)
        assertTrue(short.artwork < 312.dp)
        // A narrow phone: the content width limits the cover below the height budget.
        assertEquals(272.dp, nowPortraitLayout(900.dp, 272.dp, 1f).artwork)
    }

    @Test
    fun shortWindowsAndHugeTextDropTheCoverInsteadOfOverflowing() {
        val tiny = nowPortraitLayout(300.dp, 272.dp, 2f)
        assertTrue(tiny.compact)
        assertEquals(0.dp, tiny.artwork)
        assertEquals(0.dp, tiny.notesArtwork)
        // Large text still keeps a real cover when the compact layout leaves room for one.
        val largeText = nowPortraitLayout(480.dp, 272.dp, 2f)
        assertTrue(largeText.compact)
        assertTrue(largeText.artwork >= 64.dp)
    }

    @Test
    fun theNotesHeaderTakesItsPaddingFromTheCoverButNeverTheCoverOrTheRoomyPage() {
        // At default text the header's 56 dp hold 6 dp of the padding on each side; the cover gives the rest.
        val default = nowPortraitLayout(616.dp, 312.dp, 1f)
        assertEquals(8.dp, default.notesPadding)
        assertEquals(244.dp, default.artwork)
        // At 200 % text the roomy page starts at 546 dp with a 64 dp cover. The header already has 7 dp to
        // spare there, and what is above the smallest cover adds to it.
        for (height in 546..551) {
            val layout = nowPortraitLayout(height.dp, 312.dp, 2f)
            assertFalse("$height is roomy", layout.compact)
            assertTrue("$height keeps a cover of ${layout.artwork}", layout.artwork >= 64.dp)
            assertTrue("$height pads the header by ${layout.notesPadding}", layout.notesPadding >= 3.5.dp)
        }
        assertTrue(nowPortraitLayout(545.dp, 312.dp, 2f).compact)
        assertEquals(8.dp, nowPortraitLayout(545.dp, 312.dp, 2f).notesPadding)
        // What the compact page's other rows took on the phones measured, without the header: at 150 % the
        // earlier budget left the header 7 dp short. Since then the title's line has grown by 3 sp and the
        // room over the transport has shrunk by 4 dp; NowPageRoomUiTest measures the page as it is.
        for ((fontScale, measured) in listOf(1.3f to 243.6f, 1.5f to 253.3f, 2f to 237.5f)) {
            val rows = measured + 3f * fontScale - 4f
            val layout = nowPortraitLayout(420.dp, 312.dp, fontScale)
            val header = 420f - layout.artwork.value - rows
            assertTrue("At $fontScale the header gets $header", header >= 3f + 41f * fontScale + 2 * layout.notesPadding.value)
        }
        // Where not even the rows fit, the padding would cut the last one.
        assertEquals(0.dp, nowPortraitLayout(300.dp, 272.dp, 2f).notesPadding)
    }

    @Test
    fun aTallerPageNeverLosesTheCover() {
        for (fontScale in listOf(1f, 1.15f, 1.3f, 1.5f, 1.8f, 2f)) {
            val covered = (300..900).filter { nowPortraitLayout(it.dp, 312.dp, fontScale).artwork >= 64.dp }
            assertEquals("At $fontScale", (covered.first()..900).toList(), covered)
        }
    }

    @Test
    fun formatSummaryUsesCatalogMetadataOnly() {
        val flac = track(codec = "FLAC", bitDepth = 24, sampleRateHz = 96_000)
        assertEquals("FLAC 24/96", nowFormatSummary(flac))
        assertEquals("ALAC 16/44.1", nowFormatSummary(track(codec = "ALAC", bitDepth = 16, sampleRateHz = 44_100)))
        assertEquals("MP3 44.1 kHz", nowFormatSummary(track(codec = "MP3", sampleRateHz = 44_100)))
        assertEquals("Opus", nowFormatSummary(track(codec = "Opus")))
        assertEquals("DSD64", nowFormatSummary(track(codec = "DSD", bitDepth = 1, sampleRateHz = 2_822_400)))
        assertEquals("DSD128", nowFormatSummary(track(codec = "DSD", bitDepth = 1, sampleRateHz = 6_144_000)))
        assertEquals("DSD", nowFormatSummary(track(codec = "DSD", bitDepth = 1)))
        assertNull(nowFormatSummary(track(codec = "")))
        assertNull(nowFormatSummary(null))
    }

    /** #501, at density 1: a 276 dp line beside the chevron, as on a 360 dp phone. */
    @Test
    fun theNotesHeaderUsesOneLineWhileItFitsAndNeverCutsTheDeclaration() {
        fun form(name: Int, summary: Int, declaration: Int) =
            notesHeaderForm(availablePx = 276, namePx = name, summaryPx = summary, declarationPx = declaration, gapPx = 12)
        assertEquals(NotesHeaderForm.ONE_LINE, form(name = 68, summary = 196, declaration = 110))
        assertEquals(NotesHeaderForm.SUMMARY_BELOW, form(name = 68, summary = 197, declaration = 110))
        assertEquals(NotesHeaderForm.SUMMARY_BELOW, form(name = 68, summary = 276, declaration = 110))
        // The format gives way before the declaration is cut, and then the name does.
        assertEquals(NotesHeaderForm.DECLARATION_BELOW, form(name = 68, summary = 277, declaration = 276))
        assertEquals(NotesHeaderForm.DECLARATION_ALONE, form(name = 68, summary = 357, declaration = 277))
    }

    private fun track(codec: String, bitDepth: Int? = null, sampleRateHz: Int? = null) = AudioTrack(
        id = 1,
        contentUri = "content://media/1",
        title = "Title",
        artist = "Artist",
        album = "Album",
        durationMs = 1_000,
        codec = codec,
        bitDepth = bitDepth,
        sampleRateHz = sampleRateHz,
    )
}
