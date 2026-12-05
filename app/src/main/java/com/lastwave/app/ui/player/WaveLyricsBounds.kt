package com.lastwave.app.ui.player

import com.lastwave.app.data.lyrics.LyricLine

internal fun waveLyricsEndMs(
    stage: LyricsStage,
    sourceLines: List<LyricLine>,
    index: Int,
    vocal: StagedVocal,
    background: Boolean,
): Long? {
    val source = sourceLines.getOrNull(vocal.lineIndex)
    val explicitEnd = source?.takeIf { it.durationMs > 0L }
        ?.let { it.timeMs + it.durationMs }?.takeIf { it > vocal.startMs }
    val group = stage.items.getOrNull(index) as? LyricLineGroup
    val nextVoiceStart = if (background || group == null) null else {
        stage.items.asSequence().drop(index + 1).filterIsInstance<LyricLineGroup>()
            .firstOrNull {
                it.lead != null && it.startMs > group.startMs &&
                    (!stage.isStaged || it.role == group.role)
            }?.startMs
    }
    val nextGroupStart = stage.items.asSequence().drop(index + 1).filterIsInstance<LyricLineGroup>()
        .firstOrNull()?.startMs
    val interludeStart = stage.items.asSequence().drop(index + 1).takeWhile { it !is LyricLineGroup }
        .filterIsInstance<LyricInterlude>()
        .firstOrNull { it.startMs > vocal.startMs }?.startMs
    val markerStart = sourceLines.asSequence().drop(vocal.lineIndex + 1).firstOrNull { line ->
        val text = line.text.trim()
        line.timeMs > vocal.startMs && (nextGroupStart == null || line.timeMs <= nextGroupStart) &&
            (text.isEmpty() || text.all { it == '\u266A' || it == '\u266B' || it == '\u2026' || it == '.' || it.isWhitespace() }) &&
            line.syllables.none { unit -> unit.text.any { it.isLetterOrDigit() } }
    }?.timeMs
    // Staging uses max(line end, word end); a late provider word must not extend this boundary.
    val cap = listOfNotNull(explicitEnd, nextVoiceStart, interludeStart, markerStart).minOrNull()
    val lastWordStart = vocal.units.lastOrNull()?.timeMs ?: vocal.startMs
    val ownEnd = vocal.endMs?.takeIf { it > lastWordStart }
    return if (background) listOfNotNull(cap, ownEnd).minOrNull() else cap ?: ownEnd
}

internal fun waveLyricsActivation(positionMs: Long, startMs: Long, endMs: Long, focusActivation: Float): Float {
    val singing = if (positionMs < startMs) 0f else 1f - lyricSmoothStep((positionMs - endMs) / 160f)
    return maxOf(focusActivation, singing)
}
