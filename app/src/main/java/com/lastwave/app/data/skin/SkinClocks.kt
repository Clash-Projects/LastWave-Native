package com.lastwave.app.data.skin

/** The player as far as [SkinEvent]s care. */
data class SkinMoment(val song: String, val playing: Boolean, val liked: Boolean, val queueSize: Int) {

    /** What happened between [before] and now. The next song being a liked one is not a like. */
    fun eventsSince(before: SkinMoment): List<SkinEvent> = listOfNotNull(
        SkinEvent.SONG.takeIf { song != before.song },
        (if (liked) SkinEvent.LIKE else SkinEvent.UNLIKE).takeIf { song == before.song && liked != before.liked },
        (if (playing) SkinEvent.PLAY else SkinEvent.PAUSE).takeIf { playing != before.playing },
        SkinEvent.QUEUE.takeIf { queueSize != before.queueSize },
    )
}

/** Finds the hits in the beat level at any loudness: a clear rise, then a clear fall before the next one counts. */
class SkinBeatTrigger {
    /** The lowest level since the last fall, or the highest since the last hit. */
    private var extreme = 0f
    private var rising = false

    fun hit(level: Float): Boolean {
        extreme = if (rising) maxOf(extreme, level) else minOf(extreme, level)
        val turned = if (rising) level < extreme - FALL else level > extreme + RISE
        if (!turned) return false
        rising = !rising
        extreme = level
        return rising
    }

    private companion object {
        const val RISE = 0.18f
        const val FALL = 0.1f
    }
}

/** Mean level of the [clock]'s part of the 24 spectrum bands: bass up to about 250 Hz, treble from about 4 kHz. */
fun spectrumLevel(bands: FloatArray, clock: SkinClock): Float {
    val from = when (clock) {
        SkinClock.BASS -> 0
        SkinClock.MID -> 7
        else -> 19
    }
    val to = when (clock) {
        SkinClock.BASS -> 7
        SkinClock.MID -> 19
        else -> 24
    }
    var sum = 0f
    for (i in from until to) sum += bands[i]
    return sum / (to - from)
}

/** How far a lyric line is sung, 0 to 1. One without a [lengthMs] lasts until the [nextMs] line. */
fun lineProgress(positionMs: Long, startMs: Long, lengthMs: Long, nextMs: Long?): Float {
    val end = listOfNotNull(nextMs, (startMs + lengthMs).takeIf { lengthMs > 0 }).minOrNull() ?: (startMs + LAST_LINE_MS)
    return ((positionMs - startMs).toFloat() / (end - startMs).coerceAtLeast(1)).coerceIn(0f, 1f)
}

private const val LAST_LINE_MS = 5000L
