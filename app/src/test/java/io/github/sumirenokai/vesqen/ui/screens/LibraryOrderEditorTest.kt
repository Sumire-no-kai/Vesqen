package io.github.sumirenokai.vesqen.ui.screens

import io.github.sumirenokai.vesqen.library.AudioTrack
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryOrderEditorTest {
    private val tracks = listOf(3L, 7L).map { AudioTrack(it, "", "Song $it", "", "", 1000) }

    @Test
    fun `a failed edit can retry and keeps the new order visible until the projection catches up`() = runBlocking {
        val editor = LibraryOrderEditor()
        editor.begin(9L, tracks)
        editor.reorder(tracks.reversed())
        editor.save { _, _ -> false }
        assertTrue(editor.saveFailed)
        assertFalse(editor.saving)
        editor.projectionReady()
        assertEquals(tracks.reversed(), editor.tracks)

        editor.save { playlist, ids ->
            assertEquals(9L, playlist)
            assertEquals(listOf(7L, 3L), ids)
            true
        }
        assertTrue(editor.awaitingProjection)
        assertFalse(editor.saveFailed)
        editor.cancel()
        editor.reorder(tracks)
        editor.save { _, _ -> error("A double tap repeated the save") }
        assertEquals(tracks.reversed(), editor.tracks)

        editor.projectionReady()
        assertFalse(editor.editing)
        assertFalse(editor.saving)
        assertNull(editor.tracks)
    }

    @Test
    fun `a cancelled save unlocks the editor and cancelling the draft never submits it`() = runBlocking {
        val editor = LibraryOrderEditor()
        editor.begin(null, tracks)
        val pending = launch(start = CoroutineStart.UNDISPATCHED) {
            editor.save { playlist, _ ->
                assertNull(playlist)
                awaitCancellation()
            }
        }
        assertTrue(editor.saving)
        editor.save { _, _ -> error("The save is still running") }
        editor.cancel()
        assertTrue(editor.editing)

        pending.cancelAndJoin()
        assertFalse(editor.saving)
        assertFalse(editor.saveFailed)
        assertEquals(tracks, editor.tracks)
        editor.cancel()
        editor.save { _, _ -> error("The draft was cancelled") }
        assertFalse(editor.editing)
    }
}
