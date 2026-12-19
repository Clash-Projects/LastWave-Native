package com.lastwave.app.data.wrapped

import android.content.Context
import android.util.Log
import com.lastwave.app.data.lyrics.LrclibLyricsApi
import com.lastwave.app.data.model.AlbumPageData
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.music.YouTubeMusicEntity
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.data.network.ITunesSearchClient
import com.lastwave.app.data.scrobbler.ExtraScrobblerPreferences
import com.lastwave.app.data.scrobbler.ExtraService
import com.lastwave.app.data.scrobbler.ListenBrainzClient
import com.lastwave.app.data.scrobbler.ScrobblerAccount
import com.lastwave.app.util.ArtistHelper
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private const val TAG = "WrappedReleaseYear"
private const val CACHE_FILE_NAME = "wrapped_release_year_cache_v1.json"
private const val CACHE_SCHEMA_VERSION = 1

@Serializable
private data class CachedReleaseYearEntry(
    val cacheKey: String,
    val canonicalTrackKey: String,
    val versionQualifier: String = "",
    val recordingMbid: String? = null,
    val metadata: WrappedTrackReleaseMetadata,
    val ytMusicAttempted: Boolean = false,
)

@Serializable
private data class CachedYtAlbumEntry(
    val albumKey: String,
    val browseId: String = "",
    val albumTitle: String,
    val artist: String,
    val releaseYear: Int? = null,
    val releaseType: String? = null,
    val isCompilationOrReissue: Boolean = false,
    val trackTitles: List<String> = emptyList(),
    val resolvedAtMillis: Long = 0L,
)

@Serializable
private data class ReleaseYearDiskCache(
    val schemaVersion: Int = CACHE_SCHEMA_VERSION,
    val entries: Map<String, CachedReleaseYearEntry> = emptyMap(),
    val albums: Map<String, CachedYtAlbumEntry> = emptyMap(),
    val revision: Long = 0L,
)

data class WrappedReleaseResolutionSummary(
    val metadataByTrackKey: Map<String, WrappedTrackReleaseMetadata>,
    val cacheHits: Int,
    val remoteResolutions: Int,
    val enrichmentDurationMs: Long,
    val ytMusicResolutions: Int = 0,
    val musicBrainzResolutions: Int = 0,
    val iTunesResolutions: Int = 0,
    val uniqueAlbumsQueried: Int = 0,
    val albumMetadataReuseCount: Int = 0,
    val cacheRevision: Long = 0L,
)

private data class YtWorkingCandidate(
    val track: MusicAgeTrackInput,
    val album: String,
    val albumBrowseId: String?,
)

/**
 * Resolves original recording release years for canonical Wrapped tracks using cached metadata,
 * album-grouped YouTube Music resolution, MusicBrainz verification, and iTunes fallback.
 */
