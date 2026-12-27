package io.github.sumirenokai.vesqen.ui.screens

class PlaylistActions(
    val create: (name: String) -> Unit = {},
    val rename: (playlistId: Long, name: String) -> Unit = { _, _ -> },
    val delete: (playlistId: Long) -> Unit = {},
    val addTrack: (playlistId: Long, trackId: Long) -> Unit = { _, _ -> },
    val removeTrack: (playlistId: Long, trackId: Long) -> Unit = { _, _ -> },
    /** Swaps two neighbors, given as [io.github.sumirenokai.vesqen.library.LibraryPlaylist.neighbors]. */
    val swapTracks: (playlistId: Long, shown: List<Long>) -> Unit = { _, _ -> },
    val saveOrder: suspend (playlistId: Long?, trackIds: List<Long>) -> Boolean = { _, _ -> false },
)
