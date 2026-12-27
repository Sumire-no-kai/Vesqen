package io.github.sumirenokai.vesqen.playback

import android.content.ComponentName
import android.content.Intent
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.os.Process
import androidx.media3.common.FlagSet
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaLibraryInfo
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.SettableFuture
import io.github.sumirenokai.vesqen.VesqenApplication
import io.github.sumirenokai.vesqen.library.AudioTrack
import java.io.File
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [35],
    application = VesqenApplication::class,
    shadows = [ClockedAudioTrackShadow::class],
    instrumentedPackages = ["androidx.media3.common.util"],
)
@LooperMode(LooperMode.Mode.PAUSED)
@androidx.annotation.OptIn(UnstableApi::class)
class CurrentTrackSourceHandoffTest {
    @get:Rule val temporary = TemporaryFolder()

    private val main = shadowOf(Looper.getMainLooper())
    private lateinit var service: ServiceController<PlaybackService>
    private lateinit var controller: PlaybackController
    private lateinit var player: ExoPlayer
    private lateinit var originalFile: File
    private lateinit var original: AudioTrack
    private lateinit var moved: AudioTrack

    @Before
    fun connect() {
        val app = RuntimeEnvironment.getApplication()
        val component = ComponentName(app, PlaybackService::class.java)
        val packageManager = shadowOf(app.packageManager)
        val playback = packageManager.addServiceIfNotPresent(component)
        packageManager.addResolveInfoForIntent(
            Intent(MediaSessionService.SERVICE_INTERFACE).setPackage(app.packageName),
            ResolveInfo().apply { serviceInfo = playback },
        )
        service = Robolectric.buildService(PlaybackService::class.java).create()
        val instance = service.get()
        // Queue startup separately tests the platform notification handshake.
        ReflectionHelpers.getField<SettableFuture<Unit>>(instance, "platformCommandsReady").set(Unit)
        val binding = Intent(MediaSessionService.SERVICE_INTERFACE).setComponent(component)
        shadowOf(app).setComponentNameAndServiceForBindService(component, instance.onBind(binding))
        val appController = MediaSession.ControllerInfo.createTestOnlyControllerInfo(
            app.packageName, Process.myPid(), Process.myUid(), MediaLibraryInfo.VERSION_INT,
            MediaLibraryInfo.INTERFACE_VERSION, true, Bundle.EMPTY, true,
        )
        val session = checkNotNull(instance.onGetSession(appController))
        val ordered = (session.player as? DeviceVolumeSessionPlayer)?.wrappedPlayer ?: session.player
        player = (ordered as PlayOrderSessionPlayer).exoPlayer

        val wav = PcmFiles.wavBytes(IntArray(8_000 * 120), 8_000, 16, 1)
        originalFile = temporary.newFile("before.wav").apply { writeBytes(wav) }
        val newFile = temporary.newFile("after.wav").apply { writeBytes(wav) }
        original = AudioTrack(1, Uri.fromFile(originalFile).toString(), "Track", "", "", 120_000)
        moved = original.copy(contentUri = Uri.fromFile(newFile).toString())
        player.shuffleModeEnabled = true
        player.setMediaItemsInPlayOrder(
            listOf(original.toPlaybackMediaItem("first"), original.toPlaybackMediaItem("current"),
                original.toPlaybackMediaItem("last")),
            intArrayOf(2, 1, 0), 1, 5_000,
        )
        var connected = false
        controller = PlaybackController(app, onSnapshotChanged = { connected = it.isControllerReady })
        await("controller connection") { connected }
    }

    @After
    fun close() {
        if (::controller.isInitialized) controller.release()
        if (::service.isInitialized) service.destroy()
    }

