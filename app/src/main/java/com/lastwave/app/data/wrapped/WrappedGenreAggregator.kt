package com.lastwave.app.data.wrapped

import com.lastwave.app.data.generate.GenreStat
import com.lastwave.app.data.generate.GenresRepository
import com.lastwave.app.data.genre.GenreResolver
import com.lastwave.app.data.network.ITunesSearchClient
import com.lastwave.app.util.ArtistHelper
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Resolves and aggregates unified annual genre metadata across deduplicated local and
 * scrobbler listening activity, reusing Statistics genre caches and falling back honestly
 * from verified top tracks -> top artists -> annual Statistics -> all-time Statistics.
 */
@Singleton
class WrappedGenreAggregator @Inject constructor(
    private val genreResolver: GenreResolver,
    private val iTunesSearchClient: ITunesSearchClient,
    private val genresRepository: GenresRepository,
) {
    suspend fun aggregateTopGenre(
        topTracks: List<WrappedRankedTrack>,
        totalQualifyingPlays: Int,
        maxCandidateTracks: Int = 25,
        topArtists: List<WrappedRankedArtist> = emptyList(),
        localContributionCount: Int = 0,
        scrobblerContributionCount: Int = 0,
    ): WrappedGenreResult {
        if (topTracks.isEmpty() && topArtists.isEmpty()) {
            return WrappedGenreResult(
                topGenre = null,
                genresResolvedTrackCount = 0,
                totalTrackCount = 0,
                weightedEventCoverage = 0.0,
                method = WrappedGenreMethod.UNAVAILABLE,
                scope = WrappedGenreScope.NONE,
                localContributionCount = localContributionCount,
                scrobblerContributionCount = scrobblerContributionCount,
                unavailableReason = "NoListeningHistory",
            )
        }

        val candidates = topTracks.take(maxCandidateTracks)
        val rankedArtists = if (topArtists.isNotEmpty()) {
            topArtists.take(10)
        } else {
            deriveTopArtistsFromTracks(candidates)
        }

        val sourcesUsed = ConcurrentHashMap.newKeySet<String>()
        if (localContributionCount > 0) sourcesUsed.add("LOCAL")
        if (scrobblerContributionCount > 0) sourcesUsed.add("SCROBBLER_HISTORY")

        val tagsByTrackKey = ConcurrentHashMap<String, List<String>>(candidates.size)
        val artistTags = ConcurrentHashMap<String, List<String>>()

        // Phase 0: Immediate zero-network reuse from GenreResolver LRU cache & Statistics caches.
        val cachedAnnualStats = runCatching { genresRepository.peekCachedGenreStats("12month") }.getOrNull()
        val cachedOverallStats = runCatching { genresRepository.peekCachedGenreStats("overall") }.getOrNull()
        val statsArtistsCache = runCatching { genresRepository.snapshotArtistGenres() }.getOrDefault(emptyMap())
        val hasCachedStats = !cachedAnnualStats.isNullOrEmpty() || !cachedOverallStats.isNullOrEmpty()
        if (hasCachedStats) {
            sourcesUsed.add("STATISTICS_CACHE")
        }

        for (track in candidates) {
            val cachedTrackRaw = genreResolver.peekCached(track.title, track.artist)
            if (!cachedTrackRaw.isNullOrBlank()) {
                val clean = parseAndFilterTags(cachedTrackRaw, track.artist, track.title)
                if (clean.isNotEmpty()) {
                    tagsByTrackKey[track.canonicalTrackKey] = clean
                    sourcesUsed.add("GENRE_RESOLVER_CACHE")
                }
            }
            val primaryLower = primaryArtistKey(track.artist)
            statsArtistsCache[primaryLower]?.let { cachedArtist ->
                val clean = listOfNotNull(normalizeTagLabel(cachedArtist, track.artist, track.title))
                if (clean.isNotEmpty()) {
                    artistTags.putIfAbsent(primaryLower, clean)
                    sourcesUsed.add("STATISTICS_CACHE")
                }
            }
        }
        for (artist in rankedArtists) {
            val key = artist.name.trim().lowercase(Locale.ROOT)
            val primaryKey = primaryArtistKey(artist.name)
            val cachedArtist = statsArtistsCache[key] ?: statsArtistsCache[primaryKey]
            if (cachedArtist != null) {
                val clean = listOfNotNull(normalizeTagLabel(cachedArtist, artist.name))
                if (clean.isNotEmpty()) {
                    artistTags.putIfAbsent(primaryKey, clean)
                    sourcesUsed.add("STATISTICS_CACHE")
                }
            }
        }

        val sem = Semaphore(6)

        // Phase 1: Bounded fast track-level resolution (GenreResolver: iTunes first) for every track without its own genre.
        val missingTracksAfterCache = candidates.filter { !tagsByTrackKey.containsKey(it.canonicalTrackKey) }
        if (missingTracksAfterCache.isNotEmpty()) {
            withTimeoutOrNull(2_500L) {
                coroutineScope {
                    missingTracksAfterCache.map { track ->
                        async {
                            sem.withPermit {
                                val primaryArtist = ArtistHelper.primaryArtist(track.artist).ifBlank { track.artist }.trim()
                                val raw = runCatching { genreResolver.resolve(track.title, track.artist) }
                                    .onFailure { if (it is CancellationException) throw it }
                                    .getOrDefault("")
                                    .ifBlank {
                                        if (!primaryArtist.equals(track.artist, ignoreCase = true) && primaryArtist.isNotBlank()) {
                                            runCatching { genreResolver.resolve(track.title, primaryArtist) }
                                                .onFailure { if (it is CancellationException) throw it }
                                                .getOrDefault("")
                                        } else ""
                                    }
                                val parsed = parseAndFilterTags(raw, track.artist, track.title)
                                if (parsed.isNotEmpty()) {
                                    tagsByTrackKey[track.canonicalTrackKey] = parsed
                                    sourcesUsed.add("GENRE_RESOLVER")
                                }
                            }
                        }
                    }.awaitAll()
                }
            }
        }

        // Phase 1B: iTunes retry for tracks Phase 1 did not finish (2.0s cap). iTunes is always the primary genre source.
        val missingTracksForItunes = candidates.filter { !tagsByTrackKey.containsKey(it.canonicalTrackKey) }.take(8)
        if (missingTracksForItunes.isNotEmpty()) {
            withTimeoutOrNull(2_000L) {
                coroutineScope {
                    missingTracksForItunes.map { track ->
                        async {
                            sem.withPermit {
                                val primary = ArtistHelper.primaryArtist(track.artist).ifBlank { track.artist }.trim()
                                val song = runCatching {
                                    iTunesSearchClient.searchBestMatch(track.title, primary)
                                }.onFailure { if (it is CancellationException) throw it }.getOrNull()
                                val normalized = song?.primaryGenreName
                                    ?.let { normalizeTagLabel(it, track.artist, track.title) }
                                if (normalized != null) {
                                    tagsByTrackKey.putIfAbsent(track.canonicalTrackKey, listOf(normalized))
                                    artistTags.putIfAbsent(primaryArtistKey(track.artist), listOf(normalized))
                                    sourcesUsed.add("ITUNES")
                                }
                            }
                        }
                    }.awaitAll()
                }
            }
        }

        // Collect all artists that still need artist-level tags across Top 10 artists + unresolved Top 25 tracks.
        val displayArtistByKey = LinkedHashMap<String, String>()
        for (artist in rankedArtists) {
            val k = primaryArtistKey(artist.name)
            if (k.isNotBlank()) {
                displayArtistByKey.putIfAbsent(k, ArtistHelper.primaryArtist(artist.name).ifBlank { artist.name }.trim())
            }
        }
        for (track in candidates) {
            val k = primaryArtistKey(track.artist)
            if (k.isNotBlank()) {
                displayArtistByKey.putIfAbsent(k, ArtistHelper.primaryArtist(track.artist).ifBlank { track.artist }.trim())
            }
        }

        // Phase 2: iTunes artist genre for artists whose songs gave none (2.5s cap).
        val missingArtists = displayArtistByKey.filterKeys { !artistTags.containsKey(it) }.entries.take(12)
        if (missingArtists.isNotEmpty()) {
            withTimeoutOrNull(2_500L) {
                coroutineScope {
                    missingArtists.map { (key, name) ->
                        async {
                            sem.withPermit {
                                iTunesSearchClient.artistGenre(name)?.let { normalizeTagLabel(it, name) }?.let { genre ->
                                    artistTags.putIfAbsent(key, listOf(genre))
                                    sourcesUsed.add("ITUNES")
                                }
                            }
                        }
                    }.awaitAll()
                }
            }
        }

        // Backfill missing track tags from resolved artist tags for unified track weighting.
        val mergedTrackTags = HashMap<String, List<String>>(candidates.size)
        for (track in candidates) {
            val explicit = tagsByTrackKey[track.canonicalTrackKey].orEmpty()
            if (explicit.isNotEmpty()) {
                mergedTrackTags[track.canonicalTrackKey] = explicit
            } else {
                val primaryLower = primaryArtistKey(track.artist)
                val fullLower = track.artist.trim().lowercase(Locale.ROOT)
                val fromArtist = (artistTags[primaryLower] ?: artistTags[fullLower]).orEmpty()
                    .mapNotNull { normalizeTagLabel(it, track.artist, track.title) }
                    .distinct()
                    .take(2)
                if (fromArtist.isNotEmpty()) {
                    mergedTrackTags[track.canonicalTrackKey] = fromArtist
                }
            }
        }

        val resolvedArtistsCount = artistTags.size
        val denominatorPlays = candidates.sumOf { it.playCount }.coerceAtLeast(1)
        fun topTrackRank(genre: String): Int? = topTracks.firstOrNull { track ->
            val tags = mergedTrackTags[track.canonicalTrackKey] ?: artistTags[primaryArtistKey(track.artist)]
            genre in tags.orEmpty()
        }?.rank

        // Tier 1: Unified track-level weighted genre (>= 15% top-25 play coverage).
        val strictResult = computeWeightedGenre(
            tracks = candidates,
            tagsByTrackKey = mergedTrackTags,
            totalQualifyingPlays = denominatorPlays,
            totalUniqueTracks = topTracks.size,
            minCoverageFraction = 0.15,
        )
        if (strictResult.topGenre != null) {
            return strictResult.copy(
                topTrackRank = topTrackRank(strictResult.topGenre),
                method = WrappedGenreMethod.UNIFIED_TRACKS,
                scope = WrappedGenreScope.ANNUAL,
                isApproximate = false,
                resolvedArtistCount = resolvedArtistsCount,
                sourcesUsed = sourcesUsed.sorted(),
                localContributionCount = localContributionCount,
                scrobblerContributionCount = scrobblerContributionCount,
                statisticsGenresAvailable = hasCachedStats,
            )
        }

        // Tier 2: Approximate unified genre across Top 25 tracks + Top 10 artists (without inflating overlapping plays).
        val approxResult = computeApproximateUnifiedGenre(
            candidates = candidates,
            topArtists = rankedArtists,
            tagsByTrackKey = tagsByTrackKey,
            artistTags = artistTags,
            totalQualifyingPlays = totalQualifyingPlays.coerceAtLeast(denominatorPlays),
            totalUniqueTracks = topTracks.size,
        )
        if (approxResult != null) {
            return approxResult.copy(
                topTrackRank = approxResult.topGenre?.let(::topTrackRank),
                resolvedArtistCount = resolvedArtistsCount,
                sourcesUsed = sourcesUsed.sorted(),
                localContributionCount = localContributionCount,
                scrobblerContributionCount = scrobblerContributionCount,
                statisticsGenresAvailable = hasCachedStats,
            )
        }

        // Tier 3: Existing Statistics annual genre rankings ("12month").
        val annualStats = cachedAnnualStats ?: withTimeoutOrNull(2_500L) {
            runCatching { genresRepository.fetchGenreStats("12month") }
                .onFailure { if (it is CancellationException) throw it }
                .getOrNull()
        }
        val annualPick = pickTopValidGenreStat(annualStats.orEmpty())
        if (annualPick != null) {
            sourcesUsed.add("STATISTICS_ANNUAL")
            return WrappedGenreResult(
                topGenre = annualPick,
                topTrackRank = topTrackRank(annualPick),
                genresResolvedTrackCount = strictResult.genresResolvedTrackCount,
                totalTrackCount = topTracks.size,
                weightedEventCoverage = strictResult.weightedEventCoverage,
                method = WrappedGenreMethod.STATISTICS_ANNUAL,
                scope = WrappedGenreScope.ANNUAL,
                isApproximate = true,
                resolvedArtistCount = resolvedArtistsCount,
                sourcesUsed = sourcesUsed.sorted(),
                localContributionCount = localContributionCount,
                scrobblerContributionCount = scrobblerContributionCount,
                statisticsGenresAvailable = true,
            )
        }

        // Tier 4: Existing Statistics all-time genre rankings ("overall").
        val overallStats = cachedOverallStats ?: withTimeoutOrNull(2_500L) {
            runCatching { genresRepository.fetchGenreStats("overall") }
                .onFailure { if (it is CancellationException) throw it }
                .getOrNull()
        }
        val overallPick = pickTopValidGenreStat(overallStats.orEmpty())
        if (overallPick != null) {
            sourcesUsed.add("STATISTICS_OVERALL")
            return WrappedGenreResult(
                topGenre = overallPick,
                topTrackRank = topTrackRank(overallPick),
                genresResolvedTrackCount = strictResult.genresResolvedTrackCount,
                totalTrackCount = topTracks.size,
                weightedEventCoverage = strictResult.weightedEventCoverage,
                method = WrappedGenreMethod.STATISTICS_ALL_TIME,
                scope = WrappedGenreScope.ALL_TIME,
                isApproximate = true,
                resolvedArtistCount = resolvedArtistsCount,
                sourcesUsed = sourcesUsed.sorted(),
                localContributionCount = localContributionCount,
                scrobblerContributionCount = scrobblerContributionCount,
                statisticsGenresAvailable = true,
            )
        }

        return WrappedGenreResult(
            topGenre = null,
            genresResolvedTrackCount = strictResult.genresResolvedTrackCount,
            totalTrackCount = topTracks.size,
            weightedEventCoverage = strictResult.weightedEventCoverage,
            method = WrappedGenreMethod.UNAVAILABLE,
            scope = WrappedGenreScope.NONE,
            isApproximate = false,
            resolvedArtistCount = resolvedArtistsCount,
            sourcesUsed = sourcesUsed.sorted(),
            localContributionCount = localContributionCount,
            scrobblerContributionCount = scrobblerContributionCount,
            statisticsGenresAvailable = false,
            unavailableReason = "NoCredibleGenreTagsAcrossTracksArtistsOrStatistics",
        )
    }

    private fun computeApproximateUnifiedGenre(
        candidates: List<WrappedRankedTrack>,
        topArtists: List<WrappedRankedArtist>,
        tagsByTrackKey: Map<String, List<String>>,
        artistTags: Map<String, List<String>>,
        totalQualifyingPlays: Int,
        totalUniqueTracks: Int,
    ): WrappedGenreResult? {
        val weights = HashMap<String, Double>()
        val coveredPlaysByArtist = HashMap<String, Int>()
        var coveredWeight = 0
        var resolvedTrackCount = 0

        // First credit tracks that have resolved track or artist tags using their deduplicated annual plays.
        for (track in candidates) {
            val primaryKey = primaryArtistKey(track.artist)
            val tags = tagsByTrackKey[track.canonicalTrackKey]
                ?: artistTags[primaryKey]?.mapNotNull { normalizeTagLabel(it, track.artist, track.title) }?.distinct()?.take(2)
            if (tags.isNullOrEmpty()) continue
            resolvedTrackCount++
            coveredWeight += track.playCount
            coveredPlaysByArtist[primaryKey] = (coveredPlaysByArtist[primaryKey] ?: 0) + track.playCount
            val perTag = track.playCount.toDouble() / tags.size.toDouble()
            for (tag in tags) {
                weights[tag] = (weights[tag] ?: 0.0) + perTag
            }
        }

        // Next credit remaining annual plays of Top 10 artists not already credited via Top 25 tracks (never double-counting).
        for (artist in topArtists) {
            val primaryKey = primaryArtistKey(artist.name)
            val tags = (artistTags[primaryKey] ?: artistTags[artist.name.trim().lowercase(Locale.ROOT)])
                .orEmpty()
                .mapNotNull { normalizeTagLabel(it, artist.name) }
                .distinct()
                .take(2)
            if (tags.isEmpty()) continue
            val alreadyCredited = coveredPlaysByArtist[primaryKey] ?: 0
            val remainingPlays = (artist.playCount - alreadyCredited).coerceAtLeast(0)
            if (remainingPlays <= 0) continue
            coveredWeight += remainingPlays
            val perTag = remainingPlays.toDouble() / tags.size.toDouble()
            for (tag in tags) {
                weights[tag] = (weights[tag] ?: 0.0) + perTag
            }
        }

        val winner = weights.entries.maxWithOrNull(
            compareBy<Map.Entry<String, Double>> { it.value }.thenByDescending { it.key },
        )?.key ?: return null

        val coverage = (coveredWeight.toDouble() / totalQualifyingPlays.coerceAtLeast(1).toDouble()).coerceIn(0.0, 1.0)
        return WrappedGenreResult(
            topGenre = winner,
            genresResolvedTrackCount = resolvedTrackCount,
            totalTrackCount = totalUniqueTracks,
            weightedEventCoverage = coverage,
            method = WrappedGenreMethod.TOP_TRACKS_AND_ARTISTS_APPROXIMATE,
            scope = WrappedGenreScope.ANNUAL,
            isApproximate = true,
        )
    }

    private fun deriveTopArtistsFromTracks(tracks: List<WrappedRankedTrack>): List<WrappedRankedArtist> {
        val byArtist = LinkedHashMap<String, Pair<String, Int>>()
        for (t in tracks) {
            val primary = ArtistHelper.primaryArtist(t.artist).ifBlank { t.artist }.trim()
            if (primary.isBlank()) continue
            val key = primary.lowercase(Locale.ROOT)
            val prev = byArtist[key]
            byArtist[key] = (prev?.first ?: primary) to ((prev?.second ?: 0) + t.playCount)
        }
        return byArtist.entries
            .sortedByDescending { it.value.second }
            .take(10)
            .mapIndexed { idx, (key, pair) ->
                WrappedRankedArtist(
                    rank = idx + 1,
                    canonicalArtistKey = key,
                    name = pair.first,
                    playCount = pair.second,
                    totalDurationMs = 0L,
                    sharePercent = 0.0,
                )
            }
    }

    private fun pickTopValidGenreStat(stats: List<GenreStat>): String? =
        stats.firstNotNullOfOrNull { normalizeTagLabel(it.name) }

    private fun parseAndFilterTags(raw: String, artistName: String, trackTitle: String): List<String> =
        raw.split(',')
            .mapNotNull { normalizeTagLabel(it, artistName, trackTitle) }
            .distinct()
            .take(2)

    private fun primaryArtistKey(artist: String): String =
        ArtistHelper.primaryArtist(artist).ifBlank { artist }.trim().lowercase(Locale.ROOT)

    companion object {
        private val noiseTags = setOf(
            "seen live", "favorites", "favourite", "favorite", "my favorite", "my favorites",
            "loved", "awesome", "love", "music", "tracks", "under 2000 listeners", "all",
            "playlists", "playlist", "listening", "listening now", "to listen", "wantlist",
            "owned", "wishlist", "spotify", "youtube", "youtube music", "scrobble", "scrobbler",
            "good", "best", "cool", "sad", "happy", "vibes", "podcast", "audiobook",
            "female vocalists", "male vocalists", "american", "british", "canadian",
            "australian", "german", "french", "english",
        )
        private val yearOrDecadeRegex = Regex("""^(?:19|20)?\d{2}s?$""")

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
            "lo fi" to "Lo-Fi",
            "alt rock" to "Alternative Rock",
            "alternative rock" to "Alternative Rock",
            "indie rock" to "Indie Rock",
            "indie pop" to "Indie Pop",
            "post punk" to "Post-Punk",
            "post-punk" to "Post-Punk",
            "drum and bass" to "Drum & Bass",
            "dnb" to "Drum & Bass",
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

        fun normalizeTagLabel(
            raw: String,
            artistName: String = "",
            trackTitle: String = "",
        ): String? {
            val cleaned = raw.trim().lowercase(Locale.ROOT)
            if (cleaned.isBlank() || cleaned in noiseTags || yearOrDecadeRegex.matches(cleaned)) return null
            if (artistName.isNotBlank()) {
                val fullArtist = artistName.trim().lowercase(Locale.ROOT)
                val primaryArtist = ArtistHelper.primaryArtist(artistName).trim().lowercase(Locale.ROOT)
                if (cleaned == fullArtist || (primaryArtist.isNotBlank() && cleaned == primaryArtist)) return null
            }
            if (trackTitle.isNotBlank() && cleaned == trackTitle.trim().lowercase(Locale.ROOT)) return null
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
                val tags = rawTags.mapNotNull { normalizeTagLabel(it, track.artist, track.title) }.distinct().take(2)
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
