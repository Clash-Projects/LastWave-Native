package com.lastwave.app.data.lyrics

import com.lastwave.app.data.artwork.awaitSuccessfulBodyOrNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class PaxsenixSearchResult(
    val id: String,
    val songName: String? = null,
    val trackName: String? = null,
    val artistName: String? = null,
    val duration: Int? = null,
) {
    val displayName: String get() = trackName ?: songName ?: ""
    val displayArtist: String get() = artistName ?: ""
}

@Serializable
private data class PaxsenixLyricsResponse(
    val type: String? = null,
    val content: List<PaxsenixContent> = emptyList(),
    val elrc: String? = null,
    val elrcMultiPerson: String? = null,
    val ttmlContent: String? = null,
    val plain: String? = null,
)

@Serializable
private data class PaxsenixContent(
    val timestamp: Long = 0L,
    val endtime: Long = 0L,
    val text: List<PaxsenixWord> = emptyList(),
    val background: Boolean = false,
    val oppositeTurn: Boolean = false,
)

@Serializable
private data class PaxsenixWord(
    val text: String,
    val timestamp: Long = 0L,
    val endtime: Long = 0L,
    val part: Boolean = false,
)

@Singleton
class PaxsenixLyricsApi @Inject constructor(okHttpClient: OkHttpClient) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }
    private val http = okHttpClient.newBuilder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.SECONDS)
        .build()

    suspend fun fetchLyrics(
        title: String,
        artist: String,
        durationSeconds: Int?,
        album: String?,
    ): LyricsResult.Success? = withContext(Dispatchers.IO) {
        val cleanedTitle = cleanTitle(title)
        val cleanedArtist = cleanArtist(artist)
        val queries = buildList {
            add("$cleanedTitle $cleanedArtist")
            add(cleanedTitle)
            if (!album.isNullOrBlank()) add("$cleanedTitle $cleanedArtist $album")
        }
        var matches = emptyList<Pair<PaxsenixSearchResult, Double>>()
        for (query in queries) {
            if (matches.isEmpty()) {
                val results = search(query)
                if (results.isNotEmpty()) matches = scoreResults(results, title, artist, durationSeconds ?: 0)
            }
        }
        if (matches.isEmpty()) return@withContext null

        coroutineScope {
            val pending = matches.take(5).map { (track, _) ->
                async {
                    val result = try {
                        fetchLyricsForTrack(track.id)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        null
                    }
                    track to result
                }
            }.toMutableList()
            var lineFallback: LyricsResult.Success? = null
            try {
                while (pending.isNotEmpty()) {
                    val (job, pair) = select<Pair<kotlinx.coroutines.Deferred<Pair<PaxsenixSearchResult, LyricsResult.Success?>>, Pair<PaxsenixSearchResult, LyricsResult.Success?>>> {
                        pending.forEach { deferred -> deferred.onAwait { deferred to it } }
                    }
                    pending.remove(job)
                    val result = pair.second ?: continue
                    if (result.isWordSynced) return@coroutineScope result
                    if (lineFallback == null) lineFallback = result
                }
                lineFallback
            } finally {
                pending.forEach { it.cancel() }
            }
        }
    }

    private suspend fun search(query: String): List<PaxsenixSearchResult> {
        val url = "https://lyrics.paxsenix.org/apple-music/search".toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("q", query)
            ?.build() ?: return emptyList()
        val request = Request.Builder().url(url).header("User-Agent", "LastWave-Android/1.0").get().build()
        return try {
            val body = http.newCall(request).awaitSuccessfulBodyOrNull() ?: return emptyList()
            json.decodeFromString<List<PaxsenixSearchResult>>(body)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun scoreResults(
        results: List<PaxsenixSearchResult>,
        title: String,
        artist: String,
        durationSeconds: Int,
    ): List<Pair<PaxsenixSearchResult, Double>> {
        val durationMs = durationSeconds * 1000L
        val cleanup = Regex("""\s*\(.*?\)|\s*\[.*?\]""")
        val wantedTitle = title.replace(cleanup, "").lowercase(Locale.ROOT).trim()
        val wantedArtist = cleanArtist(artist).lowercase(Locale.ROOT)
        val targetMixed = title.contains("mixed", ignoreCase = true)
        val targetRemix = title.contains("remix", ignoreCase = true)
        return results.map { result ->
            var score = 0.0
            result.duration?.let { duration ->
                val diff = abs(duration.toLong() - durationMs)
                score += when {
                    diff <= 2_000L -> 100.0
                    diff <= 5_000L -> 50.0
                    diff <= 10_000L -> 10.0
                    else -> -50.0
                }
            }
            val resultTitle = result.displayName.replace(cleanup, "").lowercase(Locale.ROOT).trim()
            when {
                resultTitle == wantedTitle -> score += 80.0
                resultTitle.contains(wantedTitle) || wantedTitle.contains(resultTitle) -> score += 40.0
            }
            if (result.displayName.contains("mixed", ignoreCase = true) && !targetMixed) score -= 60.0
            if (result.displayName.contains("remix", ignoreCase = true) && !targetRemix) score -= 40.0
            val resultArtist = result.displayArtist.lowercase(Locale.ROOT)
            when {
                resultArtist.contains(wantedArtist) -> score += 50.0
                else -> {
                    val words = wantedArtist.split(Regex("\\s+")).filter { it.length > 2 }
                    if (words.any { resultArtist.contains(it) }) score += 25.0
                }
            }
            result to score
        }.sortedByDescending { it.second }.filter { it.second > 0 }.take(10)
    }

    private suspend fun fetchLyricsForTrack(id: String): LyricsResult.Success? {
        val url = "https://lyrics.paxsenix.org/apple-music/lyrics".toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("id", id)
            ?.build() ?: return null
        val request = Request.Builder().url(url).header("User-Agent", "LastWave-Android/1.0").get().build()
        val body = http.newCall(request).awaitSuccessfulBodyOrNull() ?: return null
        val response = json.decodeFromString<PaxsenixLyricsResponse>(body)
        response.ttmlContent?.takeIf { it.isNotBlank() }?.let { ttml ->
            val lines = runCatching { TtmlParser.parse(ttml) }.getOrDefault(emptyList())
            if (lines.isNotEmpty()) return syncedResult(lines)
        }
        response.elrcMultiPerson?.takeIf { it.isNotBlank() }?.let { return parseLrcOrPlain(it) }
        response.elrc?.takeIf { it.isNotBlank() }?.let { return parseLrcOrPlain(it) }
        response.plain?.takeIf { it.isNotBlank() }?.let { return plainResult(it) }
        if (response.content.isEmpty()) return null

        if (!response.type.equals("Syllable", ignoreCase = true)) {
            val timed = response.content.any { it.timestamp > 0L }
            val lines = response.content.mapNotNull { item ->
                val text = item.text.joinedLineText()
                if (text.isBlank()) return@mapNotNull null
                LyricLine(
                    timeMs = item.timestamp,
                    durationMs = (item.endtime - item.timestamp).coerceAtLeast(0L),
                    text = LyricsSanitizer.safeLineText(text, emptyList()),
                )
            }
            return if (timed && lines.isNotEmpty()) syncedResult(lines) else plainResult(lines.joinToString("\r\n") { it.text })
        }

        val lines = response.content.mapNotNull { item ->
            val text = item.text.joinedLineText()
            if (text.isBlank()) return@mapNotNull null
            val role = when {
                item.background -> VocalRole.BACKGROUND_SUBLINE
                item.oppositeTurn -> VocalRole.DUET_RIGHT
                else -> VocalRole.LEAD_LEFT
            }
            val words = item.text.map { word ->
                LyricSyllable(
                    timeMs = word.timestamp,
                    durationMs = (word.endtime - word.timestamp).coerceAtLeast(0L),
                    text = word.text,
                    isBackground = item.background,
                    appendToPrevious = word.part,
                )
            }
            LyricLine(
                timeMs = item.timestamp,
                durationMs = (item.endtime - item.timestamp).coerceAtLeast(0L),
                text = LyricsSanitizer.safeLineText(text, words.map { it.text }),
                syllables = words,
                role = role,
            )
        }
        return lines.takeIf { it.isNotEmpty() }?.let(::syncedResult)
    }

    private fun List<PaxsenixWord>.joinedLineText(): String {
        if (isEmpty()) return ""
        val apiSpaced = dropLast(1).any { it.text.lastOrNull()?.isWhitespace() == true }
        return buildString {
            this@joinedLineText.forEachIndexed { index, word ->
                append(word.text)
                val last = index == this@joinedLineText.lastIndex
                if (!apiSpaced && !last && !word.part && word.text.lastOrNull()?.isWhitespace() != true) append(' ')
            }
        }.replace(Regex("\\s+"), " ").trim()
    }

    private fun parseLrcOrPlain(raw: String): LyricsResult.Success {
        val lines = LyricsRepository.parseEnhancedLrc(raw).ifEmpty { LyricsRepository.parseLrc(raw) }
        return if (lines.isNotEmpty()) syncedResult(lines) else plainResult(raw)!!
    }

    private fun syncedResult(lines: List<LyricLine>) = LyricsResult.Success(
        lines = lines,
        isSynced = true,
        isWordSynced = lines.any { it.hasSyllables },
        plainLyrics = lines.joinToString("\r\n") { it.text },
        source = if (lines.any { it.hasSyllables }) "Paxsenix (Word-Sync)" else "Paxsenix (Line-Sync)",
    )

    private fun plainResult(text: String): LyricsResult.Success? = text.takeIf { it.isNotBlank() }?.let {
        LyricsResult.Success(emptyList(), isSynced = false, plainLyrics = it.trim(), source = "Paxsenix")
    }

    private fun cleanTitle(title: String): String {
        var cleaned = title.trim()
        TITLE_CLEANUP.forEach { cleaned = cleaned.replace(it, "") }
        return cleaned.trim()
    }

    private fun cleanArtist(artist: String): String {
        val cleaned = artist.trim()
        for (separator in ARTIST_SEPARATORS) {
            val index = cleaned.indexOf(separator, ignoreCase = true)
            if (index >= 0) return cleaned.substring(0, index).trim()
        }
        return cleaned
    }

    companion object {
        private val TITLE_CLEANUP = listOf(
            Regex("""\s*\(.*?(official|video|audio|lyrics|lyric|visualizer|hd|hq|4k|remaster|remix|live|acoustic|version|edit|extended|radio|clean|explicit).*?\)""", RegexOption.IGNORE_CASE),
            Regex("""\s*\[.*?(official|video|audio|lyrics|lyric|visualizer|hd|hq|4k|remaster|remix|live|acoustic|version|edit|extended|radio|clean|explicit).*?\]""", RegexOption.IGNORE_CASE),
            Regex("""\s*\u3010.*?\u3011"""),
            Regex("""\s*\|.*$"""),
            Regex("""\s*-\s*(official|video|audio|lyrics|lyric|visualizer).*$""", RegexOption.IGNORE_CASE),
            Regex("""\s*\(feat\..*?\)""", RegexOption.IGNORE_CASE),
            Regex("""\s*\(ft\..*?\)""", RegexOption.IGNORE_CASE),
            Regex("""\s*feat\..*$""", RegexOption.IGNORE_CASE),
            Regex("""\s*ft\..*$""", RegexOption.IGNORE_CASE),
            Regex("""\s*\([^)]*\d{4}[^)]*\)""", RegexOption.IGNORE_CASE),
        )
        private val ARTIST_SEPARATORS = listOf(" & ", " and ", ", ", " x ", " X ", " feat. ", " feat ", " ft. ", " ft ", " featuring ", " with ")
    }
}
