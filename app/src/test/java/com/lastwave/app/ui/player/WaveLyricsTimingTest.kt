package com.lastwave.app.ui.player

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.lyrics.LyricSyllable
import kotlin.math.abs
import org.junit.Test

class WaveLyricsTimingTest {
    @Test
    fun missingFinalDurationUsesTheEntireKnownHold() {
        val timing = timing(listOf(LyricSyllable(1000L, 0L, "hold")), 6000L, intArrayOf(0, 0, 0, 0))

        assertThat(timing.completionMs).isEqualTo(6000L)
        assertThat(timing.fill(0, 0f, 1f, 3500L)).isWithin(0.0001f).of(0.5f)
        assertThat(timing.fill(0, 0.75f, 1f, 5500L)).isLessThan(1f)
        assertThat(timing.amplitude(5500L)).isGreaterThan(0.99f)
        assertThat(timing.center(5500L)).isGreaterThan(timing.center(5000L))
        assertThat(timing.fill(0, 0.75f, 1f, 6000L)).isEqualTo(1f)
    }

    @Test
    fun explicitShortDurationKeepsTheFollowingSilence() {
        val timing = timing(listOf(LyricSyllable(1000L, 300L, "stop")), 6000L, intArrayOf(0, 0))

        assertThat(timing.completionMs).isEqualTo(1300L)
        assertThat(timing.fill(0, 0f, 1f, 1300L)).isEqualTo(1f)
        assertThat(timing.amplitude(1200L)).isGreaterThan(0f)
        assertThat(timing.amplitude(2300L)).isLessThan(0.0001f)
    }

    @Test
    fun explicitLongHoldKeepsMovingUntilItsRealEnd() {
        val timing = timing(listOf(LyricSyllable(1000L, 5000L, "hold")), 7000L, intArrayOf(0, 0))

        assertThat(timing.completionMs).isEqualTo(6000L)
        assertThat(timing.fill(0, 0f, 1f, 3500L)).isWithin(0.0001f).of(0.5f)
        assertThat(timing.amplitude(5500L)).isGreaterThan(0.99f)
        assertThat(timing.center(5500L)).isGreaterThan(timing.center(5000L))
    }

    @Test
    fun wordsCannotRunPastTheNextWordOrLineBoundary() {
        val timing = timing(listOf(
            LyricSyllable(1000L, 2000L, "one"),
            LyricSyllable(1300L, 2000L, "two"),
        ), 1600L, intArrayOf(0, 1))

        assertThat(timing.completionMs).isEqualTo(1600L)
        assertThat(timing.fill(0, 0f, 1f, 1150L)).isWithin(0.0001f).of(0.5f)
        assertThat(timing.fill(0, 0f, 1f, 1300L)).isEqualTo(1f)
        assertThat(timing.fill(1, 0f, 1f, 1450L)).isWithin(0.0001f).of(0.5f)
        assertThat(timing.fill(1, 0f, 1f, 1600L)).isEqualTo(1f)
    }

    @Test
    fun authoritativeBoundaryCompletesLateProviderTokens() {
        val timing = timing(listOf(
            LyricSyllable(1000L, 500L, "one"),
            LyricSyllable(2000L, 500L, "late"),
        ), 1700L, intArrayOf(0, 1))

        assertThat(timing.completionMs).isEqualTo(1700L)
        assertThat(timing.fill(1, 0f, 1f, 1699L)).isEqualTo(0f)
        assertThat(timing.fill(1, 0f, 1f, 1700L)).isEqualTo(1f)
    }

    @Test
    fun unknownFinalDurationDoesNotSkipTheFinalToken() {
        val timing = timing(listOf(LyricSyllable(1000L, 0L, "last")), null, intArrayOf(0))

        assertThat(timing.completionMs).isEqualTo(1350L)
        assertThat(timing.fill(0, 0f, 1f, 999L)).isEqualTo(0f)
        assertThat(timing.fill(0, 0f, 1f, 1000L)).isEqualTo(0f)
        assertThat(timing.fill(0, 0f, 1f, 1175L)).isWithin(0.0001f).of(0.5f)
    }

    @Test
    fun authoritativeBoundaryAlsoCompletesLateZeroDurationTokens() {
        val timing = timing(listOf(
            LyricSyllable(1000L, 500L, "one"),
            LyricSyllable(2000L, 0L, "late"),
        ), 1700L, intArrayOf(0, 1))

        assertThat(timing.completionMs).isEqualTo(1700L)
        assertThat(timing.fill(1, 0f, 1f, 1699L)).isEqualTo(0f)
        assertThat(timing.fill(1, 0f, 1f, 1700L)).isEqualTo(1f)
    }

    @Test
    fun centerKeepsTravelingAcrossWordGapsAndUnequalLetterWidths() {
        val timing = WaveLyricsTiming(listOf(
            LyricSyllable(1000L, 300L, "wide"),
            LyricSyllable(1400L, 800L, "held"),
        ), 2200L, intArrayOf(0, 0, 1, 1),
            floatArrayOf(0f, 0.2f, 0f, 0.7f), floatArrayOf(0.2f, 1f, 0.7f, 1f))

        var previous = timing.center(900L)
        for (position in 902L..2300L step 2) {
            val current = timing.center(position)
            assertThat(current).isAtLeast(previous)
            previous = current
        }
        assertThat(timing.center(1380L)).isGreaterThan(timing.center(1320L))
        // These are glyph-center knots on either side of a word boundary.
        for (knot in listOf(1030L, 1180L, 1680L, 2080L)) {
            val leftVelocity = timing.center(knot) - timing.center(knot - 1L)
            val rightVelocity = timing.center(knot + 1L) - timing.center(knot)
            assertThat(abs(leftVelocity - rightVelocity)).isLessThan(0.0002f)
        }
    }

