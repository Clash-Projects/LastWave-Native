package com.lastwave.app.data.wrapped

import kotlinx.serialization.Serializable

@Serializable
enum class ReleaseYearConfidence {
    HIGH,
    MEDIUM,
    LOW,
    UNRESOLVED,
}

@Serializable
enum class ReleaseYearProvenance {
    RECORDING_ORIGINAL,
    RELEASE_GROUP_ORIGINAL,
    TRACK_METADATA,
    ALBUM_FALLBACK,
    UNRESOLVED,
}

@Serializable
enum class ReleaseYearSource {
    LOCAL_METADATA,
    CACHE,
    YTMUSIC_ALBUM,
    YTMUSIC_SINGLE,
    MUSICBRAINZ_MBID,
    MUSICBRAINZ_SEARCH,
    ITUNES,
    LASTFM_ALBUM,
    NONE,
}

@Serializable
data class WrappedTrackReleaseMetadata(
    val canonicalTrackKey: String,
    val releaseYear: Int? = null,
    val source: ReleaseYearSource = ReleaseYearSource.NONE,
    val provenance: ReleaseYearProvenance = ReleaseYearProvenance.UNRESOLVED,
    val confidence: ReleaseYearConfidence = ReleaseYearConfidence.UNRESOLVED,
    val resolvedAtMillis: Long = 0L,
    val recordingMbid: String? = null,
    val albumBrowseId: String? = null,
    val videoId: String? = null,
) {
    val isEligibleForMusicAge: Boolean
        get() = releaseYear != null &&
            (confidence == ReleaseYearConfidence.HIGH || confidence == ReleaseYearConfidence.MEDIUM)
}

@Serializable
enum class MusicAgeCalculationMethod {
    DOMINANT_ERA,
    DISTRIBUTED_TASTE,
}

@Serializable
enum class MusicAgeConfidence {
    HIGH,
    MEDIUM,
    LOW,
    UNAVAILABLE,
}

@Serializable
enum class MusicAgeResultTier {
    FULL_ANALYSIS,
    TOP_TRACKS_ESTIMATE,
    LIMITED_DATA_ESTIMATE,
    UNAVAILABLE,
}

/** Centralized Music Age policy & thresholds (algorithm v1). */
object WrappedMusicAgeConfig {
    const val ALGORITHM_VERSION = 1
    const val ROLLING_ERA_WINDOW_YEARS = 5
    const val FORMATIVE_REFERENCE_AGE = 19

    const val DURATION_WEIGHT = 0.50
    const val PLAY_COUNT_WEIGHT = 0.30
    const val UNIQUE_TRACK_WEIGHT = 0.20

    const val MAX_SINGLE_TRACK_INFLUENCE = 0.15

    const val MIN_RESOLVED_UNIQUE_TRACKS = 20
    const val MIN_RESOLVED_QUALIFYING_PLAYS = 50
    const val MIN_WEIGHTED_COVERAGE = 0.60

    const val FALLBACK_TOP_25_LIMIT = 25
    const val FALLBACK_TOP_25_MIN_TRACKS = 5
    const val FALLBACK_TOP_10_LIMIT = 10
    const val FALLBACK_TOP_10_MIN_TRACKS = 3
    const val FALLBACK_LIMITED_MIN_TRACKS = 1

    const val MIN_DOMINANT_ERA_CONCENTRATION = 0.35

    const val MIN_DISPLAYED_AGE = 19
    const val MAX_DISPLAYED_AGE = 99

    const val HIGH_CONF_MIN_COVERAGE = 0.85
    const val HIGH_CONF_MIN_HIGH_METADATA = 0.70
    const val HIGH_CONF_MIN_ERA_CONCENTRATION = 0.50

    const val MEDIUM_CONF_MIN_COVERAGE = 0.70
    const val MEDIUM_CONF_MIN_HIGH_METADATA = 0.50
    const val MEDIUM_CONF_MIN_ERA_CONCENTRATION = 0.35

    const val MIN_VALID_RELEASE_YEAR = 1877
    const val FLOAT_TIE_EPSILON = 1e-9

    const val ENRICHMENT_BUDGET_MS = 8_000L
    const val HIGH_CONF_CACHE_TTL_MS = 180L * 86_400_000L
    const val MEDIUM_CONF_CACHE_TTL_MS = 30L * 86_400_000L
    const val UNRESOLVED_RETRY_TTL_MS = 24L * 3_600_000L
}

