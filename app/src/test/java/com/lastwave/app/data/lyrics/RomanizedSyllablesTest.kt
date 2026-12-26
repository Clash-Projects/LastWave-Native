package com.lastwave.app.data.lyrics

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RomanizedSyllablesTest {

    private fun syl(time: Long, duration: Long, text: String, bg: Boolean = false) =
        LyricSyllable(timeMs = time, durationMs = duration, text = text, isBackground = bg)

    @Test
    fun tokenize_splitsOnWhitespaceAndDropsBlanks() {
        assertThat(RomanizedSyllables.tokenize("  Yoru   ni\tkakeru \n")).containsExactly("Yoru", "ni", "kakeru").inOrder()
        assertThat(RomanizedSyllables.tokenize("   ")).isEmpty()
    }

    @Test
    fun align_matchingTokenCountKeepsSourceTiming() {
        val source = listOf(syl(1_000, 400, "こん"), syl(1_500, 300, "にちは"))
        val units = RomanizedSyllables.align("konnichiwa sekai", source, lineStartMs = 1_000, lineEndMs = 2_000)
        assertThat(units.map { it.text }).containsExactly("konnichiwa", "sekai").inOrder()
        assertThat(units.map { it.timeMs }).containsExactly(1_000L, 1_500L).inOrder()
        assertThat(units.map { it.durationMs }).containsExactly(400L, 300L).inOrder()
    }

    @Test
    fun align_fewerTokensSpreadOverSourceUnits() {
        val source = listOf(
            syl(0, 200, "a"), syl(300, 200, "b"), syl(600, 200, "c"), syl(1_000, 300, "d"),
        )
        val units = RomanizedSyllables.align("x y", source, lineStartMs = 0, lineEndMs = 1_300)
        assertThat(units.map { it.text }).containsExactly("x", "y").inOrder()
        assertThat(units.map { it.timeMs }).containsExactly(0L, 600L).inOrder()
        assertThat(units.map { it.durationMs }).containsExactly(600L, 700L).inOrder()
    }

    @Test
    fun align_moreTokensSplitSourceUnitSpan() {
        val source = listOf(syl(0, 1_000, "あ"), syl(1_200, 400, "い"))
        val units = RomanizedSyllables.align("a b c", source, lineStartMs = 0, lineEndMs = 1_600)
        assertThat(units.map { it.text }).containsExactly("a", "b", "c").inOrder()
        assertThat(units.map { it.timeMs }).containsExactly(0L, 600L, 1_200L).inOrder()
        assertThat(units.map { it.durationMs }).containsExactly(600L, 600L, 400L).inOrder()
    }

    @Test
    fun align_singleTokenIsSplitAcrossSourceSyllables() {
        val source = listOf(syl(0, 200, "こ"), syl(200, 200, "ん"), syl(400, 200, "に"), syl(600, 200, "ち"))
        val units = RomanizedSyllables.align("konnichi", source, lineStartMs = 0, lineEndMs = 800)
        assertThat(units).hasSize(4)
        assertThat(units.joinToString("") { it.text }).isEqualTo("konnichi")
        assertThat(units.map { it.timeMs }).containsExactly(0L, 200L, 400L, 600L).inOrder()
        assertThat(units.map { it.durationMs }).containsExactly(200L, 200L, 200L, 200L).inOrder()
    }

    @Test
    fun align_withoutSourceSyllablesSharesTheLineSpan() {
        val units = RomanizedSyllables.align("ni hao", emptyList(), lineStartMs = 1_000, lineEndMs = 1_600)
        assertThat(units.map { it.text }).containsExactly("ni", "hao").inOrder()
        assertThat(units.map { it.timeMs }).containsExactly(1_000L, 1_240L).inOrder()
        assertThat(units.map { it.durationMs }).containsExactly(240L, 360L).inOrder()
    }

    @Test
    fun align_withoutAnySpanFallsBackToFixedUnits() {
        val units = RomanizedSyllables.align("a b", emptyList(), lineStartMs = 5_000, lineEndMs = null)
        assertThat(units.map { it.timeMs }).containsExactly(5_000L, 5_300L).inOrder()
        assertThat(units.map { it.durationMs }).containsExactly(300L, 300L).inOrder()
    }

    @Test
    fun align_blankTextIsEmpty() {
        assertThat(RomanizedSyllables.align("   ", listOf(syl(0, 100, "あ")), 0, 100)).isEmpty()
    }

    @Test
    fun align_ignoresBackgroundOnlySyllablesWhenLeadTimingExists() {
        val source = listOf(syl(0, 200, "あ"), syl(500, 200, "い"), syl(900, 100, "ooh", bg = true))
        val units = RomanizedSyllables.align("a i", source, lineStartMs = 0, lineEndMs = 1_100)
        assertThat(units.map { it.timeMs }).containsExactly(0L, 500L).inOrder()
        assertThat(units.map { it.durationMs }).containsExactly(200L, 200L).inOrder()
    }

    @Test
    fun forLine_prefersStoredTransliterationSyllablesWhenTheySpellTheText() {
        val stored = listOf(syl(1_000, 500, "kon"), syl(1_500, 500, "nichiwa"))
        val line = LyricLine(
            timeMs = 1_000,
            durationMs = 2_000,
            text = "こんにちは",
            syllables = listOf(syl(1_000, 1_200, "こんにちは")),
            transliteration = "kon nichiwa",
            transliterationSyllables = stored,
        )
        assertThat(RomanizedSyllables.forLine(line, "kon nichiwa")).isEqualTo(stored)
    }

    @Test
    fun forLine_alignsFromLineSyllablesWhenStoredTimingDoesNotMatch() {
        val line = LyricLine(
            timeMs = 1_000,
            durationMs = 2_000,
            text = "夜に駆ける",
            syllables = listOf(syl(1_000, 500, "夜"), syl(1_500, 500, "に"), syl(2_000, 500, "駆ける")),
            transliterationSyllables = listOf(syl(1_000, 500, "something else")),
        )
        val units = RomanizedSyllables.forLine(line, "Yoru ni kakeru")
        assertThat(units.map { it.text }).containsExactly("Yoru", "ni", "kakeru").inOrder()
        assertThat(units.map { it.timeMs }).containsExactly(1_000L, 1_500L, 2_000L).inOrder()
    }

    @Test
    fun forLine_usesLineSpanForLineSyncedLyrics() {
        val line = LyricLine(timeMs = 2_000, durationMs = 1_000, text = "こんにちは")
        val units = RomanizedSyllables.forLine(line, "konnichi wa")
        assertThat(units).hasSize(2)
        assertThat(units.first().timeMs).isEqualTo(2_000L)
        assertThat(units.last().timeMs + units.last().durationMs).isEqualTo(3_000L)
    }

    @Test
    fun forLine_blankTextOrUntimedLineGivesNoUnits() {
        val line = LyricLine(timeMs = 2_000, text = "こんにちは")
        assertThat(RomanizedSyllables.forLine(line, "   ")).isEmpty()
        assertThat(RomanizedSyllables.forLine(line, "konnichiwa")).isEmpty()
        assertThat(RomanizedSyllables.forLine(null, "konnichiwa")).isEmpty()
    }
}
