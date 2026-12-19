package com.lastwave.app.data.wrapped

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

const val TMDB_ATTRIBUTION_NOTICE = "This product uses the TMDB API but is not endorsed or certified by TMDB."

@Serializable
enum class CharacterCategory {
    HOLLYWOOD_CINEMA,
    INDIAN_CINEMA,
    WESTERN_TV,
    INDIAN_TV_WEB,
    KOREAN_CINEMA_DRAMA,
    INTERNATIONAL_CINEMA_TV,
}

@Serializable
enum class CharacterMediaType {
    MOVIE,
    TV,
}

@Serializable
enum class CharacterAgeConfidence {
    CANONICAL,
    ESTIMATED,
    UNKNOWN,
}

@Serializable
enum class CharacterValidationStatus {
    VALIDATED,
    NEEDS_ARTWORK,
    EXCLUDED,
}

@Serializable
enum class CharacterMatchingMethod {
    MUSIC_AGE_AND_AFFINITY,
    GENRE_BEHAVIOUR_FALLBACK,
    UNAVAILABLE,
}

@Serializable
enum class CharacterMatchConfidence {
    HIGH,
    MEDIUM,
    LOW,
    UNAVAILABLE,
}

@Serializable
data class CharacterAppearance(
    val title: String,
    val releaseYear: Int? = null,
    val mediaType: CharacterMediaType = CharacterMediaType.MOVIE,
    val tmdbId: Int? = null,
)

@Serializable
data class CharacterActor(
    val name: String,
    val tmdbPersonId: Int? = null,
)

@Serializable
data class CharacterAgeRange(
    val min: Int? = null,
    val max: Int? = null,
    val confidence: CharacterAgeConfidence = CharacterAgeConfidence.UNKNOWN,
    val source: String? = null,
) {
    val isCredible: Boolean
        get() = confidence != CharacterAgeConfidence.UNKNOWN &&
            min != null && max != null &&
            min >= WrappedMusicAgeConfig.MIN_DISPLAYED_AGE &&
            max <= WrappedMusicAgeConfig.MAX_DISPLAYED_AGE &&
            min <= max

    fun distanceTo(age: Int): Int {
        val lo = min ?: return Int.MAX_VALUE
        val hi = max ?: return Int.MAX_VALUE
        return when {
            age < lo -> lo - age
            age > hi -> age - hi
            else -> 0
        }
    }
}

@Serializable
data class CharacterBehaviourAffinities(
    val repetition: Double = 0.5,
    val diversity: Double = 0.5,
    val nightActivity: Double = 0.5,
    val intensity: Double = 0.5,
)

@Serializable
data class CharacterArtwork(
    val provider: String = "TMDB",
    val profilePaths: List<String> = emptyList(),
    val backdropPaths: List<String> = emptyList(),
    val stillPaths: List<String> = emptyList(),
    val cropAnchorX: Float = 0.5f,
    val cropAnchorY: Float = 0.35f,
)

@Serializable
data class CharacterProvenance(
    val wikidataId: String? = null,
    val workWikidataId: String? = null,
    val sourceUrls: List<String> = emptyList(),
    val editorialProfile: Boolean = true,
)

@Serializable
data class WrappedCharacterProfile(
    val id: String,
    val name: String,
    val category: CharacterCategory = CharacterCategory.HOLLYWOOD_CINEMA,
    val appearance: CharacterAppearance,
    val actor: CharacterActor,
    val age: CharacterAgeRange = CharacterAgeRange(),
    val personalityTags: List<String> = emptyList(),
    val genreAffinities: Map<String, Double> = emptyMap(),
    val behaviourAffinities: CharacterBehaviourAffinities = CharacterBehaviourAffinities(),
    val artwork: CharacterArtwork = CharacterArtwork(),
    val provenance: CharacterProvenance = CharacterProvenance(),
    val validationStatus: CharacterValidationStatus = CharacterValidationStatus.NEEDS_ARTWORK,
)

@Serializable
data class WrappedCharacterCatalogDocument(
    val catalogVersion: Int = 1,
    val schemaVersion: Int = 1,
    val generatedAtUtc: String = "",
    val tmdbImageBaseUrl: String = "https://image.tmdb.org/t/p/",
    val characters: List<WrappedCharacterProfile> = emptyList(),
)

@Serializable
data class WrappedCharacterScoreContribution(
    val genreScore: Double = 0.0,
    val moodScore: Double = 0.0,
    val sessionScore: Double = 0.0,
    val timeOfDayScore: Double = 0.0,
    val behaviourScore: Double = 0.0,
    val ageProximityScore: Double = 0.0,
    val confidenceBonus: Double = 0.0,
    val finalScore: Double = 0.0,
)

