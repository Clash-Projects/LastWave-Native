package com.lastwave.app.data.wrapped

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.ui.wrapped.data.toWrappedStats
import java.time.ZoneId
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Test

class WrappedMusicAgeCalculatorTest {

    private fun track(
        idx: Int,
        year: Int?,
        plays: Int = 3,
        durMs: Long = 180_000L,
        conf: ReleaseYearConfidence = ReleaseYearConfidence.HIGH,
        earliestListenedYear: Int? = null,
    ) = MusicAgeTrackInput(
        canonicalTrackKey = "track_$idx|artist_$idx",
        title = "Track $idx",
        artist = "Artist $idx",
        playCount = plays,
        totalDurationMs = durMs,
        earliestListenedYear = earliestListenedYear,
        metadata = if (year != null || conf == ReleaseYearConfidence.LOW) {
            WrappedTrackReleaseMetadata(
                canonicalTrackKey = "track_$idx|artist_$idx",
                releaseYear = year,
                source = ReleaseYearSource.MUSICBRAINZ_MBID,
                provenance = if (conf == ReleaseYearConfidence.LOW) ReleaseYearProvenance.ALBUM_FALLBACK else ReleaseYearProvenance.RECORDING_ORIGINAL,
                confidence = conf,
                resolvedAtMillis = 1_780_000_000_000L,
            )
        } else null,
    )

    @Test
    fun calculatesPromptExamplesFor1990And2021And1980s() {
        val tracks1990 = (1..20).map { track(it, year = 1990, plays = 3, durMs = 200_000L) }
        val res1990 = WrappedMusicAgeCalculator.calculate(2026, tracks1990).result as WrappedMusicAgeResult.Available
        assertThat(res1990.representativeReleaseYear).isWithin(0.001).of(1990.0)
        assertThat(res1990.displayedMusicAge).isEqualTo(55)
        assertThat(res1990.confidence).isEqualTo(MusicAgeConfidence.HIGH)

        val tracks2021 = (1..20).map { track(it, year = 2021, plays = 3, durMs = 200_000L) }
        val res2021 = WrappedMusicAgeCalculator.calculate(2026, tracks2021).result as WrappedMusicAgeResult.Available
        assertThat(res2021.displayedMusicAge).isEqualTo(24)

        val tracks1985 = (1..20).map { track(it, year = 1985, plays = 3, durMs = 200_000L) }
        val res1985 = WrappedMusicAgeCalculator.calculate(2026, tracks1985).result as WrappedMusicAgeResult.Available
        assertThat(res1985.displayedMusicAge).isEqualTo(60)
    }

    @Test
    fun crossesCalendarDecadesAndSupportsFutureWrappedEditions() {
        // 1998..2002 spans late 90s and early 2000s cleanly without snapping to 1990s/2000s boundaries
        val years = listOf(1998, 1999, 2000, 2001, 2002)
        val tracks = (0 until 20).map { i -> track(i, year = years[i % 5], plays = 3, durMs = 180_000L) }
        val res2026 = WrappedMusicAgeCalculator.calculate(2026, tracks).result as WrappedMusicAgeResult.Available
        assertThat(res2026.dominantEraStart).isEqualTo(1998)
        assertThat(res2026.dominantEraEnd).isEqualTo(2002)
        assertThat(res2026.representativeReleaseYear).isWithin(0.01).of(2000.0)
        assertThat(res2026.displayedMusicAge).isEqualTo(45)

        val res2030 = WrappedMusicAgeCalculator.calculate(2030, tracks).result as WrappedMusicAgeResult.Available
        assertThat(res2030.displayedMusicAge).isEqualTo(49)
    }

    @Test
    fun weightedRepresentativeYearDistinguishesSkewWithinSameFiveYearWindow() {
        val earlySkew = (1..16).map { track(it, year = 2017, plays = 4, durMs = 240_000L) } +
            (17..20).map { track(it, year = 2021, plays = 2, durMs = 120_000L) }
        val lateSkew = (1..4).map { track(it, year = 2017, plays = 2, durMs = 120_000L) } +
            (5..20).map { track(it, year = 2021, plays = 4, durMs = 240_000L) }

        val earlyRes = WrappedMusicAgeCalculator.calculate(2026, earlySkew).result as WrappedMusicAgeResult.Available
        val lateRes = WrappedMusicAgeCalculator.calculate(2026, lateSkew).result as WrappedMusicAgeResult.Available

        assertThat(earlyRes.dominantEraStart).isEqualTo(2017)
        assertThat(lateRes.dominantEraStart).isEqualTo(2017)
        assertThat(earlyRes.representativeReleaseYear).isLessThan(2018.5)
        assertThat(lateRes.representativeReleaseYear).isGreaterThan(2019.5)
        assertThat(earlyRes.displayedMusicAge).isGreaterThan(lateRes.displayedMusicAge)
    }

