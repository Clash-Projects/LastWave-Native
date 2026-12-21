package com.lastwave.app.playback.automix.engine

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** One EQ band's level over media time: [from] until [atUs], then linear to [to] over [rampUs]. 1 = open. */
class EqAutomation(val atUs: Long, val from: Float, val to: Float, val rampUs: Long) {
    fun levelAt(timeUs: Long): Float = when {
        timeUs <= atUs -> from
        timeUs >= atUs + rampUs -> to
        else -> from + (to - from) * ((timeUs - atUs).toFloat() / rampUs.coerceAtLeast(1L))
    }

    val settlesOpen: Boolean get() = to >= 1f
}

/** Beat-synced echo-out send over media time: ramps wet tail from 0 to [maxWet] starting at [atUs]. */
class EchoAutomation(
    val atUs: Long,
    val delayUs: Long,
    val maxWet: Float = 0.55f,
    val feedback: Float = 0.55f,
    val rampUs: Long = 350_000L,
) {
    fun wetAt(timeUs: Long): Float = when {
        timeUs <= atUs -> 0f
        timeUs >= atUs + rampUs -> maxWet
        else -> maxWet * ((timeUs - atUs).toFloat() / rampUs.coerceAtLeast(1L))
    }
}

/**
 * Per-deck DJ EQ + echo-out stage for AutoMix, run on the playback thread over
 * the deck's Float32 output:
 * - Bass high-pass sweep (10 Hz -> 150 Hz) for clean low-end handoffs.
 * - Treble low-pass sweep (20 kHz -> 2.5 kHz) for gentle entries.
 * - Midrange peaking scoop (1 kHz, up to -6 dB) so vocals/leads don't collide.
 * - Optional beat-synced echo-out tail with high-passed feedback.
 *
 * Idle (no schedule) it returns before touching a sample, so ordinary playback
 * stays bit-identical.
 */
class DeckEqStage {
    private class Command(
        val bass: EqAutomation?,
        val treble: EqAutomation?,
        val mid: EqAutomation? = null,
        val echo: EchoAutomation? = null,
        val restoreUs: Long = NONE,
    )

    private val command = AtomicReference<Command?>(null)
    private var seen: Command? = null
    private var bass: EqAutomation? = null
    private var treble: EqAutomation? = null
    private var mid: EqAutomation? = null
    private var echo: EchoAutomation? = null
    private var bassLevel = 1f
    private var trebleLevel = 1f
    private var midLevel = 1f
    /** 0 = dry signal, 1 = filtered path; slewed so engaging and releasing never step. */
    private var engagement = 0f
    private var rate = 0
    private val highPass = Biquad()
    private val lowPass = Biquad()
    private val midBell = Biquad()
    private var echoBuffer: Array<FloatArray>? = null
    private var echoWrite = 0
    private val echoHpState = DoubleArray(2)
    private var echoHpAlpha = 0.0

    /** Replaces bass and treble automation; mid and echo stay open. */
    fun schedule(bass: EqAutomation?, treble: EqAutomation?) =
        schedule(bass = bass, treble = treble, mid = null, echo = null)

    /** Replaces all bands' automation and optional echo-out tail; null stays open/dry. */
    fun schedule(
        bass: EqAutomation?,
        treble: EqAutomation?,
        mid: EqAutomation? = null,
        echo: EchoAutomation? = null,
    ) {
        command.set(Command(bass, treble, mid, echo))
    }

    /** Opens all EQ bands from wherever they are now, without a step, and drops echo. */
    fun restore(rampUs: Long = 200_000L) {
        command.set(Command(null, null, null, null, rampUs))
    }

    /** Immediate pass-through; only for a deck that is already silent. */
    fun clear() {
        command.set(null)
    }

    /** A seek or flush discards the filter and echo history, never the schedule. */
    fun resetFilter() {
        highPass.reset()
        lowPass.reset()
        midBell.reset()
        echoBuffer?.forEach { it.fill(0f) }
        echoWrite = 0
        echoHpState.fill(0.0)
    }

