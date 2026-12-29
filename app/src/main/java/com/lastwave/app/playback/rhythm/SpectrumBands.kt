package com.lastwave.app.playback.rhythm

import com.lastwave.app.data.recognition.SpectralFft
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow

/** Turns a run of mono samples into [COUNT] log-spaced band levels for a visualizer. */
internal class SpectrumBands {
    private val fft = SpectralFft(SIZE)
    private val window = DoubleArray(SIZE) { 0.5 - 0.5 * cos(2 * PI * it / SIZE) }
    private val frame = DoubleArray(SIZE)
    private val power = DoubleArray(SIZE / 2 + 1)
    private val edges = IntArray(COUNT + 1)
    private var filled = 0
    private var rate = 0

    /** Levels 0..1, low to high, each time [SIZE] samples have come in; null in between. */
    fun add(sample: Float, sampleRate: Int): FloatArray? {
        if (sampleRate != rate) setRate(sampleRate)
        frame[filled] = sample * window[filled]
        if (++filled < SIZE) return null
        filled = 0
        fft.powerSpectrum(frame, power)
        return FloatArray(COUNT) { band ->
            var loudest = 0.0
            for (bin in edges[band] until edges[band + 1]) if (power[bin] > loudest) loudest = power[bin]
            // 0 dB is a full-scale sine through this window. Highs carry less energy, so they get a small lift.
            val db = 10 * log10(loudest / FULL_SCALE + 1e-12) + band * TILT_DB
            ((db + RANGE_DB) / RANGE_DB).toFloat().coerceIn(0f, 1f)
        }
    }

    private fun setRate(sampleRate: Int) {
        rate = sampleRate
        filled = 0
        val top = minOf(MAX_HZ, sampleRate / 2.0)
        edges[0] = 1
        for (i in 1..COUNT) {
            val hz = MIN_HZ * (top / MIN_HZ).pow(i.toDouble() / COUNT)
            // At least one bin each: the lowest bands are narrower than a bin.
            edges[i] = (hz * SIZE / sampleRate).toInt().coerceIn(edges[i - 1] + 1, SIZE / 2 + 1 - (COUNT - i))
        }
    }

    companion object {
        const val COUNT = 24
        private const val SIZE = 512
        private const val FULL_SCALE = (SIZE / 4.0) * (SIZE / 4.0)
        private const val RANGE_DB = 60.0
        private const val TILT_DB = 0.6
        private const val MIN_HZ = 50.0
        private const val MAX_HZ = 12_000.0
    }
}
