package com.lastwave.app.ui.skin

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.lyrics.LyricLine
import com.lastwave.app.data.lyrics.LyricSyllable
import com.lastwave.app.ui.player.LyricsDisplayMode
import com.lastwave.app.ui.player.LyricsUiState
import org.junit.Test

class SkinLyricRowsTest {
    private val lines = listOf(
        LyricLine(
            1_000, 1_000, "hello again",
            listOf(
                LyricSyllable(1_000, 300, "hello"),
                LyricSyllable(1_400, 200, "a"),
                LyricSyllable(1_600, 200, "gain", appendToPrevious = true),
            ),
        ),
        LyricLine(3_000, 500, "second"),
    )

    @Test fun tokensFollowThePlayhead() {
        val rows = lyricRows(LyricsUiState.Success(lines, isSynced = true))!!
        val early = rows.tokens(0, withWord = true)
        assertThat(early["line"]).isEmpty()
        assertThat(early["nextline"]).isEqualTo("hello again")
        val first = rows.tokens(1_450, withWord = true)
        assertThat(first["line"]).isEqualTo("hello again")
        assertThat(first["word"]).isEqualTo("again")
        val last = rows.tokens(9_000, withWord = true)
        assertThat(last).isEqualTo(mapOf("line" to "second", "nextline" to "", "prevline" to "hello again", "word" to "", "translation" to ""))
    }


    @Test fun translationFollowsTheSungLine() {
        val rows = lyricRows(LyricsUiState.Success(lines, isSynced = true))!!
        val translated = listOf("hola otra vez", "segunda")
        assertThat(rows.tokens(1_500, withWord = false, translated)["translation"]).isEqualTo("hola otra vez")
        assertThat(rows.tokens(3_200, withWord = false, translated)["translation"]).isEqualTo("segunda")
        assertThat(rows.tokens(3_200, withWord = false)["translation"]).isEmpty()
    }

    @Test fun eachWordKnowsWhetherItIsSung() {
        assertThat(wordStage(index = 0, current = 2, progress = 0f)).isEqualTo(-1)
        assertThat(wordStage(index = 2, current = 2, progress = 0.4f)).isEqualTo(0)
        assertThat(wordStage(index = 2, current = 2, progress = 1f)).isEqualTo(-1)
        assertThat(wordStage(index = 3, current = 2, progress = 0f)).isEqualTo(1)
        assertThat(wordStage(index = 0, current = -1, progress = 0f)).isEqualTo(1)
    }

    @Test fun plainLyricsHaveRowsButNoCurrentLine() {
        val rows = lyricRows(LyricsUiState.Success(emptyList(), isSynced = false, plainLyrics = "one\n\ntwo"))!!
        assertThat(rows.rows.map { it.main.text }).containsExactly("one", "two").inOrder()
        assertThat(rows.at(5_000)).isEqualTo(-1)
        assertThat(rows.tokens(5_000, withWord = false).values.toSet()).containsExactly("")
    }

    @Test fun oneSecondLineTurnsWithoutTheOther() {
        val both = LyricsDisplayMode.Romanized.with(LyricsDisplayMode.Translated, on = true)
        assertThat(both).isEqualTo(LyricsDisplayMode.Both)
        assertThat(both.with(LyricsDisplayMode.Romanized, on = false)).isEqualTo(LyricsDisplayMode.Translated)
        assertThat(both.has(LyricsDisplayMode.Romanized)).isTrue()
    }

    @Test fun noWordsGiveNoRows() {
        assertThat(lyricRows(LyricsUiState.Loading)).isNull()
        assertThat(lyricRows(LyricsUiState.Success(lines, isSynced = true, isInstrumental = true))).isNull()
        assertThat(lyricRows(LyricsUiState.Success(emptyList(), isSynced = false))).isNull()
    }

    @Test fun theWindowSplitsAtTheAnchor() {
        assertThat(lyricWindow(10, 5, 0.5f)).isEqualTo(8..12)
        assertThat(lyricWindow(10, 3, 0f)).isEqualTo(10..12)
        assertThat(lyricWindow(-1, 1, 1f)).isEqualTo(0..0)
    }

    @Test fun aSlowerSpringIsSofter() {
        assertThat(springStiffness(1_000)).isWithin(0.1f).of(39.5f)
        assertThat(springStiffness(0)).isEqualTo(springStiffness(50))
    }

    @Test fun aWordStandsWhereItsLettersAre() {
        // "line" starts a new row: the space before it is the last thing on the row above.
        assertThat(inkRange("harbour, line 5", 8, 13)).isEqualTo(9 to 13)
        assertThat(inkRange("a  b", 1, 3)).isNull()
    }

    @Test fun aWrappedWordIsSungPieceByPiece() {
        assertThat(pieceProgress(0f, 0.75f, 0.375f)).isEqualTo(0.5f)
        assertThat(pieceProgress(0.75f, 1f, 0.375f)).isEqualTo(0f)
        assertThat(pieceProgress(0f, 0.75f, 0.9f)).isEqualTo(1f)
    }

    @Test fun aGrownWordStaysOnTheLine() {
        assertThat(shiftInside(-12f, 80f, 300f)).isEqualTo(12f)
        assertThat(shiftInside(240f, 320f, 300f)).isEqualTo(-20f)
        assertThat(shiftInside(20f, 80f, 300f)).isEqualTo(0f)
        assertThat(shiftInside(5f, 310f, 300f)).isEqualTo(-5f)
    }
}
