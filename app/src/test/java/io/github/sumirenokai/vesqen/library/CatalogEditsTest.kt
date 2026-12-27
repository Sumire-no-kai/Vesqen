package io.github.sumirenokai.vesqen.library

import android.database.sqlite.SQLiteException
import android.net.Uri
import android.provider.DocumentsContract
import io.github.sumirenokai.vesqen.playback.PlaybackHistoryRecorder
import io.github.sumirenokai.vesqen.playback.PlaybackTrackMerges
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CatalogEditsTest {
    private val context = RuntimeEnvironment.getApplication()
    private val databaseName = "catalog-edits-${System.nanoTime()}.db"

    @After
    fun deleteDatabase() {
        context.deleteDatabase(databaseName)
        context.deleteDatabase(databaseName + CORRUPT_COPY_SUFFIX)
    }

    @Test
    fun `a play enqueued during commit reaches the surviving song before the following control play`() = runBlocking {
        lateinit var recorder: PlaybackHistoryRecorder
        val duringCommit = object : TrackMergeFollower by TrackMergeFollower.None {
            override fun prepareCommit(merges: List<Pair<Long, Long>>) {
                recorder.recordPlayback(merges.single().first)
            }
        }
        val followers = TrackMergeFollowers(PlaybackTrackMerges(context), duringCommit)
        LibraryCatalogStore(context, databaseName, mergeFollower = followers).use { store ->
            val (original, control) = store.scan(store.ensureDeviceSource().id, 1, 2)
            val survivor = store.scan(store.folder("primary:Music"), 1).single()
            val job = SupervisorJob()
            var time = 123L
            recorder = PlaybackHistoryRecorder(store, CoroutineScope(job)) { time++ }
            try {
                // One consumer processes the control last, even if the earlier update is missing.
                val writes = async(start = CoroutineStart.UNDISPATCHED) {
                    withTimeout(10_000) {
                        recorder.recordedUpdates.takeWhile { it.trackId != control }.toList()
                    }
                }
                assertEquals(1, store.mergeDuplicateLocations { _, _ -> true })
                recorder.recordPlayback(control)
                assertEquals(listOf(TrackPlaybackHistory(survivor, 1, 123)), writes.await())
                val tracks = store.allTracks().associateBy(AudioTrack::id)
                assertNull(tracks[original])
                assertEquals(1, tracks.getValue(survivor).playCount)
                assertEquals(123L, tracks.getValue(survivor).lastPlayedAtMs)
                assertEquals(1, tracks.getValue(control).playCount)
                assertEquals(124L, tracks.getValue(control).lastPlayedAtMs)
                assertEquals(2L, store.totalPlayCount())
            } finally {
                job.cancelAndJoin()
            }
        }
    }

    @Test
    fun `plays before and after a chain of merges count once and keep separate copies distinct on reopen`() {
        val survivor = LibraryCatalogStore(context, databaseName).use { store ->
            val (original, copy) = store.scan(store.ensureDeviceSource().id, 1, 2, identicalMetadata = true)
            val oldestFolder = store.folder("primary:Music")
            val finalId = store.scan(oldestFolder, 1).single()
            val intermediate = store.scan(store.folder("primary:Music/Album"), 1).single()
            store.recordPlayback(original, 100)
            store.recordPlayback(intermediate, 200)
            store.recordPlayback(copy, 250)
            store.setFavorite(original, true)
            val playlist = store.playlist("Both", listOf(original, copy))

            assertEquals(1, store.mergeDuplicateLocations { source, _ -> source != oldestFolder })
            assertEquals(1, store.mergeDuplicateLocations { _, _ -> true })
            assertEquals(TrackPlaybackHistory(finalId, 3, 300), store.recordPlayback(original, 300))
            assertEquals(TrackPlaybackHistory(finalId, 4, 400), store.recordPlayback(intermediate, 400))
            assertEquals(listOf(finalId, copy), store.order(playlist))
            val distinct = store.allTracks().single { it.id == copy }
            assertEquals(1, distinct.playCount)
            assertEquals(250L, distinct.lastPlayedAtMs)
            finalId
        }
        LibraryCatalogStore(context, databaseName).use { store ->
            val song = store.allTracks().single { it.id == survivor }
            assertTrue(song.isFavorite)
            assertEquals(4, song.playCount)
            assertEquals(400L, song.lastPlayedAtMs)
            assertEquals(5L, store.totalPlayCount())
        }
    }

    @Test
    fun `rollback leaves each original ID writable and only a committed retry redirects it`() {
        var failCommit = true
        val follower = object : TrackMergeFollower by TrackMergeFollower.None {
            override fun prepareCommit(merges: List<Pair<Long, Long>>) {
                if (failCommit) throw SQLiteException("Cannot save merge")
            }
        }
        LibraryCatalogStore(context, databaseName, mergeFollower = follower).use { store ->
            val original = store.scan(store.ensureDeviceSource().id, 1).single()
            val survivor = store.scan(store.folder("primary:Music"), 1).single()
            assertThrows(SQLiteException::class.java) { store.mergeDuplicateLocations { _, _ -> true } }
            assertEquals(TrackPlaybackHistory(original, 1, 100), store.recordPlayback(original, 100))
            assertEquals(0, store.allTracks().single { it.id == survivor }.playCount)
            failCommit = false
            assertEquals(1, store.mergeDuplicateLocations { _, _ -> true })
            assertEquals(TrackPlaybackHistory(survivor, 2, 200), store.recordPlayback(original, 200))
        }
    }

    @Test
    fun `rebuilding invalidates pending plays and aliases before IDs are reused`() {
        val handler = LibraryCatalogCorruptionHandler {}
        LibraryCatalogStore(context, databaseName, handler).use { store ->
            val original = store.scan(store.ensureDeviceSource().id, 1).single()
            val survivor = store.scan(store.folder("primary:Music"), 1).single()
            val queuedGeneration = store.rebuilds.value
            assertEquals(1, store.mergeDuplicateLocations { _, _ -> true })

            handler.onCorruption(store.writableDatabase)
            assertEquals(listOf(original, survivor), store.scan(store.ensureDeviceSource().id, 3, 4))
            assertNull(store.recordPlayback(original, 100, queuedGeneration))
            assertNull(store.recordPlayback(survivor, 200, queuedGeneration))
            assertEquals(0L, store.totalPlayCount())
            assertEquals(TrackPlaybackHistory(original, 1, 300, store.rebuilds.value), store.recordPlayback(original, 300))
            assertEquals(0, store.allTracks().single { it.id == survivor }.playCount)
        }
    }

    @Test
    fun `details and drag preserve hidden slots when the folder returns and the catalog reopens`() {
        val expected = LibraryCatalogStore(context, databaseName).use { store ->
            val folder = store.folder("primary:Music")
            val ids = store.scan(folder, 1, 2, 3, 4, 5, 6)
            val (start, first, hidden, third, fourth) = ids
            val end = ids.last()
            val details = store.playlist("Details", ids)
            val drag = store.playlist("Drag", ids)
            store.scan(folder, 2, 4, 5)
            assertEquals(setOf(start, hidden, end), store.readHiddenFolderTrackIds())
            val swapped = listOf(start, third, hidden, first, fourth, end)
            store.swapPlaylistTracks(details, first, third)
            store.saveTrackOrder(drag, listOf(third, first, fourth))
            assertEquals(swapped, store.order(details))
            assertEquals(swapped, store.order(drag))
            // A repeated tap from the same snapshot cannot undo the first move.
            val after = store.readPlaylists()
            store.swapPlaylistTracks(details, first, third)
            assertEquals(after, store.readPlaylists())
            store.swapPlaylistTracks(details, third, first)
            assertEquals(ids, store.order(details))
            store.swapPlaylistTracks(details, first, third)
            assertEquals(ids, store.scan(folder, 1, 2, 3, 4, 5, 6))
            assertTrue(store.readHiddenFolderTrackIds().isEmpty())
            swapped
        }
        LibraryCatalogStore(context, databaseName).use { store ->
            assertEquals(listOf(expected, expected), store.readPlaylists().map(LibraryPlaylist::trackIds))
        }
    }

    @Test
    fun `details resolve both members after removal insertion or a conflicting reorder`() {
        LibraryCatalogStore(context, databaseName).use { store ->
            val ids = store.scan(store.ensureDeviceSource().id, 1, 2, 3, 4, 5)
            val (first, hidden, third, fourth, extra) = ids
            val playlist = store.playlist("Changes", ids.take(4))
            store.removeTrackFromPlaylist(playlist, hidden)
            store.swapPlaylistTracks(playlist, first, third)
            assertEquals(listOf(third, first, fourth), store.order(playlist))
            store.addTrackToPlaylist(playlist, extra)
            store.saveTrackOrder(playlist, listOf(first, extra, third, fourth))
            store.swapPlaylistTracks(playlist, first, third)
            assertEquals(listOf(third, extra, first, fourth), store.order(playlist))
            val before = store.readPlaylists()
            store.swapPlaylistTracks(playlist, first, third)
            store.swapPlaylistTracks(playlist, hidden, third)
            store.swapPlaylistTracks(playlist, first, hidden)
            store.swapPlaylistTracks(playlist, first, first)
            assertEquals(before, store.readPlaylists())
        }
    }

    @Test
    fun `position edits write only changed slots and a failed second update rolls back both`() {
        LibraryCatalogStore(context, databaseName).use { store ->
            val ids = store.scan(store.ensureDeviceSource().id, 1, 2, 3, 4)
            val (first, hidden, third, fourth) = ids
            val playlist = store.playlist("Mixed", ids)
            val before = store.readPlaylists()
            val db = store.writableDatabase
            db.execSQL(
                """
                CREATE TRIGGER reject_second BEFORE UPDATE OF position ON library_playlist_items
                WHEN OLD.track_id = $third
                BEGIN SELECT RAISE(ABORT, 'position update failed'); END
                """.trimIndent(),
            )
            assertThrows(SQLiteException::class.java) { store.swapPlaylistTracks(playlist, first, third) }
            assertEquals(before, store.readPlaylists())
            db.execSQL("DROP TRIGGER reject_second")
            db.execSQL(
                """
                CREATE TRIGGER reject_unchanged BEFORE UPDATE OF position ON library_playlist_items
                WHEN OLD.track_id IN ($hidden, $fourth)
                BEGIN SELECT RAISE(ABORT, 'unrelated row was rewritten'); END
                """.trimIndent(),
            )
            store.swapPlaylistTracks(playlist, first, third)
            assertEquals(listOf(third, hidden, first, fourth), store.order(playlist))
            store.saveTrackOrder(playlist, listOf(first, third, fourth))
            assertEquals(ids, store.order(playlist))
        }
    }

    @Test
    fun `playback restores only the same ordered visible tracks as the full folder snapshot`() = runBlocking {
        LibraryCatalogStore(context, databaseName).use { store ->
            val folder = store.folder("primary:Music")
            val (first, hidden, third) = store.scan(folder, 1, 2, 3)
            store.playlist("Retained", listOf(first, hidden, third))
            store.scan(folder, 1, 3)
            store.scan(store.folder("primary:Denied"), 4)
            store.scan(store.folder("A1B2-C3D4:Music"), 5)
            store.scan(store.ensureDeviceSource().id, 6)
            val grants = mutableListOf(tree("primary:Music"), tree("A1B2-C3D4:Music"))
            AndroidLibraryCatalog(context, store, folderGrants = { grants }).use { catalog ->
                val full = catalog.snapshot(includeDeviceLibrary = false)
                assertEquals(listOf(first, third), full.tracks.map(AudioTrack::id))
                assertEquals(2, full.sources.single { it.id == folder }.trackCount)
                assertEquals(listOf(first, hidden, third), full.playlists.single().trackIds)
                assertEquals(full.tracks, catalog.playableTracks(includeDeviceLibrary = false))

                // Include denied and unmounted trees throughout. Scale only the readable folders.
                var count = 1
                for (target in listOf(10, 50)) {
                    while (count < target) {
                        count++
                        val treeId = "primary:Folder$count"
                        grants.add(tree(treeId))
                        store.scan(store.folder(treeId), count + 10)
                    }
                    val expected = catalog.snapshot(includeDeviceLibrary = false).tracks
                    assertEquals(target + 1, expected.size)
                    assertEquals(expected, catalog.playableTracks(includeDeviceLibrary = false))
                }
            }
        }
    }

    private fun tree(id: String): Uri = DocumentsContract.buildTreeDocumentUri(EXTERNAL_STORAGE_AUTHORITY, id)

    private fun LibraryCatalogStore.folder(treeId: String): String {
        val uri = tree(treeId).toString()
        upsertFolderSource(uri, treeId)
        return LibrarySourceId.forTree(uri)
    }

    private fun LibraryCatalogStore.scan(source: String, vararg numbers: Int, identicalMetadata: Boolean = false): List<Long> {
        val session = beginSourceScan(source)
        for (number in numbers) {
            val metadata = if (identicalMetadata) 1 else number
            upsertTrack(
                session,
                LibraryTrackCandidate(
                    remoteId = "song-$number",
                    contentUri = "content://fixture/$source/$number",
                    title = "Song $metadata",
                    artist = "Artist",
                    album = "Album",
                    fileName = "$metadata.flac",
                    dateModifiedSeconds = 1_000L,
                    sizeBytes = 1_000L + metadata,
                    durationMs = 60_000,
                    fingerprint = "fp$metadata",
                    locationKey = "primary:music/album/$number/$metadata.flac",
                ),
            )
        }
        completeSourceScan(session)
        return readTracks(listOf(source)).map(AudioTrack::id)
    }

    private fun LibraryCatalogStore.allTracks() = readTracks(readSources().map(StoredLibrarySource::id))

    private fun LibraryCatalogStore.playlist(name: String, ids: List<Long>): Long {
        val playlist = requireNotNull(createPlaylist(name))
        ids.forEach { addTrackToPlaylist(playlist, it) }
        return playlist
    }

    private fun LibraryCatalogStore.order(id: Long) = readPlaylists().single { it.id == id }.trackIds
}
