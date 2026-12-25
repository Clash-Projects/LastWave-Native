package com.lastwave.app.playback.auto

import android.os.Bundle
import android.provider.MediaStore
import com.lastwave.app.playback.PlayableTrack

internal data class AutoVoiceRequest(
    val query: String,
    val focus: Focus,
    val title: String,
    val artist: String,
    val album: String,
    val playlist: String,
) {
    enum class Focus { ANY, SONG, ARTIST, ALBUM, PLAYLIST, GENRE }

    /** "Play my downloads". */
    val wantsDownloads: Boolean
        get() = query.lowercase().removePrefix("my ").removeSuffix(" music").removeSuffix(" songs") in DOWNLOAD_WORDS

    companion object {
        private val DOWNLOAD_WORDS = setOf("downloads", "downloaded", "offline")

        /** The driver's own copy when it is the song they named, else the best online match. */
        fun bestSong(request: AutoVoiceRequest, local: List<PlayableTrack>, online: List<PlayableTrack>): PlayableTrack? {
            fun PlayableTrack.isNamed() = title.equals(request.title.ifEmpty { request.query }, true) ||
                (request.query.contains(title, true) && request.query.contains(artist, true))
            return local.firstOrNull { it.isNamed() } ?: online.firstOrNull() ?: local.firstOrNull()
        }

        fun from(query: String?, extras: Bundle?): AutoVoiceRequest {
            fun extra(key: String): String = extras?.getString(key)?.trim().orEmpty()
            val title = extra(MediaStore.EXTRA_MEDIA_TITLE)
            val artist = extra(MediaStore.EXTRA_MEDIA_ARTIST)
            val album = extra(MediaStore.EXTRA_MEDIA_ALBUM)
            val playlist = extra("android.intent.extra.playlist")
            val focus = when (extra(MediaStore.EXTRA_MEDIA_FOCUS).substringAfterLast('/')) {
                "audio" -> Focus.SONG
                "artist" -> Focus.ARTIST
                "album" -> Focus.ALBUM
                "playlist" -> Focus.PLAYLIST
                "genre" -> Focus.GENRE
                else -> Focus.ANY
            }
            val fallback = when (focus) {
                Focus.ARTIST -> artist
                Focus.ALBUM -> album
                Focus.PLAYLIST -> playlist
                Focus.GENRE -> extra(MediaStore.EXTRA_MEDIA_GENRE)
                else -> listOf(title, artist, album).filter(String::isNotEmpty).joinToString(" ")
            }
            return AutoVoiceRequest(query?.trim().orEmpty().ifBlank { fallback }, focus, title, artist, album, playlist)
        }
    }
}
