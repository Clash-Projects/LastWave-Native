package com.lastwave.app.data.wrapped

import java.security.MessageDigest
import kotlin.math.abs

/**
 * Reconciles raw listening events across Local, Last.fm, ListenBrainz, and Libre.fm
 * using exact intra-source ID/provenance elimination followed by non-transitive 1-to-1
 * cross-source matching within [crossSourceToleranceMs].
 */
object WrappedEventDeduplicator {
    const val DEFAULT_CROSS_SOURCE_TOLERANCE_MS = 10_000L

    data class DeduplicationResult(
        val canonicalEvents: List<CanonicalWrappedEvent>,
        val duplicatesRemoved: Int,
    )

    private class Cluster(
        val track: ResolvedTrackIdentity,
        val anchorTimestampMs: Long,
        var album: String,
        var title: String,
        var artist: String,
        var primaryArtist: String,
        var recordingMbid: String?,
        var artistMbid: String?,
        var videoId: String?,
        var artworkUrl: String?,
        var measuredDurationMs: Long,
        var trackDurationMs: Long,
        var qualifiedPlay: Boolean,
        val sources: LinkedHashSet<WrappedSourceId>,
        val sourceIds: LinkedHashMap<WrappedSourceId, MutableList<String>>,
    )

    private data class Candidate(
        val raw: RawWrappedEvent,
        val resolved: ResolvedTrackIdentity,
    )

    fun deduplicate(
        rawEvents: List<RawWrappedEvent>,
        toleranceMs: Long = DEFAULT_CROSS_SOURCE_TOLERANCE_MS,
    ): DeduplicationResult {
        if (rawEvents.isEmpty()) return DeduplicationResult(emptyList(), 0)

        // Stage 1: Exact intra-source eventId and same-source-second elimination
        val seenSourceKeys = HashSet<String>(rawEvents.size)
        val seenPerSourceSecond = HashSet<String>(rawEvents.size)
        val uniqueCandidates = ArrayList<Candidate>(rawEvents.size)
        var intraDuplicates = 0

        val prioritySorted = rawEvents.sortedWith(
            compareBy<RawWrappedEvent>(
                { it.listenedAtMillis },
                { sourcePriority(it.source) },
                { it.sourceEventId },
            ),
        )

        for (raw in prioritySorted) {
            if (raw.title.isBlank() || raw.listenedAtMillis <= 0L) {
                intraDuplicates++
                continue
            }
            val exactKey = "${raw.source.name}\u0000${raw.sourceAccount}\u0000${raw.sourceEventId}"
            if (!seenSourceKeys.add(exactKey)) {
                intraDuplicates++
                continue
            }
            val resolved = WrappedIdentityResolver.resolve(raw.title, raw.artist, raw.recordingMbid)
            if (resolved.displayTitle.isBlank()) {
                intraDuplicates++
                continue
            }
            val secKey = "${raw.source.name}\u0000${raw.sourceAccount}\u0000${resolved.metadataTrackKey}\u0000${raw.listenedAtMillis / 1_000L}"
            if (!seenPerSourceSecond.add(secKey)) {
                intraDuplicates++
                continue
            }
            uniqueCandidates += Candidate(raw, resolved)
        }

        // Stage 2: One-to-one nearest-anchor cross-source matching (no transitive chaining)
        val clustersByMeta = HashMap<String, MutableList<Cluster>>(uniqueCandidates.size / 2 + 16)
        val clustersByMbid = HashMap<String, MutableList<Cluster>>(uniqueCandidates.size / 4 + 8)
        val allClusters = ArrayList<Cluster>(uniqueCandidates.size)
        var crossDuplicates = 0

        for (candidate in uniqueCandidates) {
            val raw = candidate.raw
            val resolved = candidate.resolved
            val metaList = clustersByMeta[resolved.metadataTrackKey].orEmpty()
            val mbidList = resolved.recordingMbid?.let { clustersByMbid[it] }.orEmpty()

            var bestCluster: Cluster? = null
            var bestDelta = Long.MAX_VALUE

            fun consider(pool: List<Cluster>) {
                for (cluster in pool) {
                    if (raw.source in cluster.sources) continue
                    val delta = abs(raw.listenedAtMillis - cluster.anchorTimestampMs)
                    if (delta > toleranceMs) continue
                    if (!WrappedIdentityResolver.isCompatibleTrack(cluster.track, resolved)) continue
                    if (delta < bestDelta) {
                        bestDelta = delta
                        bestCluster = cluster
                    }
                }
            }

            consider(metaList)
            if (mbidList.isNotEmpty()) consider(mbidList)

            val matched = bestCluster
            if (matched != null) {
                crossDuplicates++
                mergeIntoCluster(matched, raw, resolved)
                if (matched.recordingMbid != null && resolved.recordingMbid == null) {
                    clustersByMbid.getOrPut(matched.recordingMbid!!) { ArrayList(2) }.let { list ->
                        if (matched !in list) list += matched
                    }
                }
            } else {
                val created = Cluster(
                    track = resolved,
                    anchorTimestampMs = raw.listenedAtMillis,
                    album = raw.album.trim(),
                    title = resolved.displayTitle,
                    artist = resolved.displayArtist,
                    primaryArtist = resolved.primaryArtist,
                    recordingMbid = resolved.recordingMbid,
                    artistMbid = WrappedIdentityResolver.normalizeMbid(raw.artistMbid),
                    videoId = raw.videoId?.takeIf(String::isNotBlank),
                    artworkUrl = raw.artworkUrl?.takeIf(String::isNotBlank),
                    measuredDurationMs = if (raw.source == WrappedSourceId.LOCAL) raw.measuredDurationMs.coerceAtLeast(0L) else 0L,
                    trackDurationMs = maxOf(raw.trackDurationMs.coerceAtLeast(0L), if (raw.source != WrappedSourceId.LOCAL) raw.measuredDurationMs.coerceAtLeast(0L) else 0L),
                    qualifiedPlay = raw.qualifiedPlay,
                    sources = linkedSetOf(raw.source),
                    sourceIds = linkedMapOf(raw.source to mutableListOf(raw.sourceEventId)),
                )
                allClusters += created
                clustersByMeta.getOrPut(resolved.metadataTrackKey) { ArrayList(2) }.add(created)
                resolved.recordingMbid?.let { clustersByMbid.getOrPut(it) { ArrayList(2) }.add(created) }
            }
        }

        val canonical = allClusters.map { cluster ->
            val stableMbid = cluster.recordingMbid
            val canonicalTrackKey = if (stableMbid != null && cluster.track.versionQualifier.isEmpty()) {
                // Keep metadataKey if compatible MBID clusters differ; canonicalKey prefers stable trackKey
                cluster.track.canonicalTrackKey
            } else {
                cluster.track.canonicalTrackKey
            }
            CanonicalWrappedEvent(
                canonicalEventId = sha256("${canonicalTrackKey}\u0000${cluster.anchorTimestampMs}\u0000${cluster.sources.sorted().joinToString(",")}"),
                canonicalTrackKey = canonicalTrackKey,
                metadataTrackKey = cluster.track.metadataTrackKey,
                canonicalArtistKey = cluster.track.canonicalArtistKey,
                title = cluster.title,
                artist = cluster.artist,
                primaryArtist = cluster.primaryArtist,
                album = cluster.album,
                listenedAtMillis = cluster.anchorTimestampMs,
                contributingSources = cluster.sources.toSet(),
                sourceEventIds = cluster.sourceIds.mapValues { it.value.toList() },
                measuredDurationMs = cluster.measuredDurationMs,
                estimatedDurationMs = 0L,
                trackDurationMs = cluster.trackDurationMs,
                durationProvenance = if (cluster.measuredDurationMs > 0L) DurationProvenance.MEASURED_LOCAL else DurationProvenance.UNKNOWN,
                recordingMbid = stableMbid,
                artistMbid = cluster.artistMbid,
                videoId = cluster.videoId,
                artworkUrl = cluster.artworkUrl,
                qualifiedPlay = cluster.qualifiedPlay,
            )
        }.sortedByDescending { it.listenedAtMillis }

        return DeduplicationResult(
            canonicalEvents = canonical,
            duplicatesRemoved = intraDuplicates + crossDuplicates,
        )
    }

