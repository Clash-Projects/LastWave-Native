package com.lastwave.app.ui.wrapped.data

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import com.lastwave.app.playback.PlayableTrack

enum class ArchetypeId {
    NIGHT_RIDER,
    SUN_BRINGER,
}

@Immutable
data class OpeningData(
    val exhibitionLabel: String,
    val headline: String,
    val subheadline: String,
    val archiveLabel: String,
    @DrawableRes val ribbonAlphaRes: Int,
)

@Immutable
data class WrappedTrack(
    val rank: Int,
    val title: String,
    val artist: String,
    val plays: Int,
    @DrawableRes val coverRes: Int? = null,
    val coverUrl: String? = null,
)

@Immutable
data class WrappedArtist(
    val rank: Int,
    val name: String,
    val minutes: Int,
    val sharePercent: Double,
    @DrawableRes val portraitRes: Int? = null,
    val portraitAlignment: Alignment = Alignment.TopCenter,
    val portraitUrl: String? = null,
)

@Immutable
data class HabitsData(
    val tag: String,
    val headline: String,
    val peakHour24: Int,
    val peakHourLabel: String,
    val activeMonth: String,
    val longestStreak: String,
    val hourlyCounts: List<Int> = emptyList(),
)

@Immutable
data class ArchetypeVariant(
    val id: ArchetypeId,
    val label: String,
    val prefix: String,
    val title: String,
    val archetypeNumber: String,
    val quote: String,
    @DrawableRes val bgRes: Int,
    @DrawableRes val horizonRes: Int,
    @DrawableRes val foregroundRes: Int,
)

@Immutable
data class VerdictData(
    val openingPrefix: String,
    val openingAccent: String,
    val musicAge: Int,
    val characterName: String,
    val movieMetadata: String,
    val caption: String,
    @DrawableRes val portraitRes: Int,
    val characterAvailable: Boolean = true,
    val artworkUrl: String? = null,
    val artworkSourceKind: String = "NONE",
    val cropAnchorX: Float = 0.5f,
    val cropAnchorY: Float = 0.35f,
    val matchingMethod: com.lastwave.app.data.wrapped.CharacterMatchingMethod = com.lastwave.app.data.wrapped.CharacterMatchingMethod.MUSIC_AGE_AND_AFFINITY,
    val actorName: String? = null,
)

@Immutable
data class WrappedStats(
    val year: Int,
    val minutes: Int,
    val daysEquivText: String,
    val uniqueTracks: Int,
    val uniqueArtists: Int,
    val activeDays: Int,
    val topGenre: String,
    val opening: OpeningData,
    val listeningTimeHeadline: String,
    val topSongCaption: String,
    val songs: List<WrappedTrack>,
    val artists: List<WrappedArtist>,
    val habits: HabitsData,
    val archetypes: Map<ArchetypeId, ArchetypeVariant>,
    val verdict: VerdictData,
    val isRealData: Boolean = false,
    val hasEstimatedDuration: Boolean = false,
    val topGenreAvailable: Boolean = true,
    val topGenreIsApproximate: Boolean = false,
    val topGenreScope: com.lastwave.app.data.wrapped.WrappedGenreScope = com.lastwave.app.data.wrapped.WrappedGenreScope.NONE,
    val sourceStatusNote: String? = null,
    val audit: com.lastwave.app.data.wrapped.WrappedAuditReport? = null,
    val musicAgeResult: com.lastwave.app.data.wrapped.WrappedMusicAgeResult? = null,
    val soundtrack: List<PlayableTrack> = emptyList(),
)

