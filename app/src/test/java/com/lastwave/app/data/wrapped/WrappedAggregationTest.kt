package com.lastwave.app.data.wrapped

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.ui.wrapped.data.ArchetypeId
import com.lastwave.app.ui.wrapped.data.toWrappedStats
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Test

class WrappedAggregationTest {

    @Test
    fun periodBoundariesAreHalfOpenInConfiguredTimezoneAndExcludeFutureEvents() {
        val tokyo = ZoneId.of("Asia/Tokyo")
        val start2026 = ZonedDateTime.of(2026, 1, 1, 0, 0, 0, 0, tokyo).toInstant().toEpochMilli()
        val mid2026 = ZonedDateTime.of(2026, 7, 15, 14, 0, 0, 0, tokyo).toInstant().toEpochMilli()
        val end2027 = ZonedDateTime.of(2027, 1, 1, 0, 0, 0, 0, tokyo).toInstant().toEpochMilli()

        val partialPeriod = WrappedListeningPeriod.forYear(2026, tokyo, nowMs = mid2026)
        assertThat(partialPeriod.isPartialYear).isTrue()
        assertThat(partialPeriod.contains(start2026)).isTrue()
        assertThat(partialPeriod.contains(start2026 - 1L)).isFalse()
        assertThat(partialPeriod.contains(mid2026 - 1L)).isTrue()
        assertThat(partialPeriod.contains(mid2026)).isFalse()
        assertThat(partialPeriod.contains(mid2026 + 3_600_000L)).isFalse()

        val fullPeriod = WrappedListeningPeriod.forYear(2026, tokyo, nowMs = end2027 + 60_000L)
        assertThat(fullPeriod.isPartialYear).isFalse()
        assertThat(fullPeriod.contains(end2027 - 1L)).isTrue()
        assertThat(fullPeriod.contains(end2027)).isFalse()
    }

    @Test
    fun samePlaybackAcrossAllFourSourcesCollapsesToOnePlayWithLocalMeasuredDuration() {
        val baseMs = ZonedDateTime.of(2026, 6, 10, 20, 30, 0, 0, ZoneId.of("UTC")).toInstant().toEpochMilli()
        val events = listOf(
            RawWrappedEvent(
                source = WrappedSourceId.LOCAL,
                sourceEventId = "local-1",
                title = "Blinding Lights",
                artist = "The Weeknd",
                album = "After Hours",
                listenedAtMillis = baseMs,
                measuredDurationMs = 192_000L,
            ),
            RawWrappedEvent(
                source = WrappedSourceId.LASTFM,
                sourceEventId = "lfm-1",
                title = "Blinding Lights",
                artist = "The Weeknd",
                listenedAtMillis = baseMs,
                artworkUrl = "https://lastfm.example/cover.jpg",
            ),
            RawWrappedEvent(
                source = WrappedSourceId.LISTENBRAINZ,
                sourceEventId = "lb-1",
                title = "Blinding Lights",
                artist = "The Weeknd",
                listenedAtMillis = baseMs + 1_000L,
                trackDurationMs = 200_000L,
                recordingMbid = "11111111-1111-1111-1111-111111111111",
            ),
            RawWrappedEvent(
                source = WrappedSourceId.LIBREFM,
                sourceEventId = "lf-1",
                title = "Blinding Lights",
                artist = "The Weeknd",
                listenedAtMillis = baseMs + 2_000L,
            ),
        )

        val deduped = WrappedEventDeduplicator.deduplicate(events)
        val dur = WrappedDurationResolver.resolveAll(deduped.canonicalEvents)

        assertThat(deduped.canonicalEvents).hasSize(1)
        assertThat(deduped.duplicatesRemoved).isEqualTo(3)
        val only = dur.events.single()
        assertThat(only.contributingSources).containsExactly(
            WrappedSourceId.LOCAL,
            WrappedSourceId.LASTFM,
            WrappedSourceId.LISTENBRAINZ,
            WrappedSourceId.LIBREFM,
        )
        assertThat(dur.measuredDurationMs).isEqualTo(192_000L)
        assertThat(dur.estimatedDurationMs).isEqualTo(0L)
        assertThat(dur.totalDurationMs).isEqualTo(192_000L)
        assertThat(only.artworkUrl).isEqualTo("https://lastfm.example/cover.jpg")
    }

