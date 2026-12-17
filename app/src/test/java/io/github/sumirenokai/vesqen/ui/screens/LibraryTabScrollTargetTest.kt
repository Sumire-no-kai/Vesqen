package io.github.sumirenokai.vesqen.ui.screens

import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * #416 L-7: the Library's tab row in pixels at density 1. Its content is 24 + six tabs 20 apart + 24
 * wide: Songs 24..74, Albums 94..150, Artists 170..226, Folders 246..306, Genres 326..380 and
 * Playlists 400..464, so 488 in all; a 360 px window scrolls up to 128.
 */
class LibraryTabScrollTargetTest {
    private val margin = 24
    private val viewport = 360
    private val max = 128

    private fun target(start: Int, end: Int, current: Int) =
        libraryTabScrollTarget(start, end, margin, current, viewport, max)

    @Test
    fun theLastTabScrollsToTheEndWithItsMargin() {
        assertEquals(max, target(400, 464, current = 0))
    }

    @Test
    fun theFirstTabScrollsBackToTheStartWithItsMargin() {
        // Bringing only the tab into view stopped at 24, with "Songs" on the window's edge.
        assertEquals(0, target(24, 74, current = max))
        assertEquals(0, target(24, 74, current = 24))
    }

    @Test
    fun aTabAlreadyInViewWithItsMarginKeepsTheRowStill() {
        assertEquals(40, target(170, 226, current = 40))
    }

    @Test
    fun aTabCutAtTheEndMovesJustEnoughToShowItsMargin() {
        // Genres ends at 380; with its margin that is 404, 44 past the window at 0.
        assertEquals(44, target(326, 380, current = 0))
    }

    @Test
    fun aTabCutAtTheStartMovesJustEnoughToShowItsMargin() {
        assertEquals(70, target(94, 150, current = 100))
    }

    @Test
    fun aTabWiderThanTheWindowShowsItsStart() {
        assertEquals(76, libraryTabScrollTarget(100, 700, margin, current = 0, viewport = 300, max = 500))
    }

    @Test
    fun aRowThatFitsNeverScrolls() {
        assertEquals(0, libraryTabScrollTarget(400, 464, margin, current = 0, viewport = 600, max = 0))
    }

    // The row is 488 px wide with its margins. Placement reports each tab's left edge, so in a
    // right-to-left layout Songs, the first tab, sits at 414 and Playlists, the last, at 24.
    private val rowWidth = 488

    @Test
    fun aTabStartsAtItsPlacementInALeftToRightLayout() {
        assertEquals(24, libraryTabStart(x = 24, width = 50, rowWidth, LayoutDirection.Ltr))
        assertEquals(400, libraryTabStart(x = 400, width = 64, rowWidth, LayoutDirection.Ltr))
    }

    @Test
    fun aTabStartsFromTheRightEdgeInARightToLeftLayout() {
        // The scroll counts from the start edge; taking the left edge as the start put Songs at 414.
        assertEquals(24, libraryTabStart(x = 414, width = 50, rowWidth, LayoutDirection.Rtl))
        assertEquals(400, libraryTabStart(x = 24, width = 64, rowWidth, LayoutDirection.Rtl))
    }

    @Test
    fun theChosenTabScrollsTheSameWayInARightToLeftLayout() {
        fun rtlTarget(x: Int, width: Int, current: Int): Int {
            val start = libraryTabStart(x, width, rowWidth, LayoutDirection.Rtl)
            return target(start, start + width, current)
        }
        // Songs, selected when the Library opens, keeps the row at its start instead of sending it
        // to the end; Playlists then takes the row to the end, and Songs brings it back.
        assertEquals(0, rtlTarget(x = 414, width = 50, current = 0))
        assertEquals(max, rtlTarget(x = 24, width = 64, current = 0))
        assertEquals(0, rtlTarget(x = 414, width = 50, current = max))
    }

    // #498: the six Simplified Chinese labels at 100% text, 240 px together.
    private val chineseLabels = listOf(30, 30, 45, 45, 30, 60)
    private val englishLabels = listOf(43, 52, 47, 53, 50, 58)

    private fun row(labels: List<Int>, window: Int) =
        libraryTabRow(labels, window, margin, endMargin = 16, target = 48, gaps = 12..20)

    @Test
    fun labelsThatMissTheWindowByALittleMoveCloserUntilAllShow() {
        // At the usual gap the row was 28 past a 360 window, which cut Playlists.
        assertEquals(LibraryTabRow(listOf(48, 48, 59, 59, 48, 74), start = 15, contentWidth = 360), row(chineseLabels, window = 360))
        assertEquals(listOf(48, 48, 57, 57, 48, 72), row(chineseLabels, window = 355).widths)
    }

    @Test
    fun aWiderWindowKeepsTheUsualGap() {
        assertEquals(listOf(50, 50, 65, 65, 50, 80), row(chineseLabels, window = 380).widths)
        assertEquals(row(chineseLabels, window = 380), row(chineseLabels, window = 800))
    }

    @Test
    fun labelsThatCannotFitKeepTheUsualGapAndBothMarginsAndScroll() {
        assertEquals(LibraryTabRow(listOf(50, 50, 65, 65, 50, 80), start = 14, contentWidth = 388), row(chineseLabels, window = 354))
        assertEquals(LibraryTabRow(listOf(63, 72, 67, 73, 70, 78), start = 14, contentWidth = 451), row(englishLabels, window = 360))
    }

    @Test
    fun aRowThatWouldEndBetweenTwoLabelsMovesThemCloserSoTheNextOneShows() {
        // The same labels at 130% text: at the usual gap Genres ended 22 before a 360 window's edge and
        // only the last 2 of it, faded out, were Playlists.
        val largeText = listOf(39, 39, 59, 59, 39, 78)
        assertEquals(LibraryTabRow(listOf(54, 54, 74, 74, 54, 93), start = 17, contentWidth = 437), row(largeText, window = 360))
        // Genres is cut in the fade at 340 already, so nothing needs to move.
        assertEquals(59, row(largeText, window = 340).widths.first())
    }

    @Test
    fun everyTabIsAtLeast48WideAndTheFirstLabelKeepsItsMargin() {
        val short = listOf(24, 18, 30, 45, 12, 60)
        for (labels in listOf(chineseLabels, englishLabels, short)) for (window in 200..500) {
            val row = row(labels, window)
            assertTrue("$labels at $window: ${row.widths}", row.widths.all { it >= 48 })
            assertEquals("The first label of $labels at $window", margin, row.start + (row.widths.first() - labels.first()) / 2)
        }
    }
}
