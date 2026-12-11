package com.lastwave.app.ui.player

import com.lastwave.app.data.lyrics.LyricSyllable
import kotlin.math.abs
import kotlin.math.exp

/** Timestamp-derived motion stays identical after seeks and skipped frames. */
internal class WaveLyricsTiming(
    units: List<LyricSyllable>,
    endMs: Long?,
    glyphUnits: IntArray,
    progressStarts: FloatArray,
    progressEnds: FloatArray,
) {
    private val starts = LongArray(units.size) { units[it].timeMs }
    private val boundary = endMs
    private val ends = LongArray(units.size) { index ->
        val start = starts[index]
        val next = starts.getOrNull(index + 1)?.takeIf { it >= start }
        val duration = units[index].durationMs
        val proposed = when {
            duration > 0L -> start + duration
            next != null -> next
            boundary != null && boundary > start -> boundary
            else -> start + 350L
        }
        minOf(proposed, next ?: proposed, boundary ?: proposed)
    }

    val completionMs: Long = ends.maxOrNull()?.let { minOf(it, boundary ?: it) } ?: endMs ?: 0L

    private val knotTimes: DoubleArray
    private val knotPositions: DoubleArray
    private val knotVelocities: DoubleArray
    private val eventTimes: DoubleArray
    private val eventTargets: DoubleArray
    private val eventValues: DoubleArray
    private val eventVelocities: DoubleArray

    init {
        val glyphCount = minOf(glyphUnits.size, progressStarts.size, progressEnds.size)
        val validGlyphs = (0 until glyphCount).filter { glyphUnits[it] in units.indices }
        val counts = IntArray(units.size)
        validGlyphs.forEach { counts[glyphUnits[it]]++ }
        val knots = ArrayList<Knot>(validGlyphs.size + 2)
        fun addKnot(time: Double, position: Double) {
            val previous = knots.lastOrNull()
            if (previous != null && time <= previous.time) {
                // Equal timestamps have one destination, not a zero-duration jump.
                previous.position = maxOf(previous.position, position)
            } else knots += Knot(time, position)
        }
        validGlyphs.firstOrNull()?.let { first ->
            addKnot(minOf(starts[glyphUnits[first]], completionMs).toDouble(), first - 0.5)
        }
        for (glyph in validGlyphs) {
            val unit = glyphUnits[glyph]
            val duration = (ends[unit] - starts[unit]).coerceAtLeast(0L).toDouble()
            val middle = ((progressStarts[glyph] + progressEnds[glyph]) * 0.5f).coerceIn(0f, 1f)
            val time = starts[unit] + duration * middle
            if (time <= completionMs) addKnot(time, glyph.toDouble())
        }
        validGlyphs.lastOrNull()?.let { addKnot(completionMs.toDouble(), it + 0.5) }
        knotTimes = DoubleArray(knots.size) { knots[it].time }
        knotPositions = DoubleArray(knots.size) { knots[it].position }
        knotVelocities = DoubleArray(knots.size)
        for (index in 1 until knots.lastIndex) {
            val before = (knotPositions[index] - knotPositions[index - 1]) /
                (knotTimes[index] - knotTimes[index - 1])
            val after = (knotPositions[index + 1] - knotPositions[index]) /
                (knotTimes[index + 1] - knotTimes[index])
            // Shared positive tangents keep the quintic monotone through tempo changes.
            knotVelocities[index] = minOf(before, after).coerceAtLeast(0.0)
        }

        val targets = sortedMapOf<Long, Double>()
        val sungUnits = units.indices.filter { starts[it] < completionMs && ends[it] > starts[it] }
        for (index in sungUnits.indices) {
            val unit = sungUnits[index]
            val dwell = (ends[unit] - starts[unit]).toDouble() / counts[unit].coerceAtLeast(1)
            val slow = ((dwell - 40.0) / 180.0).coerceIn(0.0, 1.0)
            targets[starts[unit]] = 0.5 + 0.5 * slow * slow * (3.0 - 2.0 * slow)
            val next = sungUnits.getOrNull(index + 1)
            if (next == null || starts[next] - ends[unit] > 140L) targets[ends[unit]] = 0.0
        }
        targets[completionMs] = 0.0
        eventTimes = targets.keys.map { it.toDouble() }.toDoubleArray()
        eventTargets = targets.values.toDoubleArray()
        eventValues = DoubleArray(targets.size)
        eventVelocities = DoubleArray(targets.size)
        for (index in 1 until eventTimes.size) {
            val elapsed = eventTimes[index] - eventTimes[index - 1]
            val offset = eventValues[index - 1] - eventTargets[index - 1]
            val coefficient = eventVelocities[index - 1] + DAMPING_RATE * offset
            val decay = exp(-DAMPING_RATE * elapsed)
            eventValues[index] = eventTargets[index - 1] + (offset + coefficient * elapsed) * decay
            eventVelocities[index] = (eventVelocities[index - 1] - DAMPING_RATE * coefficient * elapsed) * decay
        }
    }

    fun fill(unit: Int, progressStart: Float, progressEnd: Float, positionMs: Long): Float {
        if (unit !in starts.indices) return 0f
        if (positionMs >= completionMs) return 1f
        if (positionMs < starts[unit]) return 0f
        if (positionMs >= ends[unit]) return 1f
        val duration = (ends[unit] - starts[unit]).coerceAtLeast(1L)
        val progress = ((positionMs - starts[unit]).toDouble() / duration).toFloat().coerceIn(0f, 1f)
        return lyricSmoothStep((progress - progressStart) / (progressEnd - progressStart).coerceAtLeast(0.0001f))
    }

    fun center(positionMs: Long): Float {
        if (knotTimes.isEmpty()) return -0.5f
        val position = positionMs.toDouble()
        val index = upperBound(knotTimes, position) - 1
        if (index < 0) return knotPositions.first().toFloat()
        if (index >= knotTimes.lastIndex) return knotPositions.last().toFloat()
        val span = knotTimes[index + 1] - knotTimes[index]
        val t = ((position - knotTimes[index]) / span).coerceIn(0.0, 1.0)
        val distance = knotPositions[index + 1] - knotPositions[index]
        val startVelocity = knotVelocities[index] * span
        val endVelocity = knotVelocities[index + 1] * span
        val cubic = 10.0 * distance - 6.0 * startVelocity - 4.0 * endVelocity
        val quartic = -15.0 * distance + 8.0 * startVelocity + 7.0 * endVelocity
        val quintic = 6.0 * distance - 3.0 * startVelocity - 3.0 * endVelocity
        val offset = startVelocity * t + t * t * t * (cubic + t * (quartic + t * quintic))
        return (knotPositions[index] + offset)
            .coerceIn(knotPositions[index], knotPositions[index + 1]).toFloat()
    }

    fun amplitude(positionMs: Long): Float {
        val index = upperBound(eventTimes, positionMs.toDouble()) - 1
        if (index < 0) return 0f
        val elapsed = positionMs - eventTimes[index]
        val offset = eventValues[index] - eventTargets[index]
        val coefficient = eventVelocities[index] + DAMPING_RATE * offset
        // Exact critically damped response; no prior rendered frame participates.
        return (eventTargets[index] + (offset + coefficient * elapsed) * exp(-DAMPING_RATE * elapsed))
            .coerceIn(0.0, 1.0).toFloat()
    }

    private class Knot(val time: Double, var position: Double)

    private companion object {
        const val DAMPING_RATE = 1.0 / 55.0

        fun upperBound(times: DoubleArray, position: Double): Int {
            var low = 0
            var high = times.size
            while (low < high) {
                val middle = (low + high) ushr 1
                if (times[middle] <= position) low = middle + 1 else high = middle
            }
            return low
        }
    }
}

/** Value, slope and curvature reach zero before a fourth letter can enter. */
internal fun waveLetterEnvelope(distance: Float, amplitude: Float): Float {
    val strength = amplitude.coerceIn(0f, 1f)
    val radius = 1.5f - 0.25f * strength
    if (abs(distance) >= radius) return 0f
    val normalized = distance / radius
    val taper = 1f - normalized * normalized
    return strength * taper * taper * taper
}