    @Test
    fun amplitudeRespondsSmoothlyToDwellAndRemainsDeterministic() {
        val timing = timing(listOf(
            LyricSyllable(1000L, 120L, "fast"),
            LyricSyllable(1120L, 1200L, "slow"),
        ), 2320L, intArrayOf(0, 0, 0, 0, 1, 1, 1, 1))
        val early = timing.amplitude(1100L)
        val sustained = timing.amplitude(2200L)

        assertThat(early).isGreaterThan(0f)
        assertThat(sustained).isGreaterThan(early)
        assertThat(abs(timing.amplitude(1121L) - timing.amplitude(1119L))).isLessThan(0.02f)
        timing.center(5000L)
        timing.amplitude(5000L)
        assertThat(timing.amplitude(1100L)).isEqualTo(early)
        assertThat(timing.amplitude(2200L)).isEqualTo(sustained)
        for (position in 900L..4000L step 5) {
            assertThat(timing.amplitude(position)).isAtLeast(0f)
            assertThat(timing.amplitude(position)).isAtMost(1f)
        }
    }

    @Test
    fun duplicateTimestampsAndEmptyTextHaveFiniteMotion() {
        val timing = timing(listOf(
            LyricSyllable(1000L, 0L, "same"),
            LyricSyllable(1000L, 500L, "time"),
        ), 1500L, intArrayOf(0, 1))
        val empty = timing(emptyList(), null, intArrayOf())

        assertThat(timing.fill(0, 0f, 1f, 1000L)).isEqualTo(1f)
        for (position in listOf(0L, 999L, 1000L, 1250L, 1500L, 2000L)) {
            assertThat(timing.center(position).isFinite()).isTrue()
            assertThat(timing.amplitude(position).isFinite()).isTrue()
            assertThat(empty.center(position)).isEqualTo(-0.5f)
            assertThat(empty.amplitude(position)).isEqualTo(0f)
        }
    }

    @Test
    fun fifteenFastWordsFinishEveryLetterAtTheLineBoundaryWithoutReversingFill() {
        val units = List(15) { LyricSyllable(1000L + it * 100L, 180L, "word") }
        val glyphUnits = IntArray(60) { it / 4 }
        val timing = timing(units, 2430L, glyphUnits)
        val previous = FloatArray(60)

        assertThat(timing.completionMs).isEqualTo(2430L)
        for (position in 900L..2430L step 5) {
            for (glyph in glyphUnits.indices) {
                val letter = glyph % 4
                val fill = timing.fill(glyphUnits[glyph], letter / 4f, (letter + 1) / 4f, position)
                assertThat(fill).isAtLeast(previous[glyph])
                previous[glyph] = fill
            }
        }
        for (glyph in glyphUnits.indices) {
            val letter = glyph % 4
            assertThat(timing.fill(glyphUnits[glyph], letter / 4f, (letter + 1) / 4f, 2430L)).isEqualTo(1f)
        }
        val beforeSeek = timing.fill(14, 0.75f, 1f, 2429L)
        timing.fill(14, 0.75f, 1f, 900L)
        timing.fill(14, 0.75f, 1f, 2430L)
        assertThat(timing.fill(14, 0.75f, 1f, 2429L)).isEqualTo(beforeSeek)
    }

    @Test
    fun veryShortFinalWordsHaveFiniteMotionAndCompleteOnTime() {
        for (duration in listOf(1L, 30L)) {
            val timing = timing(listOf(LyricSyllable(1000L, duration, "a")), 1000L + duration, intArrayOf(0))

            assertThat(timing.completionMs).isEqualTo(1000L + duration)
            assertThat(timing.fill(0, 0f, 1f, 1000L)).isEqualTo(0f)
            assertThat(timing.fill(0, 0f, 1f, 1000L + duration)).isEqualTo(1f)
            for (position in 999L..1001L + duration) {
                val amplitude = timing.amplitude(position)
                assertThat(timing.center(position).isFinite()).isTrue()
                assertThat(waveLetterEnvelope(0f, amplitude).isFinite()).isTrue()
            }
        }
    }

    @Test
    fun compactEnvelopeHasNoCurvatureStepWhenANeighborEnters() {
        for (strength in listOf(0f, 0.2f, 0.5f, 1f)) {
            for (step in -100..100) {
                val center = step / 100f
                val moving = (-4..4).count { waveLetterEnvelope(it - center, strength) > 0f }
                assertThat(moving).isAtMost(3)
            }
            val edge = 1.5f - 0.25f * strength
            val h = 0.001f
            val inside = waveLetterEnvelope(edge - h, strength)
            assertThat(waveLetterEnvelope(edge, strength)).isEqualTo(0f)
            assertThat(waveLetterEnvelope(edge + h, strength)).isEqualTo(0f)
            assertThat(inside / h).isLessThan(0.00001f)
            assertThat(inside / (h * h)).isLessThan(0.005f)
        }
    }

    private fun timing(units: List<LyricSyllable>, endMs: Long?, glyphUnits: IntArray): WaveLyricsTiming {
        val counts = IntArray(units.size)
        glyphUnits.forEach { counts[it]++ }
        val seen = IntArray(units.size)
        val starts = FloatArray(glyphUnits.size)
        val ends = FloatArray(glyphUnits.size)
        glyphUnits.forEachIndexed { glyph, unit ->
            starts[glyph] = seen[unit].toFloat() / counts[unit]
            ends[glyph] = (++seen[unit]).toFloat() / counts[unit]
        }
        return WaveLyricsTiming(units, endMs, glyphUnits, starts, ends)
    }
}
