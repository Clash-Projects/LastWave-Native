package com.lastwave.app.ui.player.lyricsshare

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.lyrics.LyricLine
import com.lastwave.app.data.lyrics.LyricSyllable
import org.junit.Test

class ShareClipTest {
    /** Ten lines of ten seconds each. */
    private val lines = List(10) { ShareLine("line $it", startMs = it * 10_000L + 1_000, endMs = it * 10_000L + 11_000) }

    @Test fun wordsAreFoundInTheLine() {
        val words = shareWords("Don't stop, no!", listOf(LyricSyllable(0, 200, "Don't"), LyricSyllable(200, 300, "stop,"), LyricSyllable(500, 0, "no!")))
        assertThat(words).containsExactly(ShareWord(0, 5, 0, 200), ShareWord(6, 11, 200, 500), ShareWord(12, 15, 500, 501)).inOrder()
        assertThat(shareWords("other words", listOf(LyricSyllable(0, 200, "missing")))).isEmpty()
    }

    @Test fun aLineEndsWithItsLastWordOrAtTheNextLine() {
        val song = listOf(
            LyricLine(1_000, 0, "a b", listOf(LyricSyllable(1_000, 100, "a"), LyricSyllable(1_500, 700, "b"))),
            LyricLine(4_000, 0, "plain"),
            LyricLine(9_000, 0, "last"),
        )
        assertThat(song.indices.map { lineEndMs(song, it) }).containsExactly(2_200L, 9_000L, 14_000L).inOrder()
    }

    @Test fun aTapFurtherOnTakesEveryLineUpToIt() {
        assertThat(updateClipSelection(2..2, 5, lines)).isEqualTo(2..5)
        assertThat(updateClipSelection(4..5, 2, lines)).isEqualTo(2..5)
    }

    @Test fun noLineIsTakenPastAMinute() {
        var told = 0
        assertThat(updateClipSelection(0..4, 5, lines) { told++ }).isEqualTo(0..4)
        assertThat(updateClipSelection(0..1, 9, lines) { told++ }).isEqualTo(9..9)
        assertThat(told).isEqualTo(2)
        assertThat(clipLengthMs(lines.slice(0..4))).isAtMost(MAX_CLIP_MS)
        assertThat(fitClip(1..9, lines)).isEqualTo(1..5)
    }

    @Test fun anEdgeIsDroppedAndTheMiddleStartsOver() {
        assertThat(updateClipSelection(2..5, 2, lines)).isEqualTo(3..5)
        assertThat(updateClipSelection(2..5, 5, lines)).isEqualTo(2..4)
        assertThat(updateClipSelection(2..5, 3, lines)).isEqualTo(3..3)
        assertThat(updateClipSelection(3..3, 3, lines)).isEqualTo(3..3)
    }
}
