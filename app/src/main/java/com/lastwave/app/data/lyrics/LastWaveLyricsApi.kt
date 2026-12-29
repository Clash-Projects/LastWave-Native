package com.lastwave.app.data.lyrics

import com.lastwave.app.BuildConfig
import com.lastwave.app.data.artwork.awaitSuccessfulBodyOrNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class LastWaveLyricsResponse(
    val durationMs: Long,
    val lines: List<LastWaveLyricsLine>,
)

@Serializable
private data class LastWaveLyricsLine(
    val start: Long,
    val end: Long? = null,
    val text: String,
    val isBg: Boolean = false,
    val vocalist: String? = null,
    val romanized: String? = null,
    val words: List<LastWaveLyricsWord> = emptyList(),
)

@Serializable
private data class LastWaveLyricsWord(
    val text: String,
    val start: Long,
    val end: Long? = null,
)

@Singleton
class LastWaveLyricsApi @Inject constructor(private val okHttpClient: OkHttpClient) {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    suspend fun fetchLyrics(
        title: String,
        artist: String,
        album: String? = null,
        durationSeconds: Int? = null,
        isrc: String? = null,
        videoId: String? = null,
    ): LyricsResult.Success? = withContext(Dispatchers.IO) {
        if ((title.isBlank() || artist.isBlank()) && isrc.isNullOrBlank() && videoId.isNullOrBlank()) {
            return@withContext null
        }
        val url = "https://clashgram.org/v1/lyrics".toHttpUrl().newBuilder()
        title.takeIf { it.isNotBlank() }?.let { url.addQueryParameter("title", it) }
        artist.takeIf { it.isNotBlank() }?.let { url.addQueryParameter("artist", it) }
        album?.takeIf { it.isNotBlank() }?.let { url.addQueryParameter("album", it) }
        durationSeconds?.takeIf { it > 0 }?.let { url.addQueryParameter("duration", it.toString()) }
        isrc?.takeIf { it.isNotBlank() }?.let { url.addQueryParameter("isrc", it) }
        videoId?.takeIf { it.isNotBlank() }?.let { url.addQueryParameter("yt_id", it) }
        val request = Request.Builder()
            .url(url.build())
            .header("User-Agent", "LastWave/${BuildConfig.VERSION_NAME} (https://github.com/Clash-Projects/LastWave-Native)")
            .header("Accept", "application/json")
            .get()
            .build()

        try {
            val body = okHttpClient.newCall(request).awaitSuccessfulBodyOrNull() ?: return@withContext null
            parse(json.decodeFromString<LastWaveLyricsResponse>(body))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    private fun parse(response: LastWaveLyricsResponse): LyricsResult.Success? {
        val entries = response.lines.sortedBy { it.start }
        val lines = entries.mapIndexedNotNull { index, entry ->
            if (entry.text.isBlank()) return@mapIndexedNotNull null
            val nextStart = entries.asSequence().drop(index + 1).firstOrNull { it.start > entry.start }?.start
            val end = entry.end ?: nextStart ?: response.durationMs
            val pieces = entry.words.withIndex().filter { it.value.text.isNotBlank() }
            var textCursor = 0
            val words = pieces.mapIndexed { wordIndex, piece ->
                val word = piece.value
                val text = word.text.trim()
                val textStart = entry.text.indexOf(text, textCursor)
                // Untimed spaces between TTML spans exist in line text but not in words.
                val separated = if (textStart >= 0) {
                    entry.text.substring(textCursor, textStart).any { it.isWhitespace() }
                } else {
                    word.text.first().isWhitespace() || pieces.getOrNull(wordIndex - 1)?.let { previous ->
                        entry.words.subList(previous.index, piece.index)
                            .any { it.text.lastOrNull()?.isWhitespace() == true }
                    } == true
                }
                if (textStart >= 0) textCursor = textStart + text.length
                // Live responses often omit word ends; do not collapse their highlight to zero duration.
                val wordEnd = word.end ?: pieces.getOrNull(wordIndex + 1)?.value?.start ?: end
                LyricSyllable(
                    timeMs = word.start,
                    durationMs = (wordEnd - word.start).coerceAtLeast(0L),
                    text = text,
                    isBackground = entry.isBg,
                    appendToPrevious = wordIndex > 0 && !separated,
                )
            }
            val romanized = entry.romanized?.takeIf { it.isNotBlank() }
            LyricLine(
                timeMs = entry.start,
                durationMs = (end - entry.start).coerceAtLeast(0L),
                text = entry.text.trim(),
                syllables = words,
                transliteration = romanized,
                transliterationSyllables = if (romanized != null) {
                    RomanizedSyllables.align(romanized, words, entry.start, end)
                } else emptyList(),
                role = when {
                    entry.isBg -> VocalRole.BACKGROUND_SUBLINE
                    entry.vocalist == "v2" -> VocalRole.DUET_RIGHT
                    else -> VocalRole.LEAD_LEFT
                },
            )
        }
        if (lines.isEmpty()) return null
        val wordSynced = lines.any { it.hasSyllables }
        return LyricsResult.Success(
            lines = lines,
            isSynced = true,
            isWordSynced = wordSynced,
            plainLyrics = lines.joinToString("\n") { it.text },
            source = if (wordSynced) "LastWave Originals (Word-Sync)" else "LastWave Originals (Line-Sync)",
        )
    }
}
