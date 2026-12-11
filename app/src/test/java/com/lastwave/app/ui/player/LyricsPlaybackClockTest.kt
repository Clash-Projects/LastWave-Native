package com.lastwave.app.ui.player

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.abs

class LyricsPlaybackClockTest {
    private fun nanos(ms: Long) = ms * 1_000_000L

    @Test
    fun sampleAgeStartsAtReceiptBetweenFrames() {
        val clock = LyricsPlaybackClock(1000L, 0L)
        clock.setPlayback(true, 1f, 0L)
        clock.observe(1060L, nanos(60))
        assertThat(clock.frame(nanos(75))).isEqualTo(1075L)
    }

    @Test
    fun driftCorrectionIsSmoothAtEveryRefreshRate() {
        val results = listOf(60, 90, 120).map { hz ->
            val clock = LyricsPlaybackClock(1000L, 0L)
            clock.setPlayback(true, 1f, 0L)
            var nextSample = 60L
            var previous = 1000L
            for (frame in 1..hz * 2) {
                val now = frame * 1_000_000_000L / hz
                while (nanos(nextSample) <= now) {
                    clock.observe(1000L + nextSample + 30L, nanos(nextSample))
                    nextSample += 60L
                }
                val position = clock.frame(now)
                assertThat(position).isAtLeast(previous)
                assertThat(position - previous).isAtMost(1_000L / hz + 6L)
                previous = position
            }
            previous
        }
        assertThat(results.max() - results.min()).isAtMost(2L)
        assertThat(abs(results.first() - 3030L)).isAtMost(2L)
    }

    @Test
    fun staleSamplesFreezeAndUnchangedEmissionsDoNotExtendPrediction() {
        val clock = LyricsPlaybackClock(1000L, 0L)
        clock.setPlayback(true, 1f, 0L)
        clock.frame(nanos(200))
        clock.observe(1000L, nanos(200))
        assertThat(clock.frame(nanos(500))).isEqualTo(1250L)
        assertThat(clock.frame(nanos(5000))).isEqualTo(1250L)
        clock.observe(6000L, nanos(5000))
        assertThat(clock.frame(nanos(5010))).isEqualTo(6010L)
    }

    @Test
    fun pauseAndResumeDoNotAdvanceThroughPausedTime() {
        val clock = LyricsPlaybackClock(1000L, 0L)
        clock.setPlayback(true, 1f, 0L)
        clock.observe(1120L, nanos(120))
        assertThat(clock.frame(nanos(150))).isEqualTo(1150L)
        clock.setPlayback(false, 1f, nanos(150))
        assertThat(clock.frame(nanos(10000))).isEqualTo(1150L)
        clock.observe(1150L, nanos(10000))
        clock.setPlayback(true, 1f, nanos(10000))
        assertThat(clock.frame(nanos(10020))).isEqualTo(1170L)
    }

    @Test
    fun playbackSpeedAndRateChangesUseMediaTime() {
        val clock = LyricsPlaybackClock(1000L, 0L)
        clock.setPlayback(true, 2f, 0L)
        assertThat(clock.frame(nanos(100))).isEqualTo(1200L)
        clock.observe(1200L, nanos(100))
        assertThat(clock.frame(nanos(150))).isEqualTo(1300L)
        clock.setPlayback(true, 0.5f, nanos(150))
        assertThat(clock.frame(nanos(200))).isEqualTo(1325L)
    }

    @Test
    fun seeksRebaseImmediatelyInBothDirectionsIncludingShortTapSeeks() {
        val clock = LyricsPlaybackClock(1000L, 0L)
        clock.setPlayback(true, 1f, 0L)
        clock.observe(10000L, nanos(100))
        assertThat(clock.frame(nanos(100))).isEqualTo(10000L)
        clock.observe(1500L, nanos(110))
        assertThat(clock.frame(nanos(110))).isEqualTo(1500L)
        clock.seek(1550L, nanos(120))
        assertThat(clock.frame(nanos(120))).isEqualTo(1550L)
    }

    @Test
    fun finalCoarsePauseSampleDoesNotRewindTheFrozenFrame() {
        val clock = LyricsPlaybackClock(1000L, 0L)
        clock.setPlayback(true, 1f, 0L)
        clock.observe(1120L, nanos(120))
        clock.frame(nanos(150))
        clock.setPlayback(false, 1f, nanos(155))
        clock.observe(1140L, nanos(160))
        assertThat(clock.frame(nanos(5000))).isEqualTo(1155L)
        clock.setPlayback(true, 1f, nanos(5000))
        assertThat(clock.frame(nanos(5010))).isAtLeast(1155L)
    }

    @Test
    fun delayedOldSampleCannotUndoAnOptimisticTapSeek() {
        val clock = LyricsPlaybackClock(1000L, 0L)
        clock.setPlayback(true, 1f, 0L)
        clock.seek(10000L, nanos(100))
        clock.observe(1120L, nanos(120))
        assertThat(clock.frame(nanos(120))).isEqualTo(10020L)
        clock.observe(10040L, nanos(140))
        assertThat(clock.frame(nanos(150))).isEqualTo(10050L)
        clock.seek(10080L, nanos(150))
        clock.observe(10050L, nanos(155))
        assertThat(clock.frame(nanos(160))).isEqualTo(10090L)
    }

    @Test
    fun failedSeekEventuallyFollowsTheRealPlayerAgain() {
        val clock = LyricsPlaybackClock(1000L, 0L)
        clock.setPlayback(true, 1f, 0L)
        clock.seek(10000L, nanos(100))
        clock.observe(1200L, nanos(200))
        clock.observe(1400L, nanos(400))
        assertThat(clock.frame(nanos(400))).isEqualTo(1400L)
    }

    @Test
    fun speedChangeAfterStalePredictionRemainsBounded() {
        val clock = LyricsPlaybackClock(1000L, 0L)
        clock.setPlayback(true, 2f, 0L)
        assertThat(clock.frame(nanos(1000))).isEqualTo(1500L)
        clock.setPlayback(true, 0.5f, nanos(1000))
        assertThat(clock.frame(nanos(5000))).isEqualTo(1625L)
        assertThat(clock.frame(nanos(10000))).isEqualTo(1625L)
    }

}
