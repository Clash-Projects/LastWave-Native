package com.lastwave.app.data.wrapped

import com.google.common.truth.Truth.assertThat
import java.time.ZoneId
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Test

class WrappedEditorialEngineTest {

    private fun testChar(id: String, tags: List<String>) = WrappedCharacterProfile(
        id = id,
        name = "Test $id",
        appearance = CharacterAppearance("Work $id", 2020),
        actor = CharacterActor("Actor $id"),
        age = CharacterAgeRange(30, 35, CharacterAgeConfidence.ESTIMATED),
        personalityTags = tags,
        genreAffinities = mapOf("indie pop" to 1.0),
    )

    private fun testMatch(char: WrappedCharacterProfile?) = WrappedCharacterMatchResult(
        character = char,
        matchingMethod = if (char != null) CharacterMatchingMethod.MUSIC_AGE_AND_AFFINITY else CharacterMatchingMethod.UNAVAILABLE,
        confidence = if (char != null) CharacterMatchConfidence.MEDIUM else CharacterMatchConfidence.UNAVAILABLE,
    )

    private fun snapshot(
        topGenre: String? = "Indie Pop",
        musicAge: Int? = 28,
        nightHeavy: Boolean = false,
        hasHours: Boolean = true,
        topPlays: Int = 5,
        totalPlays: Int = 100,
    ): WrappedSnapshot {
        val base = WrappedListeningAggregator.aggregate(
            period = WrappedListeningPeriod.forYear(2026, ZoneId.of("UTC"), 1_780_000_000_000L),
            rawCountsBySource = mapOf(WrappedSourceId.LOCAL to totalPlays),
            duplicatesRemoved = 0,
            resolvedEvents = emptyList(),
            sourceCoverage = emptyList(),
            genreResult = WrappedGenreResult(topGenre, 10, 20, if (topGenre != null) 0.5 else 0.0),
        )
        val hourly = when {
            !hasHours -> emptyList()
            nightHeavy -> IntArray(24) { h -> if (h in listOf(22, 23, 0, 1)) 20 else 1 }.toList()
            else -> IntArray(24) { h -> if (h in 10..16) 15 else 1 }.toList()
        }
        val ageRes = musicAge?.let {
            WrappedMusicAgeResult.Available(
                displayedMusicAge = it,
                rawMusicAge = it.toDouble(),
                isClamped = false,
                wrappedYear = 2026,
                formativeReferenceAge = 19,
                representativeReleaseYear = 2017.0,
                dominantEraStart = 2015,
                dominantEraEnd = 2019,
                dominantEraConcentration = 0.6,
                calculationMethod = MusicAgeCalculationMethod.DOMINANT_ERA,
                weightedCoverage = 0.8,
                postCapCoverage = 0.8,
                uniqueTrackCoverage = 0.8,
                qualifyingPlayCoverage = 0.8,
                listeningDurationCoverage = 0.8,
                highConfidenceCoverage = 0.8,
                resolvedUniqueTracks = 20,
                resolvedQualifyingPlays = 100,
                confidence = MusicAgeConfidence.HIGH,
            )
        }
        return base.copy(
            totalMinutes = 4000,
            totalQualifyingPlays = totalPlays,
            uniqueTracks = 30,
            uniqueArtists = 15,
            topTracks = listOf(
                WrappedRankedTrack(1, "t1|a1", "Track 1", "Artist 1", "Album 1", topPlays, 1_000_000L),
            ),
            habits = if (hasHours) WrappedHabitsSummary(23, "11 PM", "Peak", "Aug", 5, "5 days", hourly) else null,
            musicAgeResult = ageRes,
        )
    }

