package com.lastwave.app.data.wrapped

import kotlinx.serialization.Serializable

@Serializable
enum class WrappedSourceId(val displayName: String) {
    LOCAL("LastWave Local"),
    LASTFM("Last.fm"),
    LISTENBRAINZ("ListenBrainz"),
    LIBREFM("Libre.fm"),
}

@Serializable
enum class SourceCompleteness {
    COMPLETE,
    CACHED,
    PARTIAL,
    UNAVAILABLE,
    NOT_CONNECTED,
}

@Serializable
enum class DurationProvenance {
    MEASURED_LOCAL,
    ESTIMATED_TRACK_METADATA,
    ESTIMATED_FALLBACK_AVG,
    UNKNOWN,
}

@Serializable
data class RawWrappedEvent(
    val source: WrappedSourceId,
    val sourceEventId: String,
    val sourceAccount: String = "",
    val title: String,
    val artist: String,
    val album: String = "",
    val listenedAtMillis: Long,
    val measuredDurationMs: Long = 0L,
    val trackDurationMs: Long = 0L,
    val recordingMbid: String? = null,
    val artistMbid: String? = null,
    val videoId: String? = null,
    val artworkUrl: String? = null,
    val qualifiedPlay: Boolean = true,
    val importProvenance: String? = null,
)

@Serializable
data class CanonicalWrappedEvent(
    val canonicalEventId: String,
    val canonicalTrackKey: String,
    val metadataTrackKey: String,
    val canonicalArtistKey: String,
    val title: String,
    val artist: String,
    val primaryArtist: String,
    val album: String,
    val listenedAtMillis: Long,
    val contributingSources: Set<WrappedSourceId>,
    val sourceEventIds: Map<WrappedSourceId, List<String>>,
    val measuredDurationMs: Long,
    val estimatedDurationMs: Long,
    val trackDurationMs: Long,
    val durationProvenance: DurationProvenance,
    val recordingMbid: String? = null,
    val artistMbid: String? = null,
    val videoId: String? = null,
    val artworkUrl: String? = null,
    val qualifiedPlay: Boolean = true,
) {
    val resolvedDurationMs: Long
        get() = when {
            measuredDurationMs > 0L -> measuredDurationMs
            estimatedDurationMs > 0L -> estimatedDurationMs
            else -> 0L
        }
}

@Serializable
data class WrappedSourceCoverage(
    val source: WrappedSourceId,
    val completeness: SourceCompleteness,
    val rawEventCount: Int = 0,
    val accountLabel: String = "",
    val note: String? = null,
)

@Serializable
data class WrappedRankedTrack(
    val rank: Int,
    val canonicalTrackKey: String,
    val title: String,
    val artist: String,
    val album: String,
    val playCount: Int,
    val totalDurationMs: Long,
    val artworkUrl: String? = null,
    val recordingMbid: String? = null,
    val videoId: String? = null,
    val earliestListenedYear: Int? = null,
    val trackDurationMs: Long = 0L,
)

@Serializable
data class WrappedRankedArtist(
    val rank: Int,
    val canonicalArtistKey: String,
    val name: String,
    val playCount: Int,
    val totalDurationMs: Long,
    val sharePercent: Double,
    val portraitUrl: String? = null,
    val mbid: String? = null,
    val topTrackRank: Int? = null,
)

@Serializable
data class WrappedHabitsSummary(
    val peakHour24: Int,
    val peakHourLabel: String,
    val headline: String,
    val activeMonth: String,
    val longestStreakDays: Int,
    val longestStreakLabel: String,
    val hourlyCounts: List<Int>,
)

@Serializable
enum class WrappedGenreMethod {
    UNIFIED_TRACKS,
    TOP_TRACKS_AND_ARTISTS_APPROXIMATE,
    STATISTICS_ANNUAL,
    STATISTICS_ALL_TIME,
    UNAVAILABLE,
}

@Serializable
enum class WrappedGenreScope {
    ANNUAL,
    ALL_TIME,
    NONE,
}

