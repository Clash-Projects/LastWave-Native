package com.lastwave.app.ui.player

/** Preview the next row only near its timestamp; long rests keep their own focus. */
internal fun lyricsTransitionFocus(starts: LongArray, positionMs: Long): Float {
    fun upperBound(time: Long): Int {
        var low = 0
        var high = starts.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (starts[mid] <= time) low = mid + 1 else high = mid
        }
        return low
    }
    val active = upperBound(positionMs) - 1
    val next = active + 1
    if (next >= starts.size) return active.toFloat()
    val nextStart = starts[next]
    val previousStart = starts.getOrNull(active) ?: 0L
    val leadMs = minOf(420L, ((nextStart - previousStart) / 2L).coerceAtLeast(1L))
    val progress = ((positionMs - (nextStart - leadMs)).toFloat() / leadMs).coerceIn(0f, 1f)
    val eased = progress * progress * (3f - 2f * progress)
    // Equal timestamps are one transition destination, never zero-duration intermediate steps.
    val destination = upperBound(nextStart) - 1
    return active + (destination - active) * eased
}

internal inline fun lyricRowTransitionValue(index: Int, focus: Float, value: (relative: Int) -> Float): Float {
    val lower = kotlin.math.floor(focus).toInt()
    val fraction = focus - lower
    val from = value(index - lower)
    val to = value(index - lower - 1)
    return from + (to - from) * fraction
}