    /** Processes interleaved native-order Float32 in place. [mediaUs] is the first frame's media time. */
    fun process(output: ByteBuffer, channelCount: Int, sampleRate: Int, mediaUs: Long) {
        val requested = command.get()
        if (requested !== seen) {
            seen = requested
            when {
                requested == null -> {
                    bass = null
                    treble = null
                    mid = null
                    echo = null
                    bassLevel = 1f
                    trebleLevel = 1f
                    midLevel = 1f
                    engagement = 0f
                }
                requested.restoreUs != NONE -> {
                    bass = EqAutomation(mediaUs, bassLevel, 1f, requested.restoreUs)
                    treble = EqAutomation(mediaUs, trebleLevel, 1f, requested.restoreUs)
                    mid = EqAutomation(mediaUs, midLevel, 1f, requested.restoreUs)
                    echo = null
                }
                else -> {
                    bass = requested.bass
                    treble = requested.treble
                    mid = requested.mid
                    echo = requested.echo
                    if (requested.echo != null) {
                        echoBuffer?.forEach { it.fill(0f) }
                        echoWrite = 0
                        echoHpState.fill(0.0)
                    }
                }
            }
        }
        if (bass == null && treble == null && mid == null && echo == null) return
        // An offset the sink never reported would put every buffer past the
        // automation; pass through instead of cutting for no reason.
        if (channelCount !in 1..2 || sampleRate <= 0 || mediaUs !in 0L..MAX_MEDIA_US) return
        if (sampleRate != rate) {
            rate = sampleRate
            highPass.invalidate()
            lowPass.invalidate()
            midBell.invalidate()
            echoHpAlpha = 1.0 - kotlin.math.exp(-2.0 * PI * ECHO_HPF_HZ / sampleRate)
            resetFilter()
        }
        val activeEcho = echo
        val delayFrames = if (activeEcho != null) {
            val maxFrames = (sampleRate * MAX_ECHO_SECONDS).toInt()
            ensureEchoBuffer(maxFrames)
            (activeEcho.delayUs * sampleRate / 1_000_000L).toInt().coerceIn(1, maxFrames - 1)
        } else 0
        val bufLen = echoBuffer?.get(0)?.size ?: 0
        val samples = output.duplicate().order(ByteOrder.nativeOrder()).asFloatBuffer()
        val frames = samples.remaining() / channelCount
        val base = samples.position()
        val usPerFrame = 1_000_000.0 / sampleRate
        val engageStep = 1f / (ENGAGE_MS * sampleRate / 1000f)
        for (frame in 0 until frames) {
            val timeUs = mediaUs + (frame * usPerFrame).toLong()
            val bassNow = bass?.levelAt(timeUs) ?: 1f
            val trebleNow = treble?.levelAt(timeUs) ?: 1f
            val midNow = mid?.levelAt(timeUs) ?: 1f
            val echoWet = activeEcho?.wetAt(timeUs) ?: 0f
            val wanted = if (
                needsFilter(bass, bassNow, timeUs) ||
                needsFilter(treble, trebleNow, timeUs) ||
                needsFilter(mid, midNow, timeUs)
            ) 1f else 0f
            engagement = if (wanted > engagement) minOf(wanted, engagement + engageStep) else maxOf(wanted, engagement - engageStep)
            if (frame % COEFFICIENT_BLOCK == 0) {
                highPass.tune(sampleRate, BASS_OPEN_HZ * (BASS_CUT_HZ / BASS_OPEN_HZ).pow(1.0 - bassNow), highPass = true)
                lowPass.tune(sampleRate, TREBLE_OPEN_HZ * (TREBLE_CUT_HZ / TREBLE_OPEN_HZ).pow(1.0 - trebleNow), highPass = false)
                midBell.tunePeaking(sampleRate, MID_SCOOP_HZ, MID_SCOOP_Q, -MID_SCOOP_MAX_DB * (1.0 - midNow))
            }
            val readIdx = if (activeEcho != null && bufLen > 0) (echoWrite - delayFrames + bufLen) % bufLen else 0
            for (channel in 0 until channelCount) {
                val index = base + frame * channelCount + channel
                val x = samples.get(index).toDouble()
                // Filters run even while dry so they are settled when a cut begins.
                val eqOut = midBell.process(channel, lowPass.process(channel, highPass.process(channel, x)))
                var dryOut = if (engagement > 0f) x + engagement * (eqOut - x) else x
                if (activeEcho != null && bufLen > 0) {
                    val ring = echoBuffer!![channel]
                    val delayed = ring[readIdx].toDouble()
                    echoHpState[channel] += echoHpAlpha * (delayed - echoHpState[channel])
                    val delayedHp = delayed - echoHpState[channel]
                    ring[echoWrite] = (dryOut + delayedHp * activeEcho.feedback).toFloat().coerceIn(-1.5f, 1.5f)
                    if (echoWet > 0f) {
                        dryOut = (dryOut + echoWet * delayedHp).coerceIn(-1.5, 1.5)
                    }
                }
                if (engagement > 0f || echoWet > 0f) {
                    samples.put(index, dryOut.toFloat())
                }
            }
            if (activeEcho != null && bufLen > 0) {
                echoWrite = (echoWrite + 1) % bufLen
            }
        }
        val endUs = mediaUs + (frames * usPerFrame).toLong()
        bassLevel = bass?.levelAt(endUs) ?: 1f
        trebleLevel = treble?.levelAt(endUs) ?: 1f
        midLevel = mid?.levelAt(endUs) ?: 1f
        // All bands open again after their automation (and no active echo): back to idle and bit-exact.
        val eqAutoms = listOfNotNull(bass, treble, mid)
        val settled = activeEcho == null && eqAutoms.all { it.settlesOpen && endUs >= it.atUs + it.rampUs }
        if (settled && engagement == 0f) {
            bass = null
            treble = null
            mid = null
            if (command.compareAndSet(requested, null)) seen = null
            resetFilter()
        }
    }

