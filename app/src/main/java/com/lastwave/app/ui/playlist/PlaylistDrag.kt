package com.lastwave.app.ui.playlist

import com.lastwave.app.data.generate.GeneratedTrack

internal class PlaylistDrag(
    val tracks: List<GeneratedTrack>,
    val key: String,
    val firstTrackSlot: Int,
    val rowHeight: Int,
    private val source: Int,
    val target: Int = source,
) {
    // Rebuild from stored indices so the preview and the single saved move agree.
    val order: List<Int> = tracks.indices.toMutableList().apply { add(target, removeAt(source)) }

    fun moveTo(index: Int) = PlaylistDrag(tracks, key, firstTrackSlot, rowHeight, source, index)

    fun drop(currentTracks: List<GeneratedTrack>, released: Boolean): Pair<Int, Int>? =
        if (released && tracks == currentTracks && source != target) source to target else null
}

internal data class PlaylistDragSlot(val position: Int, val midpoint: Float)

internal fun playlistDragTarget(from: Int, center: Float, rows: List<PlaylistDragSlot>): Int? =
    rows.lastOrNull { it.position > from && center > it.midpoint }?.position
        ?: rows.firstOrNull { it.position < from && center < it.midpoint }?.position

internal fun playlistDragScrollDirection(center: Float, start: Int, end: Int, zone: Float): Int {
    val edge = zone.coerceAtMost((end - start) / 2f)
    return when {
        center < start + edge -> -1
        center > end - edge -> 1
        else -> 0
    }
}