    @Test
    fun twoGenuinePlaysCloseTogetherRemainTwoCanonicalPlays() {
        val baseMs = ZonedDateTime.of(2026, 6, 10, 20, 0, 0, 0, ZoneId.of("UTC")).toInstant().toEpochMilli()
        val events = listOf(
            RawWrappedEvent(WrappedSourceId.LOCAL, "l1", title = "Starboy", artist = "The Weeknd", listenedAtMillis = baseMs, measuredDurationMs = 150_000L),
            RawWrappedEvent(WrappedSourceId.LASTFM, "f1", title = "Starboy", artist = "The Weeknd", listenedAtMillis = baseMs),
            RawWrappedEvent(WrappedSourceId.LOCAL, "l2", title = "Starboy", artist = "The Weeknd", listenedAtMillis = baseMs + 8_000L, measuredDurationMs = 160_000L),
            RawWrappedEvent(WrappedSourceId.LASTFM, "f2", title = "Starboy", artist = "The Weeknd", listenedAtMillis = baseMs + 8_000L),
        )

        val deduped = WrappedEventDeduplicator.deduplicate(events)
        assertThat(deduped.canonicalEvents).hasSize(2)
        assertThat(deduped.duplicatesRemoved).isEqualTo(2)
        val totalMeasured = deduped.canonicalEvents.sumOf { it.measuredDurationMs }
        assertThat(totalMeasured).isEqualTo(310_000L)
    }

    @Test
    fun identityPreservesDistinctVersionsAndNormalizesUnicodeFormatting() {
        val studio = WrappedIdentityResolver.resolve("After Hours (Official Video)", "The Weeknd - Topic")
        val remix = WrappedIdentityResolver.resolve("After Hours (Remix)", "The Weeknd")
        val live = WrappedIdentityResolver.resolve("After\u00A0Hours\u2009(Live)", "The Weeknd")
        val plain = WrappedIdentityResolver.resolve("After Hours", "The Weeknd")

        assertThat(WrappedIdentityResolver.isCompatibleTrack(studio, plain)).isTrue()
        assertThat(WrappedIdentityResolver.isCompatibleTrack(plain, remix)).isFalse()
        assertThat(WrappedIdentityResolver.isCompatibleTrack(plain, live)).isFalse()
        assertThat(WrappedIdentityResolver.isCompatibleTrack(remix, live)).isFalse()
    }

    @Test
    fun durationPolicyFollowsMeasuredThenMetadataThenFallbackPriority() {
        val t1 = CanonicalWrappedEvent(
            canonicalEventId = "c1", canonicalTrackKey = "a|x", metadataTrackKey = "a|x", canonicalArtistKey = "x",
            title = "A", artist = "X", primaryArtist = "X", album = "", listenedAtMillis = 1_000L,
            contributingSources = setOf(WrappedSourceId.LOCAL), sourceEventIds = emptyMap(),
            measuredDurationMs = 180_000L, estimatedDurationMs = 0L, trackDurationMs = 200_000L,
            durationProvenance = DurationProvenance.MEASURED_LOCAL,
        )
        val t2 = t1.copy(
            canonicalEventId = "c2", canonicalTrackKey = "b|x", metadataTrackKey = "b|x", title = "B",
            contributingSources = setOf(WrappedSourceId.LISTENBRAINZ),
            measuredDurationMs = 0L, trackDurationMs = 240_000L, durationProvenance = DurationProvenance.UNKNOWN,
        )
        val t3 = t1.copy(
            canonicalEventId = "c3", canonicalTrackKey = "c|x", metadataTrackKey = "c|x", title = "C",
            contributingSources = setOf(WrappedSourceId.LASTFM),
            measuredDurationMs = 0L, trackDurationMs = 0L, durationProvenance = DurationProvenance.UNKNOWN,
        )

        val resolved = WrappedDurationResolver.resolveAll(listOf(t1, t2, t3))
        assertThat(resolved.measuredDurationMs).isEqualTo(180_000L)
        assertThat(resolved.estimatedDurationMs).isEqualTo(240_000L + WrappedDurationResolver.FALLBACK_ESTIMATED_TRACK_MS)
        assertThat(resolved.unknownDurationEventCount).isEqualTo(1)
        assertThat(resolved.events[0].durationProvenance).isEqualTo(DurationProvenance.MEASURED_LOCAL)
        assertThat(resolved.events[1].durationProvenance).isEqualTo(DurationProvenance.ESTIMATED_TRACK_METADATA)
        assertThat(resolved.events[2].durationProvenance).isEqualTo(DurationProvenance.ESTIMATED_FALLBACK_AVG)
    }