    @Test
    fun iterativeInfluenceCapPreventsSingleDominantTrackFromOverwhelmingDiverseYear() {
        // Track 1 has 500 plays (huge share) while 20 other tracks from 1995 have 3 plays each
        val skewed = listOf(track(1, year = 2025, plays = 500, durMs = 100_000_000L)) +
            (2..21).map { track(it, year = 1995, plays = 3, durMs = 200_000L) }

        val rawWeights = WrappedMusicAgeCalculator.computeTrackInfluenceWeights(skewed)
        assertThat(rawWeights.sum()).isWithin(1e-6).of(1.0)
        assertThat(rawWeights[0]).isGreaterThan(0.15)

        val capped = WrappedMusicAgeCalculator.applyInfluenceCap(rawWeights, maxInfluence = 0.15)
        assertThat(capped.sum()).isWithin(1e-6).of(1.0)
        assertThat(capped[0]).isAtMost(0.15 + 1e-6)
        assertThat(capped.all { it <= 0.15 + 1e-6 }).isTrue()

        // Dominant era stays 1995 (85% of post-cap weight) rather than jumping to 2025
        val res = WrappedMusicAgeCalculator.calculate(2026, skewed).result as WrappedMusicAgeResult.Available
        assertThat(res.dominantEraStart).isAtMost(1995)
        assertThat(res.dominantEraEnd).isAtLeast(1995)
        assertThat(res.displayedMusicAge).isEqualTo(50)

        // Small dataset fallback where cap is mathematically infeasible still sums cleanly to 1.0
        val smallCapped = WrappedMusicAgeCalculator.applyInfluenceCap(doubleArrayOf(0.8, 0.2), maxInfluence = 0.15)
        assertThat(smallCapped.sum()).isWithin(1e-6).of(1.0)
    }

    @Test
    fun distributedTasteFallsBackToFullProfileAndLowersConfidence() {
        // Spread evenly across 10 spaced eras so no 5-year window exceeds 10% (<35%)
        val spacedYears = listOf(1965, 1972, 1978, 1984, 1990, 1996, 2002, 2008, 2014, 2020)
        val tracks = (0 until 20).map { i -> track(i, year = spacedYears[i % 10], plays = 3, durMs = 200_000L) }

        val res = WrappedMusicAgeCalculator.calculate(2026, tracks).result as WrappedMusicAgeResult.Available
        assertThat(res.calculationMethod).isEqualTo(MusicAgeCalculationMethod.DISTRIBUTED_TASTE)
        assertThat(res.dominantEraConcentration).isLessThan(0.35)
        assertThat(res.confidence).isEqualTo(MusicAgeConfidence.LOW)
        assertThat(res.representativeReleaseYear).isWithin(0.1).of(spacedYears.average())
    }

    @Test
    fun windowTiesBreakDeterministicallyAndRepeatedRunsMatchExactly() {
        val tiedTracks = (1..10).map { track(it, year = 1990, plays = 3, durMs = 200_000L) } +
            (11..20).map { track(it, year = 2010, plays = 3, durMs = 200_000L) }

        val run1 = WrappedMusicAgeCalculator.calculate(2026, tiedTracks).result
        val run2 = WrappedMusicAgeCalculator.calculate(2026, tiedTracks).result
        assertThat(run1).isEqualTo(run2)
        val avail = run1 as WrappedMusicAgeResult.Available
        assertThat(avail.dominantEraStart).isAtLeast(2006) // more recent window wins when score, distinct tracks, and midpoint distance tie
    }

