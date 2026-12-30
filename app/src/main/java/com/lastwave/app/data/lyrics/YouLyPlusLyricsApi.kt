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
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class YouLyPlusResponse(
    val syncedLyrics: String? = null,
    val plainLyrics: String? = null,
    val lyrics: List<YouLyPlusLine>? = null,
)

@Serializable
private data class YouLyPlusLine(
    val text: String? = null,
    val time: Long? = null,
    val duration: Long? = null,
    val syllabus: List<YouLyPlusSyllable>? = null,
    val element: YouLyPlusElement? = null,
)

@Serializable
private data class YouLyPlusElement(val singer: String? = null)

@Serializable
private data class YouLyPlusSyllable(
    val text: String? = null,
    val time: Long? = null,
    val duration: Long? = null,
    val isBackground: Boolean? = null,
)

@Singleton
class YouLyPlusLyricsApi @Inject constructor(private val okHttpClient: OkHttpClient) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }
    private val preferredServer = AtomicReference<String?>(null)
    private val http = okHttpClient.newBuilder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.SECONDS)
        .build()

    suspend fun fetchLyrics(
        title: String,
        artist: String,
        durationSeconds: Int?,
        album: String?,
        videoId: String?,
        isrc: String?,
    ): LyricsResult.Success? = withContext(Dispatchers.IO) {
        if (title.isBlank() || artist.isBlank()) return@withContext null
        val servers = listOf("https://lyricsplus.prjktla.my.id", "https://lyricsplus.binimum.org")
        val recent = preferredServer.get()
        val ordered = if (recent == null) servers else listOf(recent) + servers.filter { it != recent }
        coroutineScope {
            val pending = ordered.associateWith { host ->
                async { fetchFromServer(host, title, artist, durationSeconds, album, videoId, isrc) }
            }.toMutableMap()
            try {
                while (pending.isNotEmpty()) {
                    val (host, response) = select<Pair<String, LyricsResult.Success?>> {
                        pending.forEach { (server, call) -> call.onAwait { server to it } }
                    }
                    pending.remove(host)
                    if (response != null) {
                        preferredServer.set(host)
                        return@coroutineScope response
                    }
                }
                null
            } finally {
                pending.values.forEach { it.cancel() }
            }
        }
    }

    private suspend fun fetchFromServer(
        host: String,
        title: String,
        artist: String,
        durationSeconds: Int?,
        album: String?,
        videoId: String?,
        isrc: String?,
    ): LyricsResult.Success? {
        val url = "$host/v2/lyrics/get".toHttpUrlOrNull()?.newBuilder() ?: return null
        url.addQueryParameter("title", title)
        url.addQueryParameter("artist", artist)
        durationSeconds?.takeIf { it > 0 }?.let { url.addQueryParameter("duration", it.toString()) }
        album?.takeIf { it.isNotBlank() }?.let { url.addQueryParameter("album", it) }
        videoId?.takeIf { it.isNotBlank() }?.let { url.addQueryParameter("id", it) }
        isrc?.takeIf { it.isNotBlank() }?.let { url.addQueryParameter("isrc", it) }
        val request = Request.Builder().url(url.build())
            .header("User-Agent", "LastWave-Android/1.0")
            .header("Accept", "application/json")
            .get()
            .build()
        return try {
            val raw = http.newCall(request).awaitSuccessfulBodyOrNull() ?: return null
            val response = json.decodeFromString<YouLyPlusResponse>(raw)
            var unparsedSyncedLyrics: String? = null
            response.syncedLyrics?.takeIf { it.isNotBlank() }?.let { synced ->
                parseLrc(synced, durationSeconds)?.let { return it }
                unparsedSyncedLyrics = synced
            }
            response.lyrics?.toLyricsResult(durationSeconds)?.let { return it }
            response.plainLyrics?.let(::plainResult) ?: unparsedSyncedLyrics?.let(::plainResult)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    private fun List<YouLyPlusLine>.toLyricsResult(durationSeconds: Int?): LyricsResult.Success? {
        val lines = mapNotNull line@{ item ->
            val words = item.syllabus.orEmpty().mapNotNull syllable@{ piece ->
                val text = piece.text?.takeIf { it.isNotBlank() } ?: return@syllable null
                LyricSyllable(
                    timeMs = piece.time ?: 0L,
                    durationMs = piece.duration?.coerceAtLeast(0L) ?: 0L,
                    text = text.trim(),
                    isBackground = piece.isBackground == true,
                )
            }
            val pieces = item.syllabus.orEmpty()
            val apiSpaced = pieces.dropLast(1).any { it.text?.lastOrNull()?.isWhitespace() == true }
            val text = if (words.isEmpty()) item.text.orEmpty().trim() else buildString {
                pieces.forEachIndexed { index, piece ->
                    append(piece.text.orEmpty())
                    if (!apiSpaced && index < pieces.lastIndex && piece.text?.lastOrNull()?.isWhitespace() != true) append(' ')
                }
            }.trim()
            if (text.isBlank()) return@line null
            val role = when {
                words.isNotEmpty() && words.all { it.isBackground } -> VocalRole.BACKGROUND_SUBLINE
                item.element?.singer.equals("v2", ignoreCase = true) || item.element?.singer.equals("singer2", ignoreCase = true) -> VocalRole.DUET_RIGHT
                item.element?.singer.equals("both", ignoreCase = true) || item.element?.singer.equals("all", ignoreCase = true) -> VocalRole.UNISON_CENTER
                else -> VocalRole.LEAD_LEFT
            }
            LyricLine(
                timeMs = item.time ?: 0L,
                durationMs = item.duration?.coerceAtLeast(0L) ?: 0L,
                text = LyricsSanitizer.safeLineText(text, words.map { it.text }),
                syllables = words,
                role = role,
            )
        }
        if (lines.isEmpty()) return null
        val plain = lines.joinToString("\r\n") { it.text }
        if (!LyricsRepository.hasSyncTimestamps(lines)) return plainResult(plain)
        return LyricsResult.Success(
            lines = lines,
            isSynced = true,
            isWordSynced = lines.any { it.hasSyllables },
            plainLyrics = plain,
            source = if (lines.any { it.hasSyllables }) "YouLyPlus (Word-Sync)" else "YouLyPlus (Line-Sync)",
        ).takeIf { LyricsRepository.plausibleDuration(it.lines, durationSeconds) }
    }

    private fun parseLrc(raw: String, durationSeconds: Int?): LyricsResult.Success? {
        val entries = raw.lineSequence().mapNotNull { line ->
            val match = LRC_LINE.matchEntire(line.trim()) ?: return@mapNotNull null
            val start = match.groupValues[1].toLong() * 60_000L + match.groupValues[2].toLong() * 1000L +
                match.groupValues[3].padEnd(3, '0').take(3).toLong()
            val body = match.groupValues[4]
            val background = body.startsWith("{bg}")
            val role = when {
                background -> VocalRole.BACKGROUND_SUBLINE
                Regex("\\{agent:(?:v?2)\\}", RegexOption.IGNORE_CASE).containsMatchIn(body) -> VocalRole.DUET_RIGHT
                Regex("\\{agent:(?:both|all)\\}", RegexOption.IGNORE_CASE).containsMatchIn(body) -> VocalRole.UNISON_CENTER
                else -> VocalRole.LEAD_LEFT
            }
            val content = body.replace(ROLE_MARKER, "").trim()
            val words = WORD_TIME.findAll(content).mapNotNull { word ->
                val at = word.groupValues[1].toLong() * 60_000L + word.groupValues[2].toLong() * 1000L +
                    word.groupValues[3].padEnd(3, '0').take(3).toLong()
                val text = content.substring(word.range.last + 1, WORD_TIME.find(content, word.range.last + 1)?.range?.first ?: content.length).trim()
                text.takeIf { it.isNotBlank() }?.let { LyricSyllable(at, 0L, it, isBackground = background) }
            }.toList()
            Triple(start, LyricsSanitizer.safeLineText(WORD_TIME.replace(content, "").trim(), words.map { it.text }), words to role)
        }.filter { it.second.isNotBlank() }.toList()
        if (entries.isEmpty()) return null
        val lines = entries.mapIndexed { index, (start, text, wordRole) ->
            val next = entries.getOrNull(index + 1)?.first
            val words = wordRole.first.mapIndexed { wordIndex, word ->
                val end = wordRole.first.getOrNull(wordIndex + 1)?.timeMs ?: next ?: (word.timeMs + 800L)
                word.copy(durationMs = (end - word.timeMs).coerceAtLeast(0L))
            }
            val lineStart = minOf(start, words.firstOrNull()?.timeMs ?: start)
            val lineEnd = maxOf(
                words.lastOrNull()?.let { it.timeMs + it.durationMs } ?: start,
                next ?: start,
            )
            LyricLine(lineStart, (lineEnd - lineStart).coerceAtLeast(0L), text, words, role = wordRole.second)
        }
        return LyricsResult.Success(lines, true, lines.any { it.hasSyllables }, lines.joinToString("\r\n") { it.text }, source = "YouLyPlus")
            .takeIf { LyricsRepository.plausibleDuration(it.lines, durationSeconds) }
    }

    private fun plainResult(text: String): LyricsResult.Success? = text.takeIf { it.isNotBlank() }?.let {
        LyricsResult.Success(emptyList(), false, plainLyrics = it.trim(), source = "YouLyPlus")
    }

    companion object {
        private val LRC_LINE = Regex("""^\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?](.*)$""")
        private val WORD_TIME = Regex("""<(\d{1,3}):(\d{2})[.:](\d{1,3})>""")
        private val ROLE_MARKER = Regex("\\{(?:bg|agent:[^}]+)\\}", RegexOption.IGNORE_CASE)
    }
}