@Singleton
class WrappedReleaseYearResolver @Inject constructor(
    @ApplicationContext private val context: Context,
    private val listenBrainzClient: ListenBrainzClient,
    private val extraPrefs: ExtraScrobblerPreferences,
    private val iTunesSearchClient: ITunesSearchClient,
    private val innerTube: InnerTubeMusicApi,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val cacheMutex = Mutex()
    private var memoryState: MutableCacheState? = null

    /** Dispatcher for CPU-heavy matching; tests swap in a TestDispatcher to keep virtual time. */
    internal var workDispatcher: CoroutineDispatcher = Dispatchers.Default

    private class MutableCacheState(
        val entries: MutableMap<String, CachedReleaseYearEntry> = mutableMapOf(),
        val albums: MutableMap<String, CachedYtAlbumEntry> = mutableMapOf(),
        var revision: Long = 0L,
    )

    suspend fun currentCacheRevision(): Long = cacheMutex.withLock {
        loadCacheStateLocked().revision
    }

    /**
     * Main-safe: per-track matching (Unicode normalization, regex replace, album grouping) is CPU-heavy
     * over a large history, so it always runs on [workDispatcher] (Dispatchers.Default), whatever the
     * caller's thread.
     * Running it on the main thread caused a Background ANR in normalizeMatchToken.
     */
    suspend fun resolveAll(
        wrappedYear: Int,
        tracks: List<MusicAgeTrackInput>,
        enrichmentBudgetMs: Long = WrappedMusicAgeConfig.ENRICHMENT_BUDGET_MS,
        nowMs: Long = System.currentTimeMillis(),
    ): WrappedReleaseResolutionSummary = withContext(workDispatcher) {
        resolveAllOffMain(wrappedYear, tracks, enrichmentBudgetMs, nowMs)
    }

    private suspend fun resolveAllOffMain(
        wrappedYear: Int,
        tracks: List<MusicAgeTrackInput>,
        enrichmentBudgetMs: Long,
        nowMs: Long,
    ): WrappedReleaseResolutionSummary {
        if (tracks.isEmpty()) {
            return WrappedReleaseResolutionSummary(
                metadataByTrackKey = emptyMap(),
                cacheHits = 0,
                remoteResolutions = 0,
                enrichmentDurationMs = 0L,
                cacheRevision = currentCacheRevision(),
            )
        }

        val startNs = System.nanoTime()
        val diskState = loadCacheSnapshot()
        val resolved = ConcurrentHashMap<String, WrappedTrackReleaseMetadata>(tracks.size)
        val cacheHits = AtomicInteger(0)
        val remoteCount = AtomicInteger(0)
        val ytResolutions = AtomicInteger(0)
        val mbResolutions = AtomicInteger(0)
        val iTunesResolutions = AtomicInteger(0)
        val uniqueAlbumsQueried = AtomicInteger(0)
        val albumReuseCount = AtomicInteger(0)
        val trackUpdates = ConcurrentHashMap<String, CachedReleaseYearEntry>()
        val albumUpdates = ConcurrentHashMap<String, CachedYtAlbumEntry>()
        val ytFallbackByKey = ConcurrentHashMap<String, WrappedTrackReleaseMetadata>()

        // Step 1: Persistent track cache, in-memory YT Music track cache, and persisted YT album cache.
        val pendingTracks = ArrayList<YtWorkingCandidate>()
        for (track in tracks) {
            val preResolved = track.metadata?.takeIf {
                validateReleaseYear(it.releaseYear, wrappedYear, track.earliestListenedYear) != null
            }
            if (preResolved != null) {
                resolved[track.canonicalTrackKey] = preResolved
                continue
            }

            val cached = lookupValidCachedEntry(diskState.entries, track, wrappedYear, nowMs)
            if (cached != null) {
                resolved[track.canonicalTrackKey] = cached.metadata.copy(
                    canonicalTrackKey = track.canonicalTrackKey,
                    source = ReleaseYearSource.CACHE,
                )
                if (cached.metadata.confidence != ReleaseYearConfidence.UNRESOLVED) {
                    cacheHits.incrementAndGet()
                }
                continue
            }

            val working = enrichFromInMemoryYtCache(track)
            val cachedAlbum = lookupCachedAlbum(diskState.albums, working, wrappedYear, nowMs)
            if (cachedAlbum != null) {
                val mapped = mapCachedAlbumToTrack(working, cachedAlbum, wrappedYear, nowMs)
                if (mapped != null) {
                    if (cachedAlbum.isCompilationOrReissue) {
                        ytFallbackByKey[track.canonicalTrackKey] = mapped
                    } else {
                        resolved[track.canonicalTrackKey] = mapped.copy(source = ReleaseYearSource.CACHE)
                        cacheHits.incrementAndGet()
                        albumReuseCount.incrementAndGet()
                        continue
                    }
                }
            }
            pendingTracks += working
        }

        val weights = WrappedMusicAgeCalculator.computeTrackInfluenceWeights(tracks)
        val weightByKey = HashMap<String, Double>(tracks.size)
        var resolvedPreCapWeight = 0.0
        var resolvedPlayCount = 0
        var resolvedUniqueCount = 0
        for (i in tracks.indices) {
            val key = tracks[i].canonicalTrackKey
            weightByKey[key] = weights[i]
            if (resolved[key]?.isEligibleForMusicAge == true) {
                resolvedPreCapWeight += weights[i]
                resolvedPlayCount += tracks[i].playCount
                resolvedUniqueCount++
            }
        }

        val alreadyWellCovered = resolvedUniqueCount >= WrappedMusicAgeConfig.MIN_RESOLVED_UNIQUE_TRACKS &&
            resolvedPlayCount >= WrappedMusicAgeConfig.MIN_RESOLVED_QUALIFYING_PLAYS &&
            resolvedPreCapWeight >= WrappedMusicAgeConfig.HIGH_CONF_MIN_COVERAGE

        if (pendingTracks.isNotEmpty() && !alreadyWellCovered && enrichmentBudgetMs > 0L) {
            val deadlineNs = startNs + enrichmentBudgetMs * 1_000_000L
            // Prioritize Top 25 tracks (ranked by play count) before long-tail tracks so fallback tiers succeed quickly.
            val top25Keys = tracks.sortedWith(
                compareByDescending<MusicAgeTrackInput> { it.playCount }
                    .thenByDescending { it.totalDurationMs }
                    .thenBy { it.canonicalTrackKey },
            ).take(WrappedMusicAgeConfig.FALLBACK_TOP_25_LIMIT)
                .mapTo(HashSet()) { it.canonicalTrackKey }
            val prioritized = pendingTracks.sortedWith(
                compareByDescending<YtWorkingCandidate> { it.track.canonicalTrackKey in top25Keys }
                    .thenByDescending { it.track.playCount }
                    .thenByDescending { weightByKey[it.track.canonicalTrackKey] ?: 0.0 },
            )
            // Focus Stage 1 YT discovery on Top 25 + next 35 influential tracks instead of burning budget on 200+ tail songs.
            val ytScopeCandidates = prioritized.take(60)

            // Stage 1: Fast concurrent YouTube Music track/album pass (kept independent of MB mutex so YT never starves).
            val ytBudgetMs = (enrichmentBudgetMs / 2L).coerceAtLeast(1L)
            val stageOneCandidates = ytScopeCandidates.map { it.track.canonicalTrackKey to it }.toMap(LinkedHashMap())
            withTimeoutOrNull(ytBudgetMs) {
                resolveYouTubeMusicBatch(
                    candidates = ytScopeCandidates,
                    diskAlbums = diskState.albums,
                    wrappedYear = wrappedYear,
                    nowMs = nowMs,
                    resolved = resolved,
                    ytFallbackByKey = ytFallbackByKey,
                    trackUpdates = trackUpdates,
                    albumUpdates = albumUpdates,
                    remoteCount = remoteCount,
                    ytResolutions = ytResolutions,
                    uniqueAlbumsQueried = uniqueAlbumsQueried,
                    albumReuseCount = albumReuseCount,
                )
            }

            // Stage 2: Split remaining budget between MusicBrainz verification and a reserved fast iTunes pass
            // so a slow MusicBrainz rate-limiter cannot starve iTunes on Top 25 unresolved tracks.
            val stageTwoTargets = prioritized.filter { item ->
                val current = resolved[item.track.canonicalTrackKey]
                current == null || current.confidence == ReleaseYearConfidence.LOW || current.confidence == ReleaseYearConfidence.UNRESOLVED
            }
            val upgradeTargets = prioritized.filter { item ->
                val current = resolved[item.track.canonicalTrackKey]
                current != null &&
                    current.confidence == ReleaseYearConfidence.MEDIUM &&
                    WrappedIdentityResolver.normalizeMbid(item.track.recordingMbid) != null
            }

            val remainingMs = ((deadlineNs - System.nanoTime()) / 1_000_000L).coerceAtLeast(0L)
            val transientErrorKeys = ConcurrentHashMap.newKeySet<String>()
            val completedMbKeys = ConcurrentHashMap.newKeySet<String>()
            if ((stageTwoTargets.isNotEmpty() || upgradeTargets.isNotEmpty()) && remainingMs > 0L) {
                val brainzAccount = runCatching { extraPrefs.current(ExtraService.LISTENBRAINZ) }.getOrDefault(ScrobblerAccount())
                val sem = Semaphore(4)
                val itunesReserveMs = if (stageTwoTargets.isNotEmpty()) {
                    if (remainingMs >= 2_500L) 1_500L else (remainingMs / 3L).coerceAtLeast(1L)
                } else 0L
                val mbBudgetMs = (remainingMs - itunesReserveMs).coerceAtLeast(1L)

                withTimeoutOrNull(mbBudgetMs) {
                    coroutineScope {
                        stageTwoTargets.map { candidate ->
                            async {
                                sem.withPermit {
                                    val track = candidate.track
                                    val key = track.canonicalTrackKey
                                    val (meta, hadTransientError) = resolveMusicBrainzOnly(
                                        track = track,
                                        wrappedYear = wrappedYear,
                                        brainzAccount = brainzAccount,
                                        nowMs = nowMs,
                                    )
                                    if (hadTransientError) transientErrorKeys.add(key)
                                    completedMbKeys.add(key)
                                    if (meta != null && meta.confidence != ReleaseYearConfidence.UNRESOLVED) {
                                        resolved[key] = meta
                                        remoteCount.incrementAndGet()
                                        mbResolutions.incrementAndGet()
                                        trackUpdates[buildCacheKey(track)] = toCacheEntry(track, meta, ytMusicAttempted = true)
                                    }
                                }
                            }
                        }.awaitAll()

                        if (upgradeTargets.isNotEmpty() && deadlineNs - System.nanoTime() > 300_000_000L) {
                            upgradeTargets.map { candidate ->
                                async {
                                    sem.withPermit {
                                        val mbid = WrappedIdentityResolver.normalizeMbid(candidate.track.recordingMbid) ?: return@withPermit
                                        val mb = runCatching { listenBrainzClient.lookupMusicBrainzRecordingRelease(mbid) }
                                            .onFailure { if (it is CancellationException) throw it }
                                            .getOrNull()
                                        val upgraded = mapMusicBrainzRelease(
                                            release = mb,
                                            source = ReleaseYearSource.MUSICBRAINZ_MBID,
                                            track = candidate.track,
                                            wrappedYear = wrappedYear,
                                            fallbackMbid = mbid,
                                            nowMs = nowMs,
                                        )
                                        if (upgraded != null && upgraded.confidence == ReleaseYearConfidence.HIGH) {
                                            resolved[candidate.track.canonicalTrackKey] = upgraded
                                            mbResolutions.incrementAndGet()
                                            trackUpdates[buildCacheKey(candidate.track)] = toCacheEntry(candidate.track, upgraded, ytMusicAttempted = true)
                                        }
                                    }
                                }
                            }.awaitAll()
                        }
                    }
                }

                // Stage 2B: Fast concurrent iTunes fallback on Top 25 targets (then tail) still missing credible years.
                val itunesTargets = stageTwoTargets.filter { item ->
                    val current = resolved[item.track.canonicalTrackKey]
                    current == null || current.confidence == ReleaseYearConfidence.LOW || current.confidence == ReleaseYearConfidence.UNRESOLVED
                }
                val itunesRemainingMs = ((deadlineNs - System.nanoTime()) / 1_000_000L).coerceAtLeast(0L)
                val completedItunesKeys = ConcurrentHashMap.newKeySet<String>()
                if (itunesTargets.isNotEmpty() && itunesRemainingMs > 0L) {
                    withTimeoutOrNull(itunesRemainingMs) {
                        coroutineScope {
                            itunesTargets.map { candidate ->
                                async {
                                    sem.withPermit {
                                        val track = candidate.track
                                        val key = track.canonicalTrackKey
                                        val meta = resolveItunesOnly(track, wrappedYear, nowMs)
                                        completedItunesKeys.add(key)
                                        if (meta != null && meta.confidence != ReleaseYearConfidence.UNRESOLVED) {
                                            // Keep existing YT fallback if iTunes also only gave LOW album fallback unless missing.
                                            val existingFallback = ytFallbackByKey[key]
                                            val chosen = if (meta.confidence == ReleaseYearConfidence.MEDIUM || existingFallback == null) meta else null
                                            if (chosen != null) {
                                                resolved[key] = chosen
                                                remoteCount.incrementAndGet()
                                                iTunesResolutions.incrementAndGet()
                                                trackUpdates[buildCacheKey(track)] = toCacheEntry(track, chosen, ytMusicAttempted = true)
                                            }
                                        }
                                    }
                                }
                            }.awaitAll()
                        }
                    }
                }

                // Persist definitive UNRESOLVED or YT compilation LOW fallback only when lookup completed without timeout/network failure.
                for (candidate in stageTwoTargets) {
                    val track = candidate.track
                    val key = track.canonicalTrackKey
                    if (resolved.containsKey(key)) continue
                    val ytFallback = ytFallbackByKey[key]
                    val hadError = transientErrorKeys.contains(key) ||
                        !completedMbKeys.contains(key) ||
                        !completedItunesKeys.contains(key)
                    if (ytFallback != null) {
                        resolved[key] = ytFallback
                        remoteCount.incrementAndGet()
                        ytResolutions.incrementAndGet()
                        if (!hadError) {
                            trackUpdates[buildCacheKey(track)] = toCacheEntry(track, ytFallback, ytMusicAttempted = true)
                        }
                    } else if (!hadError) {
                        val unresolvedMeta = WrappedTrackReleaseMetadata(
                            canonicalTrackKey = key,
                            releaseYear = null,
                            source = ReleaseYearSource.NONE,
                            provenance = ReleaseYearProvenance.UNRESOLVED,
                            confidence = ReleaseYearConfidence.UNRESOLVED,
                            resolvedAtMillis = nowMs,
                            recordingMbid = track.recordingMbid,
                            videoId = track.videoId,
                        )
                        resolved[key] = unresolvedMeta
                        trackUpdates[buildCacheKey(track)] = toCacheEntry(track, unresolvedMeta, ytMusicAttempted = true)
                    }
                }
            }

            // Preserve YT Music compilation/reissue LOW fallback for any Stage 1 candidate left unresolved.
            for (key in stageOneCandidates.keys) {
                if (!resolved.containsKey(key)) {
                    ytFallbackByKey[key]?.let { resolved[key] = it }
                }
            }
        }

        val finalRevision = if (trackUpdates.isNotEmpty() || albumUpdates.isNotEmpty()) {
            persistEntries(trackUpdates, albumUpdates)
        } else {
            diskState.revision
        }

        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)
        return WrappedReleaseResolutionSummary(
            metadataByTrackKey = resolved,
            cacheHits = cacheHits.get(),
            remoteResolutions = remoteCount.get(),
            enrichmentDurationMs = elapsedMs,
            ytMusicResolutions = ytResolutions.get(),
            musicBrainzResolutions = mbResolutions.get(),
            iTunesResolutions = iTunesResolutions.get(),
            uniqueAlbumsQueried = uniqueAlbumsQueried.get(),
            albumMetadataReuseCount = albumReuseCount.get(),
            cacheRevision = finalRevision,
        )
    }

    private fun enrichFromInMemoryYtCache(track: MusicAgeTrackInput): YtWorkingCandidate {
        val vid = track.videoId?.trim().orEmpty()
        val cachedTrack = if (vid.isNotBlank()) innerTube.peekCachedTrackByVideoId(vid) else null
        val usableCached = cachedTrack?.takeIf {
            it.title.isNotBlank() && isTrackIdentityCompatible(track.title, track.artist, it.title, it.artist)
        }
        val album = track.album.ifBlank { usableCached?.album.orEmpty() }.trim()
        val browseId = track.albumBrowseId?.takeIf { it.startsWith("MPRE") }
            ?: usableCached?.albumBrowseId?.takeIf { it.startsWith("MPRE") }
        return YtWorkingCandidate(track = track, album = album, albumBrowseId = browseId)
    }

    private suspend fun resolveYouTubeMusicBatch(
        candidates: List<YtWorkingCandidate>,
        diskAlbums: Map<String, CachedYtAlbumEntry>,
        wrappedYear: Int,
        nowMs: Long,
        resolved: ConcurrentHashMap<String, WrappedTrackReleaseMetadata>,
        ytFallbackByKey: ConcurrentHashMap<String, WrappedTrackReleaseMetadata>,
        trackUpdates: ConcurrentHashMap<String, CachedReleaseYearEntry>,
        albumUpdates: ConcurrentHashMap<String, CachedYtAlbumEntry>,
        remoteCount: AtomicInteger,
        ytResolutions: AtomicInteger,
        uniqueAlbumsQueried: AtomicInteger,
        albumReuseCount: AtomicInteger,
    ) = coroutineScope {
        val sem = Semaphore(4)

        // Each song runs its own pipeline (identify album, fetch it once, map the year), so a slow
        // lookup for one song never holds back the others. Results land in the shared maps as they
        // finish and survive the caller's time limit.
        val batchScope = this
        val inFlightAlbums = ConcurrentHashMap<String, Deferred<CachedYtAlbumEntry?>>()
        candidates.map { candidate ->
            async {
                val item = if (candidate.albumBrowseId != null && candidate.album.isNotBlank()) {
                    candidate
                } else {
                    sem.withPermit { discoverYtAlbumCandidate(candidate) }
                }
                val groupKey = buildAlbumLookupKey(item.albumBrowseId, item.album, item.track.artist) ?: return@async
                val diskHit = diskAlbums[groupKey]?.takeIf { isAlbumCacheEntryValid(it, wrappedYear, nowMs) }
                var startedFetch = false
                val albumEntry = diskHit ?: inFlightAlbums.computeIfAbsent(groupKey) {
                    startedFetch = true
                    batchScope.async {
                        sem.withPermit { fetchAndCacheYtAlbum(groupKey, item, wrappedYear, nowMs, uniqueAlbumsQueried) }
                    }
                }.await()
                if (albumEntry == null) return@async
                if (diskHit == null) {
                    albumUpdates[groupKey] = albumEntry
                    if (albumEntry.browseId.startsWith("MPRE")) albumUpdates["id:${albumEntry.browseId}"] = albumEntry
                }
                val mapped = mapCachedAlbumToTrack(item, albumEntry, wrappedYear, nowMs) ?: return@async
                val key = item.track.canonicalTrackKey
                if (albumEntry.isCompilationOrReissue) {
                    ytFallbackByKey[key] = mapped
                } else if (resolved.putIfAbsent(key, mapped) == null) {
                    remoteCount.incrementAndGet()
                    ytResolutions.incrementAndGet()
                    trackUpdates[buildCacheKey(item.track)] = toCacheEntry(item.track, mapped, ytMusicAttempted = true)
                    // Album metadata reused: from disk, or fetched by another song on the same album.
                    if (diskHit != null || !startedFetch) albumReuseCount.incrementAndGet()
                }
            }
        }.awaitAll()
    }

    private suspend fun discoverYtAlbumCandidate(candidate: YtWorkingCandidate): YtWorkingCandidate {
        val track = candidate.track
        var album = candidate.album
        var browseId = candidate.albumBrowseId
        val vid = track.videoId?.trim().orEmpty()

        // Prefer /next watch metadata when videoId is available and lacks album/browseId.
        if (vid.isNotBlank() && (browseId == null || album.isBlank())) {
            val watchTrack = runCatching { innerTube.fetchWatchTrackMetadata(vid) }
                .onFailure { if (it is CancellationException) throw it }
                .getOrNull()
            if (watchTrack != null && watchTrack.title.isNotBlank() &&
                isTrackIdentityCompatible(track.title, track.artist, watchTrack.title, watchTrack.artist)
            ) {
                if (album.isBlank() && !watchTrack.album.isNullOrBlank()) {
                    album = watchTrack.album.trim()
                }
                if (browseId == null && watchTrack.albumBrowseId?.startsWith("MPRE") == true) {
                    browseId = watchTrack.albumBrowseId
                }
            }
        }

        // Strict YT Music song search fallback for imported scrobbles or tracks still missing album identity.
        if (browseId == null) {
            val primaryArtist = ArtistHelper.primaryArtist(track.artist).ifBlank { track.artist }.trim()
            val query = "${track.title} $primaryArtist".trim()
            val songs = runCatching { innerTube.searchSongs(query, limit = 6) }
                .onFailure { if (it is CancellationException) throw it }
                .getOrDefault(emptyList())
            val best = pickStrictYtSongMatch(track, songs)
            if (best != null) {
                if (album.isBlank() && !best.album.isNullOrBlank()) {
                    album = best.album.trim()
                }
                if (best.albumBrowseId?.startsWith("MPRE") == true) {
                    browseId = best.albumBrowseId
                }
            }
        }

        return YtWorkingCandidate(track = track, album = album, albumBrowseId = browseId)
    }

    private suspend fun fetchAndCacheYtAlbum(
        groupKey: String,
        representative: YtWorkingCandidate,
        wrappedYear: Int,
        nowMs: Long,
        uniqueAlbumsQueried: AtomicInteger,
    ): CachedYtAlbumEntry? {
        val primaryArtist = ArtistHelper.primaryArtist(representative.track.artist)
            .ifBlank { representative.track.artist }.trim()
        var targetBrowseId = representative.albumBrowseId?.takeIf { it.startsWith("MPRE") }
        var expectedAlbumTitle = representative.album

        if (targetBrowseId == null) {
            if (expectedAlbumTitle.isBlank()) return null
            val albums = runCatching {
                innerTube.searchAlbums("$expectedAlbumTitle $primaryArtist", limit = 5)
            }.onFailure { if (it is CancellationException) throw it }.getOrDefault(emptyList())
            val matchedEntity = pickStrictYtAlbumEntity(expectedAlbumTitle, primaryArtist, albums) ?: return null
            targetBrowseId = matchedEntity.browseId
            if (expectedAlbumTitle.isBlank()) expectedAlbumTitle = matchedEntity.name
        }

        val page = runCatching {
            innerTube.fetchAlbumPage(
                browseId = targetBrowseId,
                albumTitleFallback = expectedAlbumTitle,
                artistFallback = primaryArtist,
            )
        }.onFailure { if (it is CancellationException) throw it }.getOrNull() ?: return null

        uniqueAlbumsQueried.incrementAndGet()
        val year = parseValidatedReleaseYear(page.releaseYear, wrappedYear) ?: return null
        val isCompOrReissue = isCompilationOrReissueAlbum(page, expectedAlbumTitle)
        return CachedYtAlbumEntry(
            albumKey = groupKey,
            browseId = page.browseId.ifBlank { targetBrowseId },
            albumTitle = page.title,
            artist = page.artist,
            releaseYear = year,
            releaseType = page.releaseType,
            isCompilationOrReissue = isCompOrReissue,
            trackTitles = page.tracks.map { it.title },
            resolvedAtMillis = nowMs,
        )
    }

    private fun mapCachedAlbumToTrack(
        candidate: YtWorkingCandidate,
        albumEntry: CachedYtAlbumEntry,
        wrappedYear: Int,
        nowMs: Long,
    ): WrappedTrackReleaseMetadata? {
        val track = candidate.track
        val validYear = validateReleaseYear(albumEntry.releaseYear, wrappedYear, track.earliestListenedYear) ?: return null

        val artistMatchesAlbum = artistsOverlap(track.artist, albumEntry.artist) ||
            (albumEntry.isCompilationOrReissue && track.album.isNotBlank() && titlesSoftMatch(track.album, albumEntry.albumTitle))
        if (!artistMatchesAlbum) return null

        if (albumEntry.trackTitles.isNotEmpty()) {
            val foundInTracklist = albumEntry.trackTitles.any { albumTrackTitle ->
                titlesSoftMatch(track.title, albumTrackTitle) && LrclibLyricsApi.sameVersion(track.title, albumTrackTitle)
            }
            if (!foundInTracklist) return null
        }

        val isSingle = !albumEntry.isCompilationOrReissue && (
            albumEntry.releaseType.equals("Single", ignoreCase = true) ||
                (albumEntry.trackTitles.size == 1 && titlesSoftMatch(albumEntry.albumTitle, track.title))
            )
        val browseId = albumEntry.browseId.ifBlank { candidate.albumBrowseId }.orEmpty().ifBlank { null }

        return if (albumEntry.isCompilationOrReissue) {
            WrappedTrackReleaseMetadata(
                canonicalTrackKey = track.canonicalTrackKey,
                releaseYear = validYear,
                source = ReleaseYearSource.YTMUSIC_ALBUM,
                provenance = ReleaseYearProvenance.ALBUM_FALLBACK,
                confidence = ReleaseYearConfidence.LOW,
                resolvedAtMillis = nowMs,
                recordingMbid = track.recordingMbid,
                albumBrowseId = browseId,
                videoId = track.videoId,
            )
        } else {
            WrappedTrackReleaseMetadata(
                canonicalTrackKey = track.canonicalTrackKey,
                releaseYear = validYear,
                source = if (isSingle) ReleaseYearSource.YTMUSIC_SINGLE else ReleaseYearSource.YTMUSIC_ALBUM,
                provenance = if (isSingle) ReleaseYearProvenance.TRACK_METADATA else ReleaseYearProvenance.RELEASE_GROUP_ORIGINAL,
                confidence = ReleaseYearConfidence.MEDIUM,
                resolvedAtMillis = nowMs,
                recordingMbid = track.recordingMbid,
                albumBrowseId = browseId,
                videoId = track.videoId,
            )
        }
    }

    private fun lookupCachedAlbum(
        albums: Map<String, CachedYtAlbumEntry>,
        candidate: YtWorkingCandidate,
        wrappedYear: Int,
        nowMs: Long,
    ): CachedYtAlbumEntry? {
        val byBrowse = candidate.albumBrowseId?.let { albums["id:$it"] }
        val byTitleArtist = if (candidate.album.isNotBlank()) {
            buildAlbumLookupKey(null, candidate.album, candidate.track.artist)?.let { albums[it] }
        } else null
        return (byBrowse ?: byTitleArtist)?.takeIf { isAlbumCacheEntryValid(it, wrappedYear, nowMs) }
    }

    private fun isAlbumCacheEntryValid(
        entry: CachedYtAlbumEntry,
        wrappedYear: Int,
        nowMs: Long,
    ): Boolean {
        val ageMs = nowMs - entry.resolvedAtMillis
        if (ageMs < 0L || ageMs >= WrappedMusicAgeConfig.MEDIUM_CONF_CACHE_TTL_MS) return false
        return validateReleaseYear(entry.releaseYear, wrappedYear) != null
    }

    private fun pickStrictYtSongMatch(
        track: MusicAgeTrackInput,
        candidates: List<YouTubeMusicTrack>,
    ): YouTubeMusicTrack? {
        val compatible = candidates.filter { cand ->
            cand.videoId.isNotBlank() &&
                cand.title.isNotBlank() &&
                isTrackIdentityCompatible(track.title, track.artist, cand.title, cand.artist) &&
                cand.albumBrowseId?.startsWith("MPRE") == true
        }
        if (compatible.isEmpty()) return null
        if (track.album.isNotBlank()) {
            compatible.firstOrNull { cand ->
                !cand.album.isNullOrBlank() && titlesSoftMatch(track.album, cand.album)
            }?.let { return it }
        }
        return compatible.firstOrNull { !it.album.isNullOrBlank() } ?: compatible.first()
    }

    private fun pickStrictYtAlbumEntity(
        albumTitle: String,
        primaryArtist: String,
        candidates: List<YouTubeMusicEntity>,
    ): YouTubeMusicEntity? = candidates.firstOrNull { entity ->
        entity.browseId.isNotBlank() &&
            titlesSoftMatch(albumTitle, entity.name) &&
            artistsOverlap(primaryArtist, entity.artist.orEmpty())
    }

    private fun isTrackIdentityCompatible(
        expectedTitle: String,
        expectedArtist: String,
        actualTitle: String,
        actualArtist: String,
    ): Boolean {
        if (!titlesSoftMatch(expectedTitle, actualTitle)) return false
        if (!LrclibLyricsApi.sameVersion(expectedTitle, actualTitle)) return false
        return artistsOverlap(expectedArtist, actualArtist)
    }

    private fun isCompilationOrReissueAlbum(
        page: AlbumPageData,
        expectedAlbumTitle: String,
    ): Boolean {
        if (page.releaseType.equals("Compilation", ignoreCase = true)) return true
        if (page.artist.equals("Various Artists", ignoreCase = true)) return true
        if (compilationOrReissueRegex.containsMatchIn(page.title)) return true
        if (expectedAlbumTitle.isNotBlank() && compilationOrReissueRegex.containsMatchIn(expectedAlbumTitle)) return true
        return false
    }

    private fun titlesSoftMatch(a: String, b: String): Boolean {
        val normA = normalizeMatchToken(WrappedIdentityResolver.resolve(a, "").displayTitle)
        val normB = normalizeMatchToken(WrappedIdentityResolver.resolve(b, "").displayTitle)
        return normA.isNotBlank() && normA == normB
    }

    private fun artistsOverlap(artistA: String, artistB: String): Boolean {
        val tokensA = ArtistHelper.splitArtists(artistA)
            .map(::normalizeMatchToken)
            .filter { it.isNotBlank() && it != "unknown artist" }
        val tokensB = ArtistHelper.splitArtists(artistB)
            .map(::normalizeMatchToken)
            .filter { it.isNotBlank() && it != "unknown artist" }
        if (tokensA.isEmpty() || tokensB.isEmpty()) return false
        return tokensA.any { a -> tokensB.any { b -> a == b } }
    }

    private fun buildAlbumLookupKey(
        albumBrowseId: String?,
        albumTitle: String,
        artist: String,
    ): String? {
        if (!albumBrowseId.isNullOrBlank() && albumBrowseId.startsWith("MPRE")) {
            return "id:$albumBrowseId"
        }
        val normAlbum = normalizeMatchToken(albumTitle)
        val normArtist = normalizeMatchToken(ArtistHelper.primaryArtist(artist).ifBlank { artist })
        if (normAlbum.isBlank() || normArtist.isBlank()) return null
        return "ta:$normAlbum|$normArtist"
    }

    private fun normalizeMatchToken(raw: String): String =
        WrappedIdentityResolver.normalizeUnicode(raw)
            .lowercase(Locale.ROOT)
            .replace(nonAlphanumericRun, " ")
            .trim()

    private fun recordProviderMetric(
        source: ReleaseYearSource,
        mbResolutions: AtomicInteger,
        iTunesResolutions: AtomicInteger,
    ) {
        when (source) {
            ReleaseYearSource.MUSICBRAINZ_MBID, ReleaseYearSource.MUSICBRAINZ_SEARCH -> mbResolutions.incrementAndGet()
            ReleaseYearSource.ITUNES -> iTunesResolutions.incrementAndGet()
            else -> Unit
        }
    }

    internal suspend fun resolveSingleRemote(
        track: MusicAgeTrackInput,
        wrappedYear: Int,
        brainzAccount: ScrobblerAccount,
        nowMs: Long,
    ): Pair<WrappedTrackReleaseMetadata?, Boolean> {
        val (mbMeta, hadTransientError) = resolveMusicBrainzOnly(track, wrappedYear, brainzAccount, nowMs)
        if (mbMeta != null) return mbMeta to false
        val iTunesMeta = resolveItunesOnly(track, wrappedYear, nowMs)
        if (iTunesMeta != null) return iTunesMeta to false
        return null to hadTransientError
    }

    private suspend fun resolveMusicBrainzOnly(
        track: MusicAgeTrackInput,
        wrappedYear: Int,
        brainzAccount: ScrobblerAccount,
        nowMs: Long,
    ): Pair<WrappedTrackReleaseMetadata?, Boolean> {
        var hadTransientError = false
        val primaryArtist = ArtistHelper.primaryArtist(track.artist).ifBlank { track.artist }.trim()
        val normalizedMbid = WrappedIdentityResolver.normalizeMbid(track.recordingMbid)

        // Priority 1: Known recording MBID -> MusicBrainz recording earliest release date
        if (normalizedMbid != null) {
            val mb = runCatching { listenBrainzClient.lookupMusicBrainzRecordingRelease(normalizedMbid) }
                .onFailure { if (it is CancellationException) throw it }
                .getOrNull()
            if (mb?.hadNetworkFailure == true) hadTransientError = true
            val mapped = mapMusicBrainzRelease(
                release = mb,
                source = ReleaseYearSource.MUSICBRAINZ_MBID,
                track = track,
                wrappedYear = wrappedYear,
                fallbackMbid = normalizedMbid,
                nowMs = nowMs,
            )
            if (mapped != null) return mapped to false
        }

        // Priority 2: ListenBrainz recording MBID lookup -> MusicBrainz recording earliest release date
        if (normalizedMbid == null) {
            val lbMbid = runCatching {
                listenBrainzClient.lookupListenBrainzRecordingMbid(track.title, primaryArtist, brainzAccount)
            }.onFailure { if (it is CancellationException) throw it }.getOrNull()
                ?.let(WrappedIdentityResolver::normalizeMbid)

            if (lbMbid != null) {
                val mb = runCatching { listenBrainzClient.lookupMusicBrainzRecordingRelease(lbMbid) }
                    .onFailure { if (it is CancellationException) throw it }
                    .getOrNull()
                if (mb?.hadNetworkFailure == true) hadTransientError = true
                val mapped = mapMusicBrainzRelease(
                    release = mb,
                    source = ReleaseYearSource.MUSICBRAINZ_MBID,
                    track = track,
                    wrappedYear = wrappedYear,
                    fallbackMbid = lbMbid,
                    nowMs = nowMs,
                )
                if (mapped != null) return mapped to false
            }
        }

        // Priority 3: MusicBrainz recording search (score >= 85 + strict version parity)
        val searchMatch = runCatching {
            listenBrainzClient.searchMusicBrainzRecordingRelease(track.title, primaryArtist)
        }.onFailure { if (it is CancellationException) throw it }.getOrNull()
        if (searchMatch?.hadNetworkFailure == true) hadTransientError = true
        val mappedSearch = mapMusicBrainzRelease(
            release = searchMatch,
            source = ReleaseYearSource.MUSICBRAINZ_SEARCH,
            track = track,
            wrappedYear = wrappedYear,
            fallbackMbid = searchMatch?.recordingMbid,
            nowMs = nowMs,
        )
        if (mappedSearch != null) return mappedSearch to false

        return null to hadTransientError
    }

    private suspend fun resolveItunesOnly(
        track: MusicAgeTrackInput,
        wrappedYear: Int,
        nowMs: Long,
    ): WrappedTrackReleaseMetadata? {
        val primaryArtist = ArtistHelper.primaryArtist(track.artist).ifBlank { track.artist }.trim()
        val normalizedMbid = WrappedIdentityResolver.normalizeMbid(track.recordingMbid)
        val expectedDurationSec = if (track.playCount > 0 && track.totalDurationMs > 0L) {
            ((track.totalDurationMs / track.playCount) / 1_000L).toInt().takeIf { it > 0 }
        } else null
        val iTunesSong = runCatching {
            iTunesSearchClient.searchBestMatch(track.title, primaryArtist, durationSeconds = expectedDurationSec)
        }.onFailure { if (it is CancellationException) throw it }.getOrNull() ?: return null

        val year = parseValidatedReleaseYear(iTunesSong.releaseDate, wrappedYear, track.earliestListenedYear) ?: return null
        val isCompilationOrReissue = compilationOrReissueRegex.containsMatchIn(iTunesSong.collectionName.orEmpty())
        val confidence = if (isCompilationOrReissue) ReleaseYearConfidence.LOW else ReleaseYearConfidence.MEDIUM
        val provenance = if (isCompilationOrReissue) ReleaseYearProvenance.ALBUM_FALLBACK else ReleaseYearProvenance.TRACK_METADATA
        return WrappedTrackReleaseMetadata(
            canonicalTrackKey = track.canonicalTrackKey,
            releaseYear = year,
            source = ReleaseYearSource.ITUNES,
            provenance = provenance,
            confidence = confidence,
            resolvedAtMillis = nowMs,
            recordingMbid = normalizedMbid,
        )
    }

    private fun mapMusicBrainzRelease(
        release: ListenBrainzClient.MusicBrainzRecordingRelease?,
        source: ReleaseYearSource,
        track: MusicAgeTrackInput,
        wrappedYear: Int,
        fallbackMbid: String?,
        nowMs: Long,
    ): WrappedTrackReleaseMetadata? {
        if (release == null || release.hadNetworkFailure) return null
        val firstYear = parseValidatedReleaseYear(release.firstReleaseDate, wrappedYear, track.earliestListenedYear)
        if (firstYear != null) {
            return WrappedTrackReleaseMetadata(
                canonicalTrackKey = track.canonicalTrackKey,
                releaseYear = firstYear,
                source = source,
                provenance = ReleaseYearProvenance.RECORDING_ORIGINAL,
                confidence = if (source == ReleaseYearSource.MUSICBRAINZ_MBID) ReleaseYearConfidence.HIGH else ReleaseYearConfidence.MEDIUM,
                resolvedAtMillis = nowMs,
                recordingMbid = release.recordingMbid ?: fallbackMbid,
            )
        }
        val groupYear = parseValidatedReleaseYear(release.earliestNonCompilationDate, wrappedYear, track.earliestListenedYear)
        if (groupYear != null) {
            return WrappedTrackReleaseMetadata(
                canonicalTrackKey = track.canonicalTrackKey,
                releaseYear = groupYear,
                source = source,
                provenance = ReleaseYearProvenance.RELEASE_GROUP_ORIGINAL,
                confidence = ReleaseYearConfidence.MEDIUM,
                resolvedAtMillis = nowMs,
                recordingMbid = release.recordingMbid ?: fallbackMbid,
            )
        }
        return null
    }

    private fun lookupValidCachedEntry(
        entries: Map<String, CachedReleaseYearEntry>,
        track: MusicAgeTrackInput,
        wrappedYear: Int,
        nowMs: Long,
    ): CachedReleaseYearEntry? {
        val key = buildCacheKey(track)
        val entry = entries[key] ?: return null
        val normalizedMbid = WrappedIdentityResolver.normalizeMbid(track.recordingMbid)
        if (normalizedMbid != null && entry.recordingMbid != null && entry.recordingMbid != normalizedMbid) {
            return null
        }
        if (entry.metadata.confidence == ReleaseYearConfidence.UNRESOLVED && !entry.ytMusicAttempted) {
            return null
        }
        val ageMs = nowMs - entry.metadata.resolvedAtMillis
        if (ageMs < 0L) return null
        val ttl = when (entry.metadata.confidence) {
            ReleaseYearConfidence.HIGH -> WrappedMusicAgeConfig.HIGH_CONF_CACHE_TTL_MS
            ReleaseYearConfidence.MEDIUM, ReleaseYearConfidence.LOW -> WrappedMusicAgeConfig.MEDIUM_CONF_CACHE_TTL_MS
            ReleaseYearConfidence.UNRESOLVED -> WrappedMusicAgeConfig.UNRESOLVED_RETRY_TTL_MS
        }
        if (ageMs >= ttl) return null
        if (entry.metadata.confidence != ReleaseYearConfidence.UNRESOLVED &&
            validateReleaseYear(entry.metadata.releaseYear, wrappedYear, track.earliestListenedYear) == null
        ) {
            return null
        }
        return entry
    }

    private fun toCacheEntry(
        track: MusicAgeTrackInput,
        metadata: WrappedTrackReleaseMetadata,
        ytMusicAttempted: Boolean = true,
    ): CachedReleaseYearEntry {
        val qualifier = WrappedIdentityResolver.extractVersionQualifier(track.title)
        val normMbid = WrappedIdentityResolver.normalizeMbid(metadata.recordingMbid ?: track.recordingMbid)
        return CachedReleaseYearEntry(
            cacheKey = buildCacheKey(track),
            canonicalTrackKey = track.canonicalTrackKey,
            versionQualifier = qualifier,
            recordingMbid = normMbid,
            metadata = metadata,
            ytMusicAttempted = ytMusicAttempted,
        )
    }

    private fun buildCacheKey(track: MusicAgeTrackInput): String {
        val qualifier = WrappedIdentityResolver.extractVersionQualifier(track.title).ifBlank { "orig" }
        return "v$CACHE_SCHEMA_VERSION|${track.canonicalTrackKey}|$qualifier"
    }

    private suspend fun loadCacheSnapshot(): MutableCacheState = cacheMutex.withLock {
        val state = loadCacheStateLocked()
        MutableCacheState(
            entries = state.entries.toMutableMap(),
            albums = state.albums.toMutableMap(),
            revision = state.revision,
        )
    }

    private suspend fun loadCacheStateLocked(): MutableCacheState {
        memoryState?.let { return it }
        val loaded = withContext(Dispatchers.IO) {
            val file = File(context.filesDir, CACHE_FILE_NAME)
            if (!file.exists()) return@withContext MutableCacheState()
            runCatching {
                val parsed = json.decodeFromString<ReleaseYearDiskCache>(file.readText())
                if (parsed.schemaVersion == CACHE_SCHEMA_VERSION) {
                    MutableCacheState(
                        entries = parsed.entries.toMutableMap(),
                        albums = parsed.albums.toMutableMap(),
                        revision = parsed.revision,
                    )
                } else {
                    MutableCacheState()
                }
            }.getOrDefault(MutableCacheState())
        }
        memoryState = loaded
        return loaded
    }

    private suspend fun persistEntries(
        trackUpdates: Map<String, CachedReleaseYearEntry>,
        albumUpdates: Map<String, CachedYtAlbumEntry>,
    ): Long = cacheMutex.withLock {
        val state = loadCacheStateLocked()
        state.entries.putAll(trackUpdates)
        state.albums.putAll(albumUpdates)
        val addedUsefulMetadata = trackUpdates.values.any {
            it.metadata.confidence != ReleaseYearConfidence.UNRESOLVED
        } || albumUpdates.values.any {
            it.releaseYear != null && !it.isCompilationOrReissue
        }
        if (addedUsefulMetadata) {
            state.revision += 1L
        }
        val snapshot = ReleaseYearDiskCache(
            schemaVersion = CACHE_SCHEMA_VERSION,
            entries = state.entries.toMap(),
            albums = state.albums.toMap(),
            revision = state.revision,
        )
        withContext(Dispatchers.IO) {
            runCatching {
                File(context.filesDir, CACHE_FILE_NAME).writeText(json.encodeToString(snapshot))
            }.onFailure {
                Log.w(TAG, "Failed writing release-year cache (${it.javaClass.simpleName})")
            }
        }
        state.revision
    }

    companion object {
        const val METADATA_PIPELINE_VERSION = 2
        // Compiled once; building it per call ran for every track and blocked the build for seconds.
        private val nonAlphanumericRun = Regex("""[^\p{L}\p{N}]+""")
        private val structuredYearPrefixRegex = Regex("""^(\d{4})(?:-\d{2}(?:-\d{2})?(?:[T ].*)?)?$""")
        private val compilationOrReissueRegex = Regex(
            """(?i)\b(?:greatest\s+hits|best\s+of|anthology|essentials|collection|complete|chronicles?|reissue|anniversary|remaster(?:ed)?|deluxe|expanded|special\s+edition|soundtrack|ost)\b""",
        )

        fun parseValidatedReleaseYear(
            rawDate: String?,
            wrappedYear: Int,
            earliestListenedYear: Int? = null,
        ): Int? {
            val trimmed = rawDate?.trim().orEmpty()
            if (trimmed.isBlank()) return null
            val match = structuredYearPrefixRegex.matchEntire(trimmed) ?: return null
            val year = match.groupValues[1].toIntOrNull() ?: return null
            return validateReleaseYear(year, wrappedYear, earliestListenedYear)
        }

        fun validateReleaseYear(
            year: Int?,
            wrappedYear: Int,
            earliestListenedYear: Int? = null,
        ): Int? {
            if (year == null) return null
            if (year < WrappedMusicAgeConfig.MIN_VALID_RELEASE_YEAR || year > wrappedYear) return null
            if (earliestListenedYear != null && year > earliestListenedYear) return null
            return year
        }
    }
}
