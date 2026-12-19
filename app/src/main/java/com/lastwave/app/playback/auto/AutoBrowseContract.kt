package com.lastwave.app.playback.auto

import com.lastwave.app.playback.PlayableTrack
import java.security.MessageDigest

internal object AutoBrowseContract {
    const val ROOT = "auto:root"
    const val RECENT = "auto:recent"
    const val LIBRARY = "auto:library"
    const val SPEED_DIAL = "auto:speed-dial"
    const val PODCASTS = "auto:podcasts"
    const val SONGS = "auto:songs"
    const val DOWNLOADS = "auto:downloads"
    const val PLAYLISTS = "auto:playlists"
    const val ALBUMS = "auto:albums"
    const val ARTISTS = "auto:artists"
    const val PAGE_SIZE = 50
    const val MAX_PAGE_SIZE = 100
    val ROOT_TABS = listOf(
        RECENT to ("Recent" to "Resume your queue"),
        LIBRARY to ("Library" to "Songs, albums, artists and playlists"),
        SPEED_DIAL to ("Speed Dial" to "Liked songs and pinned playlists"),
        PODCASTS to ("Podcasts" to "Shows and episodes"),
    )

    fun <T> page(items: List<T>, page: Int, pageSize: Int): List<T> {
        if (page < 0 || pageSize <= 0) return emptyList()
        val size = pageSize.coerceAtMost(MAX_PAGE_SIZE)
        val start = page.toLong() * size
        if (start >= items.size) return emptyList()
        return items.subList(start.toInt(), minOf(start + size, items.size.toLong()).toInt())
    }

    // A library reorder must not make a stale car row play a different song.
    fun identity(track: PlayableTrack): String = key(
        track.videoId?.takeIf(String::isNotBlank)
            ?: track.playbackUrl?.takeIf(String::isNotBlank)
            ?: "${track.title}\u0000${track.artist}\u0000${track.album.orEmpty()}",
    )

    fun key(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8)).take(16)
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }
}
