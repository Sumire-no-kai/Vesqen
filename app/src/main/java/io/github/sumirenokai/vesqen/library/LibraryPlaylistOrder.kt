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
 * the pair is reversed, or another song has come between them. Only the neighbors and the rows between
 * them are read, as a playlist can be long and this runs for every step.
 */
internal fun SQLiteDatabase.swapPlaylistPositions(playlistId: Long, shown: List<Long>): Boolean {
    val earlier = playlistPosition(playlistId, shown.first()) ?: return false
    val later = playlistPosition(playlistId, shown.last()) ?: return false
    if (earlier >= later) return false
    val hidden = shown.subList(1, shown.lastIndex).toHashSet()
    if (playlistTracksBetween(playlistId, earlier, later).any { it !in hidden }) return false
    setPlaylistPosition(playlistId, shown.first(), later)
    setPlaylistPosition(playlistId, shown.last(), earlier)
    return true
}

private fun SQLiteDatabase.playlistPosition(playlistId: Long, trackId: Long): Int? = query(
    PLAYLIST_ITEMS_TABLE,
    arrayOf(PLAYLIST_ITEM_POSITION),
    "$PLAYLIST_ITEM_PLAYLIST_ID = ? AND $PLAYLIST_ITEM_TRACK_ID = ?",
    arrayOf(playlistId.toString(), trackId.toString()),
    null,
    null,
    null,
).use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else null }

/** In no particular order. */
private fun SQLiteDatabase.playlistTracksBetween(playlistId: Long, earlier: Int, later: Int): List<Long> = query(
    PLAYLIST_ITEMS_TABLE,
    arrayOf(PLAYLIST_ITEM_TRACK_ID),
    "$PLAYLIST_ITEM_PLAYLIST_ID = ? AND $PLAYLIST_ITEM_POSITION > ? AND $PLAYLIST_ITEM_POSITION < ?",
    arrayOf(playlistId.toString(), earlier.toString(), later.toString()),
    null,
    null,
    null,
).use { cursor ->
    buildList(cursor.count) {
        while (cursor.moveToNext()) add(cursor.getLong(0))
    }
}

private fun SQLiteDatabase.setPlaylistPosition(playlistId: Long, trackId: Long, position: Int) {
    execSQL(
        "UPDATE $PLAYLIST_ITEMS_TABLE SET $PLAYLIST_ITEM_POSITION = ? " +
            "WHERE $PLAYLIST_ITEM_PLAYLIST_ID = ? AND $PLAYLIST_ITEM_TRACK_ID = ?",
        arrayOf<Any>(position, playlistId, trackId),
    )
}
