package com.lastwave.app.data.wrapped

import com.lastwave.app.data.generate.GenerateJson
import com.lastwave.app.data.genre.GenreResolver
import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.local.awaitLoadedSession
import com.lastwave.app.data.network.ITunesSearchClient
import com.lastwave.app.data.network.LastFmApiService
import com.lastwave.app.data.scrobbler.ExtraScrobblerPreferences
import com.lastwave.app.data.scrobbler.ExtraService
import com.lastwave.app.data.scrobbler.ListenBrainzClient
import com.lastwave.app.data.scrobbler.ScrobblerAccount
import com.lastwave.app.util.ArtistHelper
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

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
    private val lastFmApi: LastFmApiService,
    private val sessionPreferences: SessionPreferences,
    private val iTunesSearchClient: ITunesSearchClient,
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun aggregateTopGenre(
        topTracks: List<WrappedRankedTrack>,
        totalQualifyingPlays: Int,
        maxCandidateTracks: Int = 25,
        artistMbidByKey: Map<String, String> = emptyMap(),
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
        val lastFmApiKey = runCatching { sessionPreferences.awaitLoadedSession().apiKey }.getOrDefault("").trim()
        val sem = Semaphore(6)
        // Populate concurrently as tasks finish so a partial timeout keeps already-resolved genres.
        val tagsByTrackKey = ConcurrentHashMap<String, List<String>>(candidates.size)

        withTimeoutOrNull(4_500L) {
            coroutineScope {
                candidates.map { track ->
                    async {
                        sem.withPermit {
                            val primaryArtist = ArtistHelper.primaryArtist(track.artist).ifBlank { track.artist }.trim()
                            val raw = runCatching { genreResolver.resolve(track.title, track.artist) }.getOrDefault("")
                                .ifBlank {
                                    if (!primaryArtist.equals(track.artist, ignoreCase = true) && primaryArtist.isNotBlank()) {
                                        runCatching { genreResolver.resolve(track.title, primaryArtist) }.getOrDefault("")
                                    } else {
                                        ""
                                    }
                                }
                            val parsed = raw.split(',').mapNotNull(::normalizeTagLabel).distinct().take(2)
                            if (parsed.isNotEmpty()) {
                                tagsByTrackKey[track.canonicalTrackKey] = parsed
                            }
                        }
                    }
                }.awaitAll()
            }
        }

        val missing = candidates.filter { !tagsByTrackKey.containsKey(it.canonicalTrackKey) }
        if (missing.isNotEmpty()) {
            val artistTags = ConcurrentHashMap<String, List<String>>()
            val keyMissing = AtomicBoolean(lastFmApiKey.isBlank())

            withTimeoutOrNull(4_000L) {
                coroutineScope {
                    val byArtist = missing.groupBy {
                        ArtistHelper.primaryArtist(it.artist).ifBlank { it.artist }.trim()
                    }

                    // Step 1: Last.fm artist.gettoptags for missing artists when an API key exists
                    if (!keyMissing.get()) {
                        byArtist.keys.filter(String::isNotBlank).take(12).map { artistName ->
                            async {
                                sem.withPermit {
                                    if (keyMissing.get()) return@withPermit
                                    val resolved = fetchLastFmArtistTags(artistName, lastFmApiKey, keyMissing)
                                    if (resolved.isNotEmpty()) {
                                        artistTags[artistName.lowercase(Locale.ROOT)] = resolved
                                    }
                                }
                            }
                        }.awaitAll()
                    }

                    // Step 2: ListenBrainz/MusicBrainz batch artist tags with real MBIDs & track hints
                    val stillMissing = byArtist.entries
                        .filter { (name, _) -> name.isNotBlank() && !artistTags.containsKey(name.lowercase(Locale.ROOT)) }
                    if (stillMissing.isNotEmpty()) {
                        val artistPairs = stillMissing.map { (name, _) ->
                            val ak = WrappedIdentityResolver.normalizeUnicode(name).lowercase(Locale.ROOT)
                            name to artistMbidByKey[ak]
                        }
                        val hints = stillMissing.associate { (name, tracks) ->
                            name.lowercase(Locale.ROOT) to tracks.first().title
                        }
                        val batch = runCatching {
                            listenBrainzClient.artistTagsBatch(artistPairs, brainzAccount, hints)
                        }.getOrDefault(emptyMap())
                        for ((artistName, rawList) in batch) {
                            val clean = rawList.mapNotNull(::normalizeTagLabel).distinct().take(2)
                            if (clean.isNotEmpty()) {
                                artistTags[artistName.lowercase(Locale.ROOT)] = clean
                            }
                        }
                    }

                    // Step 3: iTunes artist-level primaryGenreName fallback for any remaining artists
                    val needItunes = byArtist.entries
                        .filter { (name, _) -> name.isNotBlank() && !artistTags.containsKey(name.lowercase(Locale.ROOT)) }
                        .take(6)
                    if (needItunes.isNotEmpty()) {
                        needItunes.map { (name, tracks) ->
                            async {
                                sem.withPermit {
                                    val sampleTitle = tracks.first().title
                                    val song = runCatching {
                                        iTunesSearchClient.searchBestMatch(sampleTitle, name)
                                            ?: iTunesSearchClient.searchSongs(name, limit = 1).firstOrNull()
                                    }.getOrNull()
                                    val normalized = song?.primaryGenreName
                                        ?.takeIf { !it.equals("Music", ignoreCase = true) }
                                        ?.let(::normalizeTagLabel)
                                    if (normalized != null) {
                                        artistTags[name.lowercase(Locale.ROOT)] = listOf(normalized)
                                    }
                                }
                            }
                        }.awaitAll()
                    }
                }
            }

            for (track in missing) {
                val primary = ArtistHelper.primaryArtist(track.artist).ifBlank { track.artist }.trim()
                val tags = artistTags[primary.lowercase(Locale.ROOT)]
                    ?: artistTags[track.artist.trim().lowercase(Locale.ROOT)]
                if (!tags.isNullOrEmpty()) {
                    tagsByTrackKey[track.canonicalTrackKey] = tags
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

    private suspend fun fetchLastFmArtistTags(
        artistName: String,
        apiKey: String,
        keyMissing: AtomicBoolean,
    ): List<String> = runCatching {
        val resp = lastFmApi.get(
            mapOf(
                "method" to "artist.gettoptags",
                "artist" to artistName,
                "autocorrect" to "1",
                "api_key" to apiKey,
                "format" to "json",
            ),
        )
        val body = resp.body()?.string().orEmpty()
        if (body.isBlank()) return emptyList()
        val parsed = json.parseToJsonElement(body).jsonObject
        val errCode = (parsed["error"] as? JsonPrimitive)?.content?.toIntOrNull()
        if (errCode == 10 || errCode == 26) {
            keyMissing.set(true)
            return emptyList()
        }
        val tagEl = parsed["toptags"]?.jsonObject?.get("tag")
        GenerateJson.asObjectList(tagEl)
            .mapNotNull { (it["name"] as? JsonPrimitive)?.content }
            .mapNotNull(::normalizeTagLabel)
            .distinct()
            .take(2)
    }.getOrDefault(emptyList())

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
