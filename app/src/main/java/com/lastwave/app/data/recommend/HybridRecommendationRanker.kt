package com.lastwave.app.data.recommend

import com.lastwave.app.data.generate.normalizeTrackText
import com.lastwave.app.data.local.db.RecommendationExclusionEntity
import com.lastwave.app.data.local.db.SongPlayStatsEntity
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.util.ArtistHelper
import java.util.Locale
import kotlin.math.ln

enum class HybridCandidateSource(val baseWeight: Double) {
    SPOTIFY(1.0),
    YOUTUBE_MUSIC(0.92),
    LASTFM(0.85),
}

data class HybridCandidate(
    val track: YouTubeMusicTrack,
    val source: HybridCandidateSource,
    val sourceRank: Int,
    val sourceMatchScore: Double? = null,
)

data class LocalBehavioralSignal(
    val trackKey: String,
    val normalizedKey: String,
    val primaryArtistKey: String,
    val playCount: Int = 0,
    val completionCount: Int = 0,
    val replayCount: Int = 0,
    val skipCount: Int = 0,
    val earlySkipCount: Int = 0,
    val lastEarlySkippedAtMillis: Long = 0L,
)

object HybridRecommendationRanker {

    private const val RECENT_EARLY_SKIP_WINDOW_MS = 14L * 24L * 60L * 60L * 1000L
    private const val CONSENSUS_BONUS_PER_EXTRA_SOURCE = 0.42
    private const val RECENT_EARLY_SKIP_PENALTY = 0.85
    private const val OLD_EARLY_SKIP_PENALTY = 0.28
    private const val MAX_ARTIST_COMPLETION_BOOST = 0.45
    private const val MAX_TRACK_REPLAY_BOOST = 0.25
    private val PARENTHETICAL_SUFFIX_REGEX = Regex("""\s*[\(\[].*?[\)\]]\s*""")

    fun normalizePrimaryArtist(artist: String): String =
        ArtistHelper.primaryArtist(artist)
            .normalizeTrackText()
            .trim()
            .lowercase(Locale.ROOT)

    fun normalizeTrackKey(title: String, artist: String): String {
        val strippedTitle = title.replace(PARENTHETICAL_SUFFIX_REGEX, " ").trim().ifBlank { title }
        val cleanTitle = strippedTitle.normalizeTrackText().trim().lowercase(Locale.ROOT)
        val cleanArtist = normalizePrimaryArtist(artist)
        return "$cleanTitle|$cleanArtist"
    }

    fun rawTrackKey(title: String, artist: String): String =
        "${title.trim()}|${artist.trim()}".lowercase(Locale.ROOT)

    fun exclusionKeysFrom(entities: List<RecommendationExclusionEntity>): Set<String> = buildSet {
        for (entity in entities) {
            val key = entity.trackKey.trim().lowercase(Locale.ROOT)
            if (key.isNotBlank()) add(key)
            if (entity.trackName.isNotBlank() || entity.artistName.isNotBlank()) {
                add(normalizeTrackKey(entity.trackName, entity.artistName))
                add(rawTrackKey(entity.trackName, entity.artistName))
            } else if ('|' in key) {
                val parts = key.split('|', limit = 2)
                add(normalizeTrackKey(parts[0], parts.getOrElse(1) { "" }))
            }
        }
    }

    fun signalsFromStats(stats: List<SongPlayStatsEntity>): List<LocalBehavioralSignal> =
        stats.map { entity ->
            LocalBehavioralSignal(
                trackKey = entity.trackKey.trim().lowercase(Locale.ROOT),
                normalizedKey = normalizeTrackKey(entity.title, entity.artist),
                primaryArtistKey = normalizePrimaryArtist(entity.artist),
                playCount = entity.playCount,
                completionCount = entity.completionCount,
                replayCount = entity.replayCount,
                skipCount = entity.skipCount,
                earlySkipCount = entity.earlySkipCount,
                lastEarlySkippedAtMillis = entity.lastEarlySkippedAtMillis,
            )
        }

