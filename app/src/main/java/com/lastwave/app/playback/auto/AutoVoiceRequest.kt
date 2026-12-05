package com.lastwave.app.playback.auto

import android.os.Bundle
import android.provider.MediaStore

internal data class AutoVoiceRequest(
    val query: String,
    val focus: Focus,
    val title: String,
    val artist: String,
    val album: String,
    val playlist: String,
) {
    enum class Focus { ANY, SONG, ARTIST, ALBUM, PLAYLIST }

    companion object {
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
                else -> Focus.ANY
            }
            val fallback = when (focus) {
                Focus.ARTIST -> artist
                Focus.ALBUM -> album
                Focus.PLAYLIST -> playlist
                else -> listOf(title, artist, album).filter(String::isNotEmpty).joinToString(" ")
            }
            return AutoVoiceRequest(query?.trim().orEmpty().ifBlank { fallback }, focus, title, artist, album, playlist)
        }
    }
}
