package com.lastwave.app.data.jellyfin

import com.lastwave.app.data.jellyfin.download.COLLECTION_PLAYLIST
import com.lastwave.app.data.jellyfin.download.JellyDownloads
import com.lastwave.app.playback.PlayableTrack
import kotlinx.coroutines.flow.first

/** Search that needs no server: matches the songs, albums and playlists downloaded to this phone. */
suspend fun offlineHits(downloads: JellyDownloads, q: String): SearchHits {
    val term = q.trim()
    val tracks = downloads.downloadedEntities()
        .filter { it.title.contains(term, true) || it.artist.contains(term, true) || it.album.orEmpty().contains(term, true) }
        .mapNotNull { e ->
            val uri = downloads.localUri(e.itemId) ?: return@mapNotNull null
            PlayableTrack(
                title = e.title, artist = e.artist.ifBlank { e.albumArtist.orEmpty() }.ifBlank { "Unknown artist" }, album = e.album,
                artworkUrl = downloads.localCover(e.albumId ?: e.itemId), internalTrackId = JELLYFIN_TRACK_PREFIX + e.itemId,
                playbackUrl = uri, durationMs = e.durationMs, trackNumber = e.trackNumber,
            )
        }
    val cols = downloads.collections.first()
        .filter { it.name.contains(term, true) || it.subtitle.orEmpty().contains(term, true) }
        .map {
            JfItem(
                id = it.id, name = it.name, albumArtist = it.subtitle,
                type = if (it.type == COLLECTION_PLAYLIST) "Playlist" else "MusicAlbum",
            )
        }
    return SearchHits(
        albums = cols.filter { it.type == "MusicAlbum" },
        playlists = cols.filter { it.type == "Playlist" },
        tracks = tracks,
    )
}