    fun rank(
        candidates: List<HybridCandidate>,
        excludedKeys: Set<String> = emptySet(),
        localSignals: List<LocalBehavioralSignal> = emptyList(),
        limit: Int = 20,
        nowMillis: Long = System.currentTimeMillis(),
        maxConsecutivePerArtist: Int = 2,
    ): List<YouTubeMusicTrack> {
        if (candidates.isEmpty() || limit <= 0) return emptyList()

        val normalizedExclusions = excludedKeys.mapTo(HashSet(excludedKeys.size)) {
            it.trim().lowercase(Locale.ROOT)
        }

        val signalByNormalizedKey = HashMap<String, LocalBehavioralSignal>()
        val signalByRawKey = HashMap<String, LocalBehavioralSignal>()
        val artistCompletions = HashMap<String, Int>()
        val artistReplays = HashMap<String, Int>()
        val artistSkips = HashMap<String, Int>()

        for (signal in localSignals) {
            if (signal.normalizedKey.isNotBlank()) {
                signalByNormalizedKey[signal.normalizedKey] = signal
            }
            if (signal.trackKey.isNotBlank()) {
                signalByRawKey[signal.trackKey] = signal
            }
            if (signal.primaryArtistKey.isNotBlank()) {
                val effectiveCompletions = maxOf(signal.completionCount, signal.playCount)
                artistCompletions[signal.primaryArtistKey] =
                    (artistCompletions[signal.primaryArtistKey] ?: 0) + effectiveCompletions
                artistReplays[signal.primaryArtistKey] =
                    (artistReplays[signal.primaryArtistKey] ?: 0) + signal.replayCount
                artistSkips[signal.primaryArtistKey] =
                    (artistSkips[signal.primaryArtistKey] ?: 0) + signal.earlySkipCount + signal.skipCount
            }
        }

        data class MergedCandidate(
            val normalizedKey: String,
            val primaryArtistKey: String,
            var bestTrack: YouTubeMusicTrack,
            val sources: MutableSet<HybridCandidateSource> = linkedSetOf(),
            var baseScoreSum: Double = 0.0,
            var bestSingleSourceScore: Double = 0.0,
            var firstSeenOrder: Int = 0,
        )

        val mergedByKey = LinkedHashMap<String, MergedCandidate>()
        val videoIdToKey = HashMap<String, String>()

        candidates.forEachIndexed { index, candidate ->
            val track = candidate.track
            if (track.videoId.isBlank() || track.title.isBlank()) return@forEachIndexed

            val normKey = normalizeTrackKey(track.title, track.artist)
            val rawKey = rawTrackKey(track.title, track.artist)
            if (normKey in normalizedExclusions || rawKey in normalizedExclusions) {
                return@forEachIndexed
            }

            val existingKey = when {
                normKey in mergedByKey -> normKey
                track.videoId in videoIdToKey -> videoIdToKey.getValue(track.videoId)
                else -> normKey
            }

            val rankDecay = 1.0 / (1.0 + candidate.sourceRank.coerceAtLeast(0) * 0.12)
            val matchBoost = candidate.sourceMatchScore?.coerceIn(0.0, 1.0)?.times(0.18) ?: 0.0
            val sourceScore = (candidate.source.baseWeight * rankDecay) + matchBoost

            val existing = mergedByKey[existingKey]
            if (existing == null) {
                val primaryArtist = normalizePrimaryArtist(track.artist)
                mergedByKey[existingKey] = MergedCandidate(
                    normalizedKey = existingKey,
                    primaryArtistKey = primaryArtist,
                    bestTrack = track,
                    sources = linkedSetOf(candidate.source),
                    baseScoreSum = sourceScore,
                    bestSingleSourceScore = sourceScore,
                    firstSeenOrder = index,
                )
                videoIdToKey[track.videoId] = existingKey
            } else {
                if (existing.sources.add(candidate.source)) {
                    existing.baseScoreSum += sourceScore * 0.65
                }
                if (sourceScore > existing.bestSingleSourceScore) {
                    existing.bestSingleSourceScore = sourceScore
                }
                if (metadataRichness(track) > metadataRichness(existing.bestTrack)) {
                    existing.bestTrack = track
                }
                videoIdToKey[track.videoId] = existingKey
            }
        }

        data class ScoredCandidate(
            val track: YouTubeMusicTrack,
            val primaryArtistKey: String,
            val score: Double,
            val firstSeenOrder: Int,
        )

        val scored = mergedByKey.values.map { merged ->
            val consensusBonus = (merged.sources.size - 1).coerceAtLeast(0) * CONSENSUS_BONUS_PER_EXTRA_SOURCE
            val rawKey = rawTrackKey(merged.bestTrack.title, merged.bestTrack.artist)
            val trackSignal = signalByNormalizedKey[merged.normalizedKey] ?: signalByRawKey[rawKey]

            var behavioralDelta = 0.0

            // Downrank recently early-skipped tracks strongly; older early skips get a lighter penalty.
            if (trackSignal != null && trackSignal.earlySkipCount > 0) {
                val ageMs = (nowMillis - trackSignal.lastEarlySkippedAtMillis).coerceAtLeast(0L)
                val isRecent = trackSignal.lastEarlySkippedAtMillis > 0L && ageMs <= RECENT_EARLY_SKIP_WINDOW_MS
                val perSkipPenalty = if (isRecent) RECENT_EARLY_SKIP_PENALTY else OLD_EARLY_SKIP_PENALTY
                behavioralDelta -= perSkipPenalty * (1.0 + ln(trackSignal.earlySkipCount.toDouble()))
            }

            // Reward replayed tracks modestly.
            if (trackSignal != null && trackSignal.replayCount > 0) {
                behavioralDelta += (0.12 * trackSignal.replayCount).coerceAtMost(MAX_TRACK_REPLAY_BOOST)
            }

            // Boost artists with strong completion / replay history.
            val completions = artistCompletions[merged.primaryArtistKey] ?: 0
            val replays = artistReplays[merged.primaryArtistKey] ?: 0
            val skips = artistSkips[merged.primaryArtistKey] ?: 0
            val positiveSignals = completions + (replays * 2)
            if (positiveSignals > 0) {
                val completionRatio = positiveSignals.toDouble() / (positiveSignals + skips).toDouble()
                val volumeFactor = (ln(positiveSignals.toDouble() + 1.0) / ln(10.0)).coerceIn(0.0, 1.0)
                behavioralDelta += (completionRatio * volumeFactor * MAX_ARTIST_COMPLETION_BOOST)
                    .coerceAtMost(MAX_ARTIST_COMPLETION_BOOST)
            }

            ScoredCandidate(
                track = merged.bestTrack,
                primaryArtistKey = merged.primaryArtistKey,
                score = merged.baseScoreSum + consensusBonus + behavioralDelta,
                firstSeenOrder = merged.firstSeenOrder,
            )
        }.sortedWith(
            compareByDescending<ScoredCandidate> { it.score }
                .thenBy { it.firstSeenOrder },
        )

        return enforceArtistSpacing(
            scored = scored.map { it.track to it.primaryArtistKey },
            limit = limit,
            maxConsecutivePerArtist = maxConsecutivePerArtist.coerceAtLeast(1),
        )
    }

