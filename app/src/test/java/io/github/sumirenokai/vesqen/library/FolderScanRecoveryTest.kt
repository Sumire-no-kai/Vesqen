package io.github.sumirenokai.vesqen.library

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FolderScanRecoveryTest {
    private val context = RuntimeEnvironment.getApplication()
    private val databaseName = "folder-recovery-${System.nanoTime()}.db"
    private val tree = "content://tree/music"
    private val source = LibrarySourceId.forTree(tree)
    private val song = file("Music/Song.wav")
    private val copy = file("Music/Backup/Song.wav")

    @After
    fun deleteDatabase() {
        context.deleteDatabase(databaseName)
    }

    @Test
    fun `a returning file keeps its records in an uninterrupted scan`() = checkReturn(interrupt = false)

    @Test
    fun `the first complete retry after reopening restores the original records`() = checkReturn(interrupt = true)

    private fun checkReturn(interrupt: Boolean) {
        val other = file("Music/Other.wav").copy(sizeBytes = 8_000)
        val originalId = openStore().use { store ->
            store.scan(song)
            val id = store.tracks().single().id
            store.setFavorite(id, true)
            store.recordPlayback(id, playedAtMs = 123)
            store.addTrackToPlaylist(checkNotNull(store.createPlaylist("Mix")), id)
            store.scan(other)
            assertEquals(setOf(id), store.readHiddenFolderTrackIds())
            if (interrupt) {
                val unseen = store.tracks().single { it.contentUri == other.contentUri }
                store.scan(song, interrupt = true)
                assertTrue(unseen in store.tracks())
                assertEquals(setOf(id), store.readHiddenFolderTrackIds())
            }
            id
        }

        openStore().use { store ->
            repeat(3) {
                store.scan(song)
                assertTrue(store.readHiddenFolderTrackIds().isEmpty())
                val track = store.tracks().single()
                assertEquals(originalId, track.id)
                assertTrue(track.isFavorite)
                assertEquals(1, track.playCount)
                assertEquals(123L, track.lastPlayedAtMs)
                assertEquals(listOf(originalId), store.readPlaylists().single().trackIds)
                assertTrue(store.readUnmatchedRecords().isEmpty())
            }
        }
    }

    @Test
    fun `a new document ID survives repeated interruptions and a changed fingerprint`() {
        val moved = file("Music/Album/Song.wav")
        val id = openStore().use { store ->
            store.scan(song)
            val original = store.tracks().single().id
            store.setFavorite(original, true)
            store.scan()
            store.scan(moved, interrupt = true)
            store.scan(moved, interrupt = true)
            original
        }
        openStore().use { store ->
            store.scan(moved.copy(fingerprint = "new metadata"))
            val recovered = store.tracks().single()
            assertEquals(id, recovered.id)
            assertEquals(moved.contentUri, recovered.contentUri)
            assertTrue(recovered.isFavorite)
        }
    }

    @Test
    fun `a version 5 catalog with split records reconnects the same document on the next scan`() {
        val id = openStore().use { store ->
            store.scan(song)
            val original = store.tracks().single().id
            store.setFavorite(original, true)
            store.recordPlayback(original, playedAtMs = 123)
            store.addTrackToPlaylist(checkNotNull(store.createPlaylist("Mix")), original)
            store.scan()
            store.scan(song, interrupt = true)
            // Version 5 retained both rows and lost the in-memory insert when the scan stopped.
            store.writableDatabase.execSQL("ALTER TABLE library_tracks DROP COLUMN pending_insert_epoch")
            store.writableDatabase.version = 5
            original
        }
        openStore().use { store ->
            assertEquals(6, store.readableDatabase.version)
            assertEquals(2, store.tracks().size)
            store.scan(song)
            val recovered = store.tracks().single()
            assertEquals(id, recovered.id)
            assertTrue(recovered.isFavorite)
            assertEquals(1, recovered.playCount)
            assertEquals(listOf(id), store.readPlaylists().single().trackIds)
        }
    }

    @Test
    fun `rewriting a pre-existing copy during an interrupted scan cannot give it the favorite`() {
        openStore().use { store ->
            store.scan(song, copy)
            val original = store.tracks().single { it.contentUri == song.contentUri }
            val backup = store.tracks().single { it.contentUri == copy.contentUri }
            store.setFavorite(original.id, true)
            store.scan(copy)
            val edited = copy.copy(fingerprint = "new tags")
            store.scan(edited, interrupt = true)
            store.scan(edited)
            assertEquals(setOf(original.id), store.readHiddenFolderTrackIds())
            assertFalse(store.tracks().single { it.id == backup.id }.isFavorite)
        }
    }

    @Test
    fun `ambiguous returns still require a choice and a later scan cannot promote a surviving copy`() {
        openStore().use { store ->
            store.scan(song)
            val id = store.tracks().single().id
            store.setFavorite(id, true)
            store.scan()
            store.scan(song, interrupt = true)
            store.scan(song, copy)
            val choices = store.tracks().filter { it.id != id }
            assertEquals(2, choices.size)
            assertEquals(choices.map { it.id }.toSet(), store.readUnmatchedRecords()[id]?.toSet())
            store.scan(copy)
            assertEquals(setOf(id), store.readHiddenFolderTrackIds())
            assertFalse(store.tracks().single { it.contentUri == copy.contentUri }.isFavorite)
        }
    }

    private fun openStore() = LibraryCatalogStore(context, databaseName).apply {
        if (readSources().isEmpty()) upsertFolderSource(tree, "Music")
    }

    private fun LibraryCatalogStore.tracks() = readTracks(listOf(source))

    private fun LibraryCatalogStore.scan(vararg files: LibraryTrackCandidate, interrupt: Boolean = false) {
        val session = beginSourceScan(source)
        for (file in files) {
            if (!markSeenIfFingerprintMatches(session, file.remoteId, file.fingerprint)) {
                writeSourceTrack(session, file.remoteId, file.locationKey, emptyMap()) { file }
            }
        }
        if (interrupt) markSourceInterrupted(source) else completeSourceScan(session)
    }

    private fun file(path: String) = LibraryTrackCandidate(
        remoteId = path,
        contentUri = "$tree/$path",
        title = path.substringAfterLast('/'),
        artist = "",
        album = "",
        durationMs = 1_000,
        fileName = path.substringAfterLast('/'),
        folderName = path.substringBeforeLast('/'),
        sizeBytes = 4_000,
        dateModifiedSeconds = 1_700_000_000,
        fingerprint = path,
    )
}
