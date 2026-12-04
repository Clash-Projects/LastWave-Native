package com.lastwave.app.playback

internal const val QUALIFIED_LISTEN_MS = 100_000L

/** Seeking and stalled playback must not manufacture listening time. */
internal fun listeningProgressIncrement(previousMs: Long, positionMs: Long, elapsedMs: Long = 1_000L): Long {
    val advance = positionMs - previousMs
    return if (elapsedMs in 1..4_000L && advance in 1..(elapsedMs * 4L)) minOf(advance, elapsedMs) else 0L
}
