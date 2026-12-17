package com.lastwave.app.data.generate

/**
 * Snapshot of what the listener plays, built only from their YouTube Music
 * account and their plays in LastWave. Shared by Feed, Discover and Genres;
 * cached for 1 hour by [TasteProfileProvider].
 */
data class TasteProfile(
    val topTrackKeys: Set<String>,
    val recentTrackKeys: Set<String>,
    val topTracksRaw: List<GeneratedTrack>,
    val recentTracksRaw: List<GeneratedTrack>,
    val topArtistsRaw: List<String>,
    val builtAtMillis: Long,
    /** Normalized 0..1 artist strength. Plays in LastWave are the strongest
     * signal; connected YT Music history, likes, and Home-feed picks blend in
     * with bounded weights. */
    val artistAffinity: Map<String, Double> = emptyMap(),
    val ytMusicRecentRaw: List<GeneratedTrack> = emptyList(),
    val ytMusicLikedRaw: List<GeneratedTrack> = emptyList(),
    /** Actual playable cards selected by the signed-in YT Music Home feed. */
    val ytMusicFeedRaw: List<GeneratedTrack> = emptyList(),
    val hasPersonalSignals: Boolean = false,
)
