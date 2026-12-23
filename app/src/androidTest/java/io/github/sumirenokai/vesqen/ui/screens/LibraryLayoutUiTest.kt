package io.github.sumirenokai.vesqen.ui.screens

import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.Locales
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.sumirenokai.vesqen.R
import io.github.sumirenokai.vesqen.library.AudioTrack
import io.github.sumirenokai.vesqen.library.LibraryBrowseMode
import io.github.sumirenokai.vesqen.library.LibraryPlaylist
import io.github.sumirenokai.vesqen.playback.PlaybackSnapshot
import io.github.sumirenokai.vesqen.ui.LibraryUiState
import io.github.sumirenokai.vesqen.ui.MusicAccess
import io.github.sumirenokai.vesqen.ui.theme.VesqenMotionPolicy
import io.github.sumirenokai.vesqen.ui.theme.VesqenTheme
import java.util.Locale
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** How much of the Library's height its rows above the list take: search, album page and Favorites. */
class LibraryLayoutUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val tracks = mutableStateOf(emptyList<AudioTrack>())
    private val loading = mutableStateOf(false)
    private val projections = LibraryProjections()
    private var musicAccess = MusicAccess.GRANTED
    private var notificationsAllowed = true
    private var queued = emptyList<Long>()
    private var playlists = emptyList<LibraryPlaylist>()
    private var playback = PlaybackSnapshot()
    private var pageDensity = 1f

    private fun show(
        width: Dp = 360.dp,
        height: Dp = 720.dp,
        fontScale: Float = 1f,
        language: String? = null,
        direction: LayoutDirection = LayoutDirection.Ltr,
    ) {
        compose.setContent {
            if (language == null) Content(width, height, fontScale, direction) else {
                DeviceConfigurationOverride(DeviceConfigurationOverride.Locales(LocaleList(language))) {
                    Content(width, height, fontScale, direction)
                }
            }
        }
        settle()
    }

    @Composable
    private fun Content(width: Dp, height: Dp, fontScale: Float, direction: LayoutDirection) {
        val window = LocalWindowInfo.current.containerSize
        val density = minOf(LocalDensity.current.density, window.width / width.value, window.height / height.value)
        SideEffect { pageDensity = density }
        val page = object : WindowInfo {
            override val isWindowFocused = true
            override val containerSize = IntSize((width.value * density).roundToInt(), (height.value * density).roundToInt())
        }
        CompositionLocalProvider(
            LocalDensity provides Density(density, fontScale),
            LocalLayoutDirection provides direction,
            LocalWindowInfo provides page,
        ) {
            VesqenTheme {
                Box(Modifier.width(width).height(height).testTag("page")) {
                    LibraryScreen(
                        state = LibraryUiState(
                            musicAccess = musicAccess, notificationsAllowed = notificationsAllowed, isLoading = loading.value, tracks = tracks.value,
                            playlists = playlists,
                        ),
                        playback = playback,
                        onRequestMusicAccess = {}, onOpenAppSettings = {}, onOpenNotificationSettings = {},
                        onRescan = {}, onTrackSelected = {},
                        onPlayQueue = { queue, _ -> queued = queue.map(AudioTrack::id) },
                        motionPolicy = VesqenMotionPolicy(reduceMotion = true),
                        projections = projections,
                    )
                }
            }
        }
    }

    private fun settle() {
        compose.waitUntil(5_000) {
            projections.title != null && projections.shown?.input?.title === projections.title && libraryProjectionSettled.get()
        }
        compose.waitForIdle()
    }

    private fun node(tag: String) = compose.onNodeWithTag(tag)
    private fun missing(tag: String) = compose.onAllNodesWithTag(tag).assertCountEquals(0)
    private fun bounds(tag: String) = node(tag).getUnclippedBoundsInRoot()

    /** What rounding to whole pixels may add, in the dp of a page that is drawn smaller to fit the device. */
    private val onePixel get() = 1.1f / pageDensity

    /** Until the list of [mode] is the one on screen; [settle] alone may still see the list before it. */
    private fun choose(mode: LibraryBrowseMode) {
        node("vesqen.library.mode.${mode.name.lowercase(Locale.ROOT)}").performClick()
        compose.waitUntil(5_000) {
            compose.waitForIdle()
            projections.shown?.input?.browseMode == mode
        }
        compose.waitForIdle()
    }

    private fun string(id: Int) = compose.activity.getString(id)
    private fun back() = compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }

    private fun search(text: String) {
        compose.onNode(hasSetTextAction()).performTextReplacement(text)
        compose.waitUntil(5_000) { projections.shown?.input?.query == text }
        compose.waitForIdle()
    }

    private fun track(id: Long, title: String, album: String = "", artist: String = "", favorite: Boolean = false) = AudioTrack(
        id = id, contentUri = "content://fixture/$id", title = title, artist = artist, album = album, albumArtist = artist,
        durationMs = 200_000, trackNumber = id.toInt() % 100, isFavorite = favorite, favoritePosition = id.takeIf { favorite },
    )

    private fun manyTracks() = (0L..149L).map { track(it, "Track ${it.toString().padStart(3, '0')}") }

    /** #497: the field came as a third row, so an open search showed one song row less. */
    @Test fun anOpenSearchTakesTheTitleRowAndNoHeightFromTheList() {
        tracks.value = manyTracks()
        show()
        val firstRow = bounds("vesqen.library.track.0").top

        node("vesqen.library.search-toggle").performClick()
        compose.waitForIdle()
        assertEquals(firstRow.value, bounds("vesqen.library.track.0").top.value, .5f)
        missing("vesqen.library.title.root")
        missing("vesqen.library.search-toggle")
        node("vesqen.library.sort").assertIsDisplayed()
        node("vesqen.library.mode.songs").assertIsSelected()
        compose.onNode(hasSetTextAction()).assertIsFocused()
        compose.onNodeWithContentDescription(string(R.string.close_search)).assertIsDisplayed()
    }

    @Test fun clearingTheTextKeepsTheSearchOpenAndFocused() {
        tracks.value = manyTracks()
        show()
        node("vesqen.library.search-toggle").performClick()
        search("Track 14")
        compose.onNodeWithContentDescription(string(R.string.clear_search)).performClick()
        compose.waitUntil(5_000) { projections.shown?.input?.query == "" }

        compose.onNode(hasSetTextAction()).assertIsFocused()
        node("vesqen.library.track.0").assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.clear_search)).assertDoesNotExist()
    }

    /** #497: the results moved the list the search was opened from, so closing it lost the place. */
    @Test fun closingASearchReturnsToThePlaceBeforeItAndTheNextOneStartsAtTheTop() {
        tracks.value = manyTracks()
        show()
        node("vesqen.library.tracks").performScrollToIndex(80)
        val place = bounds("vesqen.library.track.80").top

        node("vesqen.library.search-toggle").performClick()
        search("Track 1")
        node("vesqen.library.tracks").performScrollToIndex(30)
        node("vesqen.library.search.close").performClick()
        compose.waitUntil(5_000) { projections.shown?.input?.query == "" }
        node("vesqen.library.title.root").assertIsDisplayed()
        assertEquals(place.value, bounds("vesqen.library.track.80").top.value, .5f)

        node("vesqen.library.search-toggle").performClick()
        search("Track 1")
        node("vesqen.library.track.100").assertIsDisplayed()
        back()
        compose.waitUntil(5_000) { projections.shown?.input?.query == "" }
        assertEquals(place.value, bounds("vesqen.library.track.80").top.value, .5f)
    }

    @Test fun aSearchInFavoritesSaysSoAndClosesBackToFavorites() {
        tracks.value = listOf(track(1, "Alder", favorite = true), track(2, "Bell", favorite = true), track(3, "Beta"))
        show()
        node("vesqen.library.favorites").performClick()
        node("vesqen.library.search-toggle").performClick()
        compose.onNode(hasSetTextAction()).assertContentDescriptionEquals(string(R.string.search_favorites))
        search("Be")
        node("vesqen.library.track.2").assertIsDisplayed()
        missing("vesqen.library.track.3")

        node("vesqen.library.search.close").performClick()
        node("vesqen.library.title.favorites").assertIsDisplayed()
    }

    private val album = (1L..30L).map {
        track(it, "Side $it", "Songs for a House Beside the Slow Northern River", "Wren Aldous and the Harbour Ensemble")
    }
    private val otherAlbums = (1L..40L).map { track(100 + it, "Other $it", "Album ${it.toString().padStart(2, '0')}", "Others") }

    private fun openAlbum() {
        choose(LibraryBrowseMode.ALBUMS)
        val key = projections.shown!!.collections.single { it.title == album.first().album }.key
        compose.onNode(hasScrollToNodeAction() and !hasTestTag("vesqen.library.shelf"))
            .performScrollToNode(hasTestTag("vesqen.library.collection.$key"))
        node("vesqen.library.collection.$key").performClick()
        compose.waitForIdle()
    }

    /** #489: the first track began at about 464 dp, under the title, the tabs, a back row and the cover. */
    @Test fun anAlbumPageStartsWithItsBackRowAndCompactHead() {
        tracks.value = album + otherAlbums
        show()
        openAlbum()

        missing("vesqen.library.title.root")
        missing("vesqen.library.mode.songs")
        val first = bounds("vesqen.library.track.1").top
        assertTrue("The first track begins at $first", first < 280.dp)
        val title = bounds("vesqen.library.album.title")
        val play = bounds("vesqen.library.album.play")
        assertTrue("The title ($title) and the play button ($play) overlap", title.bottom <= play.top || title.right <= play.left)

        node("vesqen.library.album.play").performClick()
        compose.runOnIdle { assertEquals(album.map(AudioTrack::id), queued) }
        node("vesqen.library.album.back").performClick()
        node("vesqen.library.title.root").assertIsDisplayed()
        node("vesqen.library.mode.albums").assertIsSelected()
        // The list is where it was: the album sorts last, far from the top.
        compose.onNodeWithText(album.first().album).assertIsDisplayed()
    }

    @Test fun anAlbumPageStaysUsableInANarrowWindowAtTwiceTheText() {
        tracks.value = album + otherAlbums
        show(width = 320.dp, height = 568.dp, fontScale = 2f)
        openAlbum()

        node("vesqen.library.album").performScrollToNode(hasTestTag("vesqen.library.album.play"))
        val title = bounds("vesqen.library.album.title")
        val play = bounds("vesqen.library.album.play")
        assertTrue("The title ($title) and the play button ($play) overlap", title.bottom <= play.top)
        assertTrue("The title keeps a line of words, not a column: $title", title.right - title.left >= 200.dp)
        assertTrue("The play button is under 48 dp", play.bottom - play.top >= 47.5.dp && play.right - play.left >= 47.5.dp)
        node("vesqen.library.album").performScrollToNode(hasTestTag("vesqen.library.track.30"))
        node("vesqen.library.track.30").assertIsDisplayed()
        node("vesqen.library.album.back").assertIsDisplayed()
    }

    /** The results' album holds only the matches, so the search stays in view above it. */
    @Test fun anAlbumOpenedFromASearchKeepsTheSearchAndItsOwnBackRow() {
        tracks.value = album + otherAlbums
        show()
        node("vesqen.library.search-toggle").performClick()
        search("Side 2")
        openAlbum()

        compose.onNode(hasSetTextAction()).assertIsDisplayed()
        missing("vesqen.library.track.1")
        node("vesqen.library.track.2").assertIsDisplayed()
        node("vesqen.library.album.back").performClick()
        missing("vesqen.library.album")
        compose.onNode(hasSetTextAction()).assertIsDisplayed()
    }

    /** #500: the count and Edit order each took a row. */
    @Test fun favoritesPutTheCountAndEditOrderOnOneRow() {
        tracks.value = listOf(track(1, "Alder", favorite = true), track(2, "Bell", favorite = true), track(3, "Beta"))
        show()
        node("vesqen.library.favorites").performClick()
        compose.waitForIdle()
        val count = bounds("vesqen.library.song-count")
        val edit = bounds("vesqen.library.edit-order")
        assertTrue("The count ($count) sits beside Edit order ($edit)", count.right <= edit.left && count.top >= edit.top && count.bottom <= edit.bottom)
        assertEquals(24f, count.left.value, .5f)

        // One song has no order, and an empty list says so itself.
        compose.runOnIdle { tracks.value = listOf(track(1, "Alder", favorite = true), track(3, "Beta")) }
        settle()
        node("vesqen.library.song-count").assertIsDisplayed()
        missing("vesqen.library.edit-order")
        compose.runOnIdle { tracks.value = listOf(track(3, "Beta")) }
        settle()
        missing("vesqen.library.song-count")
        compose.onNodeWithText(string(R.string.library_favorites_empty)).assertIsDisplayed()
    }

    @Test fun favoritesKeepTheCountAndEditOrderApartInANarrowWindowAtTwiceTheText() {
        tracks.value = (1L..1200L).map { track(it, "Track $it", favorite = true) }
        show(width = 320.dp, height = 568.dp, fontScale = 2f)
        node("vesqen.library.favorites").performClick()
        compose.waitForIdle()
        val count = bounds("vesqen.library.song-count")
        val edit = bounds("vesqen.library.edit-order")
        assertTrue("The count ($count) and Edit order ($edit) overlap", count.right <= edit.left || count.bottom <= edit.top)
        assertTrue("Edit order is under 48 dp", edit.bottom - edit.top >= 47.5.dp)
        assertEquals("Edit order's label ends on the page margin", 320f - 12f, edit.right.value, .5f)
    }

    /** The row that held Edit order went, a taller one came in above the tabs, and the list moved under the finger. */
    @Test fun editingTheOrderOfFavoritesKeepsTheListInPlace() {
        tracks.value = (1L..3L).map { track(it, "Track $it", favorite = true) }
        show()
        node("vesqen.library.favorites").performClick()
        assertEditingKeepsTheListInPlace()
    }

    /** The Japanese hint and its two buttons need more than a 320 dp window has on one line. */
    @Test fun aHintTooLongForTheRowWrapsBesideItsButtonsAndMovesNothing() {
        tracks.value = (1L..3L).map { track(it, "Track $it", favorite = true) }
        show(width = 320.dp, language = "ja")
        node("vesqen.library.favorites").performClick()
        assertEditingKeepsTheListInPlace(width = 320f)
    }

    @Test fun editingTheOrderOfAPlaylistKeepsTheListInPlace() {
        tracks.value = (1L..3L).map { track(it, "Track $it") }
        playlists = listOf(LibraryPlaylist(7, "Night", listOf(1, 2, 3), createdAtMs = 0, updatedAtMs = 0))
        show()
        choose(LibraryBrowseMode.PLAYLISTS)
        compose.onNodeWithText("Night").performClick()
        val tab = bounds("vesqen.library.mode.playlists")
        assertEditingKeepsTheListInPlace {
            assertEquals(tab, bounds("vesqen.library.mode.playlists"))
            // Another tab would leave with the edited order still open.
            node("vesqen.library.mode.songs").assertIsNotEnabled()
        }
        node("vesqen.library.mode.songs").assertIsEnabled()
    }

    private fun assertEditingKeepsTheListInPlace(width: Float = 360f, whileEditing: () -> Unit = {}) {
        compose.waitForIdle()
        val song = bounds("vesqen.library.track.1")
        assertEquals(24f, bounds("vesqen.library.song-count").left.value, .5f)
        // The button reaches 12 dp past its text, so the text ends on the page margin.
        assertEquals(width - 12f, bounds("vesqen.library.edit-order").right.value, .5f)
        node("vesqen.library.edit-order").performClick()
        compose.waitForIdle()
        assertEquals(song.top.value, bounds("vesqen.library.track.1").top.value, .5f)
        assertEquals(24f, bounds("vesqen.library.order-hint").left.value, .5f)
        assertEquals(width - 12f, bounds("vesqen.library.save-order").right.value, .5f)
        whileEditing()
        node("vesqen.library.cancel-order").performClick()
        compose.waitForIdle()
        assertEquals(song.top.value, bounds("vesqen.library.track.1").top.value, .5f)
    }

    /** #498: every tab has a 48 dp target of its own, and a tap near a shared edge picks the tab on its side. */
    @Test fun everyTabKeepsItsOwn48DpTargetInChinese() = assertTabTargets(language = "zh-CN", allShown = true)

    @Test fun everyTabKeepsItsOwn48DpTargetInARightToLeftLayout() =
        assertTabTargets(language = "zh-CN", allShown = true, direction = LayoutDirection.Rtl)

    @Test fun everyTabKeepsItsOwn48DpTargetWhereTheRowScrolls() = assertTabTargets(language = "en")

    @Test fun everyTabKeepsItsOwn48DpTargetInANarrowWindowAtTwiceTheText() =
        assertTabTargets(language = "zh-CN", width = 320.dp, fontScale = 2f)

    private fun assertTabTargets(
        language: String,
        allShown: Boolean = false,
        width: Dp = 360.dp,
        fontScale: Float = 1f,
        direction: LayoutDirection = LayoutDirection.Ltr,
    ) {
        tracks.value = manyTracks()
        show(width = width, fontScale = fontScale, language = language, direction = direction)
        val tags = LibraryBrowseMode.entries.map { "vesqen.library.mode.${it.name.lowercase()}" }
        val tabs = tags.map(::bounds)
        tabs.forEachIndexed { index, tab -> assertTrue("${tags[index]} is ${tab.right - tab.left} wide", tab.right - tab.left >= 47.5.dp) }
        tabs.zipWithNext { tab, next ->
            if (direction == LayoutDirection.Ltr) assertEquals(tab.right.value, next.left.value, .5f)
            else assertEquals(tab.left.value, next.right.value, .5f)
        }
        if (allShown) {
            // A row that still scrolled would fade at its end and cut the last label.
            tags.forEach { node(it).assertIsDisplayed() }
            assertTrue("The row ends at ${tabs.last()}", tabs.last().right <= width && tabs.last().left >= 0.dp)
        }
        tags.forEachIndexed { index, tag ->
            for (spot in listOf(Spot.START, Spot.MIDDLE, Spot.END)) {
                // Away first, so the tap is what selects it.
                node(tags[if (index == 0) 1 else 0]).performScrollTo().performClick()
                node(tag).performScrollTo()
                compose.waitForIdle()
                node(tag).performTouchInput {
                    click(Offset(when (spot) { Spot.START -> 1f; Spot.MIDDLE -> centerX; Spot.END -> right - 1f }, centerY))
                }
                compose.waitForIdle()
                assertTrue("$tag tapped at $spot", compose.onAllNodes(hasTestTag(tag) and isSelected()).fetchSemanticsNodes().size == 1)
            }
        }
    }

    /** 800 x 360 dp: the title and the tabs took 104 dp of a page that had 176 dp for the songs. */
    @Test fun aPhoneOnItsSidePutsTheTabsBesideTheTitle() {
        tracks.value = manyTracks()
        show(width = 800.dp, height = 290.dp)
        val title = bounds("vesqen.library.title.root")
        val songs = bounds("vesqen.library.mode.songs")
        val playlists = bounds("vesqen.library.mode.playlists")
        assertTrue("The tabs $songs follow the title $title", songs.left >= title.right && playlists.right <= bounds("vesqen.library.search-toggle").left)
        assertTrue("The songs start at ${bounds("vesqen.library.track.0").top}", bounds("vesqen.library.track.0").top <= 64.5.dp)
        assertTrue("A tab is under 48 dp", songs.bottom - songs.top >= 47.5.dp)
        choose(LibraryBrowseMode.ALBUMS)
        // A search takes the title's place and leaves the tabs.
        node("vesqen.library.search-toggle").performClick()
        compose.waitForIdle()
        node("vesqen.library.mode.songs").assertIsDisplayed()
        choose(LibraryBrowseMode.SONGS)
        assertTrue("The field is ${bounds("vesqen.library.search")}", bounds("vesqen.library.search").let { it.right - it.left } >= 200.dp)
        assertTrue(bounds("vesqen.library.track.0").top <= 64.5.dp)
    }

    /** 640 dp with twice the text: beside the title the tabs would have less room than their longest label. */
    @Test fun aPhoneOnItsSideKeepsTheTabsUnderTheTitleWhereLargeTextNeedsTheRoom() {
        tracks.value = manyTracks()
        show(width = 640.dp, height = 360.dp, fontScale = 2f, language = "ja")
        val songs = bounds("vesqen.library.mode.songs")
        assertTrue("The tabs $songs are under the title", songs.top >= bounds("vesqen.library.title.root").bottom)
    }

    /** At 1280 dp a song's title and its button stood 1100 dp apart. */
    @Test fun aWideWindowKeepsTheListsInAColumnUnderTheTitle() {
        tracks.value = (0L..149L).map { track(it, "Track ${it.toString().padStart(3, '0')}", album = "Album ${it / 10}", artist = "Artist") }
        show(width = 1200.dp, height = 700.dp)
        val margin = (1200f - 840f) / 2 + 24f
        assertEquals(margin, bounds("vesqen.library.title.root").left.value, onePixel)
        val song = bounds("vesqen.library.track.0")
        assertEquals(margin, song.left.value, onePixel)
        assertTrue("A song ends at ${song.right}", song.right.value <= 1200 - 180 + onePixel)
        // Beside the column a drag still scrolls the songs.
        node("page").performTouchInput { swipe(Offset(right - 20f, height * .9f), Offset(right - 20f, height * .4f), durationMillis = 200) }
        compose.waitForIdle()
        assertEquals(0, compose.onAllNodesWithTag("vesqen.library.track.0").fetchSemanticsNodes().size)

        choose(LibraryBrowseMode.ALBUMS)
        val shelf = bounds("vesqen.library.shelf")
        assertEquals("The covers use the whole window", 1200f, (shelf.right - shelf.left).value, onePixel)
        val first = compose.onAllNodes(hasAnyAncestor(hasTestTag("vesqen.library.shelf")))[0].getUnclippedBoundsInRoot()
        assertEquals(margin, first.left.value, onePixel)
    }

    /** At 200 % text the notice about device music lost its last character in Chinese. */
    @Test fun theNoticesAreWholeAtTwiceTheTextInChinese() = assertNoticesAreWhole("zh-CN")

    @Test fun theNoticesAreWholeAtTwiceTheTextInJapanese() = assertNoticesAreWhole("ja")

    @Test fun theNoticesAreWholeAtTwiceTheTextInEnglish() = assertNoticesAreWhole("en")

    private fun assertNoticesAreWhole(language: String) {
        tracks.value = manyTracks()
        musicAccess = MusicAccess.NEEDS_PERMISSION
        notificationsAllowed = false
        playback = PlaybackSnapshot(isControllerReady = true, trackId = 1, title = "Track 001")
        show(height = 800.dp, fontScale = 2f, language = language)
        val localized = compose.activity.createConfigurationContext(
            Configuration(compose.activity.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) },
        )
        for ((notice, text) in listOf(
            "vesqen.library.music-access-notice" to R.string.device_music_access_compact,
            "vesqen.library.notifications-notice" to R.string.notifications_disabled_compact,
        )) {
            val title = localized.getString(text)
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNode(hasText(title) and hasAnyAncestor(hasTestTag(notice)), useUnmergedTree = true).assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            val last = layout.lineCount - 1
            assertFalse("$title ends in an ellipsis", layout.isLineEllipsized(last))
            assertEquals("$title is drawn to its end", title.length, layout.getLineEnd(last, visibleEnd = true))
            assertFalse("$title is cut off", layout.didOverflowHeight)
            if (last > 0) assertTrue("The last line of $title holds one character", title.length - layout.getLineStart(last) > 1)
        }
    }

    /** The loading rows stood 8 dp to the left, 80 dp apart and a row of tabs higher, so the page jumped as the songs came. */
    @Test fun theSongsArriveWhereTheLoadingRowsStood() = assertSongsReplaceLoadingRows(fontScale = 1f)

    @Test fun theSongsArriveWhereTheLoadingRowsStoodAtTwiceTheText() = assertSongsReplaceLoadingRows(fontScale = 2f)

    private fun assertSongsReplaceLoadingRows(fontScale: Float) {
        loading.value = true
        show(fontScale = fontScale)
        val controls = listOf("search-toggle", "sort", "favorites", "menu", "mode.songs", "mode.albums").map { "vesqen.library.$it" }
        val controlsWhileLoading = controls.map(::bounds)
        val rows = (0..2).map { bounds("vesqen.library.loading.$it") }
        // Nothing to search or sort yet.
        node("vesqen.library.search-toggle").assertIsNotEnabled()
        node("vesqen.library.sort").assertIsNotEnabled()

        compose.runOnIdle {
            // Latin names: "Unknown artist" in Chinese or Japanese stands on a taller line.
            tracks.value = (0L..20L).map { track(it, "Track ${it.toString().padStart(3, '0')}", album = "Album", artist = "Artist") }
            loading.value = false
        }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("vesqen.library.track.0").fetchSemanticsNodes().isNotEmpty() }

        missing("vesqen.library.loading.0")
        assertEquals(controlsWhileLoading, controls.map(::bounds))
        node("vesqen.library.search-toggle").assertIsEnabled()
        node("vesqen.library.sort").assertIsEnabled()
        rows.forEachIndexed { index, row ->
            val song = bounds("vesqen.library.track.$index")
            assertEquals("Left of row $index", song.left.value, row.left.value, .5f)
            // Text rounds each line to whole pixels, so large text may add up to 1 dp a row.
            assertEquals("Top of row $index", song.top.value, row.top.value, .5f + index)
            assertEquals("Height of row $index", (song.bottom - song.top).value, (row.bottom - row.top).value, 1f)
        }
    }

    /** Without access nothing is on its way, and the page that asks for it has no tabs. */
    @Test fun aLibraryWithoutAccessShowsNoTabsWhileItIsRead() {
        musicAccess = MusicAccess.NEEDS_PERMISSION
        loading.value = true
        show()
        missing("vesqen.library.mode.songs")
        missing("vesqen.library.search-toggle")
    }

    private enum class Spot { START, MIDDLE, END }
}