    private fun ensureEchoBuffer(maxFrames: Int) {
        val current = echoBuffer
        if (current != null && current[0].size == maxFrames) return
        echoBuffer = Array(2) { FloatArray(maxFrames) }
        echoWrite = 0
        echoHpState.fill(0.0)
    }

    /** Untouched until a band's own automation starts moving, or while it sits closed. */
    private fun needsFilter(automation: EqAutomation?, level: Float, timeUs: Long): Boolean {
        automation ?: return false
        if (level < 1f) return true
        return !automation.settlesOpen && timeUs >= automation.atUs
    }

    private class Biquad {
        private var b0 = 1.0
        private var b1 = 0.0
        private var b2 = 0.0
        private var a1 = 0.0
        private var a2 = 0.0
        private var tunedKey = Double.NaN
        private val z1 = DoubleArray(2)
        private val z2 = DoubleArray(2)

        fun invalidate() {
            tunedKey = Double.NaN
        }

        fun reset() {
            z1.fill(0.0)
            z2.fill(0.0)
        }

        fun tune(sampleRate: Int, cutoffHz: Double, highPass: Boolean) {
            val hz = cutoffHz.coerceAtMost(sampleRate * 0.45)
            val key = if (highPass) hz else -hz
            if (key == tunedKey) return
            tunedKey = key
            val w0 = 2.0 * PI * hz / sampleRate
            val alpha = sin(w0) / sqrt(2.0)
            val cosW0 = cos(w0)
            val a0 = 1.0 + alpha
            if (highPass) {
                b0 = (1.0 + cosW0) / 2.0 / a0
                b1 = -(1.0 + cosW0) / a0
            } else {
                b0 = (1.0 - cosW0) / 2.0 / a0
                b1 = (1.0 - cosW0) / a0
            }
            b2 = b0
            a1 = -2.0 * cosW0 / a0
            a2 = (1.0 - alpha) / a0
        }

        fun tunePeaking(sampleRate: Int, centerHz: Double, q: Double, gainDb: Double) {
            val key = centerHz * 100.0 + gainDb
            if (key == tunedKey) return
            tunedKey = key
            if (kotlin.math.abs(gainDb) < 1e-4) {
                b0 = 1.0; b1 = 0.0; b2 = 0.0; a1 = 0.0; a2 = 0.0
                return
            }
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * centerHz.coerceAtMost(sampleRate * 0.45) / sampleRate
            val alpha = sin(w0) / (2.0 * q)
            val cosW0 = cos(w0)
            val a0 = 1.0 + alpha / a
            b0 = (1.0 + alpha * a) / a0
            b1 = (-2.0 * cosW0) / a0
            b2 = (1.0 - alpha * a) / a0
            a1 = (-2.0 * cosW0) / a0
            a2 = (1.0 - alpha / a) / a0
        }

        fun process(channel: Int, x: Double): Double {
            val y = b0 * x + z1[channel]
            z1[channel] = b1 * x - a1 * y + z2[channel]
            z2[channel] = b2 * x - a2 * y
            return y
        }
    }

    private companion object {
        const val BASS_OPEN_HZ = 10.0
        const val BASS_CUT_HZ = 150.0
        const val TREBLE_OPEN_HZ = 20_000.0
        const val TREBLE_CUT_HZ = 2_500.0
        const val MID_SCOOP_HZ = 1_000.0
        const val MID_SCOOP_Q = 0.9
        const val MID_SCOOP_MAX_DB = 6.0
        const val ECHO_HPF_HZ = 280.0
        const val MAX_ECHO_SECONDS = 1.5
        const val ENGAGE_MS = 20f
        const val COEFFICIENT_BLOCK = 32
        const val NONE = Long.MIN_VALUE
        /** Six hours: anything later is a timebase error, not a song. */
        const val MAX_MEDIA_US = 6L * 3_600_000_000L
    }
}
