package com.lastwave.app.tv

import androidx.compose.ui.text.style.TextAlign
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.lyrics.LyricLine
import com.lastwave.app.data.lyrics.LyricSyllable
import com.lastwave.app.data.lyrics.VocalRole
import com.lastwave.app.ui.player.LyricLineGroup
import com.lastwave.app.ui.player.LyricsUiState
import org.junit.Test

class TvKaraokeTest {
    private fun word(timeMs: Long, durationMs: Long = 0L) = LyricSyllable(timeMs, durationMs, "word")

    @Test fun wordsWithoutLengthEndAtTheNextWordOrTheLine() {
        assertThat(tvSyllableEnds(listOf(word(0), word(400), word(900)), 1_300L).toList()).containsExactly(400L, 900L, 1_300L).inOrder()
        assertThat(tvSyllableEnds(listOf(word(0)), null).toList()).containsExactly(400L)
        assertThat(tvSyllableEnds(listOf(word(0), word(9_000, 200)), null).toList()).containsExactly(1_500L, 9_200L).inOrder()
    }

    @Test fun aWordNeverRunsIntoTheNext() {
        assertThat(tvSyllableEnds(listOf(word(0, 700), word(500, 100)), null).toList()).containsExactly(500L, 600L).inOrder()
    }

    @Test fun fillGlidesAndWaitsBetweenWordsInBothDirections() {
        val ltr = TvFillRun(0, false, 10f, 0f, 20f).apply { add(0, 100, 50f); add(200, 300, 90f) }
        assertThat(listOf(-5L, 50L, 150L, 250L, 400L).map(ltr::edge)).containsExactly(10f, 30f, 50f, 70f, 90f).inOrder()
        val rtl = TvFillRun(0, true, 90f, 0f, 20f).apply { add(0, 100, 50f); add(100, 100, 10f) }
        assertThat(listOf(0L, 50L, 99L, 100L).map(rtl::edge).map { it.toInt() }).containsExactly(90, 70, 50, 10).inOrder()
    }

    @Test fun onlyLongBreaksGetDots() {
        val rows = tvLyricRows(LyricsUiState.Success(
            listOf(LyricLine(6_000, 2_000, "one"), LyricLine(12_000, 2_000, "two"), LyricLine(20_000, 2_000, "three")), isSynced = true,
        ))
        assertThat(rows.map { it is LyricLineGroup }).containsExactly(false, true, true, false, true).inOrder()
        assertThat(rows.map { it.startMs }).containsExactly(0L, 6_000L, 12_000L, 14_000L, 20_000L).inOrder()
    }

    @Test fun plainLyricsKeepTheirLinesAndNoEmptyOnes() {
        val rows = tvLyricRows(LyricsUiState.Success(emptyList(), isSynced = false, plainLyrics = "one\n\ntwo"))
        assertThat(rows.map { (it as LyricLineGroup).lead?.text }).containsExactly("one", "two").inOrder()
        assertThat(rows.map { it.stanzaGapAfter }).containsExactly(true, false).inOrder()
    }

    @Test fun duetsAndRightToLeftLinesTakeOppositeSides() {
        assertThat(tvLyricAlign(VocalRole.LEAD_LEFT, rtl = false, centered = false)).isEqualTo(TextAlign.Left)
        assertThat(tvLyricAlign(VocalRole.DUET_RIGHT, rtl = false, centered = false)).isEqualTo(TextAlign.Right)
        assertThat(tvLyricAlign(VocalRole.LEAD_LEFT, rtl = true, centered = false)).isEqualTo(TextAlign.Right)
        assertThat(tvLyricAlign(VocalRole.DUET_RIGHT, rtl = true, centered = true)).isEqualTo(TextAlign.Center)
    }
}
