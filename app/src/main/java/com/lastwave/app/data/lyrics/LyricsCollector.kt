package com.lastwave.app.data.lyrics

import com.lastwave.app.BuildConfig
import com.lastwave.app.data.local.SettingsPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Shares what other providers found with the LastWave lyrics catalogue (clashgram.org): the
 * recording's ISRC, and the synced lyrics. The server only fills gaps (an ISRC where a track has
 * none, lyrics where a song is missing) and counts this against the same per-IP limit as lookups,
 * so the app sends at most one push per song per session and never retries.
 */
@Singleton
class LyricsCollector @Inject constructor(
    private val http: OkHttpClient,
    private val settingsPreferences: SettingsPreferences,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sent = object : LinkedHashMap<String, Boolean>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, Boolean>): Boolean = size > 2000
    }

    fun offer(
        title: String,
        artist: String,
        album: String?,
        durationSeconds: Int?,
        isrc: String?,
        result: LyricsResult?,
    ) {
        val durationMs = (durationSeconds ?: 0) * 1000L
        if (title.isBlank() || artist.isBlank() || durationMs <= 0) return
        val lyrics = (result as? LyricsResult.Success)?.takeIf { isShareable(it) }
        val cleanIsrc = isrc?.trim()?.uppercase()?.takeIf { ISRC.matches(it) }
        if (lyrics == null && cleanIsrc == null) return
        val key = "${title.lowercase()}|${artist.lowercase()}|${durationSeconds}"
        synchronized(sent) {
            if (sent.containsKey(key)) return
            sent[key] = true
        }
        scope.launch {
            // Off in Settings → Lyrics → Contribute lyrics.
            if (!settingsPreferences.settings.first().contributeLyrics) return@launch
            runCatching {
                val body = payload(title, artist, album, durationMs, cleanIsrc, lyrics).toString()
                    .toRequestBody("application/json".toMediaType())
                val request = Request.Builder()
                    .url(COLLECT_URL)
                    .header("User-Agent", "LastWave-Native/${BuildConfig.VERSION_NAME}")
                    .post(body)
                    .build()
                http.newCall(request).execute().close()
            }
        }
    }

    /** Synced lyrics from an online provider; local files and LastWave's own answers stay out. */
    private fun isShareable(r: LyricsResult.Success): Boolean {
        if (!r.isSynced || r.isInstrumental || r.lines.isEmpty()) return false
        val src = r.source.orEmpty().lowercase()
        return LOCAL_OR_OWN.none { src.contains(it) }
    }

    private fun payload(
        title: String,
        artist: String,
        album: String?,
        durationMs: Long,
        isrc: String?,
        lyrics: LyricsResult.Success?,
    ): JsonObject = buildJsonObject {
        put("title", title)
        put("artist", artist)
        album?.takeIf { it.isNotBlank() }?.let { put("album", it) }
        put("durationMs", durationMs)
        isrc?.let { put("isrc", it) }
        if (lyrics != null) {
            putJsonArray("lines") {
                for (line in lyrics.lines) {
                    if (line.text.isBlank()) continue
                    addJsonObject {
                        put("start", line.timeMs.coerceAtLeast(0))
                        if (line.durationMs > 0) put("end", line.timeMs + line.durationMs)
                        put("text", line.text)
                        put("isBg", line.syllables.isNotEmpty() && line.syllables.all { it.isBackground })
                        if (lyrics.isWordSynced && line.syllables.isNotEmpty()) {
                            putJsonArray("words") {
                                for (s in line.syllables) {
                                    addJsonObject {
                                        put("text", s.text)
                                        put("start", s.timeMs.coerceAtLeast(0))
                                        if (s.durationMs > 0) put("end", s.timeMs + s.durationMs)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private companion object {
        const val COLLECT_URL = "https://clashgram.org/v1/collect"
        val ISRC = Regex("^[A-Z]{2}[A-Z0-9]{3}[0-9]{7}$")
        val LOCAL_OR_OWN = listOf("local", "downloaded", "embedded", "lastwave")
    }
}