    @Test
    fun preCapCoveragePreventsRenormalizedSubsetFromFakingEligibility() {
        // 20 tracks with heavy plays lack release years (70% of pre-cap influence);
        // 20 lightly played tracks have release years (30% of pre-cap influence).
        val unresolvedHeavy = (1..20).map { track(it, year = null, plays = 20, durMs = 1_000_000L) }
        val resolvedLight = (21..40).map { track(it, year = 2010, plays = 3, durMs = 180_000L) }

        val out = WrappedMusicAgeCalculator.calculate(2026, unresolvedHeavy + resolvedLight)
        assertThat(out.result).isInstanceOf(WrappedMusicAgeResult.InsufficientReleaseYearMetadata::class.java)
        val err = out.result as WrappedMusicAgeResult.InsufficientReleaseYearMetadata
        assertThat(err.weightedCoverage).isLessThan(0.60)
        assertThat(err.resolvedUniqueTracks).isEqualTo(20)
        assertThat(err.resolvedQualifyingPlays).isEqualTo(60)
    }

    @Test
    fun excludesLowConfidenceInvalidFutureAndZeroDenominatorSafelyWhileAllowingPre1950() {
        // Pre-1950 valid track (1942) + zero duration denominator + low-confidence compilation exclusion + future rejection
        val zeroDurTracks = (1..20).map { track(it, year = 1942, plays = 3, durMs = 0L) }
        val zeroDurOut = WrappedMusicAgeCalculator.calculate(2026, zeroDurTracks).result as WrappedMusicAgeResult.Available
        assertThat(zeroDurOut.rawMusicAge).isWithin(0.01).of(103.0)
        assertThat(zeroDurOut.displayedMusicAge).isEqualTo(99)
        assertThat(zeroDurOut.isClamped).isTrue()

        // Mixed invalid/low-confidence tracks reduce resolved coverage below 60%
        val mixed = (1..15).map { track(it, year = 2026, plays = 3, durMs = 180_000L) } +
            (16..20).map { track(it, year = 2010, plays = 3, durMs = 180_000L, conf = ReleaseYearConfidence.LOW) } +
            listOf(
                track(21, year = 2028, plays = 5, durMs = 180_000L), // future year > 2026
                track(22, year = 2025, plays = 5, durMs = 180_000L, earliestListenedYear = 2024), // released after listen
            )
        val mixedOut = WrappedMusicAgeCalculator.calculate(2026, mixed)
        assertThat(mixedOut.result).isInstanceOf(WrappedMusicAgeResult.InsufficientReleaseYearMetadata::class.java)

        // Insufficient listening history (<20 tracks / <50 plays / empty)
        assertThat(WrappedMusicAgeCalculator.calculate(2026, emptyList()).result)
            .isInstanceOf(WrappedMusicAgeResult.InsufficientListeningHistory::class.java)
        val zeroPlays = (1..20).map { track(it, year = 2020, plays = 0, durMs = 0L) }
        assertThat(WrappedMusicAgeCalculator.calculate(2026, zeroPlays).result)
            .isInstanceOf(WrappedMusicAgeResult.InsufficientListeningHistory::class.java)
    }

    @Test
    fun confidenceTiersClassifyHighMediumLowAndSnapshotSerializesStably() {
        val mediumTracks = (1..20).map {
            track(
                idx = it,
                year = 2015,
                plays = 3,
                durMs = 180_000L,
                conf = if (it <= 12) ReleaseYearConfidence.HIGH else ReleaseYearConfidence.MEDIUM,
            )
        }
        val medRes = WrappedMusicAgeCalculator.calculate(2026, mediumTracks).result as WrappedMusicAgeResult.Available
        assertThat(medRes.confidence).isEqualTo(MusicAgeConfidence.MEDIUM)

        val snapshot = WrappedListeningAggregator.aggregate(
            period = WrappedListeningPeriod.forYear(2026, ZoneId.of("UTC"), 1_780_000_000_000L),
            rawCountsBySource = mapOf(WrappedSourceId.LOCAL to 60),
            duplicatesRemoved = 0,
            resolvedEvents = emptyList(),
            sourceCoverage = emptyList(),
            genreResult = WrappedGenreResult(null, 0, 0, 0.0),
        ).copy(musicAgeResult = medRes)

        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val decoded = json.decodeFromString<WrappedSnapshot>(json.encodeToString(snapshot))
        assertThat(decoded.musicAgeResult).isEqualTo(medRes)
        assertThat(decoded.toWrappedStats().musicAgeResult).isEqualTo(medRes)
    }