    @Test
    fun `metadata and repeat events avoid queue walks only while the timeline and occurrence stay current`() {
        val listener = ReflectionHelpers.getField<Player.Listener>(controller, "playerListener")
        val counted = object : ForwardingPlayer(player) {
            var reads = 0
            override fun getMediaItemAt(index: Int): MediaItem {
                reads++
                return super.getMediaItemAt(index)
            }
        }
        fun publish(event: Int, expectedReads: Int): PlaybackSnapshot {
            counted.reads = 0
            listener.onEvents(counted, Player.Events(FlagSet.Builder().add(event).build()))
            assertEquals("event $event on ${player.mediaItemCount} entries", expectedReads, counted.reads)
            return ReflectionHelpers.getField(controller, "latestSnapshot")
        }

        for (size in listOf(3, 101, 1_000)) {
            val items = List(size) { original.toPlaybackMediaItem("entry-$it") }
            player.shuffleModeEnabled = true
            player.setMediaItemsInPlayOrder(items, IntArray(size) { size - 1 - it }, 1, 0)
            val first = publish(Player.EVENT_TIMELINE_CHANGED, size)
            assertEquals(size - 2, first.queueIndex)
            assertEquals("entry-1", first.queue[first.queueIndex].entryId)
            assertEquals(first.queue, publish(Player.EVENT_MEDIA_METADATA_CHANGED, 0).queue)
            assertEquals(first.queue, publish(Player.EVENT_MEDIA_ITEM_TRANSITION, 0).queue)

            player.seekTo(2, 0)
            val next = publish(Player.EVENT_MEDIA_ITEM_TRANSITION, size)
            assertEquals("entry-2", next.queue[next.queueIndex].entryId)
            player.shuffleModeEnabled = false
            assertEquals(2, publish(Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, size).queueIndex)

            // Same count, current index, shuffle and track ID. A different window still matters.
            player.replaceMediaItem(0, original.copy(title = "Edited").toPlaybackMediaItem("replacement"))
            val edited = publish(Player.EVENT_MEDIA_METADATA_CHANGED, size)
            assertEquals("Edited", edited.queue.first().title)
            assertEquals("replacement", edited.queue.first().entryId)
            player.replaceMediaItem(2, moved.toPlaybackMediaItem("entry-2"))
            val changedSource = publish(Player.EVENT_TIMELINE_CHANGED, size)
            assertEquals(moved.contentUri, changedSource.mediaUri)
            assertEquals("entry-2", changedSource.queueEntryId)
        }
    }

    @Test
    fun `a stopped current entry switches source without changing order or position`() {
        assertEquals(Player.STATE_IDLE, player.playbackState)
        handOff()
        assertEquals(moved.contentUri, currentUri())
        assertEquals(Player.STATE_IDLE, player.playbackState)
        assertQueue()
        assertEquals(5_000L, player.currentPosition)
    }

    @Test
    fun `stop and play reopen the transferred entry at its current position`() {
        startPlayback()
        handOff()
        player.pause()
        player.stop()
        main.idle()
        val position = player.currentPosition
        assertTrue(originalFile.delete())
        controller.togglePlayback()
        await("playback of the handed over file") { player.isPlaying }
        assertEquals(moved.contentUri, currentUri())
        assertQueue()
        assertTrue(player.currentPosition >= position)
    }

    @Test
    fun `handoff leaves the playing period and play intent intact`() {
        startPlayback()
        val before = player.currentTimeline.getUidOfPeriod(player.currentPeriodIndex)
        val position = player.currentPosition
        val playingChanges = mutableListOf<Boolean>()
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playingChanges += isPlaying
            }
        })
        handOff()
        // Let the playback thread apply the handoff and report back.
        shadowOf(player.playbackLooper).idle()
        main.idle()
        assertTrue(player.isPlaying)
        assertEquals("playback was interrupted", emptyList<Boolean>(), playingChanges)
        assertEquals(before, player.currentTimeline.getUidOfPeriod(player.currentPeriodIndex))
        assertTrue(player.currentPosition >= position)
        assertQueue()
    }

    @Test
    fun `a seek while paused can reopen the transferred source`() {
        startPlayback()
        handOff()
        player.pause()
        assertTrue(originalFile.delete())
        controller.seekTo(90_000, "current")
        await("paused seek in the handed over file") {
            player.playbackState == Player.STATE_READY && player.currentPosition >= 90_000
        }
        assertEquals(moved.contentUri, currentUri())
        assertFalse(player.playWhenReady)
        assertQueue()
    }

    private fun startPlayback() {
        player.prepare()
        player.play()
        await("initial playback") { player.isPlaying }
    }

    private fun handOff() {
        controller.syncLibrary(listOf(moved))
        main.idle()
        assertEquals(moved.contentUri, player.getMediaItemAt(0).localConfiguration?.uri.toString())
    }

    private fun currentUri() = player.currentMediaItem?.localConfiguration?.uri.toString()

    private fun assertQueue() {
        assertEquals("current", player.currentMediaItem?.queueEntryId())
        assertEquals(listOf(2, 1, 0), player.playOrder())
    }

    private fun await(description: String, ready: () -> Boolean) {
        repeat(300) {
            main.idleFor(Duration.ofMillis(2))
            player.playerError?.let { throw AssertionError(description, it) }
            if (ready()) return
            Thread.sleep(5)
        }
        throw AssertionError("Timed out waiting for $description")
    }
}