    @Test
    fun aggregatorComputesStreaksHabitsTiesAndCrossCardConsistencyAcrossCards() {
        val zone = ZoneId.of("America/New_York")
        // Streak across Jan 30, Jan 31, Feb 1 (3 days), plus isolated Mar 5 -> activeDays = 4, streak = 3
        val jan30 = ZonedDateTime.of(2026, 1, 30, 9, 15, 0, 0, zone).toInstant().toEpochMilli()
        val jan31 = ZonedDateTime.of(2026, 1, 31, 9, 45, 0, 0, zone).toInstant().toEpochMilli()
        val feb01a = ZonedDateTime.of(2026, 2, 1, 9, 5, 0, 0, zone).toInstant().toEpochMilli()
        val feb01b = ZonedDateTime.of(2026, 2, 1, 21, 0, 0, 0, zone).toInstant().toEpochMilli()
        val mar05 = ZonedDateTime.of(2026, 3, 5, 18, 0, 0, 0, zone).toInstant().toEpochMilli()
        val nowMs = ZonedDateTime.of(2026, 12, 1, 0, 0, 0, 0, zone).toInstant().toEpochMilli()
        val period = WrappedListeningPeriod.forYear(2026, zone, nowMs)

        val raw = listOf(
            RawWrappedEvent(WrappedSourceId.LOCAL, "1", title = "Song One", artist = "Artist A, Artist B", listenedAtMillis = jan30, measuredDurationMs = 300_000L),
            RawWrappedEvent(WrappedSourceId.LOCAL, "2", title = "Song One", artist = "Artist A", listenedAtMillis = jan31, measuredDurationMs = 300_000L),
            RawWrappedEvent(WrappedSourceId.LOCAL, "3", title = "Song One", artist = "Artist A", listenedAtMillis = feb01a, measuredDurationMs = 300_000L),
            RawWrappedEvent(WrappedSourceId.LOCAL, "4", title = "Song Two", artist = "Artist C", listenedAtMillis = feb01b, measuredDurationMs = 150_000L),
            RawWrappedEvent(WrappedSourceId.LOCAL, "5", title = "Song Two", artist = "Artist C", listenedAtMillis = mar05, measuredDurationMs = 150_000L),
        )

        val dedup = WrappedEventDeduplicator.deduplicate(raw)
        val dur = WrappedDurationResolver.resolveAll(dedup.canonicalEvents)
        val tracksForGenre = listOf(
            WrappedRankedTrack(1, "song one|artist a", "Song One", "Artist A", "", 3, 900_000L),
            WrappedRankedTrack(2, "song two|artist c", "Song Two", "Artist C", "", 2, 300_000L),
        )
        val genre = WrappedGenreAggregator.computeWeightedGenre(
            tracks = tracksForGenre,
            tagsByTrackKey = mapOf(
                "song one|artist a" to listOf("synth-pop", "seen live"),
                "song two|artist c" to listOf("hip hop", "rock"),
            ),
            totalQualifyingPlays = 5,
        )

        val snapshot = WrappedListeningAggregator.aggregate(
            period = period,
            rawCountsBySource = mapOf(WrappedSourceId.LOCAL to 5),
            duplicatesRemoved = dedup.duplicatesRemoved,
            resolvedEvents = dur.events,
            sourceCoverage = listOf(WrappedSourceCoverage(WrappedSourceId.LOCAL, SourceCompleteness.COMPLETE, 5)),
            genreResult = genre,
        )

        val uiStats = snapshot.toWrappedStats()
        assertThat(snapshot.activeDays).isEqualTo(4)
        assertThat(snapshot.habits?.longestStreakDays).isEqualTo(3)
        assertThat(snapshot.habits!!.longestStreakDays).isAtMost(snapshot.activeDays)
        assertThat(snapshot.habits.peakHour24).isEqualTo(9)
        assertThat(snapshot.habits.headline).isEqualTo("Morning light moves your queue.")
        assertThat(snapshot.uniqueTracks).isEqualTo(2)
        assertThat(snapshot.uniqueArtists).isEqualTo(2) // Collab attribution to primary Artist A avoids inflating artists count
        assertThat(genre.topGenre).isEqualTo("Synth-Pop") // 3.0 beats Hip-Hop (1.0) & Rock (1.0) because seen live dropped and Song Two split evenly

        // Cross-Card Consistency (Cards 02, 03, 04, 05, 06, 07, 08/09)
        assertThat(uiStats.minutes).isEqualTo(20) // 1,200,000 ms = 20 min
        assertThat(uiStats.daysEquivText).isEqualTo("20 MINUTES IMMERSED IN SOUND.")
        assertThat(uiStats.songs).hasSize(2) // No fake duplicate rows for <5 tracks
        assertThat(uiStats.artists).hasSize(2)
        assertThat(uiStats.songs.first().title).isEqualTo("Song One")
        assertThat(uiStats.artists.first().name).isEqualTo("Artist A")
        assertThat(uiStats.artists.first().sharePercent).isWithin(0.05).of(75.0) // 900s / 1200s * 100
        assertThat(uiStats.uniqueArtists).isEqualTo(uiStats.artists.size)
        assertThat(uiStats.archetypes.keys).containsExactly(ArchetypeId.NIGHT_RIDER, ArchetypeId.SUN_BRINGER)
    }