    private fun enforceArtistSpacing(
        scored: List<Pair<YouTubeMusicTrack, String>>,
        limit: Int,
        maxConsecutivePerArtist: Int,
    ): List<YouTubeMusicTrack> {
        val remaining = ArrayDeque(scored)
        val result = ArrayList<YouTubeMusicTrack>(minOf(limit, scored.size))
        var lastArtist: String? = null
        var consecutiveCount = 0

        while (result.size < limit && remaining.isNotEmpty()) {
            val pickIndex = remaining.indexOfFirst { (_, artistKey) ->
                artistKey.isBlank() || artistKey != lastArtist || consecutiveCount < maxConsecutivePerArtist
            }
            if (pickIndex < 0) {
                // Only tracks from the same artist remain; stop to preserve the artist spacing cap.
                break
            }
            val (track, artistKey) = remaining.removeAt(pickIndex)
            result.add(track)
            if (artistKey.isNotBlank() && artistKey == lastArtist) {
                consecutiveCount++
            } else {
                lastArtist = artistKey.takeIf { it.isNotBlank() }
                consecutiveCount = if (lastArtist != null) 1 else 0
            }
        }
        return result
    }

    private fun metadataRichness(track: YouTubeMusicTrack): Int {
        var score = 0
        if (!track.artworkUrl.isNullOrBlank()) score += 2
        if (!track.album.isNullOrBlank()) score += 1
        if (track.durationSeconds != null && track.durationSeconds > 0) score += 1
        return score
    }
}
