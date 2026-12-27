package io.github.sumirenokai.vesqen.playback

import io.github.sumirenokai.vesqen.library.LibraryCatalogStore
import io.github.sumirenokai.vesqen.library.TrackPlaybackHistory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

/**
 * Application-lifetime, service-fed listening-history writer.
 *
 * The bounded channel preserves the order of retained transitions, database work stays off the
 * playback thread, and a failed write is isolated so it cannot interrupt playback or disable
 * later history updates.
 */
internal class PlaybackHistoryRecorder(
    scope: CoroutineScope,
    private val backend: PlaybackHistoryBackend,
    private val clock: () -> Long = System::currentTimeMillis,
    requestCapacity: Int = PLAYBACK_HISTORY_REQUEST_CAPACITY,
) {
    /** [store] is the application's one database helper (#165), shared with the catalogs. */
    constructor(
        store: LibraryCatalogStore,
        scope: CoroutineScope,
        clock: () -> Long = System::currentTimeMillis,
    ) : this(
        scope = scope,
        backend = AndroidPlaybackHistoryBackend(store),
        clock = clock,
    )

    private val requests = Channel<PlaybackHistoryRequest>(
        capacity = requestCapacity.also { require(it > 0) },
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    private val _recordedUpdates = MutableSharedFlow<TrackPlaybackHistory>(
        extraBufferCapacity = requestCapacity,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val recordedUpdates = _recordedUpdates.asSharedFlow()

    init {
        scope.launch(Dispatchers.IO) {
            for (request in requests) {
                try {
                    backend.recordPlayback(request.trackId, request.playedAtMs, request.catalogGeneration)?.let { update ->
                        // UI refresh is secondary to the durable write. A slow catalog screen
                        // must never suspend this application-lifetime writer and cause the
                        // playback-facing request queue to overflow.
                        _recordedUpdates.tryEmit(update)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Listening history is secondary state. A locked/corrupt store must never
                    // take down the MediaSession or prevent a later transition from retrying.
                }
            }
        }
    }

    fun recordPlayback(trackId: Long) {
        // Playback callbacks must never wait for SQLite. Under an extreme transition flood the
        // oldest pending history event is dropped so memory stays bounded and recent listens can
        // still be recorded once the backend catches up.
        requests.trySend(PlaybackHistoryRequest(trackId, backend.catalogGeneration, clock()))
    }
}

internal const val PLAYBACK_HISTORY_REQUEST_CAPACITY = 64

internal interface PlaybackHistoryBackend {
    val catalogGeneration: Int
    suspend fun recordPlayback(trackId: Long, playedAtMs: Long, catalogGeneration: Int): TrackPlaybackHistory?
}

private class AndroidPlaybackHistoryBackend(private val store: LibraryCatalogStore) : PlaybackHistoryBackend {
    override val catalogGeneration: Int get() = store.rebuilds.value

    override suspend fun recordPlayback(trackId: Long, playedAtMs: Long, catalogGeneration: Int): TrackPlaybackHistory? =
        store.recordPlayback(trackId, playedAtMs, catalogGeneration)
}

private data class PlaybackHistoryRequest(
    val trackId: Long,
    val catalogGeneration: Int,
    val playedAtMs: Long,
)