@Serializable
data class WrappedGenreResult(
    val topGenre: String?,
    val genresResolvedTrackCount: Int,
    val totalTrackCount: Int,
    val weightedEventCoverage: Double,
    val method: WrappedGenreMethod = WrappedGenreMethod.UNAVAILABLE,
    val scope: WrappedGenreScope = WrappedGenreScope.NONE,
    val isApproximate: Boolean = false,
    val resolvedArtistCount: Int = 0,
    val sourcesUsed: List<String> = emptyList(),
    val localContributionCount: Int = 0,
    val scrobblerContributionCount: Int = 0,
    val statisticsGenresAvailable: Boolean = false,
    val unavailableReason: String? = null,
    val topTrackRank: Int? = null,
)

@Serializable
data class WrappedAuditReport(
    val year: Int,
    val timezoneId: String,
    val periodStartIso: String,
    val periodEndCutoffIso: String,
    val rawLocalCount: Int,
    val rawLastFmCount: Int,
    val rawListenBrainzCount: Int,
    val rawLibreFmCount: Int,
    val duplicatesRemovedCount: Int,
    val finalCanonicalEventCount: Int,
    val finalQualifyingPlayCount: Int,
    val totalListeningDurationMs: Long,
    val measuredDurationMs: Long,
    val estimatedDurationMs: Long,
    val unknownDurationEventCount: Int,
    val uniqueTracks: Int,
    val uniqueArtists: Int,
    val activeDays: Int,
    val peakHour24: Int,
    val peakMonth: String,
    val longestStreakDays: Int,
    val topGenre: String?,
    val genreEventCoverage: Double,
    val artworkResolvedTracks: Int,
    val artworkTotalTracks: Int,
    val portraitResolvedArtists: Int,
    val portraitTotalArtists: Int,
    val sourceCoverage: List<WrappedSourceCoverage>,
    val localGenreContributions: Int = 0,
    val scrobblerGenreContributions: Int = 0,
    val genreMethod: WrappedGenreMethod = WrappedGenreMethod.UNAVAILABLE,
    val genreScope: WrappedGenreScope = WrappedGenreScope.NONE,
    val genreSourcesUsed: List<String> = emptyList(),
    val genreResolvedArtists: Int = 0,
    val genreStatisticsAvailable: Boolean = false,
    val genreUnavailableReason: String? = null,
)

@Serializable
data class WrappedSnapshot(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val algorithmVersion: Int = CURRENT_ALGORITHM_VERSION,
    val period: WrappedListeningPeriod,
    val totalQualifyingPlays: Int,
    val totalListeningDurationMs: Long,
    val measuredDurationMs: Long,
    val estimatedDurationMs: Long,
    val unknownDurationEventCount: Int,
    val totalMinutes: Int,
    val equivalentDays: Double,
    val daysEquivText: String,
    val uniqueTracks: Int,
    val uniqueArtists: Int,
    val activeDays: Int,
    val topTracks: List<WrappedRankedTrack>,
    val topArtists: List<WrappedRankedArtist>,
    val habits: WrappedHabitsSummary?,
    val genre: WrappedGenreResult,
    val sourceCoverage: List<WrappedSourceCoverage>,
    val audit: WrappedAuditReport,
    val accountSignature: String = "",
    val localDataRevision: String = "",
    val topSongCaption: String? = null,
    val musicAgeResult: WrappedMusicAgeResult? = null,
    val musicAgeAudit: MusicAgeAuditReport? = null,
    val characterMatch: WrappedCharacterMatchResult? = null,
    val editorialResult: WrappedEditorialResult? = null,
    val characterAudit: WrappedCharacterAudit? = null,
    val localLifetimeSummary: com.lastwave.app.data.repository.LocalListeningSummary? = null,
) {
    val isEmpty: Boolean get() = totalQualifyingPlays <= 0
    val hasEstimatedDuration: Boolean get() = estimatedDurationMs > 0L

    companion object {
        const val CURRENT_SCHEMA_VERSION = 8
        const val CURRENT_ALGORITHM_VERSION = 6
    }
}
