package com.lastwave.app.ui.player

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.lyrics.LyricLine
import com.lastwave.app.data.lyrics.LyricSyllable
import org.junit.Test

class RomanizedLyricsTimingTest {

    private fun syllable(time: Long, duration: Long, text: String) =
        LyricSyllable(timeMs = time, durationMs = duration, text = text)

    @Test
    fun romanizedUnitsForWordSyncedGroupFollowsSungSyllables() {
        val line = LyricLine(
            timeMs = 1_000,
            durationMs = 2_000,
            text = "夜に駆ける",
            syllables = listOf(
                syllable(1_000, 500, "夜"),
                syllable(1_500, 500, "に"),
                syllable(2_000, 500, "駆ける"),
            ),
        )
        val group = buildLyricsStage(listOf(line)).items.filterIsInstance<LyricLineGroup>().single()
        val units = romanizedUnitsFor(group, "Yoru ni kakeru")
        assertThat(units.map { it.text }).containsExactly("Yoru", "ni", "kakeru").inOrder()
        assertThat(units.map { it.timeMs }).containsExactly(1_000L, 1_500L, 2_000L).inOrder()
    }

    @Test
    fun romanizedUnitsForPrefersStoredTransliterationTiming() {
        val line = LyricLine(
            timeMs = 1_000,
            durationMs = 2_000,
            text = "夜に駆ける",
            syllables = listOf(
                syllable(1_000, 1_000, "夜に"),
                syllable(2_000, 1_000, "駆ける"),
            ),
            transliteration = "Yoru ni kakeru",
            transliterationSyllables = listOf(
                syllable(1_100, 400, "Yoru"),
                syllable(1_600, 400, "ni"),
                syllable(2_100, 500, "kakeru"),
            ),
        )
        val group = buildLyricsStage(listOf(line)).items.filterIsInstance<LyricLineGroup>().single()
        val derived = romanizedUnitsFor(group, "Yoru ni kakeru")
        assertThat(derived.map { it.timeMs }).containsExactly(1_000L, 1_500L, 2_000L).inOrder()
        val stored = romanizedUnitsFor(group, "Yoru ni kakeru", line)
        assertThat(stored.map { it.text }).containsExactly("Yoru", "ni", "kakeru").inOrder()
        assertThat(stored.map { it.timeMs }).containsExactly(1_100L, 1_600L, 2_100L).inOrder()
    }

    @Test
    fun romanizedUnitsForLineSyncedGroupSpreadsAcrossKnownLine() {
        val line = LyricLine(timeMs = 2_000, durationMs = 1_000, text = "こんにちは")
        val group = buildLyricsStage(listOf(line)).items.filterIsInstance<LyricLineGroup>().single()
        val units = romanizedUnitsFor(group, "konnichi wa")
        assertThat(units).hasSize(2)
        assertThat(units.first().timeMs).isEqualTo(2_000L)
        assertThat(units.last().timeMs + units.last().durationMs).isEqualTo(3_000L)
    }

    @Test
    fun romanizedUnitsForUntimedGroupGivesNoTiming() {
        val line = LyricLine(timeMs = 2_000, text = "こんにちは")
        val group = buildLyricsStage(listOf(line)).items.filterIsInstance<LyricLineGroup>().single()
        assertThat(group.endKnown).isFalse()
        assertThat(romanizedUnitsFor(group, "konnichiwa")).isEmpty()
    }

    @Test
    fun sweepHasTimingOnlyWhenUnitsSpellTheDisplayedText() {
        val units = listOf(syllable(0, 400, "Yoru"), syllable(400, 600, "ni"), syllable(1_000, 800, "kakeru"))
        assertThat(LyricWordSweep("Yoru ni kakeru", units).hasTiming).isTrue()
        assertThat(LyricWordSweep("Yoru ni kakeru", emptyList()).hasTiming).isFalse()
        assertThat(LyricWordSweep("completely different", units).hasTiming).isFalse()
    }
}
