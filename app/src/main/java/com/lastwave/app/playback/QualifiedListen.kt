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

/** One play of one song: how much of it was heard, when it began, and whether it was already saved. */
internal class ListenWindow {
    var listenedMs = 0L
        private set
    /** When sound first moved, in epoch seconds. 0 until then: selecting or restoring a song is not playing it. */
    var startedAtSec = 0L
        private set
    /** Length the player resolved. Queued online tracks often carry none, so the track alone cannot set the gate. */
    var durationMs = 0L
    var submitted = false
    private var lastPositionMs = 0L

    fun reset() {
        listenedMs = 0L
        startedAtSec = 0L
        durationMs = 0L
        submitted = false
        lastPositionMs = 0L
    }

    /** Podcasts are not counted, but the next song must not inherit their position. */
    fun skipTo(positionMs: Long) {
        listenedMs = 0L
        lastPositionMs = positionMs
    }

    /**
     * Counts playback since the last call, [elapsedMs] ago. The real gap is needed: a tick held up in the
     * background covers more than a second. Returns true when the song started over, which is a new play.
     */
    fun advance(positionMs: Long, elapsedMs: Long, nowMs: Long, speed: Float = 1f): Boolean {
        // Repeat and re-prepare both report 0 for a moment. Remembering it hid the jump back to the start,
        // so a repeated song was never counted again.
        if (positionMs <= 0L) return false
        val restarted = positionMs < lastPositionMs && positionMs <= maxOf(4_000L, elapsedMs * 2) &&
            lastPositionMs > 20_000L && listenedMs > 15_000L
        if (restarted) {
            val length = durationMs
            reset()
            durationMs = length
        }
        if (startedAtSec == 0L) startedAtSec = (nowMs - minOf(positionMs, elapsedMs)) / 1000L
        val step = positionMs - lastPositionMs
        // Sped-up playback covers the song faster than the clock; a seek still counts for no more than was heard.
        if (step in 1..elapsedMs * 4) listenedMs += minOf(step, (elapsedMs * speed.coerceAtLeast(1f)).toLong())
        lastPositionMs = positionMs
        return restarted
    }
}
