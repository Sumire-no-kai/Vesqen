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
 * [shown] is the part of the playlist the person saw: two visible neighbors at its ends and the hidden
 * songs between them. The neighbors trade slots, just as in a drag, and every other slot stays,
 * gaps left by a merge included. The move is stale, and changes nothing, once either neighbor is gone,
 * the pair is reversed, or another song has come between them.
 */
internal fun SQLiteDatabase.swapPlaylistPositions(playlistId: Long, shown: List<Long>): Boolean {
    val current = playlistPositions(playlistId)
    val earlier = current[shown.first()] ?: return false
    val later = current[shown.last()] ?: return false
    if (earlier >= later) return false
    if (current.any { (trackId, position) -> position > earlier && position < later && trackId !in shown }) return false
    setPlaylistPosition(playlistId, shown.first(), later)
    setPlaylistPosition(playlistId, shown.last(), earlier)
    return true
}

private fun SQLiteDatabase.setPlaylistPosition(playlistId: Long, trackId: Long, position: Int) {
    execSQL(
        "UPDATE $PLAYLIST_ITEMS_TABLE SET $PLAYLIST_ITEM_POSITION = ? " +
            "WHERE $PLAYLIST_ITEM_PLAYLIST_ID = ? AND $PLAYLIST_ITEM_TRACK_ID = ?",
        arrayOf<Any>(position, playlistId, trackId),
    )
}
