package io.github.sumirenokai.vesqen.library

import android.database.sqlite.SQLiteDatabase

internal const val PLAYLIST_ITEMS_TABLE = "library_playlist_items"
internal const val PLAYLIST_ITEM_PLAYLIST_ID = "playlist_id"
internal const val PLAYLIST_ITEM_TRACK_ID = "track_id"
internal const val PLAYLIST_ITEM_POSITION = "position"
internal const val PLAYLIST_ITEM_ADDED_AT_MS = "added_at_ms"

/** All reads and writes here run in the caller's playlist edit transaction. */
internal fun SQLiteDatabase.savePlaylistOrder(playlistId: Long, requested: List<Long>) {
    val current = playlistPositions(playlistId)
    mergeLibraryOrder(current.keys.toList(), requested).forEachIndexed { index, trackId ->
        if (current[trackId] != index) setPlaylistPosition(playlistId, trackId, index)
    }
}

internal fun SQLiteDatabase.normalizePlaylistPositions(playlistId: Long) {
    playlistPositions(playlistId).entries.forEachIndexed { index, (trackId, position) ->
        if (position != index) setPlaylistPosition(playlistId, trackId, index)
    }
}

private fun SQLiteDatabase.playlistPositions(playlistId: Long): Map<Long, Int> = query(
    PLAYLIST_ITEMS_TABLE,
    arrayOf(PLAYLIST_ITEM_TRACK_ID, PLAYLIST_ITEM_POSITION),
    "$PLAYLIST_ITEM_PLAYLIST_ID = ?",
    arrayOf(playlistId.toString()),
    null,
    null,
    "$PLAYLIST_ITEM_POSITION ASC, $PLAYLIST_ITEM_ADDED_AT_MS ASC, $PLAYLIST_ITEM_TRACK_ID ASC",
).use { cursor ->
    buildMap {
        while (cursor.moveToNext()) put(cursor.getLong(0), cursor.getInt(1))
    }
}

/**
 * The two visible neighbors occupy exactly two slots, just as in a drag. Other slots can
 * contain hidden songs or gaps left by a merge. A missing or already reversed pair is stale.
 */
internal fun SQLiteDatabase.swapPlaylistPositions(playlistId: Long, earlierTrackId: Long, laterTrackId: Long): Boolean {
    fun position(trackId: Long): Int? = query(
        PLAYLIST_ITEMS_TABLE,
        arrayOf(PLAYLIST_ITEM_POSITION),
        "$PLAYLIST_ITEM_PLAYLIST_ID = ? AND $PLAYLIST_ITEM_TRACK_ID = ?",
        arrayOf(playlistId.toString(), trackId.toString()),
        null,
        null,
        null,
    ).use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else null }

    val earlier = position(earlierTrackId) ?: return false
    val later = position(laterTrackId) ?: return false
    if (earlier >= later) return false
    setPlaylistPosition(playlistId, earlierTrackId, later)
    setPlaylistPosition(playlistId, laterTrackId, earlier)
    return true
}

private fun SQLiteDatabase.setPlaylistPosition(playlistId: Long, trackId: Long, position: Int) {
    execSQL(
        "UPDATE $PLAYLIST_ITEMS_TABLE SET $PLAYLIST_ITEM_POSITION = ? " +
            "WHERE $PLAYLIST_ITEM_PLAYLIST_ID = ? AND $PLAYLIST_ITEM_TRACK_ID = ?",
        arrayOf<Any>(position, playlistId, trackId),
    )
}