    @Test
    fun emptyHistoryProducesGracefulEmptySnapshotAndLowGenreCoverageReturnsUnavailable() {
        val period = WrappedListeningPeriod.forYear(2026, ZoneId.of("UTC"), 1_780_000_000_000L)
        val snapshot = WrappedListeningAggregator.aggregate(
            period = period,
            rawCountsBySource = emptyMap(),
            duplicatesRemoved = 0,
            resolvedEvents = emptyList(),
            sourceCoverage = emptyList(),
            genreResult = WrappedGenreAggregator.computeWeightedGenre(emptyList(), emptyMap(), 0),
        )
        assertThat(snapshot.isEmpty).isTrue()
        assertThat(snapshot.totalMinutes).isEqualTo(0)
        assertThat(snapshot.uniqueTracks).isEqualTo(0)
        assertThat(snapshot.uniqueArtists).isEqualTo(0)
        assertThat(snapshot.habits).isNull()
        assertThat(snapshot.genre.topGenre).isNull()

        val insufficient = WrappedGenreAggregator.computeWeightedGenre(
            tracks = listOf(WrappedRankedTrack(1, "x|y", "X", "Y", "", 1, 100_000L)),
            tagsByTrackKey = mapOf("x|y" to listOf("Pop")),
            totalQualifyingPlays = 100,
        )
        assertThat(insufficient.topGenre).isNull()
    }

    @Test
    fun wittyCard03CaptionPoolHasAllTenLinesAndPersistsAcrossMapping() {
        val pool = WrappedListeningAggregator.TOP_SONG_CAPTIONS
        assertThat(pool).hasSize(10)
        assertThat(pool.distinct()).hasSize(10)
        assertThat(pool.all { it.isNotBlank() }).isTrue()

        val period = WrappedListeningPeriod.forYear(2026, ZoneId.of("UTC"), 1_780_000_000_000L)
        val chosen = pool[5]
        val snapshot = WrappedListeningAggregator.aggregate(
            period = period,
            rawCountsBySource = mapOf(WrappedSourceId.LOCAL to 1),
            duplicatesRemoved = 0,
            resolvedEvents = listOf(
                CanonicalWrappedEvent(
                    canonicalEventId = "e1",
                    canonicalTrackKey = "song|artist",
                    metadataTrackKey = "song|artist",
                    canonicalArtistKey = "artist",
                    title = "Song",
                    artist = "Artist",
                    primaryArtist = "Artist",
                    album = "",
                    listenedAtMillis = 1_775_000_000_000L,
                    contributingSources = setOf(WrappedSourceId.LOCAL),
                    sourceEventIds = mapOf(WrappedSourceId.LOCAL to listOf("1")),
                    measuredDurationMs = 180_000L,
                    estimatedDurationMs = 0L,
                    trackDurationMs = 180_000L,
                    durationProvenance = DurationProvenance.MEASURED_LOCAL,
                ),
            ),
            sourceCoverage = listOf(WrappedSourceCoverage(WrappedSourceId.LOCAL, SourceCompleteness.COMPLETE, 1)),
            genreResult = WrappedGenreResult("Indie", 1, 1, 1.0),
            topSongCaption = chosen,
        )

        assertThat(snapshot.topSongCaption).isEqualTo(chosen)
        assertThat(snapshot.toWrappedStats().topSongCaption).isEqualTo(chosen)
    }
}