@Serializable
data class WrappedCharacterArtworkResult(
    val selectedUrl: String? = null,
    val sourceKind: String = "NONE",
    val cacheHit: Boolean = false,
    val fallbackReason: String? = null,
    val attributionNotice: String = TMDB_ATTRIBUTION_NOTICE,
)

@Serializable
data class WrappedCharacterMatchResult(
    val character: WrappedCharacterProfile? = null,
    val matchingMethod: CharacterMatchingMethod = CharacterMatchingMethod.UNAVAILABLE,
    val confidence: CharacterMatchConfidence = CharacterMatchConfidence.UNAVAILABLE,
    val catalogVersion: Int = 1,
    val matcherAlgorithmVersion: Int = 1,
    val scoreContribution: WrappedCharacterScoreContribution = WrappedCharacterScoreContribution(),
    val ageFilterToleranceUsed: Int = 0,
    val artwork: WrappedCharacterArtworkResult = WrappedCharacterArtworkResult(),
)

@Serializable
data class WrappedCharacterAudit(
    val totalCatalogueEntries: Int = 0,
    val validatedCatalogueEntries: Int = 0,
    val excludedMissingAge: Int = 0,
    val musicAgeInput: Int? = null,
    val musicAgeConfidence: MusicAgeConfidence = MusicAgeConfidence.UNAVAILABLE,
    val ageFilterTolerance: Int = 0,
    val initialCandidateCount: Int = 0,
    val expandedCandidateCount: Int = 0,
    val availableFeatures: List<String> = emptyList(),
    val redistributedWeights: Map<String, Double> = emptyMap(),
    val topCandidateScores: List<String> = emptyList(),
    val selectedCharacterId: String? = null,
    val selectedCharacterName: String? = null,
    val matchingMethod: CharacterMatchingMethod = CharacterMatchingMethod.UNAVAILABLE,
    val genreAffinityContribution: Double = 0.0,
    val captionEligibilityCount: Int = 0,
    val selectedCaptionId: String? = null,
    val artworkSource: String = "NONE",
    val artworkCacheHit: Boolean = false,
    val artworkFallbackReason: String? = null,
    val matchingDurationMs: Long = 0L,
    val additionalPreparationMs: Long = 0L,
)

// --- Editorial Intelligence Models ---

@Serializable
enum class WrappedEditorialTone {
    DRY_WIT,
    CINEMATIC,
}

@Serializable
enum class WrappedCaptionLayer {
    CHARACTER,
    PERSONALITY,
    GENRE,
    STATISTICAL,
    TEMPLATE,
    FALLBACK,
    NEUTRAL,
}

@Serializable
data class CaptionConditions(
    val minNightShare: Double? = null,
    val minTopTrackRepeatShare: Double? = null,
    val maxTopTrackRepeatShare: Double? = null,
    val minUniqueArtists: Int? = null,
    val minArtistPerTrackRatio: Double? = null,
    val minTotalMinutes: Int? = null,
    val requireAvailableAge: Boolean = false,
    val minMusicAge: Int? = null,
    val maxMusicAge: Int? = null,
    val requireAvailableGenre: Boolean = false,
    val genreFamilies: List<String> = emptyList(),
)

@Serializable
data class WrappedPersonalityProfile(
    val id: String,
    val label: String,
    val description: String = "",
)

@Serializable
data class WrappedEditorialCaption(
    val id: String,
    val layer: WrappedCaptionLayer = WrappedCaptionLayer.FALLBACK,
    val text: String,
    val characterIds: List<String> = emptyList(),
    val personalityTags: List<String> = emptyList(),
    val requiredConditions: CaptionConditions = CaptionConditions(),
    val tone: WrappedEditorialTone = WrappedEditorialTone.DRY_WIT,
    val priority: Int = 5,
)

@Serializable
data class WrappedEditorialTemplate(
    val id: String,
    val text: String,
    val personalityTags: List<String> = emptyList(),
    val requiredConditions: CaptionConditions = CaptionConditions(),
    val tone: WrappedEditorialTone = WrappedEditorialTone.DRY_WIT,
    val priority: Int = 5,
)

@Serializable
data class WrappedEditorialCatalogDocument(
    val editorialVersion: Int = 1,
    val schemaVersion: Int = 1,
    val personalityProfiles: List<WrappedPersonalityProfile> = emptyList(),
    val captions: List<WrappedEditorialCaption> = emptyList(),
    val templates: List<WrappedEditorialTemplate> = emptyList(),
)

@Serializable
data class WrappedEditorialResult(
    val captionId: String = "neutral_default",
    val text: String,
    val layer: WrappedCaptionLayer = WrappedCaptionLayer.NEUTRAL,
    val tone: WrappedEditorialTone = WrappedEditorialTone.CINEMATIC,
    val editorialVersion: Int = 1,
    val eligibleCount: Int = 0,
)
