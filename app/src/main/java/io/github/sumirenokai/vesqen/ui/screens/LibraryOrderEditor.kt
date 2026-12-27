package io.github.sumirenokai.vesqen.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.sumirenokai.vesqen.library.AudioTrack

/** One in-progress edit of a playlist or Favorites. A null playlist ID names Favorites. */
internal class LibraryOrderEditor {
    private enum class Phase { EDITING, SAVING, FAILED, AWAITING_PROJECTION }

    private var playlistId: Long? = null
    private var phase by mutableStateOf(Phase.EDITING)
    var tracks by mutableStateOf<List<AudioTrack>?>(null)
        private set

    val editing get() = tracks != null
    val saveFailed get() = phase == Phase.FAILED
    val awaitingProjection get() = phase == Phase.AWAITING_PROJECTION
    val saving get() = phase == Phase.SAVING || awaitingProjection

    fun begin(playlistId: Long?, tracks: List<AudioTrack>) {
        if (editing) return
        this.playlistId = playlistId
        this.tracks = tracks
        phase = Phase.EDITING
    }

    fun reorder(tracks: List<AudioTrack>) {
        if (editing && !saving) this.tracks = tracks
    }

    fun cancel() {
        if (!saving) clear()
    }

    suspend fun save(saveOrder: suspend (Long?, List<Long>) -> Boolean) {
        val current = tracks ?: return
        if (saving) return
        phase = Phase.SAVING
        try {
            phase = if (saveOrder(playlistId, current.map(AudioTrack::id))) Phase.AWAITING_PROJECTION else Phase.FAILED
        } finally {
            // Cancellation must release the controls without claiming the order was saved.
            if (phase == Phase.SAVING) phase = Phase.EDITING
        }
    }

    /** Keep the edited rows visible until the projection contains the committed order. */
    fun projectionReady() {
        if (awaitingProjection) clear()
    }

    private fun clear() {
        playlistId = null
        tracks = null
        phase = Phase.EDITING
    }
}
