package com.lastwave.app.data.playlist

/** Adds to one playlist that make it the queue's swipe-to-add target. */
const val QUICK_PLAYLIST_THRESHOLD = 3

/**
 * Per-playlist add counts, stored as "id:count,id:count" in one preference so
 * the count and the quick-playlist pick update in a single DataStore edit.
 */
object QuickPlaylistCounts {
    fun decode(raw: String?): Map<Long, Int> = raw.orEmpty().split(',').mapNotNull { entry ->
        val (id, count) = entry.split(':').takeIf { it.size == 2 } ?: return@mapNotNull null
        (id.toLongOrNull() ?: return@mapNotNull null) to (count.toIntOrNull() ?: return@mapNotNull null)
    }.toMap()

    fun encode(counts: Map<Long, Int>): String = counts.entries.joinToString(",") { "${it.key}:${it.value}" }

    /**
     * Counts one add to [playlistId]. Returns the new counts and whether this add
     * is the one that reaches the threshold. Only the crossing promotes: later adds
     * to an old favourite must not undo a quick playlist the user chose with "Change".
     */
    fun record(counts: Map<Long, Int>, playlistId: Long): Pair<Map<Long, Int>, Boolean> {
        val next = (counts[playlistId] ?: 0) + 1
        return (counts + (playlistId to next)) to (next == QUICK_PLAYLIST_THRESHOLD)
    }
}
