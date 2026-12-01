package com.lastwave.wear.network

import com.lastwave.core.sync.WearLyricLine
import com.lastwave.core.sync.WearLyricsPayload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
private data class WearLrclibRecord(
    @SerialName("trackName") val trackName: String? = null,
    @SerialName("artistName") val artistName: String? = null,
    val duration: Double? = null,
    val instrumental: Boolean? = false,
    val plainLyrics: String? = null,
    val syncedLyrics: String? = null,
)

/**
 * Direct LRCLIB lyrics client for standalone Wear OS playback over Wi-Fi/LTE.
 */
class WatchLyricsClient(
    private val okHttpClient: OkHttpClient,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    suspend fun fetchLyrics(
        songId: String,
        title: String,
        artist: String,
        album: String? = null,
        durationSec: Int? = null,
    ): WearLyricsPayload = withContext(Dispatchers.IO) {
        if (title.isBlank()) return@withContext WearLyricsPayload(songId = songId)

        val cleanedTitle = cleanTitle(title)
        val cleanedArtist = cleanArtist(artist)
        val attempts = listOf(
            Triple(title, artist, album to durationSec),
            Triple(title, artist, null to durationSec),
            Triple(cleanedTitle, cleanedArtist, null to durationSec),
            Triple(cleanedTitle, cleanedArtist, null to null),
        )

        var record: WearLrclibRecord? = null
        for ((t, a, params) in attempts) {
            if (a.isBlank()) continue
            val hit = getExact(t, a, params.first, params.second)
            if (hit != null && (!hit.syncedLyrics.isNullOrBlank() || !hit.plainLyrics.isNullOrBlank() || hit.instrumental == true)) {
                record = hit
                break
            }
        }

        if (record == null) {
            record = search(cleanedTitle, cleanedArtist, durationSec)
        }

        if (record == null) {
            return@withContext WearLyricsPayload(songId = songId)
        }

        val parsedLines = parseLrc(record.syncedLyrics)
        WearLyricsPayload(
            songId = songId,
            isSynced = parsedLines.isNotEmpty(),
            lines = parsedLines,
            plainLyrics = record.plainLyrics,
            isInstrumental = record.instrumental == true,
            source = "LRCLIB",
        )
    }

    private fun getExact(
        title: String,
        artist: String,
        album: String?,
        durationSec: Int?,
    ): WearLrclibRecord? {
        val builder = "https://lrclib.net/api/get".toHttpUrlOrNull()?.newBuilder() ?: return null
        builder.addQueryParameter("track_name", title.trim())
        builder.addQueryParameter("artist_name", artist.trim())
        if (!album.isNullOrBlank()) builder.addQueryParameter("album_name", album.trim())
        if (durationSec != null && durationSec > 0) builder.addQueryParameter("duration", durationSec.toString())

        val req = Request.Builder()
            .url(builder.build())
            .header("User-Agent", USER_AGENT)
            .build()

        return runCatching {
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string() ?: return@use null
                json.decodeFromString<WearLrclibRecord>(body)
            }
        }.getOrNull()
    }

    private fun search(title: String, artist: String, durationSec: Int?): WearLrclibRecord? {
        val builder = "https://lrclib.net/api/search".toHttpUrlOrNull()?.newBuilder() ?: return null
        builder.addQueryParameter("q", "$artist $title".trim())
        val req = Request.Builder()
            .url(builder.build())
            .header("User-Agent", USER_AGENT)
            .build()

        return runCatching {
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string() ?: return@use null
                val candidates = json.decodeFromString<List<WearLrclibRecord>>(body)
                    .filter { !it.syncedLyrics.isNullOrBlank() || !it.plainLyrics.isNullOrBlank() || it.instrumental == true }
                if (durationSec != null && durationSec > 0) {
                    candidates.minByOrNull { rec ->
                        val d = rec.duration ?: durationSec.toDouble()
                        kotlin.math.abs(d - durationSec)
                    }
                } else {
                    candidates.firstOrNull()
                }
            }
        }.getOrNull()
    }

    companion object {
        private const val USER_AGENT = "LastWave-Wear/2.0 (https://github.com/clash-projects/lastwave)"
        private val LRC_LINE_REGEX = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]\s*(.*)""")
        private val PAREN_NOISE = Regex("""\s*[\(\[](?:official\s*(?:music\s*)?video|audio|lyric\s*video|feat\.?[^\)\]]*)[\)\]]""", RegexOption.IGNORE_CASE)

        internal fun parseLrc(raw: String?): List<WearLyricLine> {
            if (raw.isNullOrBlank()) return emptyList()
            val out = mutableListOf<WearLyricLine>()
            for (line in raw.lines()) {
                val match = LRC_LINE_REGEX.matchEntire(line.trim()) ?: continue
                val min = match.groupValues[1].toLongOrNull() ?: continue
                val sec = match.groupValues[2].toLongOrNull() ?: continue
                val fracRaw = match.groupValues[3]
                val millis = when (fracRaw.length) {
                    0 -> 0L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fracRaw.take(3).toLongOrNull() ?: 0L
                }
                val text = match.groupValues[4].trim()
                if (text.isBlank()) continue
                out.add(WearLyricLine(timeMs = (min * 60L + sec) * 1000L + millis, text = text))
            }
            return out.sortedBy { it.timeMs }
        }

        private fun cleanTitle(title: String): String =
            PAREN_NOISE.replace(title, "").trim().ifBlank { title.trim() }

        private fun cleanArtist(artist: String): String =
            artist.substringBefore(",").substringBefore("&").trim().ifBlank { artist.trim() }
    }
}
