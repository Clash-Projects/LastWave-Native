package com.lastwave.app.widget.wave

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.lyrics.LyricLine
import com.lastwave.app.data.lyrics.LyricSyllable
import com.lastwave.app.data.lyrics.VocalRole
import org.junit.Test

class WaveLyricSheetTest {
    private fun word(at: Long, length: Long, text: String, joined: Boolean = false, back: Boolean = false) =
        LyricSyllable(at, length, text, isBackground = back, appendToPrevious = joined)

    private fun sheet(vararg lines: LyricLine) = WaveLyricSheet.of(lines.toList())!!

    @Test
    fun wordsKeepTheirPlaceInTheLine() {
        val line = sheet(LyricLine(1_000, 900, "Hello, my friend",
            listOf(word(1_000, 300, "Hel"), word(1_300, 300, "lo,", joined = true), word(1_600, 100, "my"), word(1_700, 200, "friend")))).lines.single()

        assertThat(line.text).isEqualTo("Hello, my friend")
        assertThat(line.units.map { line.text.substring(it.from, it.to) }).containsExactly("Hel", "lo,", "my", "friend").inOrder()
    }

    @Test
    fun wordsThatDisagreeWithTheLineReplaceIt() {
        val line = sheet(LyricLine(1_000, 900, "Something else",
            listOf(word(1_000, 300, "with"), word(1_300, 300, "drawals", joined = true), word(1_600, 300, "now")))).lines.single()

        assertThat(line.text).isEqualTo("withdrawals now")
        assertThat(line.units.last().let { line.text.substring(it.from, it.to) }).isEqualTo("now")
    }

    @Test
    fun lightMovesFromLeftToRightAndNeverBack() {
        val line = sheet(LyricLine(1_000, 1_000, "Hey you", listOf(word(1_000, 500, "Hey"), word(1_500, 500, "you")))).lines.single()

        assertThat(line.levelsAt(1_000).toList()).containsExactly(0, 0, 0, 0, 0, 0, 0)
        assertThat(line.levelsAt(2_000).toSet()).containsExactly(WaveLyricLine.LEVELS)
        var before = line.levelsAt(1_000)
        for (at in 1_000L..2_000L step 40) {
            val now = line.levelsAt(at)
            now.indices.forEach { assertThat(now[it]).isAtLeast(before[it]) }
            assertThat(now.toList()).isInOrder(Comparator.reverseOrder<Int>())
            before = now
        }
    }

    @Test
    fun accentsAndEmojiNeverSplit() {
        val line = sheet(LyricLine(1_000, 500, "e\u0301 \uD83D\uDE00", listOf(word(1_000, 500, "e\u0301 \uD83D\uDE00")))).lines.single()

        assertThat(line.clusters.toList()).containsExactly(0, 2, 3, 5).inOrder()
    }

    @Test
    fun longSilencesCountDownAndShortOnesDoNot() {
        val sheet = sheet(LyricLine(9_000, 2_000, "First"), LyricLine(12_000, 1_000, "Second"), LyricLine(20_000, 1_000, "Third"))

        assertThat(sheet.lines.map { it.isBreak }).containsExactly(true, false, false, true, false).inOrder()
        assertThat(sheet.lines[0].startMs).isEqualTo(0)
        assertThat(sheet.lines[3].units.last().endMs).isAtMost(20_000)
    }

    @Test
    fun backingVocalsAndNoteRowsAreLeftOut() {
        val sheet = sheet(
            LyricLine(1_000, 0, "Sing", listOf(word(1_000, 400, "Sing"), word(1_400, 400, "ooh", back = true))),
            LyricLine(1_500, 0, "ooh", role = VocalRole.BACKGROUND_SUBLINE),
            LyricLine(2_000, 0, "♪"),
            LyricLine(4_000, 0, "Again"),
        )

        assertThat(sheet.lines.map { it.text }).containsExactly("Sing", "Again").inOrder()
        assertThat(sheet.lines.first().units).hasSize(1)
    }

    @Test
    fun unsyncedLyricsAreRefused() {
        assertThat(WaveLyricSheet.of(emptyList())).isNull()
        assertThat(WaveLyricSheet.of(listOf(LyricLine(0, 0, "One"), LyricLine(0, 0, "Two")))).isNull()
    }

    @Test
    fun pagesFollowTheSongAndAllFitTheLine() {
        val line = sheet(LyricLine(1_000, 14_000, "Long")).lines.single()

        assertThat(line.pageAt(7_900, 2)).isEqualTo(0)
        assertThat(line.pageAt(8_000, 2)).isEqualTo(1)
        assertThat(line.pageAt(20_000, 2)).isEqualTo(1)
        assertThat(sheet(LyricLine(1_000, 800, "Long")).lines.single().pageAt(1_790, 8)).isEqualTo(7)
    }

    @Test
    fun nextUpdateComesWithTheNextLineAtAnySpeed() {
        val sheet = sheet(LyricLine(1_000, 0, "One"), LyricLine(1_600, 0, "Two"))

        assertThat(sheet.waitMs(1_000, 1f)).isEqualTo(600)
        assertThat(sheet.waitMs(1_000, 2f)).isEqualTo(300)
        assertThat(sheet.waitMs(5_000, 1f)).isEqualTo(WaveLyricSheet.CHUNK_MS)
    }
}
