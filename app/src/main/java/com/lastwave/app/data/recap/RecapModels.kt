package com.lastwave.app.data.recap

import kotlinx.serialization.Serializable

/** One ranked artist row for a monthly recap. */
@Serializable
data class RecapArtistRow(
    val name: String,
    val playCount: Int,
    val listeningMs: Long,
    /** artist plays / all month plays * 100, computed from this month's events only. */
    val playSharePercent: Double,
    /** Best-effort artwork from the artist's tracks; never labelled a verified portrait. */
    val artworkUrl: String? = null,
)

/** One ranked track row for a monthly recap. */
@Serializable
data class RecapTrackRow(
    val title: String,
    val artist: String,
    val album: String,
    val playCount: Int,
    val listeningMs: Long,
    val artworkUrl: String? = null,
)

/** One ranked album row for a monthly recap. */
@Serializable
data class RecapAlbumRow(
    val name: String,
    val artist: String,
    val playCount: Int,
    val listeningMs: Long,
)

/**
 * Fully computed monthly recap for [yearMonth] ("YYYY-MM"). All figures come
 * from this month's qualified listening-history events only — never all-time
 * aggregates.
 */
@Serializable
data class MonthlyRecap(
    val yearMonth: String,
    val totalPlays: Int,
    val uniqueTracks: Int,
    val uniqueArtists: Int,
    val totalListeningMs: Long,
    val topArtists: List<RecapArtistRow>,
    val topTracks: List<RecapTrackRow>,
    val topAlbums: List<RecapAlbumRow>,
    /** True when any event in the month has durationMs == 0 (legacy import). */
    val hasZeroDurationRows: Boolean,
)

/** UI state exposed by the recap ViewModel. */
sealed interface RecapUiState {
    object Loading : RecapUiState
    /** Fewer than five qualified plays in the month. */
    object Locked : RecapUiState
    /** No qualified listens at all for the selected month. */
    data class Empty(val yearMonth: String) : RecapUiState
    data class Error(val message: String) : RecapUiState
    data class Data(val recap: MonthlyRecap) : RecapUiState
}