    @Test
    fun top25FallbackResolvesAgeFromFewerThan20TracksUsingSqrtPlayWeights() {
        // 5 dated tracks out of 25 (with 35 total tracks) fails strict full thresholds (<20)
        // but succeeds via Top 25 fallback with sqrt(playCount) weights.
        val dated = listOf(
            track(1, year = 1990, plays = 16, durMs = 3_200_000L), // sqrt = 4
            track(2, year = 1990, plays = 9, durMs = 1_800_000L),  // sqrt = 3
            track(3, year = 2000, plays = 4, durMs = 800_000L),    // sqrt = 2
            track(4, year = 2000, plays = 4, durMs = 800_000L),    // sqrt = 2
            track(5, year = 2010, plays = 1, durMs = 200_000L),    // sqrt = 1
        )
        val undatedTail = (6..35).map { track(it, year = null, plays = 1, durMs = 180_000L) }

        val out = WrappedMusicAgeCalculator.calculateWithFallbacks(2026, dated + undatedTail)
        val res = out.result as WrappedMusicAgeResult.Available
        assertThat(res.resultTier).isEqualTo(MusicAgeResultTier.TOP_TRACKS_ESTIMATE)
        assertThat(res.isEstimate).isTrue()
        // Weighted year = (1990*4 + 1990*3 + 2000*2 + 2000*2 + 2010*1) / (4+3+2+2+1) = 23940 / 12 = 1995.0
        assertThat(res.representativeReleaseYear).isWithin(0.01).of(1995.0)
        assertThat(res.displayedMusicAge).isEqualTo(50) // 2026 - 1995 + 19
        assertThat(out.fullEligibilityRejectedReason).isNotNull()
        assertThat(out.topTracksResolvedCount).isEqualTo(5)
    }

    @Test
    fun top10AndSingleTrackLimitedDataFallbacksProduceLowConfidenceEstimates() {
        // 3 dated tracks in Top 10 (fewer than 5 required for Top 25 fallback)
        val top10Case = listOf(
            track(1, year = 2006, plays = 16, durMs = 2_000_000L),
            track(2, year = 2010, plays = 9, durMs = 1_200_000L),
            track(3, year = 2014, plays = 4, durMs = 600_000L),
        ) + (4..12).map { track(it, year = null, plays = 3, durMs = 400_000L) }

        val resTop10 = WrappedMusicAgeCalculator.calculateWithFallbacks(2026, top10Case).result as WrappedMusicAgeResult.Available
        assertThat(resTop10.resultTier).isEqualTo(MusicAgeResultTier.LIMITED_DATA_ESTIMATE)
        assertThat(resTop10.confidence).isEqualTo(MusicAgeConfidence.LOW)
        assertThat(resTop10.displayedMusicAge).isEqualTo(36) // repYear ~ 2009.11 -> 35.89 -> 36

        // Single credible dated track outside Top 10 still gives limited-data estimate
        val top10Undated = (1..10).map { track(it, year = null, plays = 10, durMs = 1_000_000L) }
        val singleElsewhere = listOf(track(11, year = 2001, plays = 1, durMs = 200_000L, conf = ReleaseYearConfidence.MEDIUM))
        val resLimited = WrappedMusicAgeCalculator.calculateWithFallbacks(2026, top10Undated + singleElsewhere)
            .result as WrappedMusicAgeResult.Available
        assertThat(resLimited.resultTier).isEqualTo(MusicAgeResultTier.LIMITED_DATA_ESTIMATE)
        assertThat(resLimited.confidence).isEqualTo(MusicAgeConfidence.LOW)
        assertThat(resLimited.displayedMusicAge).isEqualTo(44) // 2026 - 2001 + 19

        // Completely missing or only invalid / low-confidence dates remains UNAVAILABLE
        val onlyInvalid = listOf(
            track(1, year = 2030, plays = 10, durMs = 1_000_000L),
            track(2, year = 1800, plays = 10, durMs = 1_000_000L),
            track(3, year = 2018, plays = 10, durMs = 1_000_000L, conf = ReleaseYearConfidence.LOW),
            track(4, year = 2025, plays = 5, durMs = 500_000L, earliestListenedYear = 2023),
        )
        assertThat(WrappedMusicAgeCalculator.calculateWithFallbacks(2026, onlyInvalid).result)
            .isNotInstanceOf(WrappedMusicAgeResult.Available::class.java)

        val twentyUndated = (1..20).map { track(it, year = null, plays = 3, durMs = 200_000L) }
        assertThat(WrappedMusicAgeCalculator.calculateWithFallbacks(2026, twentyUndated).result)
            .isInstanceOf(WrappedMusicAgeResult.InsufficientReleaseYearMetadata::class.java)
    }
}
