package com.lastwave.app.data.skin

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** What an animation can move. Those that rest at 1 multiply when several animations meet, the others add up. */
enum class SkinMotionProperty(val key: String, val min: Float, val max: Float, val neutral: Float = 0f) {
    X("x", -2000f, 2000f),
    Y("y", -2000f, 2000f),
    SCALE("scale", 0f, 5f, 1f),
    SCALE_X("scaleX", 0f, 5f, 1f),
    SCALE_Y("scaleY", 0f, 5f, 1f),
    ROTATE("rotate", -3600f, 3600f),
    ROTATE_X("rotateX", -3600f, 3600f),
    ROTATE_Y("rotateY", -3600f, 3600f),
    OPACITY("opacity", 0f, 1f, 1f),
    BLUR("blur", 0f, 64f),
}

/** A cubic bezier from (0,0) to (1,1), like the ones in CSS. */
data class SkinEasing(val x1: Float, val y1: Float, val x2: Float, val y2: Float) {

    fun transform(fraction: Float): Float {
        if (fraction <= 0f) return 0f
        if (fraction >= 1f) return 1f
        if (x1 == y1 && x2 == y2) return fraction
        // x never runs backwards (x1 and x2 stay in 0..1), so halving always finds its point.
        var low = 0f
        var high = 1f
        repeat(16) {
            val middle = (low + high) / 2
            if (bezier(middle, x1, x2) < fraction) low = middle else high = middle
        }
        return bezier((low + high) / 2, y1, y2)
    }

    private fun bezier(t: Float, a: Float, b: Float): Float {
        val u = 1 - t
        return 3 * u * u * t * a + 3 * u * t * t * b + t * t * t
    }

    companion object {
        val Linear = SkinEasing(0f, 0f, 1f, 1f)
        val Ease = SkinEasing(0.25f, 0.1f, 0.25f, 1f)
        private val Named = mapOf(
            "linear" to Linear,
            "ease" to Ease,
            "ease-in" to SkinEasing(0.42f, 0f, 1f, 1f),
            "ease-out" to SkinEasing(0f, 0f, 0.58f, 1f),
            "ease-in-out" to SkinEasing(0.42f, 0f, 0.58f, 1f),
            "back-in" to SkinEasing(0.36f, 0f, 0.66f, -0.56f),
            "back-out" to SkinEasing(0.34f, 1.56f, 0.64f, 1f),
        )

        /** One of the names above or `cubic-bezier(x1, y1, x2, y2)`. */
        fun parse(raw: String?): SkinEasing? {
            val name = raw?.take(64)?.trim()?.lowercase() ?: return null
            Named[name]?.let { return it }
            if (!name.startsWith("cubic-bezier(") || !name.endsWith(")")) return null
            val points = name.removePrefix("cubic-bezier(").dropLast(1).split(',')
                .mapNotNull { point -> point.trim().toFloatOrNull()?.takeIf { it.isFinite() } }
            if (points.size != 4) return null
            return SkinEasing(points[0].coerceIn(0f, 1f), points[1].coerceIn(-3f, 3f), points[2].coerceIn(0f, 1f), points[3].coerceIn(-3f, 3f))
        }
    }
}

/** [easing] shapes the way from this keyframe to the next. */
data class SkinKey(val at: Float, val value: Float, val easing: SkinEasing)

/** One property's keyframes in order; outside them it holds the nearest one. */
data class SkinTrack(val property: SkinMotionProperty, val keys: List<SkinKey>) {
    fun valueAt(position: Float): Float {
        val i = keys.indexOfLast { it.at <= position }
        if (i < 0) return keys.first().value
        val key = keys[i]
        val next = keys.getOrNull(i + 1) ?: return key.value
        return key.value + (next.value - key.value) * key.easing.transform((position - key.at) / (next.at - key.at))
    }
}

enum class SkinRepeat { ONCE, LOOP, PINGPONG }

/** What moves an animation along: [TIME], or a value from 0 to 1 that is its position. */
enum class SkinClock { TIME, PROGRESS, BEAT, BASS, MID, TREBLE, LINE, WORD }

