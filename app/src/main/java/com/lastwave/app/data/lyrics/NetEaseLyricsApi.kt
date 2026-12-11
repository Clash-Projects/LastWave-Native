package com.lastwave.app.data.lyrics

import com.lastwave.app.data.artwork.awaitSuccessfulBodyOrNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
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
private data class NetEaseSearchResponse(val result: NetEaseSearchResult? = null)

@Serializable
private data class NetEaseSearchResult(val songs: List<NetEaseSong> = emptyList())

@Serializable
private data class NetEaseSong(
    val id: Long = 0L,
    val name: String = "",
    val duration: Long = 0L,
    val artists: List<NetEaseArtist> = emptyList(),
    val alias: List<String> = emptyList(),
)

@Serializable
private data class NetEaseArtist(val name: String = "")

@Serializable
private data class NetEaseLyricResponse(
    val lrc: NetEaseLyric? = null,
    val yrc: NetEaseLyric? = null,
)

@Serializable
private data class NetEaseLyric(val lyric: String? = null)

private data class NetEaseCandidate(
    val titles: List<String>,
    val artists: List<String>,
    val durationSeconds: Int,
    val id: Long,
)

private data class NetEaseWord(val text: String, val startMs: Long, val endMs: Long)

private data class NetEaseLine(
    val startMs: Long,
    val durationMs: Long,
    val text: String,
    val words: List<NetEaseWord> = emptyList(),
)

