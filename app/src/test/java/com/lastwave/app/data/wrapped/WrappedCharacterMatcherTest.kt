package com.lastwave.app.data.wrapped

import com.google.common.truth.Truth.assertThat
import java.time.ZoneId
import org.junit.Test

class WrappedCharacterMatcherTest {

    private fun charProfile(
        id: String,
        name: String,
        ageMin: Int?,
        ageMax: Int?,
        ageConf: CharacterAgeConfidence = CharacterAgeConfidence.ESTIMATED,
        genres: Map<String, Double>,
        rep: Double = 0.5,
        div: Double = 0.5,
        night: Double = 0.5,
        intensity: Double = 0.5,
    ) = WrappedCharacterProfile(
        id = id,
        name = name,
        appearance = CharacterAppearance("Title $name", 2018),
        actor = CharacterActor("Actor $name"),
        age = CharacterAgeRange(ageMin, ageMax, ageConf),
        personalityTags = listOf("witty", "analytical"),
        genreAffinities = genres,
        behaviourAffinities = CharacterBehaviourAffinities(rep, div, night, intensity),
    )

    private fun fixtureCatalog(chars: List<WrappedCharacterProfile>) = ValidatedCatalogLoad(
        catalogVersion = 1,
        tmdbImageBaseUrl = "https://image.tmdb.org/t/p/",
        totalEntries = chars.size,
        validatedCharacters = chars,
        excludedMissingAgeCount = chars.count { !it.age.isCredible },
        rejectedEntryCount = 0,
    )

    private fun snapshotWith(
        musicAge: Int?,
        ageConf: MusicAgeConfidence = MusicAgeConfidence.HIGH,
        ageTier: MusicAgeResultTier = MusicAgeResultTier.FULL_ANALYSIS,
        topGenre: String?,
        minutes: Int = 3600,
        activeDays: Int = 60,
        nightHeavy: Boolean = true,
        localOnly: Boolean = false,
    ): WrappedSnapshot {
        val base = WrappedListeningAggregator.aggregate(
            period = WrappedListeningPeriod.forYear(2026, ZoneId.of("UTC"), 1_780_000_000_000L),
            rawCountsBySource = mapOf(WrappedSourceId.LOCAL to if (localOnly) 120 else 60),
            duplicatesRemoved = 0,
            resolvedEvents = emptyList(),
            sourceCoverage = listOf(
                WrappedSourceCoverage(WrappedSourceId.LOCAL, SourceCompleteness.COMPLETE, 120),
                WrappedSourceCoverage(WrappedSourceId.LASTFM, SourceCompleteness.NOT_CONNECTED, 0),
            ),
            genreResult = WrappedGenreResult(
                topGenre = topGenre,
                genresResolvedTrackCount = if (topGenre != null) 20 else 0,
                totalTrackCount = 40,
                weightedEventCoverage = if (topGenre != null) 0.75 else 0.0,
            ),
        )
        val hourly = IntArray(24) { h ->
            if (nightHeavy && h in listOf(22, 23, 0, 1)) 20 else if (!nightHeavy && h in 9..16) 15 else 2
        }.toList()

        val ageRes: WrappedMusicAgeResult = if (musicAge != null) {
            WrappedMusicAgeResult.Available(
                displayedMusicAge = musicAge,
                rawMusicAge = musicAge.toDouble(),
                isClamped = false,
                wrappedYear = 2026,
                formativeReferenceAge = 19,
                representativeReleaseYear = (2026 - musicAge + 19).toDouble(),
                dominantEraStart = 2015,
                dominantEraEnd = 2019,
                dominantEraConcentration = 0.65,
                calculationMethod = MusicAgeCalculationMethod.DOMINANT_ERA,
                weightedCoverage = 0.85,
                postCapCoverage = 0.85,
                uniqueTrackCoverage = 0.85,
                qualifyingPlayCoverage = 0.85,
                listeningDurationCoverage = 0.85,
                highConfidenceCoverage = 0.75,
                resolvedUniqueTracks = 25,
                resolvedQualifyingPlays = 100,
                confidence = ageConf,
                resultTier = ageTier,
            )
        } else {
            WrappedMusicAgeResult.InsufficientReleaseYearMetadata(
                wrappedYear = 2026,
                eligibleUniqueTracks = 40,
                eligibleQualifyingPlays = 120,
                resolvedUniqueTracks = 0,
                resolvedQualifyingPlays = 0,
                weightedCoverage = 0.0,
                postCapCoverage = 0.0,
                uniqueTrackCoverage = 0.0,
                qualifyingPlayCoverage = 0.0,
                listeningDurationCoverage = 0.0,
                highConfidenceCoverage = 0.0,
                minRequiredUniqueTracks = 20,
                minRequiredQualifyingPlays = 50,
                minRequiredWeightedCoverage = 0.60,
            )
        }
        return base.copy(
            totalMinutes = minutes,
            activeDays = activeDays,
            uniqueTracks = 40,
            uniqueArtists = 15,
            totalQualifyingPlays = 120,
            topTracks = listOf(
                WrappedRankedTrack(1, "t1|a1", "Track 1", "Artist 1", "Album 1", playCount = 18, totalDurationMs = 3_600_000L),
            ),
            habits = WrappedHabitsSummary(23, "11 PM", "Night", "August", 10, "10 days", hourly),
            musicAgeResult = ageRes,
        )
    }