    private fun mergeIntoCluster(cluster: Cluster, raw: RawWrappedEvent, resolved: ResolvedTrackIdentity) {
        cluster.sources.add(raw.source)
        cluster.sourceIds.getOrPut(raw.source) { mutableListOf() }.add(raw.sourceEventId)
        if (cluster.album.isBlank() && raw.album.isNotBlank()) cluster.album = raw.album.trim()
        if (cluster.recordingMbid == null && resolved.recordingMbid != null) cluster.recordingMbid = resolved.recordingMbid
        if (cluster.artistMbid == null) cluster.artistMbid = WrappedIdentityResolver.normalizeMbid(raw.artistMbid)
        if (cluster.videoId == null) cluster.videoId = raw.videoId?.takeIf(String::isNotBlank)
        if (cluster.artworkUrl == null) cluster.artworkUrl = raw.artworkUrl?.takeIf(String::isNotBlank)
        if (raw.source == WrappedSourceId.LOCAL && raw.measuredDurationMs > 0L) {
            cluster.measuredDurationMs = maxOf(cluster.measuredDurationMs, raw.measuredDurationMs)
        }
        val candidateTrackDur = maxOf(raw.trackDurationMs.coerceAtLeast(0L), if (raw.source != WrappedSourceId.LOCAL) raw.measuredDurationMs.coerceAtLeast(0L) else 0L)
        if (candidateTrackDur > cluster.trackDurationMs) cluster.trackDurationMs = candidateTrackDur
        cluster.qualifiedPlay = cluster.qualifiedPlay || raw.qualifiedPlay
    }

    private fun sourcePriority(source: WrappedSourceId): Int = when (source) {
        WrappedSourceId.LOCAL -> 0
        WrappedSourceId.LISTENBRAINZ -> 1
        WrappedSourceId.LASTFM -> 2
        WrappedSourceId.LIBREFM -> 3
    }

    private fun sha256(input: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