@Singleton
class NetEaseLyricsApi @Inject constructor(private val okHttpClient: OkHttpClient) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }
    private val http = okHttpClient.newBuilder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .build()

    suspend fun fetchLyrics(title: String, artist: String, durationSeconds: Int?): LyricsResult.Success? =
        withContext(Dispatchers.IO) {
            if (title.isBlank() || artist.isBlank()) return@withContext null
            try {
                val songId = search(title, artist).bestMatch(title, artist, durationSeconds ?: 0) ?: return@withContext null
                val url = "https://music.163.com/api/song/lyric".toHttpUrlOrNull()?.newBuilder()
                    ?.addQueryParameter("id", songId.toString())
                    ?.addQueryParameter("lv", "1")
                    ?.addQueryParameter("yv", "1")
                    ?.build() ?: return@withContext null
                val raw = http.newCall(Request.Builder().url(url)
                    .header("User-Agent", "LastWave-Android/1.0")
                    .header("Accept", "application/json")
                    .get()
                    .build()).awaitSuccessfulBodyOrNull()
                    ?: return@withContext null
                val response = json.decodeFromString<NetEaseLyricResponse>(raw)
                val lines = response.yrc?.lyric?.let(::parseYrc)?.takeIf { it.isNotEmpty() }
                    ?: response.lrc?.lyric?.let(::parseLrc).orEmpty()
                val usable = lines.withoutCredits().takeIf { it.hasLyrics() } ?: return@withContext null
                val wordSynced = usable.any { it.words.isNotEmpty() }
                val lyricLines = usable.map { line ->
                    val words = line.words.map { word ->
                        LyricSyllable(
                            timeMs = word.startMs,
                            durationMs = (word.endMs - word.startMs).coerceAtLeast(0L),
                            text = word.text.trim(),
                        )
                    }.filter { it.text.isNotEmpty() }
                    LyricLine(
                        timeMs = line.startMs,
                        durationMs = line.durationMs,
                        text = LyricsSanitizer.safeLineText(line.text, words.map { it.text }),
                        syllables = words,
                    )
                }
                LyricsResult.Success(
                    lines = lyricLines,
                    isSynced = true,
                    isWordSynced = wordSynced,
                    plainLyrics = lyricLines.joinToString("\r\n") { it.text },
                    source = if (wordSynced) "NetEase (Word-Sync)" else "NetEase (Line-Sync)",
                ).takeIf { LyricsRepository.plausibleDuration(it.lines, durationSeconds) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }

    private suspend fun search(title: String, artist: String): List<NetEaseCandidate> {
        val url = "https://music.163.com/api/search/get".toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("s", "$title $artist")
            ?.addQueryParameter("type", "1")
            ?.addQueryParameter("limit", "10")
            ?.build() ?: return emptyList()
        val request = Request.Builder().url(url)
            .header("User-Agent", "LastWave-Android/1.0")
            .header("Accept", "application/json")
            .get()
            .build()
        val body = http.newCall(request).awaitSuccessfulBodyOrNull() ?: return emptyList()
        return json.decodeFromString<NetEaseSearchResponse>(body).result?.songs.orEmpty().map { song ->
            NetEaseCandidate(
                titles = listOf(song.name) + song.alias,
                artists = song.artists.map { it.name },
                durationSeconds = (song.duration / 1000L).toInt(),
                id = song.id,
            )
        }
    }

    private fun parseYrc(raw: String): List<NetEaseLine> = raw.lineSequence().mapNotNull { source ->
        val line = YRC_LINE.matchEntire(source.trim()) ?: return@mapNotNull null
        val start = line.groupValues[1].toLongOrNull() ?: return@mapNotNull null
        val duration = line.groupValues[2].toLongOrNull() ?: 0L
        val words = YRC_WORD.findAll(line.groupValues[3]).mapNotNull word@{ match ->
            val wordStart = match.groupValues[1].toLongOrNull() ?: return@word null
            val wordDuration = match.groupValues[2].toLongOrNull() ?: 0L
            val text = match.groupValues[3]
            text.takeIf { it.isNotBlank() }?.let { NetEaseWord(it, wordStart, wordStart + wordDuration) }
        }.toList()
        val text = words.joinToString("") { it.text }.trim()
        if (text.isBlank()) null else NetEaseLine(start, duration, text, words)
    }.toList()

    private fun parseLrc(raw: String): List<NetEaseLine> {
        val lines = raw.lineSequence().mapNotNull { source ->
            val match = LRC_LINE.matchEntire(source.trim()) ?: return@mapNotNull null
            val fraction = match.groupValues[3].padEnd(3, '0').take(3).toLong()
            val start = match.groupValues[1].toLong() * 60_000L + match.groupValues[2].toLong() * 1000L + fraction
            val text = match.groupValues[4].trim()
            if (text.isBlank()) null else NetEaseLine(start, 0L, text)
        }.toList().sortedBy { it.startMs }
        return lines.mapIndexed { index, line ->
            val next = lines.getOrNull(index + 1)?.startMs
            line.copy(durationMs = (next?.minus(line.startMs) ?: 0L).coerceAtLeast(0L))
        }
    }

    private fun List<NetEaseLine>.withoutCredits(): List<NetEaseLine> {
        val body = drop(take(15).indexOfLast { CREDIT.matches(it.text) } + 1)
        val tailStart = (body.size - 6).coerceAtLeast(0)
        val tailIndex = body.subList(tailStart, body.size).indexOfFirst { CREDIT.matches(it.text) }
        return if (tailIndex < 0) body else body.subList(0, tailStart + tailIndex)
    }

    private fun List<NetEaseLine>.hasLyrics(): Boolean {
        val sung = filter { it.text.isNotBlank() }
        return sung.isNotEmpty() && sung.none { INSTRUMENTAL in it.text }
    }

    private fun List<NetEaseCandidate>.bestMatch(title: String, artist: String, durationSeconds: Int): Long? {
        val wantedTitle = normalize(title)
        val wantedArtist = normalize(artist)
        if (wantedTitle.isEmpty()) return null
        return asSequence()
            .filter { durationSeconds <= 0 || abs(it.durationSeconds - durationSeconds) <= 8 }
            .map { candidate ->
                val titleScore = candidate.titles.map(::normalize).filter { it.isNotEmpty() }.maxOfOrNull { name ->
                    when {
                        name == wantedTitle -> 2
                        name.contains(wantedTitle) || wantedTitle.contains(name) -> 1
                        else -> 0
                    }
                } ?: 0
                val artistMatches = wantedArtist.isNotEmpty() && candidate.artists.map(::normalize).any { name ->
                    name.isNotEmpty() && (wantedArtist.contains(name) || name.contains(wantedArtist))
                }
                candidate to (titleScore + if (artistMatches) 2 else 0)
            }
            .filter { it.second > 0 }
            .maxByOrNull { it.second }
            ?.first
            ?.id
    }

    private fun normalize(value: String): String =
        value.replace(DECORATIONS, "").lowercase(Locale.ROOT).filter(Char::isLetterOrDigit)

    companion object {
        private val YRC_LINE = Regex("""^\[(\d+),(\d+)](.*)$""")
        private val YRC_WORD = Regex("""\((\d+),(\d+),-?\d+\)(.*?)(?=\(\d+,\d+,-?\d+\)|$)""")
        private val LRC_LINE = Regex("""^\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?](.*)$""")
        private val DECORATIONS = Regex("""\s*[(（\[【「『《].*?[)）\]】」』》]""")
        private val CREDIT = Regex("""^[^:\uFF1A]{1,24}[:\uFF1A].+$""")
        private const val INSTRUMENTAL = "\u7EAF\u97F3\u4E50"
    }
}