    @Test
    fun matchesIndianPopYouthOlderClassicRockAndYoungElectronicDeterministically() {
        val cat = fixtureCatalog(
            listOf(
                charProfile("c_indie_25", "Young Indian Pop Hero", 23, 27, genres = mapOf("indian pop" to 1.0, "indie pop" to 0.85)),
                charProfile("c_elec_22", "Young Electronic Coder", 20, 24, genres = mapOf("electronic" to 1.0, "synthwave" to 0.9), night = 0.9),
                charProfile("c_rock_58", "Classic Rock Veteran", 55, 62, genres = mapOf("classic rock" to 1.0, "blues" to 0.8)),
                charProfile("c_jazz_72", "Elder Jazz Curator", 69, 76, genres = mapOf("jazz" to 1.0, "classical" to 0.9)),
            ),
        )

        val snap25Indian = snapshotWith(musicAge = 25, topGenre = "Bollywood Pop", localOnly = true)
        val match25_a = WrappedCharacterMatcher.match(snap25Indian, cat)
        val match25_b = WrappedCharacterMatcher.match(snap25Indian, cat)
        assertThat(match25_a.result.character?.id).isEqualTo("c_indie_25")
        assertThat(match25_a.result.matchingMethod).isEqualTo(CharacterMatchingMethod.MUSIC_AGE_AND_AFFINITY)
        // Replay determinism
        assertThat(match25_a.result).isEqualTo(match25_b.result)

        val snap58Rock = snapshotWith(musicAge = 58, topGenre = "Classic Rock")
        assertThat(WrappedCharacterMatcher.match(snap58Rock, cat).result.character?.id).isEqualTo("c_rock_58")

        val snap22Elec = snapshotWith(musicAge = 22, topGenre = "Electronic", nightHeavy = true)
        assertThat(WrappedCharacterMatcher.match(snap22Elec, cat).result.character?.id).isEqualTo("c_elec_22")
    }

    @Test
    fun handlesAgeExpansionLimitedEstimateMissingGenreMissingAgeWeightRedistributionAndEmptyCatalog() {
        val cat = fixtureCatalog(
            listOf(
                charProfile("c_mid_42", "Mid Era Strategist", 40, 44, genres = mapOf("rock" to 1.0)),
                charProfile("c_unknown", "Ageless Pop Role", null, null, CharacterAgeConfidence.UNKNOWN, genres = mapOf("pop" to 1.0)),
            ),
        )

        // Music Age 34 expands tolerance past +/-3 and +/-5 to +/-8 to match 40..44 (dist 6 <= 8)
        val widenedSnap = snapshotWith(musicAge = 34, topGenre = "Rock")
        val widenedEval = WrappedCharacterMatcher.match(widenedSnap, cat)
        assertThat(widenedEval.result.character?.id).isEqualTo("c_mid_42")
        assertThat(widenedEval.audit.ageFilterTolerance).isEqualTo(8)

        // Estimated LOW-confidence Music Age uses wider tolerance smoothly
        val estSnap = snapshotWith(
            musicAge = 41,
            ageConf = MusicAgeConfidence.LOW,
            ageTier = MusicAgeResultTier.LIMITED_DATA_ESTIMATE,
            topGenre = "Rock",
        )
        assertThat(WrappedCharacterMatcher.match(estSnap, cat).result.character?.id).isEqualTo("c_mid_42")

        // Missing genre redistributes feature weights to sum 1.0 without crashing
        val noGenreSnap = snapshotWith(musicAge = 42, topGenre = null)
        val noGenreEval = WrappedCharacterMatcher.match(noGenreSnap, cat)
        assertThat(noGenreEval.audit.availableFeatures).doesNotContain("genre")
        assertThat(noGenreEval.audit.redistributedWeights.values.sum()).isWithin(1e-6).of(1.0)

        // Missing Music Age triggers GENRE_BEHAVIOUR_FALLBACK across entire catalog
        val noAgeSnap = snapshotWith(musicAge = null, topGenre = "Pop")
        val fallbackEval = WrappedCharacterMatcher.match(noAgeSnap, cat)
        assertThat(fallbackEval.result.matchingMethod).isEqualTo(CharacterMatchingMethod.GENRE_BEHAVIOUR_FALLBACK)
        assertThat(fallbackEval.result.character?.id).isEqualTo("c_unknown")

        // Empty catalog returns UNAVAILABLE
        val emptyEval = WrappedCharacterMatcher.match(widenedSnap, fixtureCatalog(emptyList()))
        assertThat(emptyEval.result.matchingMethod).isEqualTo(CharacterMatchingMethod.UNAVAILABLE)
        assertThat(emptyEval.result.character).isNull()
    }
}
