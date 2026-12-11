package com.lastwave.app.data.lyrics

import com.lastwave.app.data.music.InnerTubeMusicApi
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Lyrics tied to the exact playing video rather than to a name: the
 * YouTube Music "Lyrics" tab (timed cues when available, plain text fallback)
 * and the video's timed captions (transcript).
 */
data class YouTubeMusicTabResult(
    val syncedLines: List<LyricLine> = emptyList(),
    val plainText: String? = null,
)

@Singleton
class YouTubeLyricsApi @Inject constructor(
    private val innerTube: InnerTubeMusicApi,
) {
    private val tabCache = object : LinkedHashMap<String, YouTubeMusicTabResult>(16, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, YouTubeMusicTabResult>?,
        ): Boolean = size > 16
    }

    /** Timed or plain lyrics from the playing video's Lyrics tab, when present. */
    suspend fun fetchMusicTabLyrics(videoId: String?): YouTubeMusicTabResult? {
        val id = videoId?.trim()?.takeIf { it.isNotBlank() } ?: return null
        synchronized(tabCache) {
            tabCache[id]?.let { return it }
        }
        return try {
            val content = innerTube.fetchLyricsTabContent(id) ?: return null
            val lines = content.timedEntries.map { entry ->
                LyricLine(
                    timeMs = entry.startMs,
                    durationMs = entry.durationMs,
                    text = entry.line,
                )
            }
            val plain = content.untimedText?.trim()?.takeIf { it.isNotEmpty() }
            if (lines.isEmpty() && plain == null) return null
            val result = YouTubeMusicTabResult(syncedLines = lines, plainText = plain)
            synchronized(tabCache) {
                tabCache[id] = result
            }
            result
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            null
        }
    }

    /** Timed caption lines for the video, in start order. */
    suspend fun fetchCaptionLines(videoId: String?): List<LyricLine>? {
        val id = videoId?.trim()?.takeIf { it.isNotBlank() } ?: return null
        return try {
            innerTube.fetchTranscriptCues(id)
                ?.map { (timeMs, text) -> LyricLine(timeMs = timeMs, text = text) }
                ?.takeIf { it.isNotEmpty() }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            null
        }
    }
}
