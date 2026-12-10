package com.lastwave.app.playback

import com.lastwave.app.data.lyrics.LyricLine
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal class ColorOsLyrics {
    companion object {
        const val KEY = "lyricInfo"
        fun isSupportedDevice(manufacturer: String = android.os.Build.MANUFACTURER): Boolean =
            manufacturer.lowercase(java.util.Locale.ROOT).let {
                it.contains("oppo") || it.contains("oneplus") || it.contains("realme")
            }

        fun lrcOf(lines: List<LyricLine>): String? = OriginOsMusicCard.lrcOf(
            lines.filter { it.text.isNotBlank() }.sortedBy { it.timeMs },
        )
    }

    data class Token(val key: String, val generation: Long)
    private var token: Token? = null
    private var generation = 0L
    private var lrc: String? = null

    fun select(track: PlayableTrack?): Token? {
        val key = track?.let {
            it.internalTrackId ?: it.videoId
                ?: it.playbackUrl?.let { url -> "url:${com.lastwave.app.playback.auto.AutoBrowseContract.key(url)}" }
                ?: "${it.title}|${it.artist}|${it.durationMs}"
        }
        if (key != token?.key) {
            generation++
            token = key?.let { Token(it, generation) }
            lrc = null
        }
        return token
    }

    fun accept(expected: Token, value: String?): Boolean {
        if (expected != token) return false
        lrc = value?.takeIf { it.length <= 120_000 }
        return true
    }

    fun payload(track: PlayableTrack?, provider: String): String? {
        val current = token ?: return null
        track ?: return null
        return buildJsonObject {
            put("songName", track.title)
            put("artist", track.artist)
            put("songId", track.internalTrackId ?: track.videoId ?: current.key)
            put("trackKey", current.key)
            put("sessionGeneration", current.generation)
            put("provider", provider)
            put("lyricType", 0)
            put("lyric", lrc.orEmpty())
            put("noLyric", lrc == null)
        }.toString()
    }
}