data class SkinAnimation(
    val tracks: List<SkinTrack>,
    val clock: SkinClock = SkinClock.TIME,
    val durationMs: Long = 1000L,
    val delayMs: Long = 0L,
    val repeat: SkinRepeat = SkinRepeat.ONCE,
) {
    /** When one round, there and back for [SkinRepeat.PINGPONG], is over. */
    val roundMs: Long get() = delayMs + if (repeat == SkinRepeat.PINGPONG) durationMs * 2 else durationMs

    /** Where on the keyframes it is after [elapsedMs]; [once] plays a looping one for a single round. */
    fun positionAt(elapsedMs: Long, once: Boolean = false): Float {
        val ms = (if (once) minOf(elapsedMs, roundMs) else elapsedMs) - delayMs
        if (ms <= 0) return 0f
        val place = when {
            repeat == SkinRepeat.PINGPONG -> (ms % (durationMs * 2)).let { if (it > durationMs) durationMs * 2 - it else it }
            repeat == SkinRepeat.LOOP && !once -> ms % durationMs
            else -> minOf(ms, durationMs)
        }
        return place.toFloat() / durationMs
    }

    fun addTo(pose: SkinPose, position: Float) {
        for (i in tracks.indices) pose.add(tracks[i].property, tracks[i].valueAt(position))
    }
}

/** Everything that moves an element right now, put together. Reused between frames. */
class SkinPose {
    private val values = FloatArray(SkinMotionProperty.entries.size)

    init {
        reset()
    }

    fun reset() = SkinMotionProperty.entries.forEach { values[it.ordinal] = it.neutral }

    fun add(property: SkinMotionProperty, value: Float) {
        val i = property.ordinal
        values[i] = if (property.neutral == 1f) values[i] * value else values[i] + value
    }

    operator fun get(property: SkinMotionProperty): Float = values[property.ordinal]
}

/** One-shot moments. [QUEUE] is songs added to or taken from the queue, [LINE] a new lyric line. */
enum class SkinEvent { SONG, PLAY, PAUSE, LIKE, UNLIKE, OPEN, BEAT, LINE, QUEUE }

/** [animation] plays when the element appears or the player opens, and on every new song with [eachSong]. */
data class SkinEnter(val animation: String, val eachSong: Boolean = false)

data class SkinSpring(val stiffness: Float = 400f, val damping: Float = 0.7f)

/** How a [SkinPoseState] comes and goes: [spring] when set, else [easing] over [durationMs]. */
data class SkinPoseTransition(val durationMs: Int = 300, val easing: SkinEasing = SkinEasing.Ease, val spring: SkinSpring? = null)

/** A pose the element takes while [condition] holds. */
data class SkinPoseState(
    val condition: SkinCondition,
    val pose: Map<SkinMotionProperty, Float>,
    val transition: SkinPoseTransition = SkinPoseTransition(),
) {
    /** [weight] is how far it is blended in; a spring may overshoot 1. */
    fun addTo(sum: SkinPose, weight: Float) {
        for ((property, value) in pose) sum.add(property, property.neutral + (value - property.neutral) * weight)
    }
}

/** An element's use of the player's named animations, and its states. */
data class SkinElementMotion(
    val animate: List<String> = emptyList(),
    val enter: SkinEnter? = null,
    val on: Map<SkinEvent, String> = emptyMap(),
    val states: List<SkinPoseState> = emptyList(),
)

enum class SkinBackgroundLoopType { DRIFT, BREATHE, ZOOM }

/** A background layer's endless, slow movement; runs only while music plays. */
data class SkinBackgroundLoop(val type: SkinBackgroundLoopType, val seconds: Float = 20f, val amount: Float = 0.5f) {

    /** Here [SkinMotionProperty.X] and [SkinMotionProperty.Y] are shares of the layer's size, not dp. */
    fun addTo(pose: SkinPose, phase: Float) {
        val turn = phase * 2 * PI
        val swell = ((1 - cos(turn)) / 2).toFloat() * amount
        when (type) {
            SkinBackgroundLoopType.DRIFT -> {
                val reach = amount * 0.15f
                pose.add(SkinMotionProperty.X, sin(turn).toFloat() * reach)
                pose.add(SkinMotionProperty.Y, sin(turn * 2).toFloat() * reach / 2)
                // Grown by as much as it travels, so its edges never come into view.
                pose.add(SkinMotionProperty.SCALE, 1f + 2 * reach)
            }
            SkinBackgroundLoopType.BREATHE -> pose.add(SkinMotionProperty.OPACITY, 1f - swell)
            SkinBackgroundLoopType.ZOOM -> pose.add(SkinMotionProperty.SCALE, 1f + swell / 2)
        }
    }
}