    @Test
    fun selectsCharacterPersonalityStatisticalAndTemplateCaptionsRespectingEligibility() {
        val charCap = WrappedEditorialCaption(
            id = "char_specific",
            layer = WrappedCaptionLayer.CHARACTER,
            text = "Character specific joke.",
            characterIds = listOf("hero_1"),
            personalityTags = listOf("witty"),
            priority = 10,
        )
        val nightCap = WrappedEditorialCaption(
            id = "stat_night",
            layer = WrappedCaptionLayer.STATISTICAL,
            text = "Your headphones kept better night shifts than the city.",
            requiredConditions = CaptionConditions(minNightShare = 0.30),
            priority = 9,
        )
        val traitCap = WrappedEditorialCaption(
            id = "pers_witty",
            layer = WrappedCaptionLayer.PERSONALITY,
            text = "Dry wit wrapped tightly around four-minute hooks.",
            personalityTags = listOf("witty"),
            priority = 6,
        )
        val tpl = WrappedEditorialTemplate(
            id = "tpl_night_pop",
            text = "Museum-grade restraint on the surface, turning the repeat button into architecture.",
            personalityTags = listOf("stoic"),
            requiredConditions = CaptionConditions(minTopTrackRepeatShare = 0.10),
            priority = 8,
        )
        val fallbackCap = WrappedEditorialCaption(
            id = "fb_1",
            layer = WrappedCaptionLayer.FALLBACK,
            text = "General fallback observation.",
            priority = 2,
        )
        val neutralCap = WrappedEditorialCaption(
            id = "neutral_1",
            layer = WrappedCaptionLayer.NEUTRAL,
            text = "Your listening archive spoke clearly off the record.",
            priority = 2,
        )
        val doc = WrappedEditorialCatalogDocument(
            editorialVersion = 2,
            captions = listOf(charCap, nightCap, traitCap, fallbackCap, neutralCap),
            templates = listOf(tpl),
        )

        // Character-specific caption wins for hero_1 and stays identical across replays
        val s1 = snapshot()
        val r1 = WrappedEditorialEngine.selectCaption(s1, testMatch(testChar("hero_1", listOf("witty"))), doc)
        val r2 = WrappedEditorialEngine.selectCaption(s1, testMatch(testChar("hero_1", listOf("witty"))), doc)
        assertThat(r1).isEqualTo(r2)
        assertThat(r1.captionId).isEqualTo("char_specific")
        assertThat(r1.layer).isEqualTo(WrappedCaptionLayer.CHARACTER)

        // Night-heavy stat triggers statistical caption ONLY when night share passes; missing hours reject it
        val nightSnap = snapshot(nightHeavy = true, hasHours = true)
        val nightRes = WrappedEditorialEngine.selectCaption(nightSnap, testMatch(testChar("other", listOf("witty"))), doc)
        assertThat(nightRes.captionId).isEqualTo("stat_night")

        val noHoursSnap = snapshot(hasHours = false)
        assertThat(WrappedEditorialEngine.isConditionSatisfied(nightCap.requiredConditions, noHoursSnap)).isFalse()
        val noHoursRes = WrappedEditorialEngine.selectCaption(noHoursSnap, testMatch(testChar("other", listOf("witty"))), doc)
        assertThat(noHoursRes.captionId).isEqualTo("pers_witty")

        // Composable template triggers ONLY when repeat concentration meets threshold + personality overlaps
        val repSnap = snapshot(topPlays = 15, totalPlays = 100)
        val tplRes = WrappedEditorialEngine.selectCaption(repSnap, testMatch(testChar("other_stoic", listOf("stoic"))), doc)
        assertThat(tplRes.captionId).isEqualTo("tpl_night_pop")
        assertThat(tplRes.layer).isEqualTo(WrappedCaptionLayer.TEMPLATE)
        assertThat(tplRes.text.length).isAtMost(155)

        // Generic fallback when personality doesn't match and statistical thresholds fail
        val fbRes = WrappedEditorialEngine.selectCaption(noHoursSnap, testMatch(testChar("untagged", listOf("diplomatic"))), doc)
        assertThat(fbRes.captionId).isEqualTo("fb_1")

        // Unavailable character match picks neutral caption without inventing identity
        val neutralRes = WrappedEditorialEngine.selectCaption(noHoursSnap, testMatch(null), doc)
        assertThat(neutralRes.captionId).isEqualTo("neutral_1")
        assertThat(neutralRes.layer).isEqualTo(WrappedCaptionLayer.NEUTRAL)

        // Missing genre fails requireAvailableGenre
        val noGenreCond = CaptionConditions(requireAvailableGenre = true, genreFamilies = listOf("rock"))
        assertThat(WrappedEditorialEngine.isConditionSatisfied(noGenreCond, snapshot(topGenre = null))).isFalse()

        // Snapshot serializes cleanly with characterMatch & editorialResult
        val snapWithVerdict = s1.copy(
            characterMatch = testMatch(testChar("hero_1", listOf("witty"))),
            editorialResult = r1,
            characterAudit = WrappedCharacterAudit(selectedCharacterId = "hero_1", selectedCaptionId = r1.captionId),
        )
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val decoded = json.decodeFromString<WrappedSnapshot>(json.encodeToString(snapWithVerdict))
        assertThat(decoded.editorialResult).isEqualTo(r1)
        assertThat(decoded.characterMatch?.character?.id).isEqualTo("hero_1")
    }
}
