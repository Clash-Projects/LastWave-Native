package com.lastwave.app.data.jellyfin

/**
 * Removes repeated songs from a Jellyfin playlist, keeping the first of each. A repeat is the same server item,
 * or the same title + artist + album (the same song added twice from different sources).
 * Returns how many entries were removed.
 */
suspend fun JellyfinRepository.removeDuplicates(playlistId: String): Int {
    val seen = HashSet<String>()
    var removed = 0
    for (e in playlistEntries(playlistId)) {
        val id = e.track.jellyfinItemIdOrNull()
        val key2 = com.lastwave.app.data.likes.likeKey(e.track.title, e.track.artist) + "|" + e.track.album.orEmpty().trim().lowercase()
        val dup = (id != null && !seen.add("id:$id")) or !seen.add("k:$key2")
        if (dup) {
            val entry = e.entryId ?: continue
            runCatching { removeFromPlaylist(playlistId, entry) }.onSuccess { removed++ }
        }
    }
    return removed
}
