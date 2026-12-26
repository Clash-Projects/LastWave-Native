package com.lastwave.app.data.wrapped

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.lyrics.LyricLine
import com.lastwave.app.playback.automix.analysis.AcousticSignature
import com.lastwave.app.playback.automix.analysis.EndingStyle
import com.lastwave.app.playback.automix.analysis.IntroStyle
import com.lastwave.app.playback.automix.analysis.PhraseMark
import com.lastwave.app.playback.automix.analysis.WindowAnalysis
import com.lastwave.app.ui.wrapped.data.storySoundtrack
import java.time.ZoneOffset
import org.junit.Test

class WrappedSoundtrackTest {
    private val genre = WrappedGenreResult(null, 0, 0, 0.0)

    @Test
    fun featuredSlidesGetTheirRankedRecordingAndGeneralSlidesDoNotRepeatThem() {
        val period = WrappedListeningPeriod.forYear(2026, ZoneOffset.UTC, nowMs = Long.MAX_VALUE)
        val listens = (1..12).flatMap { rank ->
            val artist = when (rank) {
                2, 3 -> "Top artist"
                4, 5 -> "Second artist"
                else -> "Solo $rank"
            }
            List(13 - rank) { play ->
                RawWrappedEvent(
                    source = WrappedSourceId.LOCAL, sourceEventId = "$rank-$play",
                    title = "Track $rank", artist = artist, videoId = "id-$rank",
                    listenedAtMillis = period.startInclusiveMs + play * 100_000L,
                    trackDurationMs = rank * 10_000L,
                )
            }
        }
        val events = WrappedEventDeduplicator.deduplicate(listens).canonicalEvents
        val snapshot = WrappedListeningAggregator.aggregate(
            period, emptyMap(), 0, WrappedDurationResolver.resolveAll(events).events,
            emptyList(), genre.copy(topGenre = "Soul", topTrackRank = 11),
        )
        val soundtrack = storySoundtrack(snapshot.topTracks, snapshot.topArtists, snapshot.genre)

        assertThat(soundtrack).hasSize(11)
        assertThat(soundtrack[3].videoId).isEqualTo("id-1")
        assertThat(soundtrack[5].videoId).isEqualTo("id-2")
        assertThat(soundtrack[5].durationMs).isEqualTo(20_000L)
        assertThat(soundtrack[6].videoId).isEqualTo("id-4")
        assertThat(soundtrack[9].videoId).isEqualTo("id-11")
        assertThat(soundtrack.map { it.videoId }).containsNoDuplicates()
    }

    @Test
    fun sparseImportedHistoryUsesItsRealMetadataAndUnknownDuration() {
        val track = WrappedRankedTrack(1, "song|artist", "Song", "Artist", "", 4, 840_000L)
        val soundtrack = storySoundtrack(listOf(track), emptyList(), genre)
        assertThat(soundtrack).hasSize(11)
        val song = soundtrack.distinct().single()
        assertThat(song.title).isEqualTo("Song")
        assertThat(song.artist).isEqualTo("Artist")
        assertThat(song.videoId).isNull()
        assertThat(song.durationMs).isNull()
        assertThat(storySoundtrack(emptyList(), emptyList(), genre)).isEmpty()
    }

    @Test
    fun markedChorusWinsThenSeparatedRepeatedLyricsThenAnAnalyzedEnergyRise() {
        val lines = listOf(
            LyricLine(20_000L, text = "Come home!"), LyricLine(24_000L, text = "Once more"),
            LyricLine(80_000L, text = "come home"), LyricLine(84_000L, text = "Once more"),
        )
        val intro = WindowAnalysis(
            startMs = 0L, endMs = 40_000L, grid = null, camelotKey = null, keyConfidence = 0f,
            audibleStartMs = 0L, audibleEndMs = 40_000L, ending = EndingStyle.NATURAL,
            fadeStartMs = null, intro = IntroStyle.BUILD,
            phrases = listOf(PhraseMark(12_000L, -8f), PhraseMark(31_000L, 6f)),
        )
        val signature = AcousticSignature(key = "stream", durationMs = 180_000L, intro = intro, outro = null, vocals = null)
        val marked = lines + LyricLine(44_000L, text = "[Chorus: both]")
        assertThat(previewStartMs(180_000L, marked, signature)).isEqualTo(44_000L)
        assertThat(previewStartMs(180_000L, lines, signature)).isEqualTo(20_000L)
        assertThat(previewStartMs(180_000L, emptyList(), signature)).isEqualTo(31_000L)
    }

    @Test
    fun bestPartIsUnknownWithoutAChorusOrARise() {
        assertThat(bestPartMs(200_000L, listOf(LyricLine(30_000L, text = "Only once")), null)).isNull()
        assertThat(bestPartMs(200_000L, listOf(LyricLine(60_000L, text = "[Chorus]")), null)).isEqualTo(60_000L)
    }

    @Test
    fun bestPartJumpIsOfferedForEverySong() {
        fun chorus(vararg at: Long) = at.map { LyricLine(it, text = "[Chorus]") }
        assertThat(bestPartJumpMs(200_000L, chorus(60_000L), 500L)).isEqualTo(59_500L)
        // Opens with the chorus: the next one, or the estimate when there is none.
        assertThat(bestPartJumpMs(200_000L, chorus(12_000L, 80_000L), 0L)).isEqualTo(80_000L)
        assertThat(bestPartJumpMs(200_000L, chorus(12_000L), 0L)).isEqualTo(70_000L)
        // No lyrics at all.
        assertThat(bestPartJumpMs(200_000L, emptyList(), 0L)).isEqualTo(70_000L)
        // Too short to be worth it, not loaded yet, or an hour-long mix.
        for (duration in listOf(40_000L, 0L, 3_600_000L)) {
            assertThat(bestPartJumpMs(duration, emptyList(), 0L)).isNull()
        }
    }

    @Test
    fun fallbackStartsAtThirtyFivePercentEvenForShortTracksAndIgnoresAnOutroMarker() {
        assertThat(previewStartMs(200_000L, listOf(LyricLine(199_000L, text = "[Hook]")), null)).isEqualTo(70_000L)
        assertThat(previewStartMs(8_000L, emptyList(), null)).isEqualTo(2_800L)
    }
}