@Serializable
sealed interface WrappedMusicAgeResult {
    val wrappedYear: Int
    val algorithmVersion: Int

    @Serializable
    data class Available(
        val displayedMusicAge: Int,
        val rawMusicAge: Double,
        val isClamped: Boolean,
        override val wrappedYear: Int,
        val formativeReferenceAge: Int,
        val representativeReleaseYear: Double,
        val dominantEraStart: Int,
        val dominantEraEnd: Int,
        val dominantEraConcentration: Double,
        val calculationMethod: MusicAgeCalculationMethod,
        val weightedCoverage: Double,
        val postCapCoverage: Double,
        val uniqueTrackCoverage: Double,
        val qualifyingPlayCoverage: Double,
        val listeningDurationCoverage: Double,
        val highConfidenceCoverage: Double,
        val resolvedUniqueTracks: Int,
        val resolvedQualifyingPlays: Int,
        val confidence: MusicAgeConfidence,
        override val algorithmVersion: Int = WrappedMusicAgeConfig.ALGORITHM_VERSION,
        val resultTier: MusicAgeResultTier = MusicAgeResultTier.FULL_ANALYSIS,
        val metadataProvenance: String = "",
    ) : WrappedMusicAgeResult {
        val isEstimate: Boolean get() = resultTier != MusicAgeResultTier.FULL_ANALYSIS
    }

    @Serializable
    data class InsufficientListeningHistory(
        override val wrappedYear: Int,
        val eligibleUniqueTracks: Int,
        val eligibleQualifyingPlays: Int,
        val minRequiredUniqueTracks: Int,
        val minRequiredQualifyingPlays: Int,
        override val algorithmVersion: Int = WrappedMusicAgeConfig.ALGORITHM_VERSION,
    ) : WrappedMusicAgeResult

    @Serializable
    data class InsufficientReleaseYearMetadata(
        override val wrappedYear: Int,
        val eligibleUniqueTracks: Int,
        val eligibleQualifyingPlays: Int,
        val resolvedUniqueTracks: Int,
        val resolvedQualifyingPlays: Int,
        val weightedCoverage: Double,
        val postCapCoverage: Double,
        val uniqueTrackCoverage: Double,
        val qualifyingPlayCoverage: Double,
        val listeningDurationCoverage: Double,
        val highConfidenceCoverage: Double,
        val minRequiredUniqueTracks: Int,
        val minRequiredQualifyingPlays: Int,
        val minRequiredWeightedCoverage: Double,
        override val algorithmVersion: Int = WrappedMusicAgeConfig.ALGORITHM_VERSION,
    ) : WrappedMusicAgeResult
}

@Serializable
data class MusicAgeAuditReport(
    val eligibleUniqueTracks: Int,
    val resolvedTrackCount: Int,
    val unresolvedTrackCount: Int,
    val sourceDistribution: Map<String, Int> = emptyMap(),
    val cacheHits: Int = 0,
    val remoteResolutions: Int = 0,
    val weightedCoverage: Double = 0.0,
    val postCapCoverage: Double = 0.0,
    val uniqueTrackCoverage: Double = 0.0,
    val qualifyingPlayCoverage: Double = 0.0,
    val listeningDurationCoverage: Double = 0.0,
    val highConfidenceCoverage: Double = 0.0,
    val dominantEraStart: Int? = null,
    val dominantEraEnd: Int? = null,
    val dominantEraConcentration: Double? = null,
    val representativeReleaseYear: Double? = null,
    val calculationMethod: MusicAgeCalculationMethod? = null,
    val rawMusicAge: Double? = null,
    val displayedMusicAge: Int? = null,
    val confidence: MusicAgeConfidence = MusicAgeConfidence.UNAVAILABLE,
    val enrichmentDurationMs: Long = 0L,
    val algorithmVersion: Int = WrappedMusicAgeConfig.ALGORITHM_VERSION,
    val unavailableReason: String? = null,
    val ytMusicResolutions: Int = 0,
    val musicBrainzResolutions: Int = 0,
    val iTunesResolutions: Int = 0,
    val uniqueAlbumsQueried: Int = 0,
    val albumMetadataReuseCount: Int = 0,
    val releaseYearCacheRevision: Long = 0L,
    val metadataPipelineVersion: Int = 1,
    val selectedTier: MusicAgeResultTier = MusicAgeResultTier.UNAVAILABLE,
    val fullEligibilityRejectedReason: String? = null,
    val topTracksResolvedCount: Int = 0,
)
