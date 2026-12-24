package io.github.sumirenokai.vesqen

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.sumirenokai.vesqen.library.AudioTrack
import io.github.sumirenokai.vesqen.library.LibraryScanFailureReason
import io.github.sumirenokai.vesqen.library.LibraryScanProgress
import io.github.sumirenokai.vesqen.library.LibraryScanStage
import io.github.sumirenokai.vesqen.library.LibraryScanState
import io.github.sumirenokai.vesqen.library.LibrarySource
import io.github.sumirenokai.vesqen.library.LibrarySourceId
import io.github.sumirenokai.vesqen.library.LibrarySourceKind
import io.github.sumirenokai.vesqen.library.LibrarySourceScanResult
import io.github.sumirenokai.vesqen.library.LibrarySourceScanStatus
import io.github.sumirenokai.vesqen.library.UnsupportedAudioFormat
import io.github.sumirenokai.vesqen.playback.PlaybackSnapshot
import io.github.sumirenokai.vesqen.ui.LibraryUiState
import io.github.sumirenokai.vesqen.ui.MusicAccess
import io.github.sumirenokai.vesqen.ui.screens.LibraryScreen
import io.github.sumirenokai.vesqen.ui.screens.LibrarySourcesSheetHeading
import io.github.sumirenokai.vesqen.ui.theme.VesqenTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The sources card appears only when something needs the listener, and only on the root lists. */
class LibrarySourcesCardUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    init {
        compose.registerIdlingResource(LibraryProjectionIdling)
    }

    private val track = AudioTrack(11, "content://media/external/audio/media/11", "Aira", "Artist", "Album A", 1_000)
    private val folder = LibrarySource(
        id = "tree:test",
        kind = LibrarySourceKind.FOLDER,
        displayName = "Quiet Rooms",
        scanState = LibraryScanState.IDLE,
        trackCount = 1,
    )
    private val quiet = LibraryUiState(
        musicAccess = MusicAccess.GRANTED,
        tracks = listOf(track.copy(folderName = "Music/Quiet Rooms/")),
        sources = listOf(folder),
    )
    private val scanning = quiet.copy(
        scanProgress = LibraryScanProgress(sourceId = folder.id, sourceName = folder.displayName, scannedTrackCount = 3),
    )

    private fun show(state: LibraryUiState) = compose.setContent {
        VesqenTheme {
            LibraryScreen(
                state = state,
                playback = PlaybackSnapshot(), onRequestMusicAccess = {}, onOpenAppSettings = {},
                onOpenNotificationSettings = {}, onRescan = {}, onTrackSelected = {},
            )
        }
    }

    @Test
    fun aQuietLibraryShowsNoCardAndTheListFollowsTheTabs() {
        show(quiet)
        compose.onNodeWithTag("vesqen.library.track.11").assertIsDisplayed()
        compose.onNodeWithTag("vesqen.library.sources").assertDoesNotExist()
        val tabs = compose.onNodeWithTag("vesqen.library.mode.songs").getUnclippedBoundsInRoot()
        val row = compose.onNodeWithTag("vesqen.library.track.11").getUnclippedBoundsInRoot()
        assertTrue("The list at ${row.top} should sit right under the tabs at ${tabs.bottom}", row.top - tabs.bottom < 24.dp)
    }

    @Test
    fun aScanShowsTheCardUnderTheTabs() {
        show(scanning)
        val tabs = compose.onNodeWithTag("vesqen.library.mode.songs").getUnclippedBoundsInRoot()
        val card = compose.onNodeWithTag("vesqen.library.sources").getUnclippedBoundsInRoot()
        val row = compose.onNodeWithTag("vesqen.library.track.11").getUnclippedBoundsInRoot()
        compose.onNodeWithTag("vesqen.library.pause-scan").assertIsDisplayed()
        assertTrue("The card at ${card.top} should be under the tabs ending at ${tabs.bottom}", card.top >= tabs.bottom)
        assertTrue("The list at ${row.top} should be under the card ending at ${card.bottom}", row.top >= card.bottom)
    }

    @Test
    fun aFolderPageGoesWithoutItAndComesBackToIt() {
        show(scanning)
        compose.onNodeWithTag("vesqen.library.mode.folders").performClick()
        compose.onNodeWithTag("vesqen.library.sources").assertIsDisplayed()
        compose.onNodeWithText("Quiet Rooms").performClick()
        compose.onNodeWithTag("vesqen.library.track.11").assertIsDisplayed()
        compose.onNodeWithTag("vesqen.library.sources").assertDoesNotExist()
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.back)).performClick()
        compose.onNodeWithTag("vesqen.library.sources").assertIsDisplayed()
    }

    @Test
    fun favoritesGoWithoutIt() {
        show(scanning)
        compose.onNodeWithTag("vesqen.library.favorites").performClick()
        compose.onNodeWithTag("vesqen.library.title.favorites").assertIsDisplayed()
        compose.onNodeWithTag("vesqen.library.sources").assertDoesNotExist()
    }

    @Test
    fun theMenuManagesFoldersOnceThereAreAny() {
        show(quiet)
        compose.onNodeWithTag("vesqen.library.menu").performClick()
        compose.onNodeWithTag("vesqen.library.manage-sources").performClick()
        compose.onNodeWithTag("vesqen.library.source-manager").assertIsDisplayed()
    }

    @Test
    fun theMenuHasNothingToManageWithoutFolders() {
        show(quiet.copy(sources = emptyList()))
        compose.onNodeWithTag("vesqen.library.menu").performClick()
        compose.onNodeWithTag("vesqen.library.add-folder").assertIsDisplayed()
        compose.onNodeWithTag("vesqen.library.manage-sources").assertDoesNotExist()
    }

    @Test
    fun aFolderThatLostItsAccessLeadsToManagingIt() {
        show(quiet.copy(sources = listOf(folder.copy(isAvailable = false))))
        compose.onNodeWithText(compose.activity.getString(R.string.library_folder_access_needs_renewal)).assertIsDisplayed()
        compose.onNodeWithTag("vesqen.library.sources.manage").performClick()
        compose.onNodeWithTag("vesqen.library.source-manager").assertIsDisplayed()
    }

    @Test
    fun aFailedSourceSaysSoWithoutAButtonForDeviceMusic() {
        val device = LibrarySource(
            id = "media:external",
            kind = LibrarySourceKind.DEVICE,
            displayName = "Device music",
            scanState = LibraryScanState.FAILED,
            trackCount = 1,
        )
        show(quiet.copy(sources = listOf(device)))
        compose.onNodeWithText(compose.activity.getString(R.string.library_source_scan_failed)).assertIsDisplayed()
        compose.onNodeWithTag("vesqen.library.sources.manage").assertDoesNotExist()
    }

    // #325: only stages and counts the scan reports, and a pause is not claimed before the scan has stopped.
    @Test
    fun theCardFollowsWhatTheScanReports() {
        val progress = scanning.scanProgress!!
        var state by mutableStateOf(quiet.copy(scanProgress = progress.copy(scannedTrackCount = 0)))
        compose.setContent {
            VesqenTheme {
                LibraryScreen(
                    state = state,
                    playback = PlaybackSnapshot(), onRequestMusicAccess = {}, onOpenAppSettings = {},
                    onOpenNotificationSettings = {}, onRescan = {}, onTrackSelected = {},
                )
            }
        }
        fun showing(text: String, progress: LibraryScanProgress) {
            state = quiet.copy(scanProgress = progress)
            compose.onNodeWithText(text).assertIsDisplayed()
        }
        compose.onNodeWithText(string(R.string.library_scanning_source, "Quiet Rooms")).assertIsDisplayed()
        showing(plural(R.plurals.library_scanning_count, 3, "Quiet Rooms", 3), progress)
        compose.onNodeWithTag("vesqen.library.pause-scan").assertIsEnabled()
        showing(string(R.string.library_scan_pausing), progress.copy(pauseRequested = true))
        compose.onNodeWithTag("vesqen.library.pause-scan").assertIsNotEnabled()
        showing(string(R.string.library_scan_updating), progress.copy(stage = LibraryScanStage.RECONCILING))
        showing(plural(R.plurals.library_scan_paused, 3, "Quiet Rooms", 3), progress.copy(isPaused = true))
        compose.onNodeWithTag("vesqen.library.resume-scan").assertIsEnabled()
        // A paused scan found after a restart has no count.
        showing(string(R.string.library_scan_paused_source, "Quiet Rooms"), progress.copy(isPaused = true, scannedTrackCount = 0))
    }

    @Test
    fun deviceMusicIsNamedInTheUsersLanguage() {
        show(quiet.copy(scanProgress = LibraryScanProgress(LibrarySourceId.forScan(LibrarySourceId.DEVICE), "Catalog name", 0)))
        compose.onNodeWithText(string(R.string.library_scanning_source, string(R.string.library_device_source))).assertIsDisplayed()
    }

    @Test
    fun aFailedSourceIsNamedWithItsReasonAndCanBeScannedAgain() {
        var rescans = 0
        val failed = folder.copy(scanState = LibraryScanState.FAILED)
        compose.setContent {
            VesqenTheme {
                LibraryScreen(
                    state = quiet.copy(
                        sources = listOf(failed),
                        lastScanResults = listOf(
                            result(LibrarySourceScanStatus.FAILED).copy(failureReason = LibraryScanFailureReason.PROVIDER_NOT_READY),
                        ),
                    ),
                    playback = PlaybackSnapshot(), onRequestMusicAccess = {}, onOpenAppSettings = {},
                    onOpenNotificationSettings = {}, onRescan = { rescans++ }, onTrackSelected = {},
                )
            }
        }
        compose.onNodeWithText("Quiet Rooms").assertIsDisplayed()
        compose.onNodeWithText(string(R.string.library_source_not_ready)).assertIsDisplayed()
        compose.onNodeWithTag("vesqen.library.sources.rescan").performClick()
        compose.runOnIdle { assertEquals(1, rescans) }
    }

    @Test
    fun aFolderWithoutAccessCanBeGivenItBackInPlace() {
        val renewed = mutableListOf<LibrarySource>()
        val lost = folder.copy(isAvailable = false)
        compose.setContent {
            VesqenTheme {
                LibraryScreen(
                    state = quiet.copy(sources = listOf(lost)),
                    playback = PlaybackSnapshot(), onRequestMusicAccess = {}, onOpenAppSettings = {},
                    onOpenNotificationSettings = {}, onRescan = {}, onTrackSelected = {},
                    onRenewLibraryFolder = { renewed += it },
                )
            }
        }
        compose.onNodeWithTag("vesqen.library.sources.manage").performClick()
        compose.onNodeWithTag("vesqen.library.source.tree:test.remove").assertIsDisplayed()
        compose.onNodeWithTag("vesqen.library.source.tree:test.renew").performClick()
        compose.runOnIdle { assertEquals(listOf(lost), renewed) }
    }

    @Test
    fun theSheetSaysWhichFilesAFolderScanSkipped() {
        show(
            quiet.copy(
                lastScanResults = listOf(
                    result(LibrarySourceScanStatus.COMPLETED).copy(skippedUnsupportedAudio = mapOf(UnsupportedAudioFormat.APE to 2)),
                ),
            ),
        )
        compose.onNodeWithTag("vesqen.library.menu").performClick()
        compose.onNodeWithTag("vesqen.library.manage-sources").performClick()
        compose.onNodeWithText(plural(R.plurals.library_scan_skipped, 2, 2, "APE")).assertIsDisplayed()
        compose.onNodeWithTag("vesqen.library.source.tree:test.renew").assertDoesNotExist()
    }

    private fun result(status: LibrarySourceScanStatus) =
        LibrarySourceScanResult(LibrarySourceId.forScan(folder.id), folder.displayName, status)
    private fun string(id: Int, vararg args: Any) = compose.activity.getString(id, *args)
    private fun plural(id: Int, count: Int, vararg args: Any) = compose.activity.resources.getQuantityString(id, count, *args)

    @Test
    fun largeTextOnANarrowPhoneKeepsTheMessageAndItsButton() {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                Box(Modifier.size(320.dp, 533.dp)) {
                    VesqenTheme {
                        LibraryScreen(
                            state = quiet.copy(sources = listOf(folder.copy(isAvailable = false))),
                            playback = PlaybackSnapshot(), onRequestMusicAccess = {}, onOpenAppSettings = {},
                            onOpenNotificationSettings = {}, onRescan = {}, onTrackSelected = {},
                        )
                    }
                }
            }
        }
        val button = compose.onNodeWithTag("vesqen.library.sources.manage").getUnclippedBoundsInRoot()
        val text = compose.onNodeWithText(compose.activity.getString(R.string.library_folder_access_needs_renewal))
            .getUnclippedBoundsInRoot()
        assertTrue("The message should span the card, and is ${text.right - text.left} wide", text.right - text.left > 200.dp)
        assertTrue("The button should follow the message", button.top >= text.bottom)
    }

    @Test
    fun largeTextOnANarrowPhoneKeepsTheSheetTitleReadable() {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                VesqenTheme { Column(Modifier.width(272.dp)) { LibrarySourcesSheetHeading(canAdd = true, onAddLibraryFolder = {}, onClose = {}) } }
            }
        }
        val title = compose.onNodeWithText(string(R.string.manage_music_sources)).getUnclippedBoundsInRoot()
        val button = compose.onNodeWithText(string(R.string.add_music_folder)).getUnclippedBoundsInRoot()
        assertTrue("The title is only ${title.right - title.left} wide", title.right - title.left > 150.dp)
        assertTrue("The button should follow the title", button.top >= title.bottom)
    }
}
