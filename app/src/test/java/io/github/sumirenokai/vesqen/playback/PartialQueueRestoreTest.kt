package io.github.sumirenokai.vesqen.playback

import android.app.Application
import android.os.Handler
import android.os.Looper
import androidx.media3.exoplayer.ExoPlayer
import io.github.sumirenokai.vesqen.library.AudioTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PartialQueueRestoreTest {
    private val context = RuntimeEnvironment.getApplication()
    private val tracks = listOf(1L, 2L, 3L).map {
        AudioTrack(it, "content://track/$it", "Track $it", "", "", 60_000)
    }
    private val available = listOf(tracks.first(), tracks.last())

    @Test fun replacingTheSameVisibleTracksDropsTheMissingTrack() {
        val next = afterRestart { player ->
            val fresh = playbackMediaItems(available, 1)
            assertNotEquals(player.getMediaItemAt(0).queueEntryId(), fresh.first().queueEntryId())
            player.setMediaItems(fresh, 1, 0L)
        }
        assertEquals(available, next.tracks)
        assertEquals(1, next.startIndex)
    }

    @Test fun aFreshQueueAtTheSameCursorStillReplacesTheRestore() {
        val next = afterRestart { it.setMediaItems(playbackMediaItems(available, 0), 0, 1234L) }
        assertEquals(available, next.tracks)
        assertEquals(0, next.startIndex)
    }

    @Test fun anUntouchedQueueRecoversTheMissingTrack() {
        assertEquals(tracks, afterRestart {}.tracks)
    }

    @Test fun aPendingSelectionOnANewServiceDoesNotInheritAnEarlierRestore() {
        val store = PlaybackStateStore(context)
        try {
            store.save(PersistedPlaybackState(listOf(1, 2, 3), 1, 0, false, PlaybackRepeatMode.OFF, 0))
            store.holdBack(setOf(2), "old-entry")
            PlaybackStateStore(context).save(
                PersistedPlaybackState(listOf(1, 3), 3, 0, false, PlaybackRepeatMode.OFF, 1),
                firstEntryId = "new-entry",
            )
            assertEquals(listOf(1L, 3L), store.load()?.queueTrackIds)
        } finally {
            store.clear()
        }
    }

    @Test fun metadataChangesKeepTheMissingTrackAndMapTheCursorToTheOriginalQueue() {
        val next = afterRestart { player ->
            val id = player.getMediaItemAt(0).queueEntryId()
            player.replaceMediaItem(0, available.first().copy(title = "Updated").toPlaybackMediaItem(id))
            player.seekTo(1, 5678L)
        }
        assertEquals(tracks, next.tracks)
        assertEquals(2, next.startIndex)
        assertEquals(5678L, next.positionMs)
    }

    private fun afterRestart(edit: (ExoPlayer) -> Unit): RestoredPlaybackQueue {
        val store = PlaybackStateStore(context)
        store.save(PersistedPlaybackState(listOf(1, 2, 3), 1, 1234, false, PlaybackRepeatMode.OFF, 0))
        val restored = checkNotNull(store.load()?.restoreAgainst(available))
        val player = ExoPlayer.Builder(context).build()
        val keeper = PlaybackStateKeeper(player, PlaybackStateStore(context), Handler(Looper.getMainLooper()))
        try {
            keeper.start()
            val items = playbackMediaItems(restored.tracks, restored.startIndex)
            store.holdBack(restored.heldBackTrackIds, items.first().queueEntryId())
            player.setMediaItems(items, restored.startIndex, restored.positionMs)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(listOf(1L, 2L, 3L), store.load()?.queueTrackIds)
            edit(player)
            shadowOf(Looper.getMainLooper()).idle()
            keeper.stop()
            return checkNotNull(PlaybackStateStore(context).load()?.restoreAgainst(tracks))
        } finally {
            keeper.stop()
            player.release()
            store.clear()
        }
    }
}
