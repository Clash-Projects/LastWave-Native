package com.lastwave.app.data.wrapped

import com.lastwave.app.data.genre.GenreResolver
import com.lastwave.app.data.scrobbler.ExtraScrobblerPreferences
import com.lastwave.app.data.scrobbler.ExtraService
import com.lastwave.app.data.scrobbler.ListenBrainzClient
import com.lastwave.app.data.scrobbler.ScrobblerAccount
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Resolves and aggregates annual genre metadata using equal-per-track fractional
 * weights so multi-tag tracks never inflate genre totals. Never fabricates a genre
 * when coverage is insufficient.
 */
@Singleton
class WrappedGenreAggregator @Inject constructor(
    private val genreResolver: GenreResolver,
    private val listenBrainzClient: ListenBrainzClient,
    private val extraPrefs: ExtraScrobblerPreferences,
) {
    suspend fun aggregateTopGenre(
        topTracks: List<WrappedRankedTrack>,
        totalQualifyingPlays: Int,
        maxCandidateTracks: Int = 25,
    ): WrappedGenreResult {
        if (topTracks.isEmpty() || totalQualifyingPlays <= 0) {
            return WrappedGenreResult(
                topGenre = null,
                genresResolvedTrackCount = 0,
                totalTrackCount = topTracks.size,
                weightedEventCoverage = 0.0,
            )
        }

        val candidates = topTracks.take(maxCandidateTracks)
        val brainzAccount = runCatching { extraPrefs.current(ExtraService.LISTENBRAINZ) }.getOrDefault(ScrobblerAccount())
        val sem = Semaphore(6)
        val tagsByTrackKey = LinkedHashMap<String, List<String>>(candidates.size)

        withTimeoutOrNull(7_000L) {
            coroutineScope {
                val perTrack = candidates.map { track ->
                    async {
                        sem.withPermit {
                            val raw = runCatching { genreResolver.resolve(track.title, track.artist) }.getOrDefault("")
                            val parsed = raw.split(',').mapNotNull(::normalizeTagLabel).distinct().take(2)
                            track.canonicalTrackKey to parsed
                        }
                    }
                }.awaitAll()
                perTrack.forEach { (k, v) -> if (v.isNotEmpty()) tagsByTrackKey[k] = v }

                val missing = candidates.filter { it.canonicalTrackKey !in tagsByTrackKey }
                if (missing.isNotEmpty()) {
                    val artistPairs = missing.map { it.artist to null }.distinctBy { it.first.lowercase(Locale.ROOT) }
                    val hints = missing.associate { it.artist.lowercase(Locale.ROOT) to it.title }
                    val batch = runCatching {
                        listenBrainzClient.artistTagsBatch(artistPairs, brainzAccount, hints)
                    }.getOrDefault(emptyMap())
                    for (track in missing) {
                        val artistTags = batch[track.artist.lowercase(Locale.ROOT)].orEmpty()
                            .mapNotNull(::normalizeTagLabel)
                            .distinct()
                            .take(2)
                        if (artistTags.isNotEmpty()) {
                            tagsByTrackKey[track.canonicalTrackKey] = artistTags
                        }
                    }
                }
            }
        }

        return computeWeightedGenre(
            tracks = candidates,
            tagsByTrackKey = tagsByTrackKey,
            totalQualifyingPlays = candidates.sumOf { it.playCount }.coerceAtLeast(1),
            totalUniqueTracks = topTracks.size,
        )
    }

    companion object {
        private val noiseTags = setOf(
            "seen live", "favorites", "favourite", "favorite", "my favorite", "awesome",
            "love", "music", "tracks", "under 2000 listeners", "all",
        )
        private val yearRegex = Regex("""^(19|20)\d{2}s?$""")

        private val canonicalTagAliases = mapOf(
            "hip hop" to "Hip-Hop",
            "hip-hop" to "Hip-Hop",
            "hiphop" to "Hip-Hop",
            "rap" to "Hip-Hop",
            "r&b" to "R&B",
            "rnb" to "R&B",
            "rhythm and blues" to "R&B",
            "synthpop" to "Synth-Pop",
            "synth-pop" to "Synth-Pop",
            "synth pop" to "Synth-Pop",
            "synthwave" to "Synthwave",
            "k-pop" to "K-Pop",
            "kpop" to "K-Pop",
            "j-pop" to "J-Pop",
            "jpop" to "J-Pop",
            "lo-fi" to "Lo-Fi",
            "lofi" to "Lo-Fi",
            "alt rock" to "Alternative Rock",
            "alternative rock" to "Alternative Rock",
            "indie rock" to "Indie Rock",
            "indie pop" to "Indie Pop",
            "edm" to "Electronic",
            "electro" to "Electronic",
            "electronic" to "Electronic",
            "electronica" to "Electronic",
            "pop" to "Pop",
            "rock" to "Rock",
            "indie" to "Indie",
            "metal" to "Metal",
            "jazz" to "Jazz",
            "classical" to "Classical",
            "folk" to "Folk",
            "country" to "Country",
            "soul" to "Soul",
            "punk" to "Punk",
            "ambient" to "Ambient",
            "house" to "House",
            "techno" to "Techno",
            "alternative" to "Alternative",
            "soundtrack" to "Soundtrack",
        )

        fun normalizeTagLabel(raw: String): String? {
            val cleaned = raw.trim().lowercase(Locale.ROOT)
            if (cleaned.isBlank() || cleaned in noiseTags || yearRegex.matches(cleaned)) return null
            canonicalTagAliases[cleaned]?.let { return it }
            return cleaned.split(' ', '-')
                .filter { it.isNotBlank() }
                .joinToString(" ") { word ->
                    word.replaceFirstChar { ch -> ch.titlecase(Locale.ROOT) }
                }.takeIf { it.isNotBlank() }
        }

        /**
         * Pure deterministic aggregation splitting each track's play weight evenly
         * across its resolved tags so multi-tag tracks cannot skew rankings.
         */
        fun computeWeightedGenre(
            tracks: List<WrappedRankedTrack>,
            tagsByTrackKey: Map<String, List<String>>,
            totalQualifyingPlays: Int,
            totalUniqueTracks: Int = tracks.size,
            minCoverageFraction: Double = 0.15,
        ): WrappedGenreResult {
            if (tracks.isEmpty() || totalQualifyingPlays <= 0) {
                return WrappedGenreResult(null, 0, totalUniqueTracks, 0.0)
            }
            val weights = HashMap<String, Double>()
            var coveredWeight = 0
            var resolvedTracks = 0

            for (track in tracks) {
                val rawTags = tagsByTrackKey[track.canonicalTrackKey].orEmpty()
                val tags = rawTags.mapNotNull(::normalizeTagLabel).distinct().take(2)
                if (tags.isEmpty()) continue
                resolvedTracks++
                coveredWeight += track.playCount
                val perTag = track.playCount.toDouble() / tags.size.toDouble()
                for (tag in tags) {
                    weights[tag] = (weights[tag] ?: 0.0) + perTag
                }
            }

            val coverage = coveredWeight.toDouble() / totalQualifyingPlays.toDouble().coerceAtLeast(1.0)
            val winner = if (resolvedTracks > 0 && coverage >= minCoverageFraction) {
                weights.entries.maxWithOrNull(
                    compareBy<Map.Entry<String, Double>> { it.value }.thenByDescending { it.key },
                )?.key
            } else {
                null
            }

            return WrappedGenreResult(
                topGenre = winner,
                genresResolvedTrackCount = resolvedTracks,
                totalTrackCount = totalUniqueTracks,
                weightedEventCoverage = coverage.coerceIn(0.0, 1.0),
            )
        }
    }
}
