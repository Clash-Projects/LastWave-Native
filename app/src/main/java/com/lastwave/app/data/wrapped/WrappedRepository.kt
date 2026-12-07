package com.lastwave.app.data.wrapped

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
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
private const val REMOTE_CACHE_TTL_MS = 30L * 60_000L

@Singleton
class WrappedRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sourceAdapters: WrappedSourceAdapters,
    private val genreAggregator: WrappedGenreAggregator,
    private val artworkPreparer: WrappedArtworkPreparer,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val mutex = Mutex()

    @Volatile
    private var memorySnapshot: WrappedSnapshot? = null

    suspend fun loadOrBuild(
        year: Int = WrappedListeningPeriod.DEFAULT_WRAPPED_YEAR,
        forceRefresh: Boolean = false,
        onStage: (WrappedPreparationStage) -> Unit = {},
    ): WrappedSnapshot = mutex.withLock {
        val nowMs = System.currentTimeMillis()
        val zoneId = ZoneId.systemDefault()
        val period = WrappedListeningPeriod.forYear(year = year, zoneId = zoneId, nowMs = nowMs)

        onStage(WrappedPreparationStage.GATHERING)
        val (accounts, localLoad) = coroutineScope {
            val accDef = async { sourceAdapters.loadConnectedAccounts() }
            val locDef = async { sourceAdapters.loadLocalHistory(period) }
            accDef.await() to locDef.await()
        }
        val accountSig = accounts.signature
        val localRev = localLoad.revisionToken

        if (!forceRefresh) {
            val cached = memorySnapshot ?: readCachedSnapshot()
            if (cached != null && isCacheValid(cached, year, zoneId, accountSig, localRev, nowMs, accounts)) {
                memorySnapshot = cached
                logAudit(cached.audit, fromCache = true)
                return@withLock cached
            }
        }

        val hasAnyRemote =
            (accounts.lastFmSession.isAuthenticated && accounts.lastFmSession.hasApiKey) ||
                accounts.listenBrainzAccount.connected ||
                accounts.libreFmAccount.connected

        val (lfmRes, lbRes, lfRes) = coroutineScope {
            val lfmDef = async { sourceAdapters.fetchLastFmHistory(period, accounts.lastFmSession) }
            val lbDef = async {
                sourceAdapters.fetchListenBrainzHistory(
                    period = period,
                    account = accounts.listenBrainzAccount,
                    cachedDbEvents = localLoad.dbImportedListenBrainzEvents,
                )
            }
            val lfDef = async { sourceAdapters.fetchLibreFmHistory(period, accounts.libreFmAccount) }
            Triple(lfmDef.await(), lbDef.await(), lfDef.await())
        }

        onStage(WrappedPreparationStage.MERGING)
        val rawEvents = ArrayList<RawWrappedEvent>(
            localLoad.localEvents.size + lfmRes.events.size + lbRes.events.size + lfRes.events.size,
        ).apply {
            addAll(localLoad.localEvents)
            addAll(lfmRes.events)
            addAll(lbRes.events)
            addAll(lfRes.events)
        }

        val rawCounts = mapOf(
            WrappedSourceId.LOCAL to localLoad.localEvents.size,
            WrappedSourceId.LASTFM to lfmRes.events.size,
            WrappedSourceId.LISTENBRAINZ to lbRes.events.size,
            WrappedSourceId.LIBREFM to lfRes.events.size,
        )
        val coverages = listOf(
            WrappedSourceCoverage(
                source = WrappedSourceId.LOCAL,
                completeness = SourceCompleteness.COMPLETE,
                rawEventCount = localLoad.localEvents.size,
                accountLabel = "On this device",
            ),
            lfmRes.coverage,
            lbRes.coverage,
            lfRes.coverage,
        )

        val dedupResult = withContext(Dispatchers.Default) {
            val deduped = WrappedEventDeduplicator.deduplicate(rawEvents)
            val durResolved = WrappedDurationResolver.resolveAll(
                events = deduped.canonicalEvents,
                knownTrackDurationsMs = localLoad.knownTrackDurationsMs,
            )
            // Enrich any track lacking artwork using cached local artwork/videoId lookup
            val enrichedEvents = durResolved.events.map { ev ->
                val localArt = localLoad.artworkByTrackKey[ev.metadataTrackKey]
                val localVid = localLoad.videoIdByTrackKey[ev.metadataTrackKey]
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
                localDataRevision = localRev,
            )
        }

        onStage(WrappedPreparationStage.PREPARING)
        val (genreResult, visualSnapshot) = coroutineScope {
            val genreDef = async {
                runCatching {
                    genreAggregator.aggregateTopGenre(
                        topTracks = prelimSnapshot.topTracks,
                        totalQualifyingPlays = prelimSnapshot.totalQualifyingPlays,
                    )
                }.getOrElse {
                    if (it is CancellationException) throw it
                    WrappedGenreResult(null, 0, prelimSnapshot.uniqueTracks, 0.0)
                }
            }
            val artDef = async {
                runCatching { artworkPreparer.enrichSnapshotVisuals(prelimSnapshot) }
                    .getOrElse {
                        if (it is CancellationException) throw it
                        prelimSnapshot
                    }
            }
            genreDef.await() to artDef.await()
        }

        val finalSnapshot = visualSnapshot.copy(
            genre = genreResult,
            audit = visualSnapshot.audit.copy(
                topGenre = genreResult.topGenre,
                genreEventCoverage = genreResult.weightedEventCoverage,
            ),
        )

        // Do not overwrite good cached remote data if a force/auto run ended with empty offline failure when remote existed
        if (!finalSnapshot.isEmpty || !hasAnyRemote || coverages.all { it.completeness != SourceCompleteness.UNAVAILABLE }) {
            memorySnapshot = finalSnapshot
            writeCachedSnapshot(finalSnapshot)
        }
        logAudit(finalSnapshot.audit, fromCache = false)
        finalSnapshot
    }

    suspend fun clearCache() {
        memorySnapshot = null
        withContext(Dispatchers.IO) {
            runCatching { File(context.filesDir, CACHE_FILE_NAME).delete() }
        }
    }

    private fun isCacheValid(
        cached: WrappedSnapshot,
        year: Int,
        zoneId: ZoneId,
        accountSignature: String,
        localRevision: String,
        nowMs: Long,
        accounts: WrappedSourceAdapters.ConnectedAccountsSnapshot,
    ): Boolean {
        if (cached.schemaVersion != WrappedSnapshot.CURRENT_SCHEMA_VERSION) return false
        if (cached.algorithmVersion != WrappedSnapshot.CURRENT_ALGORITHM_VERSION) return false
        if (cached.period.year != year || cached.period.timezoneId != zoneId.id) return false
        if (cached.accountSignature != accountSignature) return false
        if (cached.localDataRevision != localRevision) return false
        val hasRemote = (accounts.lastFmSession.isAuthenticated && accounts.lastFmSession.hasApiKey) ||
            accounts.listenBrainzAccount.connected ||
            accounts.libreFmAccount.connected
        if (!hasRemote) return true
        // Reuse remote snapshot inside TTL if none of the active remote providers marked UNAVAILABLE
        val hadUnavailable = cached.sourceCoverage.any { it.completeness == SourceCompleteness.UNAVAILABLE }
        if (hadUnavailable) return false
        return (nowMs - cached.period.generatedAtMs) < REMOTE_CACHE_TTL_MS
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

    private fun logAudit(audit: WrappedAuditReport, fromCache: Boolean) {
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
                append("genre=${audit.topGenre ?: "none"}(cov=${"%.2f".format(audit.genreEventCoverage)}) art=${audit.artworkResolvedTracks}/${audit.artworkTotalTracks} portraits=${audit.portraitResolvedArtists}/${audit.portraitTotalArtists} | ")
                append("sources=[$srcSummary]")
            },
        )
    }
}