fun com.lastwave.app.data.wrapped.WrappedSnapshot.toWrappedStats(): WrappedStats {
    val mock = WrappedMockData.stats
    val mappedSongs = topTracks.take(5).map { t ->
        WrappedTrack(
            rank = t.rank,
            title = t.title,
            artist = t.artist,
            plays = t.playCount,
            coverRes = null,
            coverUrl = t.artworkUrl,
        )
    }
    val mappedArtists = topArtists.take(5).map { a ->
        val mins = if (a.totalDurationMs <= 0L) 0 else ((a.totalDurationMs + 30_000L) / 60_000L).toInt().coerceAtLeast(1)
        WrappedArtist(
            rank = a.rank,
            name = a.name,
            minutes = mins,
            sharePercent = a.sharePercent,
            portraitRes = null,
            portraitAlignment = Alignment.TopCenter,
            portraitUrl = a.portraitUrl,
        )
    }
    val mappedHabits = habits?.let { h ->
        HabitsData(
            tag = "Temporal Signature",
            headline = h.headline,
            peakHour24 = h.peakHour24,
            peakHourLabel = h.peakHourLabel,
            activeMonth = h.activeMonth,
            longestStreak = h.longestStreakLabel,
            hourlyCounts = h.hourlyCounts,
        )
    } ?: HabitsData(
        tag = "Temporal Signature",
        headline = "Your year in sound awaits.",
        peakHour24 = 0,
        peakHourLabel = "12 AM",
        activeMonth = "—",
        longestStreak = "0 days",
    )
    val partialSources = sourceCoverage.filter {
        it.completeness == com.lastwave.app.data.wrapped.SourceCompleteness.PARTIAL ||
            it.completeness == com.lastwave.app.data.wrapped.SourceCompleteness.UNAVAILABLE ||
            it.completeness == com.lastwave.app.data.wrapped.SourceCompleteness.CACHED
    }
    val sourceNote = if (partialSources.isNotEmpty()) {
        "Partial or cached data from " + partialSources.joinToString(", ") { it.source.displayName }
    } else null
    val localNote = localLifetimeSummary?.takeIf { it.undatedPlayCount > 0L }?.statusNote
    val note = listOfNotNull(sourceNote, localNote).joinToString(". ").ifBlank { null }

    val matchedChar = characterMatch?.character
    val resolvedAge = (musicAgeResult as? com.lastwave.app.data.wrapped.WrappedMusicAgeResult.Available)?.displayedMusicAge ?: 0
    val realVerdict = VerdictData(
        openingPrefix = mock.verdict.openingPrefix,
        openingAccent = mock.verdict.openingAccent,
        musicAge = resolvedAge,
        characterName = matchedChar?.name ?: "",
        movieMetadata = matchedChar?.let { ch ->
            val y = ch.appearance.releaseYear?.toString()?.let { " · $it" }.orEmpty()
            "${ch.appearance.title}$y"
        }.orEmpty(),
        caption = editorialResult?.text
            ?.let { raw -> "\u201C${raw.trim('\u201C', '\u201D', '"')}\u201D" }
            ?: "\u201CYour listening archive spoke clearly across ${period.year}.\u201D",
        portraitRes = 0,
        characterAvailable = matchedChar != null,
        artworkUrl = characterMatch?.artwork?.selectedUrl,
        artworkSourceKind = characterMatch?.artwork?.sourceKind ?: "NONE",
        cropAnchorX = matchedChar?.artwork?.cropAnchorX ?: 0.5f,
        cropAnchorY = matchedChar?.artwork?.cropAnchorY ?: 0.35f,
        matchingMethod = characterMatch?.matchingMethod ?: com.lastwave.app.data.wrapped.CharacterMatchingMethod.UNAVAILABLE,
        actorName = matchedChar?.actor?.name,
    )

    return WrappedStats(
        year = period.year,
        minutes = totalMinutes,
        daysEquivText = daysEquivText,
        uniqueTracks = uniqueTracks,
        uniqueArtists = uniqueArtists,
        activeDays = activeDays,
        topGenre = genre.topGenre ?: "Unavailable",
        opening = mock.opening.copy(exhibitionLabel = "Exhibition 01 / 10"),
        listeningTimeHeadline = mock.listeningTimeHeadline,
        topSongCaption = topSongCaption?.takeIf(String::isNotBlank)
            ?: com.lastwave.app.data.wrapped.WrappedListeningAggregator.TOP_SONG_CAPTIONS.first(),
        songs = mappedSongs,
        artists = mappedArtists,
        habits = mappedHabits,
        archetypes = mock.archetypes,
        verdict = realVerdict,
        isRealData = true,
        hasEstimatedDuration = hasEstimatedDuration,
        topGenreAvailable = genre.topGenre != null,
        topGenreIsApproximate = genre.isApproximate,
        topGenreScope = genre.scope,
        sourceStatusNote = note,
        audit = audit,
        musicAgeResult = musicAgeResult,
        soundtrack = storySoundtrack(topTracks, topArtists, genre),
    )
}

@Immutable
data class SlidePalette(
    val id: String,
    val name: String,
    val base: Color,
    val stops: Triple<Color, Color, Color>,
    val accent: Color,
    val accentMuted: Color,
    val fg: Color,
    val fgMuted: Color,
    val rule: Color,
    val origins: List<Pair<Float, Float>>,
    val grainAlpha: Float,
    val cycleSeconds: Float = 22f,
)
