package com.lastwave.app.ui.player

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.lyrics.LyricLine
import com.lastwave.app.data.lyrics.LyricSyllable
import com.lastwave.app.playback.PlayableTrack
import org.junit.Test

class NowPlayingMiniLyricsTest {

    private val sampleLines = listOf(
        LyricLine(timeMs = 0L, durationMs = 0L, text = "One short line for the first verse"),
        LyricLine(timeMs = 8_000L, durationMs = 0L, text = "This longer second line should wrap neatly above the progress bar"),
        LyricLine(timeMs = 16_000L, durationMs = 0L, text = "The third line follows the playback position"),
    )

    @Test
    fun eligibleSyncedLines_returnsLinesOnlyForSyncedMatchingTrack() {
        val trackKey = "|Artist|Title|/sdcard/Music/a.flac"
        val synced = LyricsUiState.Success(lines = sampleLines, isSynced = true, trackKey = trackKey)
        assertThat(eligibleSyncedLines(synced, trackKey)).isEqualTo(sampleLines)

        assertThat(eligibleSyncedLines(LyricsUiState.Idle, trackKey)).isNull()
        assertThat(eligibleSyncedLines(LyricsUiState.Loading, trackKey)).isNull()
        assertThat(eligibleSyncedLines(LyricsUiState.Empty, trackKey)).isNull()
        assertThat(eligibleSyncedLines(LyricsUiState.Error("boom"), trackKey)).isNull()

        val plain = LyricsUiState.Success(lines = emptyList(), isSynced = false, plainLyrics = "Plain", trackKey = trackKey)
        assertThat(eligibleSyncedLines(plain, trackKey)).isNull()

        val instrumental = LyricsUiState.Success(lines = sampleLines, isSynced = true, isInstrumental = true, trackKey = trackKey)
        assertThat(eligibleSyncedLines(instrumental, trackKey)).isNull()
    }

    @Test
    fun eligibleSyncedLines_rejectsStaleLyricsFromPreviousTrack() {
        val oldKey = "|Artist|Song A|/sdcard/Music/a.flac"
        val newKey = "|Artist|Song B|/sdcard/Music/b.flac"
        val stale = LyricsUiState.Success(lines = sampleLines, isSynced = true, trackKey = oldKey)

        assertThat(eligibleSyncedLines(stale, newKey)).isNull()
    }

    @Test
    fun resolveMiniLyricsLine_selectsActiveLineAndHandlesSeekForwardAndBack() {
        val stage = buildLyricsStage(sampleLines)

        assertThat(resolveMiniLyricsLine(stage, 0L)?.text).isEqualTo(sampleLines[0].text)
        assertThat(resolveMiniLyricsLine(stage, 7_999L)?.lineIndex).isEqualTo(0)

        // Seek forward to second line
        val second = resolveMiniLyricsLine(stage, 8_000L)
        assertThat(second?.lineIndex).isEqualTo(1)
        assertThat(second?.text).isEqualTo(sampleLines[1].text)

        // Seek forward to third line
        assertThat(resolveMiniLyricsLine(stage, 16_500L)?.lineIndex).isEqualTo(2)

        // Seek back to first line
        assertThat(resolveMiniLyricsLine(stage, 3_000L)?.lineIndex).isEqualTo(0)
    }

    @Test
    fun resolveMiniLyricsLine_respectsPositiveAndNegativeLyricsOffset() {
        val stage = buildLyricsStage(sampleLines)

        // +1000ms offset advances to line 2 at 7000ms playback
        assertThat(resolveMiniLyricsLine(stage, positionMs = 7_000L, lyricsOffsetMs = 1_000L)?.lineIndex).isEqualTo(1)

        // -1000ms offset holds line 1 at 8500ms playback
        assertThat(resolveMiniLyricsLine(stage, positionMs = 8_500L, lyricsOffsetMs = -1_000L)?.lineIndex).isEqualTo(0)

        // Negative effective position before first line returns null
        assertThat(resolveMiniLyricsLine(stage, positionMs = 200L, lyricsOffsetMs = -500L)).isNull()
    }

    @Test
    fun resolveMiniLyricsLine_hidesDuringIntroAndInstrumentalInterlude() {
        val lines = listOf(
            LyricLine(timeMs = 5_000L, durationMs = 2_000L, text = "First line"),
            LyricLine(timeMs = 13_000L, durationMs = 2_000L, text = "After interlude"),
        )
        val stage = buildLyricsStage(lines)

        // During LyricIntro (0..4999)
        assertThat(resolveMiniLyricsLine(stage, 2_000L)).isNull()
        // First line active (5000..6999)
        assertThat(resolveMiniLyricsLine(stage, 5_500L)?.text).isEqualTo("First line")
        // During LyricInterlude (7000..12999)
        assertThat(resolveMiniLyricsLine(stage, 9_000L)).isNull()
        // Line after interlude (13000+)
        assertThat(resolveMiniLyricsLine(stage, 13_000L)?.text).isEqualTo("After interlude")
    }

    @Test
    fun resolveMiniLyricsLine_keepsLeadLineOverNestedBackingVocalAndDetectsRtl() {
        val lines = listOf(
            LyricLine(
                timeMs = 1_000L,
                durationMs = 3_000L,
                text = "Hold on",
                syllables = listOf(
                    LyricSyllable(1_000L, 500L, "Hold"),
                    LyricSyllable(1_500L, 500L, "on"),
                ),
            ),
            LyricLine(
                timeMs = 2_000L,
                durationMs = 1_000L,
                text = "(ooh)",
                syllables = listOf(LyricSyllable(2_000L, 1_000L, "(ooh)", isBackground = true)),
            ),
            LyricLine(timeMs = 5_000L, durationMs = 2_000L, text = "שלום עולם"),
        )
        val stage = buildLyricsStage(lines)

        val lead = resolveMiniLyricsLine(stage, 2_500L)
        assertThat(lead?.text).isEqualTo("Hold on")
        assertThat(lead?.isRtl).isFalse()

        val rtl = resolveMiniLyricsLine(stage, 5_500L)
        assertThat(rtl?.text).isEqualTo("שלום עולם")
        assertThat(rtl?.isRtl).isTrue()
    }

    @Test
    fun lyricsTrackKey_distinguishesLocalFilesAndKeepsRemoteStreamUpgradesStable() {
        val localA = PlayableTrack(title = "Track", artist = "Unknown", playbackUrl = "file:///sdcard/Music/a.flac")
        val localB = PlayableTrack(title = "Track", artist = "Unknown", playbackUrl = "file:///sdcard/Music/b.flac")
        assertThat(lyricsTrackKey(localA)).isNotEqualTo(lyricsTrackKey(localB))

        val remoteLow = PlayableTrack(title = "Song", artist = "Artist", videoId = "vid123", playbackUrl = "https://a.example/low")
        val remoteHi = PlayableTrack(title = "Song", artist = "Artist", videoId = "vid123", playbackUrl = "https://b.example/flac")
        assertThat(lyricsTrackKey(remoteLow)).isEqualTo(lyricsTrackKey(remoteHi))
    }
}
