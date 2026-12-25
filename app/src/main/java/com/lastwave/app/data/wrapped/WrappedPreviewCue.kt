package com.lastwave.app.data.wrapped

import com.lastwave.app.data.generate.LocalAudioFormats
import com.lastwave.app.data.localmusic.LocalMusicLibrary
import com.lastwave.app.data.lyrics.LyricLine
import com.lastwave.app.data.lyrics.LyricsRepository
import com.lastwave.app.data.lyrics.LyricsSanitizer
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.automix.analysis.AcousticSignature
import com.lastwave.app.playback.automix.analysis.AcousticSignatureExtractor
import dagger.Lazy
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class WrappedPreviewCue @Inject constructor(
    private val analyzer: AcousticSignatureExtractor,
    private val lyrics: LyricsRepository,
    private val localLibrary: Lazy<LocalMusicLibrary>,
) {
    suspend fun startMs(
        track: PlayableTrack,
        durationMs: Long,
        analysisKeys: Sequence<String>,
    ): Long = withContext(Dispatchers.IO) {
        val signature = analysisKeys.firstNotNullOfOrNull(analyzer::signature)
        val localUrl = LocalAudioFormats.importedPathOrNull(track.playbackUrl)
        val lines = try {
            lyrics.storedSyncedLines(
                title = track.title,
                artist = track.artist,
                videoId = track.videoId,
                localLrcPath = localUrl?.let { localLibrary.get().lrcUriFor(it) },
                localAudioUrl = localUrl,
            )
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            emptyList()
        }
        previewStartMs(durationMs.takeIf { it > 0L } ?: signature?.durationMs ?: 0L, lines, signature)
    }

    companion object {
        const val SECTION_MS = 18_000L
    }
}

private val chorusHeading = Regex(
    """^[\[(]?\s*(?:chorus|hook|refrain)(?:\s*\d+)?(?:\s*[:\-–].*)?\s*[\])]?$""",
    RegexOption.IGNORE_CASE,
)

internal fun previewStartMs(durationMs: Long, lines: List<LyricLine>, signature: AcousticSignature?): Long {
    if (durationMs <= 1L) return 0L
    return bestPartMs(durationMs, lines, signature) ?: (durationMs * 0.35).toLong().coerceAtLeast(1L)
}

/** Where the chorus (or, without lyrics, the biggest energy rise) starts; null when nothing in the song says so. */
internal fun bestPartMs(durationMs: Long, lines: List<LyricLine>, signature: AcousticSignature?): Long? {
    if (durationMs <= 1L) return null
    val earliest = (durationMs / 12).coerceIn(1L, 8_000L)
    val latest = (durationMs - minOf(WrappedPreviewCue.SECTION_MS, durationMs / 3)).coerceAtMost(durationMs - 1)
    val valid = earliest..latest
    lines.firstOrNull { it.timeMs in valid && chorusHeading.matches(it.text.trim()) }?.let { return it.timeMs }

    // A recurring pair of lines identifies the beginning of a refrain across sections.
    val sung = lines.asSequence()
        .filter { it.timeMs in 0L until durationMs && it.text.any(Char::isLetterOrDigit) && !LyricsSanitizer.shouldSuppress(it.text) }
        .sortedBy { it.timeMs }
        .distinctBy { it.timeMs }
        .toList()
    fun words(line: LyricLine) = line.text.filter(Char::isLetterOrDigit).lowercase()
    val phrases = sung.zipWithNext()
        .filter { (a, b) -> b.timeMs - a.timeMs in 1L..12_000L }
        .groupBy({ (a, b) -> words(a) to words(b) }, { (a, _) -> a.timeMs })
    val repeatGap = minOf(WrappedPreviewCue.SECTION_MS, durationMs / 4)
    val refrain = phrases.values.asSequence()
        .filter { it.size > 1 && it.last() - it.first() >= repeatGap }
        .mapNotNull { times -> times.firstOrNull { it in valid } }
        .minOrNull()
    if (refrain != null) return refrain

    val rise = sequenceOf(signature?.intro, signature?.outro).filterNotNull()
        .flatMap { it.phrases.asSequence() }
        .filter { it.ms in valid && it.shiftDb > 0f }
        .maxByOrNull { it.shiftDb }
    return rise?.ms
}
