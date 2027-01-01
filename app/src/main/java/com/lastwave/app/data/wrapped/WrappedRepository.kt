package com.lastwave.app.data.wrapped

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class WrappedPreparationStage(val message: String) {
    GATHERING("Gathering your listening history."),
    MERGING("Bringing your listening sources together."),
    PREPARING("Preparing your year in music."),
}

private const val TAG = "WrappedRepository"
private const val AUDIT_TAG = "WrappedAudit"
private const val CACHE_FILE_NAME = "wrapped_snapshot_cache_v1.json"
// Wrapped reads only device history, so a build stays good for hours; new plays show on the next rebuild.
private const val TAG_REFRESH = "WrappedRefresh"
private const val REMOTE_CACHE_TTL_MS = 6L * 60L * 60_000L

// Hard ceilings so Wrapped always finishes from local plays, whatever the network does.
private const val REMOTE_SYNC_BUDGET_MS = 10_000L
private const val REMOTE_SYNC_HARD_CAP_MS = 25_000L
private const val ARTWORK_BUDGET_MS = 30_000L
private const val GENRE_BUDGET_MS = 12_000L
private const val MUSIC_AGE_BUDGET_MS = 12_000L
private const val CHARACTER_BUDGET_MS = 6_000L

@Singleton
class WrappedRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sourceAdapters: WrappedSourceAdapters,
    private val genreAggregator: WrappedGenreAggregator,
    private val artworkPreparer: WrappedArtworkPreparer,
    private val releaseYearResolver: WrappedReleaseYearResolver? = null,
    private val characterCatalogRepository: WrappedCharacterCatalogRepository? = null,
    private val characterArtworkResolver: WrappedCharacterArtworkResolver? = null,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val mutex = Mutex()
    private val cacheMutex = Mutex()
    private val cacheGeneration = AtomicLong()

    @Volatile
    private var memorySnapshot: WrappedSnapshot? = null

    suspend fun loadOrBuild(
        year: Int = WrappedListeningPeriod.DEFAULT_WRAPPED_YEAR,
        forceRefresh: Boolean = false,
        onStage: (WrappedPreparationStage) -> Unit = {},
    ): WrappedSnapshot = withContext(Dispatchers.Default) {
        // Built off the main thread: release-year matching over a large history froze the UI (ANR).
        // A saved recap is read outside the lock, so a background rebuild never delays reopening.
        if (!forceRefresh) reuseCached(year)?.let { return@withContext it }
        mutex.withLock {
        val generation = cacheMutex.withLock { cacheGeneration.get() }
        val nowMs = System.currentTimeMillis()
        val zoneId = ZoneId.systemDefault()
        val period = WrappedListeningPeriod.forYear(year = year, zoneId = zoneId, nowMs = nowMs)

        onStage(WrappedPreparationStage.GATHERING)
        // Another caller may have finished a build while this one waited for the lock.
        if (!forceRefresh) reuseCached(year)?.let { return@withLock it }
        val accounts = sourceAdapters.loadConnectedAccounts()
        val accountSig = accounts.signature
        val localLoad = sourceAdapters.loadLocalHistory(period)

        // Scrobblers only feed the device's history; Wrapped itself reads local rows alone. An
        // unreachable or slow service is skipped silently within the budget and never blocks.
        // Adapters return at once for services that are not connected.
        val remoteEvents = coroutineScope {
            // Each service gets its own budget, so one slow service never drops another's listens.
            // Paging stops at the deadline and keeps what it fetched; the hard cap only catches a hung request.
            suspend fun fetch(block: suspend () -> WrappedProviderFetchResult) =
                runCatching {
                    withTimeoutOrNull(REMOTE_SYNC_HARD_CAP_MS) {
                        withContext(FetchDeadline(System.currentTimeMillis() + REMOTE_SYNC_BUDGET_MS)) { block() }
                    }
                }
                    .onFailure { if (it is CancellationException) throw it }
                    .getOrNull()?.events.orEmpty()
            val lb = async {
                fetch {
                    val lbUser = accounts.listenBrainzAccount.user
                    val ownRows = localLoad.dbImportedListenBrainzEvents.filter {
                        it.sourceAccount.substringAfterLast('|').equals(lbUser, ignoreCase = true)
                    }
                    sourceAdapters.fetchListenBrainzHistory(period, accounts.listenBrainzAccount, ownRows)
                }
            }
            val lfm = async { fetch { sourceAdapters.fetchLastFmHistory(period, accounts.lastFmSession) } }
            val lf = async { fetch { sourceAdapters.fetchLibreFmHistory(period, accounts.libreFmAccount) } }
            lb.await() + lfm.await() + lf.await()
        }
        val synced = runCatching { sourceAdapters.saveRemoteToLocal(period, remoteEvents) }
            .onFailure { if (it is CancellationException) throw it }
            .getOrDefault(0)
        val load = if (synced > 0) sourceAdapters.loadLocalHistory(period) else localLoad

        onStage(WrappedPreparationStage.MERGING)
        // History synced from another account of a service that is now connected as someone else
        // stays on the device but never enters this listener's recap.
        fun ownedByListener(ev: RawWrappedEvent): Boolean {
            val user = ev.sourceAccount.substringAfterLast('|')
            fun mine(connected: Boolean, current: String) = !connected || user.isBlank() || user.equals(current, ignoreCase = true)
            return when (ev.source) {
                WrappedSourceId.LASTFM -> mine(accounts.lastFmSession.isAuthenticated, accounts.lastFmSession.username)
                WrappedSourceId.LISTENBRAINZ -> mine(accounts.listenBrainzAccount.connected, accounts.listenBrainzAccount.user)
                WrappedSourceId.LIBREFM -> mine(accounts.libreFmAccount.connected, accounts.libreFmAccount.user)
                else -> true
            }
        }
        // Saved rows have no MusicBrainz IDs; restore those the scrobblers sent so release-year and
        // genre lookups can use them directly. (Covers come only from music services.)
        fun idKey(title: String, artist: String) = "${title.trim().lowercase()}|${artist.trim().lowercase()}"
        val remoteIds = HashMap<String, RawWrappedEvent>()
        for (ev in remoteEvents) {
            if (ev.recordingMbid != null || ev.artistMbid != null) remoteIds.putIfAbsent(idKey(ev.title, ev.artist), ev)
        }
        fun withIds(ev: RawWrappedEvent): RawWrappedEvent {
            if (ev.recordingMbid != null || ev.artistMbid != null) return ev
            val ids = remoteIds[idKey(ev.title, ev.artist)] ?: return ev
            return ev.copy(recordingMbid = ids.recordingMbid, artistMbid = ids.artistMbid)
        }
        val rawEvents = ArrayList<RawWrappedEvent>(load.localEvents.size + load.dbImportedListenBrainzEvents.size).apply {
            load.localEvents.asSequence().filter(::ownedByListener).mapTo(this, ::withIds)
            load.dbImportedListenBrainzEvents.asSequence().filter(::ownedByListener).mapTo(this, ::withIds)
        }

        val rawCounts = WrappedSourceId.entries.associateWith { id -> rawEvents.count { it.source == id } }
        val coverages = rawCounts.filter { (id, n) -> id == WrappedSourceId.LOCAL || n > 0 }.map { (id, n) ->
            WrappedSourceCoverage(
                source = id,
                completeness = if (id == WrappedSourceId.LOCAL && (load.lifetimeSummary?.undatedPlayCount ?: 0L) > 0L) {
                    SourceCompleteness.PARTIAL
                } else SourceCompleteness.COMPLETE,
                rawEventCount = n,
                accountLabel = if (id == WrappedSourceId.LOCAL) "On this device" else id.displayName,
            )
        }

        val dedupResult = withContext(Dispatchers.Default) {
            val deduped = WrappedEventDeduplicator.deduplicate(rawEvents)
            val durResolved = WrappedDurationResolver.resolveAll(
                events = deduped.canonicalEvents,
                knownTrackDurationsMs = load.knownTrackDurationsMs,
            )
            // Enrich any track lacking artwork using cached local artwork/videoId lookup
            val enrichedEvents = durResolved.events.map { ev ->
                val localArt = load.artworkByTrackKey[ev.metadataTrackKey]
                val localVid = load.videoIdByTrackKey[ev.metadataTrackKey]
                if ((ev.artworkUrl.isNullOrBlank() && !localArt.isNullOrBlank()) || (ev.videoId == null && localVid != null)) {
                    ev.copy(
                        artworkUrl = ev.artworkUrl ?: localArt,
                        videoId = ev.videoId ?: localVid,
                    )
                } else {
                    ev
                }
            }
            deduped.copy(canonicalEvents = enrichedEvents) to durResolved
        }

        val (dedup, _) = dedupResult
        val prelimSnapshot = withContext(Dispatchers.Default) {
            WrappedListeningAggregator.aggregate(
                period = period,
                rawCountsBySource = rawCounts,
                duplicatesRemoved = dedup.duplicatesRemoved,
                resolvedEvents = dedup.canonicalEvents,
                sourceCoverage = coverages,
                genreResult = WrappedGenreResult(null, 0, 0, 0.0),
                accountSignature = accountSig,
                localDataRevision = load.revisionToken,
            ).copy(localLifetimeSummary = load.lifetimeSummary)
        }

        val localContribCount = dedup.canonicalEvents.count { WrappedSourceId.LOCAL in it.contributingSources }
        val scrobblerContribCount = dedup.canonicalEvents.count { ev ->
            ev.contributingSources.any { it != WrappedSourceId.LOCAL }
        }
        onStage(WrappedPreparationStage.PREPARING)
        val musicAgeInputs = WrappedListeningAggregator.toMusicAgeInputs(prelimSnapshot.topTracks)
        val (genreResult, visualSnapshot, musicAgePair) = coroutineScope {
            val genreDef = async {
                runCatching {
                    withTimeoutOrNull(GENRE_BUDGET_MS) {
                        genreAggregator.aggregateTopGenre(
                        topTracks = prelimSnapshot.topTracks,
                        totalQualifyingPlays = prelimSnapshot.totalQualifyingPlays,
                        topArtists = prelimSnapshot.topArtists,
                        localContributionCount = localContribCount,
                        scrobblerContributionCount = scrobblerContribCount,
                        )
                    } ?: error("GenreTimeout")
                }.getOrElse {
                    if (it is CancellationException) throw it
                    WrappedGenreResult(
                        topGenre = null,
                        genresResolvedTrackCount = 0,
                        totalTrackCount = prelimSnapshot.uniqueTracks,
                        weightedEventCoverage = 0.0,
                        localContributionCount = localContribCount,
                        scrobblerContributionCount = scrobblerContribCount,
                        unavailableReason = "GenreAggregationException(${it.javaClass.simpleName})",
                    )
                }
            }
            // Every cover the slides show is resolved through the app's shared artwork cache and
            // downloaded before the story opens, so no slide waits on a cover.
            val artDef = async {
                runCatching { withTimeoutOrNull(ARTWORK_BUDGET_MS) { artworkPreparer.enrichSnapshotVisuals(prelimSnapshot) } ?: prelimSnapshot }
                    .getOrElse {
                        if (it is CancellationException) throw it
                        prelimSnapshot
                    }
            }
            val ageDef = async {
                withTimeoutOrNull(MUSIC_AGE_BUDGET_MS) {
                    computeMusicAgeAndAudit(wrappedYear = year, inputs = musicAgeInputs)
                } ?: computeMusicAgeAndAudit(wrappedYear = year, inputs = emptyList())
            }
            Triple(genreDef.await(), artDef.await(), ageDef.await())
        }

        val baseSnapshot = visualSnapshot.copy(
            genre = genreResult,
            audit = visualSnapshot.audit.copy(
                topGenre = genreResult.topGenre,
                genreEventCoverage = genreResult.weightedEventCoverage,
                localGenreContributions = genreResult.localContributionCount,
                scrobblerGenreContributions = genreResult.scrobblerContributionCount,
                genreMethod = genreResult.method,
                genreScope = genreResult.scope,
                genreSourcesUsed = genreResult.sourcesUsed,
                genreResolvedArtists = genreResult.resolvedArtistCount,
                genreStatisticsAvailable = genreResult.statisticsGenresAvailable,
                genreUnavailableReason = genreResult.unavailableReason,
            ),
            musicAgeResult = musicAgePair.first,
            musicAgeAudit = musicAgePair.second,
        )

        val finalSnapshot = withTimeoutOrNull(CHARACTER_BUDGET_MS) { resolveCinematicIdentityAndCaption(baseSnapshot) }
            ?: baseSnapshot

        cacheMutex.withLock {
            if (cacheGeneration.get() == generation) {
                memorySnapshot = finalSnapshot
                writeCachedSnapshot(finalSnapshot)
            }
        }
        logAudit(finalSnapshot.audit, finalSnapshot.musicAgeAudit, finalSnapshot.characterAudit, finalSnapshot.editorialResult, fromCache = false)
        finalSnapshot
        }
    }

    private suspend fun resolveCinematicIdentityAndCaption(snapshot: WrappedSnapshot): WrappedSnapshot {
        val identityStartNs = System.nanoTime()
        val bundle = runCatching { characterCatalogRepository?.loadBundle() }
            .onFailure { if (it is CancellationException) throw it }
            .getOrNull()

        val matchEval = if (bundle != null) {
            WrappedCharacterMatcher.match(snapshot, bundle.characters)
        } else {
            CharacterMatchEvaluation(
                result = WrappedCharacterMatchResult(
                    character = null,
                    matchingMethod = CharacterMatchingMethod.UNAVAILABLE,
                    confidence = CharacterMatchConfidence.UNAVAILABLE,
                ),
                audit = WrappedCharacterAudit(
                    matchingMethod = CharacterMatchingMethod.UNAVAILABLE,
                    artworkFallbackReason = "CatalogUnavailable",
                ),
            )
        }

        val editorialCatalog = bundle?.editorial ?: WrappedEditorialCatalogDocument()
        val editorial = WrappedEditorialEngine.selectCaption(snapshot, matchEval.result, editorialCatalog)

        val seedKey = "${snapshot.period.year}|${snapshot.totalQualifyingPlays}|${matchEval.result.character?.id.orEmpty()}"
        val artResult = runCatching {
            characterArtworkResolver?.resolveAndWarm(
                character = matchEval.result.character,
                tmdbImageBaseUrl = bundle?.characters?.tmdbImageBaseUrl ?: "https://image.tmdb.org/t/p/",
                seedKey = seedKey,
            )
        }.onFailure { if (it is CancellationException) throw it }.getOrNull()
            ?: WrappedCharacterArtworkResult(fallbackReason = "ArtworkResolverUnavailable")

        val totalIdentityMs = ((System.nanoTime() - identityStartNs) / 1_000_000L).coerceAtLeast(0L)
        val updatedMatch = matchEval.result.copy(artwork = artResult)
        val updatedAudit = matchEval.audit.copy(
            captionEligibilityCount = editorial.eligibleCount,
            selectedCaptionId = editorial.captionId,
            artworkSource = artResult.sourceKind,
            artworkCacheHit = artResult.cacheHit,
            artworkFallbackReason = artResult.fallbackReason,
            additionalPreparationMs = totalIdentityMs,
        )
        return snapshot.copy(
            characterMatch = updatedMatch,
            editorialResult = editorial,
            characterAudit = updatedAudit,
        )
    }

    private suspend fun computeMusicAgeAndAudit(
        wrappedYear: Int,
        inputs: List<MusicAgeTrackInput>,
    ): Pair<WrappedMusicAgeResult, MusicAgeAuditReport> {
        if (inputs.isEmpty()) {
            val emptyResult = WrappedMusicAgeResult.InsufficientListeningHistory(
                wrappedYear = wrappedYear,
                eligibleUniqueTracks = 0,
                eligibleQualifyingPlays = 0,
                minRequiredUniqueTracks = WrappedMusicAgeConfig.MIN_RESOLVED_UNIQUE_TRACKS,
                minRequiredQualifyingPlays = WrappedMusicAgeConfig.MIN_RESOLVED_QUALIFYING_PLAYS,
            )
            return emptyResult to MusicAgeAuditReport(
                eligibleUniqueTracks = 0,
                resolvedTrackCount = 0,
                unresolvedTrackCount = 0,
                selectedTier = MusicAgeResultTier.UNAVAILABLE,
                fullEligibilityRejectedReason = "EmptyTrackList",
                unavailableReason = "InsufficientListeningHistory(tracks=0, plays=0)",
            )
        }

        val resolution = runCatching {
            releaseYearResolver?.resolveAll(wrappedYear = wrappedYear, tracks = inputs)
        }.onFailure {
            if (it is CancellationException) throw it
        }.getOrNull() ?: WrappedReleaseResolutionSummary(emptyMap(), 0, 0, 0L)

        val enrichedInputs = inputs.map { track ->
            val meta = resolution.metadataByTrackKey[track.canonicalTrackKey] ?: track.metadata
            track.copy(metadata = meta)
        }
        val calc = WrappedMusicAgeCalculator.calculateWithFallbacks(wrappedYear, enrichedInputs)
        val sourceDistribution = LinkedHashMap<String, Int>()
        for (track in enrichedInputs) {
            val meta = track.metadata
            if (meta != null && meta.isEligibleForMusicAge) {
                sourceDistribution[meta.source.name] = (sourceDistribution[meta.source.name] ?: 0) + 1
            }
        }
        val audit = when (val res = calc.result) {
            is WrappedMusicAgeResult.Available -> MusicAgeAuditReport(
                eligibleUniqueTracks = calc.eligibleUniqueTracks,
                resolvedTrackCount = calc.resolvedTrackCount,
                unresolvedTrackCount = calc.unresolvedTrackCount,
                sourceDistribution = sourceDistribution,
                cacheHits = resolution.cacheHits,
                remoteResolutions = resolution.remoteResolutions,
                weightedCoverage = res.weightedCoverage,
                postCapCoverage = res.postCapCoverage,
                uniqueTrackCoverage = res.uniqueTrackCoverage,
                qualifyingPlayCoverage = res.qualifyingPlayCoverage,
                listeningDurationCoverage = res.listeningDurationCoverage,
                highConfidenceCoverage = res.highConfidenceCoverage,
                dominantEraStart = res.dominantEraStart,
                dominantEraEnd = res.dominantEraEnd,
                dominantEraConcentration = res.dominantEraConcentration,
                representativeReleaseYear = res.representativeReleaseYear,
                calculationMethod = res.calculationMethod,
                rawMusicAge = res.rawMusicAge,
                displayedMusicAge = res.displayedMusicAge,
                confidence = res.confidence,
                enrichmentDurationMs = resolution.enrichmentDurationMs,
                algorithmVersion = res.algorithmVersion,
                unavailableReason = null,
                ytMusicResolutions = resolution.ytMusicResolutions,
                musicBrainzResolutions = resolution.musicBrainzResolutions,
                iTunesResolutions = resolution.iTunesResolutions,
                uniqueAlbumsQueried = resolution.uniqueAlbumsQueried,
                albumMetadataReuseCount = resolution.albumMetadataReuseCount,
                releaseYearCacheRevision = resolution.cacheRevision,
                metadataPipelineVersion = WrappedReleaseYearResolver.METADATA_PIPELINE_VERSION,
                selectedTier = res.resultTier,
                fullEligibilityRejectedReason = calc.fullEligibilityRejectedReason,
                topTracksResolvedCount = calc.topTracksResolvedCount,
            )
            is WrappedMusicAgeResult.InsufficientListeningHistory -> MusicAgeAuditReport(
                eligibleUniqueTracks = calc.eligibleUniqueTracks,
                resolvedTrackCount = calc.resolvedTrackCount,
                unresolvedTrackCount = calc.unresolvedTrackCount,
                sourceDistribution = sourceDistribution,
                cacheHits = resolution.cacheHits,
                remoteResolutions = resolution.remoteResolutions,
                enrichmentDurationMs = resolution.enrichmentDurationMs,
                unavailableReason = "InsufficientListeningHistory(tracks=${res.eligibleUniqueTracks}/${res.minRequiredUniqueTracks}, plays=${res.eligibleQualifyingPlays}/${res.minRequiredQualifyingPlays})",
                ytMusicResolutions = resolution.ytMusicResolutions,
                musicBrainzResolutions = resolution.musicBrainzResolutions,
                iTunesResolutions = resolution.iTunesResolutions,
                uniqueAlbumsQueried = resolution.uniqueAlbumsQueried,
                albumMetadataReuseCount = resolution.albumMetadataReuseCount,
                releaseYearCacheRevision = resolution.cacheRevision,
                metadataPipelineVersion = WrappedReleaseYearResolver.METADATA_PIPELINE_VERSION,
                selectedTier = MusicAgeResultTier.UNAVAILABLE,
                fullEligibilityRejectedReason = calc.fullEligibilityRejectedReason,
                topTracksResolvedCount = calc.topTracksResolvedCount,
            )
            is WrappedMusicAgeResult.InsufficientReleaseYearMetadata -> MusicAgeAuditReport(
                eligibleUniqueTracks = calc.eligibleUniqueTracks,
                resolvedTrackCount = calc.resolvedTrackCount,
                unresolvedTrackCount = calc.unresolvedTrackCount,
                sourceDistribution = sourceDistribution,
                cacheHits = resolution.cacheHits,
                remoteResolutions = resolution.remoteResolutions,
                weightedCoverage = res.weightedCoverage,
                postCapCoverage = res.postCapCoverage,
                uniqueTrackCoverage = res.uniqueTrackCoverage,
                qualifyingPlayCoverage = res.qualifyingPlayCoverage,
                listeningDurationCoverage = res.listeningDurationCoverage,
                highConfidenceCoverage = res.highConfidenceCoverage,
                enrichmentDurationMs = resolution.enrichmentDurationMs,
                unavailableReason = "InsufficientReleaseYearMetadata(tracks=${res.resolvedUniqueTracks}/${res.minRequiredUniqueTracks}, plays=${res.resolvedQualifyingPlays}/${res.minRequiredQualifyingPlays}, cov=${"%.2f".format(res.weightedCoverage)}/${res.minRequiredWeightedCoverage})",
                ytMusicResolutions = resolution.ytMusicResolutions,
                musicBrainzResolutions = resolution.musicBrainzResolutions,
                iTunesResolutions = resolution.iTunesResolutions,
                uniqueAlbumsQueried = resolution.uniqueAlbumsQueried,
                albumMetadataReuseCount = resolution.albumMetadataReuseCount,
                releaseYearCacheRevision = resolution.cacheRevision,
                metadataPipelineVersion = WrappedReleaseYearResolver.METADATA_PIPELINE_VERSION,
                selectedTier = MusicAgeResultTier.UNAVAILABLE,
                fullEligibilityRejectedReason = calc.fullEligibilityRejectedReason,
                topTracksResolvedCount = calc.topTracksResolvedCount,
            )
        }
        return calc.result to audit
    }

    suspend fun clearCache() {
        // Invalidate a running build without waiting for its network enrichment to finish.
        cacheMutex.withLock {
            cacheGeneration.incrementAndGet()
            memorySnapshot = null
            withContext(Dispatchers.IO) {
                runCatching { File(context.filesDir, CACHE_FILE_NAME).delete() }
            }
        }
    }

    /**
     * A built Wrapped opens at once, before any history is read. An old one is still shown and
     * rebuilt quietly in the background, so the next open has the new plays.
     */
    private suspend fun reuseCached(year: Int): WrappedSnapshot? {
        // Do not adopt the new generation while its old disk file is still being deleted.
        val generation = cacheMutex.withLock { cacheGeneration.get() }
        val nowMs = System.currentTimeMillis()
        val accounts = sourceAdapters.loadConnectedAccounts()
        val cached = memorySnapshot ?: readCachedSnapshot() ?: return null
        if (!isReusable(cached, year, ZoneId.systemDefault(), accounts.signature, nowMs)) return null
        val published = cacheMutex.withLock {
            if (cacheGeneration.get() != generation) false else {
                memorySnapshot = cached
                true
            }
        }
        if (!published) return null
        logAudit(cached.audit, cached.musicAgeAudit, cached.characterAudit, cached.editorialResult, fromCache = true)
        if (nowMs - cached.period.generatedAtMs >= REMOTE_CACHE_TTL_MS) refreshInBackground(year)
        return cached
    }

    /** Same year, accounts and algorithms, and nothing pending a retry: safe to show as is. */
    private suspend fun isReusable(
        cached: WrappedSnapshot,
        year: Int,
        zoneId: ZoneId,
        accountSignature: String,
        nowMs: Long,
    ): Boolean {
        if (cached.schemaVersion != WrappedSnapshot.CURRENT_SCHEMA_VERSION) return false
        if (cached.algorithmVersion != WrappedSnapshot.CURRENT_ALGORITHM_VERSION) return false
        if (cached.musicAgeResult != null && cached.musicAgeResult.algorithmVersion != WrappedMusicAgeConfig.ALGORITHM_VERSION) return false
        if (cached.characterMatch == null || cached.editorialResult == null) return false
        if (cached.characterMatch.matcherAlgorithmVersion != WrappedCharacterMatcher.MATCHER_ALGORITHM_VERSION) return false
        if (cached.period.year != year || cached.period.timezoneId != zoneId.id) return false
        if (cached.accountSignature != accountSignature) return false
        val age = nowMs - cached.period.generatedAtMs
        if (cached.musicAgeResult is WrappedMusicAgeResult.InsufficientReleaseYearMetadata && releaseYearResolver != null) {
            val audit = cached.musicAgeAudit
            if ((audit?.metadataPipelineVersion ?: 1) < WrappedReleaseYearResolver.METADATA_PIPELINE_VERSION) return false
            if (releaseYearResolver.currentCacheRevision() != (audit?.releaseYearCacheRevision ?: 0L)) return false
            if (age >= WrappedMusicAgeConfig.UNRESOLVED_RETRY_TTL_MS) return false
        }
        if (cached.genre.topGenre == null && age >= WrappedMusicAgeConfig.UNRESOLVED_RETRY_TTL_MS) return false
        return true
    }

    private val refreshScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var refreshJob: Job? = null

    private fun refreshInBackground(year: Int) {
        if (refreshJob?.isActive == true) return
        refreshJob = refreshScope.launch {
            runCatching { loadOrBuild(year, forceRefresh = true) }
                .onFailure { if (it !is CancellationException) Log.w(TAG_REFRESH, "Background Wrapped refresh failed", it) }
        }
    }

    private suspend fun readCachedSnapshot(): WrappedSnapshot? = withContext(Dispatchers.IO) {
        val file = File(context.filesDir, CACHE_FILE_NAME)
        if (!file.exists()) return@withContext null
        runCatching { json.decodeFromString<WrappedSnapshot>(file.readText()) }.getOrNull()
    }

    private suspend fun writeCachedSnapshot(snapshot: WrappedSnapshot) = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(context.filesDir, CACHE_FILE_NAME)
            file.writeText(json.encodeToString(snapshot))
        }.onFailure {
            Log.w(TAG, "Failed writing snapshot cache (${it.javaClass.simpleName})")
        }
    }

    private fun logAudit(
        audit: WrappedAuditReport,
        musicAgeAudit: MusicAgeAuditReport?,
        characterAudit: WrappedCharacterAudit? = null,
        editorialResult: WrappedEditorialResult? = null,
        fromCache: Boolean,
    ) {
        val srcSummary = audit.sourceCoverage.joinToString(", ") {
            "${it.source.name}=${it.completeness.name}(${it.rawEventCount})"
        }
        Log.d(
            AUDIT_TAG,
            buildString {
                append("Wrapped ${audit.year} [cached=$fromCache, tz=${audit.timezoneId}] ")
                append("period=${audit.periodStartIso}..${audit.periodEndCutoffIso} | ")
                append("raw={local=${audit.rawLocalCount}, lfm=${audit.rawLastFmCount}, lb=${audit.rawListenBrainzCount}, lf=${audit.rawLibreFmCount}} ")
                append("dedupRemoved=${audit.duplicatesRemovedCount} canonical=${audit.finalCanonicalEventCount} plays=${audit.finalQualifyingPlayCount} | ")
                append("durMs=${audit.totalListeningDurationMs} (measured=${audit.measuredDurationMs}, est=${audit.estimatedDurationMs}, unknown=${audit.unknownDurationEventCount}) | ")
                append("tracks=${audit.uniqueTracks} artists=${audit.uniqueArtists} activeDays=${audit.activeDays} streak=${audit.longestStreakDays} peak=${audit.peakHour24}h/${audit.peakMonth} | ")
                append("genre=${audit.topGenre ?: "none"}(cov=${"%.2f".format(audit.genreEventCoverage)}, method=${audit.genreMethod}, scope=${audit.genreScope}, statsAvail=${audit.genreStatisticsAvailable}, artists=${audit.genreResolvedArtists}, localContrib=${audit.localGenreContributions}, scrobblerContrib=${audit.scrobblerGenreContributions}, src=${audit.genreSourcesUsed}${audit.genreUnavailableReason?.let { ", reason=$it" }.orEmpty()}) art=${audit.artworkResolvedTracks}/${audit.artworkTotalTracks} portraits=${audit.portraitResolvedArtists}/${audit.portraitTotalArtists} | ")
                append("sources=[$srcSummary]")
            },
        )
        if (musicAgeAudit != null) {
            Log.d(
                AUDIT_TAG,
                buildString {
                    append("MusicAgeAudit: tier=${musicAgeAudit.selectedTier} eligibleTracks=${musicAgeAudit.eligibleUniqueTracks} top25Resolved=${musicAgeAudit.topTracksResolvedCount} resolvedTracks=${musicAgeAudit.resolvedTrackCount} unresolvedTracks=${musicAgeAudit.unresolvedTrackCount} ")
                    musicAgeAudit.fullEligibilityRejectedReason?.let { append("fullRejected=\"$it\" ") }
                    append("sources=${musicAgeAudit.sourceDistribution} cacheHits=${musicAgeAudit.cacheHits} remote=${musicAgeAudit.remoteResolutions} ")
                    append("yt=${musicAgeAudit.ytMusicResolutions} mb=${musicAgeAudit.musicBrainzResolutions} itunes=${musicAgeAudit.iTunesResolutions} albums=${musicAgeAudit.uniqueAlbumsQueried} albumReuse=${musicAgeAudit.albumMetadataReuseCount} ")
                    append("weightedCov=${"%.2f".format(musicAgeAudit.weightedCoverage)} postCapCov=${"%.2f".format(musicAgeAudit.postCapCoverage)} ")
                    append("trackCov=${"%.2f".format(musicAgeAudit.uniqueTrackCoverage)} playCov=${"%.2f".format(musicAgeAudit.qualifyingPlayCoverage)} durCov=${"%.2f".format(musicAgeAudit.listeningDurationCoverage)} highMetaCov=${"%.2f".format(musicAgeAudit.highConfidenceCoverage)} ")
                    if (musicAgeAudit.displayedMusicAge != null) {
                        append("era=${musicAgeAudit.dominantEraStart}..${musicAgeAudit.dominantEraEnd} conc=${"%.2f".format(musicAgeAudit.dominantEraConcentration ?: 0.0)} ")
                        append("repYear=${"%.2f".format(musicAgeAudit.representativeReleaseYear ?: 0.0)} method=${musicAgeAudit.calculationMethod} ")
                        append("rawAge=${"%.2f".format(musicAgeAudit.rawMusicAge ?: 0.0)} displayedAge=${musicAgeAudit.displayedMusicAge} conf=${musicAgeAudit.confidence} ")
                    } else {
                        append("unavailable=${musicAgeAudit.unavailableReason ?: "UNKNOWN"} conf=${musicAgeAudit.confidence} ")
                    }
                    append("enrichMs=${musicAgeAudit.enrichmentDurationMs} algorithmVersion=${musicAgeAudit.algorithmVersion}")
                },
            )
        }
        if (characterAudit != null) {
            Log.d(
                AUDIT_TAG,
                buildString {
                    append("CharacterAudit: total=${characterAudit.totalCatalogueEntries} valid=${characterAudit.validatedCatalogueEntries} missingAge=${characterAudit.excludedMissingAge} ")
                    append("age=${characterAudit.musicAgeInput}(${characterAudit.musicAgeConfidence}) tol=${characterAudit.ageFilterTolerance} ")
                    append("pool=${characterAudit.initialCandidateCount}->${characterAudit.expandedCandidateCount} features=${characterAudit.availableFeatures} ")
                    append("method=${characterAudit.matchingMethod} char=${characterAudit.selectedCharacterId ?: "none"}(${characterAudit.selectedCharacterName ?: "none"}) ")
                    append("topScores=${characterAudit.topCandidateScores} genreContrib=${"%.3f".format(characterAudit.genreAffinityContribution)} ")
                    append("captionsEligible=${characterAudit.captionEligibilityCount} captionId=${characterAudit.selectedCaptionId ?: "none"} ")
                    append("layer=${editorialResult?.layer ?: "NONE"} artwork=${characterAudit.artworkSource}(hit=${characterAudit.artworkCacheHit}, fallback=${characterAudit.artworkFallbackReason ?: "none"}) ")
                    append("matchMs=${characterAudit.matchingDurationMs} prepTotalMs=${characterAudit.additionalPreparationMs}")
                },
            )
        }
    }
}
