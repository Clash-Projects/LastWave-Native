package com.lastwave.app.playback

internal const val QUALIFIED_LISTEN_MS = 100_000L

/** Last.fm refuses tracks this short, so they can never qualify. */
private const val MIN_SCROBBLE_TRACK_MS = 30_000L

/** Last.fm stops caring after four minutes: half of a longer track is not required. */
private const val MAX_QUALIFIED_LISTEN_MS = 240_000L

/** The gate is never lower than this, so a very short track is not scrobbled off two seconds. */
private const val MIN_QUALIFIED_LISTEN_MS = 30_000L

/**
 * How much of a track has to be heard before it counts as a scrobble.
 *
 * Last.fm's rule (https://www.last.fm/api/scrobbling): the track must be longer
 * than 30 seconds, and played for at least half its duration or four minutes,
 * whichever comes first. A fixed [QUALIFIED_LISTEN_MS] ignored the length, so a
 * 60-second track never scrobbled however often it was played, and a ten-minute
 * track scrobbled after 100 seconds. LastWave-Desktop scales the same way
 * (`scrobble_threshold_secs`), so the two clients now agree.
 *
 * Falls back to [QUALIFIED_LISTEN_MS] when the duration is unknown.
 */
internal fun qualifiedListenMs(durationMs: Long?): Long {
    val duration = durationMs?.takeIf { it > 0L } ?: return QUALIFIED_LISTEN_MS
    if (duration <= MIN_SCROBBLE_TRACK_MS) return Long.MAX_VALUE
    return (duration / 2).coerceIn(MIN_QUALIFIED_LISTEN_MS, MAX_QUALIFIED_LISTEN_MS)
}

/** Seeking and stalled playback must not manufacture listening time. */
internal fun listeningProgressIncrement(previousMs: Long, positionMs: Long, elapsedMs: Long = 1_000L): Long {
    val advance = positionMs - previousMs
    return if (elapsedMs in 1..4_000L && advance in 1..(elapsedMs * 4L)) minOf(advance, elapsedMs) else 0L
}
