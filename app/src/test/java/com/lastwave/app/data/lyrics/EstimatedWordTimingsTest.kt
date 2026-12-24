package com.lastwave.app.data.lyrics

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class EstimatedWordTimingsTest {

    private fun line(t: Long, d: Long = 0L, text: String, syl: List<LyricSyllable> = emptyList()) =
        LyricLine(timeMs = t, durationMs = d, text = text, syllables = syl)

    @Test
    fun alreadyWordSyncedLinesAreUntouched() {
        val lines = listOf(
            line(0L, 1000L, "Hello world", listOf(
                LyricSyllable(0L, 500L, "Hello"),
                LyricSyllable(500L, 500L, "world"),
            )),
        )
        assertThat(EstimatedWordTimings.estimateWordTimings(lines)).isEqualTo(lines)
    }

    @Test
    fun lineSyncLineGetsProportionalTiming() {
        val lines = listOf(
            line(0L, 4_000L, "A quick brown fox"),
            line(4_000L, 4_000L, "jumps over the lazy dog"),
        )
        val estimated = EstimatedWordTimings.estimateWordTimings(lines)

        val first = estimated[0]
        assertThat(first.hasSyllables).isTrue()
        // Starts at the line start.
        assertThat(first.syllables.first().timeMs).isEqualTo(0L)
        // Last token ends exactly at the line end.
        assertThat(first.syllables.last().timeMs + first.syllables.last().durationMs).isEqualTo(4_000L)
        // Monotonic, non-overlapping.
        var prevEnd = 0L
        for (s in first.syllables) {
            assertThat(s.timeMs).isAtLeast(prevEnd)
            prevEnd = s.timeMs + s.durationMs
        }
        // Tokens reproduce the authored text exactly when joined.
        assertThat(first.syllables.joinToString(" ") { it.text }).isEqualTo("A quick brown fox")
    }

    @Test
    fun zeroDurationLineUsesNextLineStart() {
        val lines = listOf(
            line(0L, text = "Alpha beta"),
            line(3_000L, text = "Gamma delta"),
        )
        val estimated = EstimatedWordTimings.estimateWordTimings(lines)

        assertThat(estimated[0].syllables.first().timeMs).isEqualTo(0L)
        assertThat(estimated[0].syllables.last().timeMs + estimated[0].syllables.last().durationMs).isEqualTo(3_000L)
    }

    @Test
    fun lastLineWithZeroDurationUsesFallbackDuration() {
        val lines = listOf(line(0L, text = "Solo line"))
        val estimated = EstimatedWordTimings.estimateWordTimings(lines)

        assertThat(estimated[0].syllables.last().timeMs + estimated[0].syllables.last().durationMs).isEqualTo(4_500L)
    }

    @Test
    fun singleTokenLineIsLeftUntouched() {
        val lines = listOf(line(0L, 2_000L, "Alone"))
        assertThat(EstimatedWordTimings.estimateWordTimings(lines)).isEqualTo(lines)
    }

    @Test
    fun markerAndBlankLinesAreLeftUntouched() {
        val lines = listOf(
            line(0L, text = "♪"),
            line(1_000L, text = "…"),
            line(2_000L, text = "   "),
            line(3_000L, text = "Real line one two"),
        )
        val estimated = EstimatedWordTimings.estimateWordTimings(lines)

        assertThat(estimated[0].hasSyllables).isFalse()
        assertThat(estimated[1].hasSyllables).isFalse()
        assertThat(estimated[2].hasSyllables).isFalse()
        assertThat(estimated[3].hasSyllables).isTrue()
    }

    @Test
    fun spacelessScriptSplitsByCharacter() {
        val lines = listOf(line(0L, 3_000L, "你好世界"))
        val estimated = EstimatedWordTimings.estimateWordTimings(lines)

        assertThat(estimated[0].syllables.map { it.text }).containsExactly("你", "好", "世", "界").inOrder()
        assertThat(estimated[0].syllables.first().timeMs).isEqualTo(0L)
        assertThat(estimated[0].syllables.last().timeMs + estimated[0].syllables.last().durationMs).isEqualTo(3_000L)
    }

    @Test
    fun weightsProportionallyGiveLongerWordsMoreTime() {
        val lines = listOf(line(0L, 1_000L, "a bcdef"))
        val estimated = EstimatedWordTimings.estimateWordTimings(lines)

        val syl = estimated[0].syllables
        assertThat(syl).hasSize(2)
        // "a" gets 1 unit, "bcdef" gets 5 units => bcdef gets 5/6 of the span.
        assertThat(syl[0].durationMs).isLessThan(syl[1].durationMs)
        assertThat(syl[0].timeMs + syl[0].durationMs).isEqualTo(syl[1].timeMs)
        assertThat(syl[1].timeMs + syl[1].durationMs).isEqualTo(1_000L)
    }

    @Test
    fun punctuationGluesToPrecedingWordButStillGetsItsOwnSlot() {
        val lines = listOf(line(0L, 2_000L, "Hello, world!"))
        val estimated = EstimatedWordTimings.estimateWordTimings(lines)

        assertThat(estimated[0].syllables.map { it.text }).containsExactly("Hello,", "world!").inOrder()
        assertThat(estimated[0].syllables.last().timeMs + estimated[0].syllables.last().durationMs).isEqualTo(2_000L)
    }

    @Test
    fun tabSeparatedWordsAreSplit() {
        val lines = listOf(line(0L, 2_000L, "Hello\tworld"))
        val estimated = EstimatedWordTimings.estimateWordTimings(lines)

        assertThat(estimated[0].syllables.map { it.text }).containsExactly("Hello", "world").inOrder()
        assertThat(estimated[0].syllables.last().timeMs + estimated[0].syllables.last().durationMs).isEqualTo(2_000L)
    }

    @Test
    fun estimateIsIdempotent() {
        val lines = listOf(line(0L, 2_000L, "Alpha beta gamma"))
        val once = EstimatedWordTimings.estimateWordTimings(lines)
        val twice = EstimatedWordTimings.estimateWordTimings(once)
        assertThat(twice).isEqualTo(once)
    }
}
