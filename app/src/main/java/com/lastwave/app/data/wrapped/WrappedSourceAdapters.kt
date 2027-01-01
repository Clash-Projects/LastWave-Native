package com.lastwave.app.data.wrapped

import android.util.Log
import com.lastwave.app.data.local.SessionData
import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.local.awaitLoadedSession
import com.lastwave.app.data.local.db.ListeningHistoryDao
import com.lastwave.app.data.local.db.insertNewListens
import com.lastwave.app.data.local.db.scrobbleListen
import com.lastwave.app.data.local.db.listeningEventId
import com.lastwave.app.data.local.db.ListeningHistoryEntity
import com.lastwave.app.data.local.db.SongPlayStatsDao
import com.lastwave.app.data.local.db.listeningTrackKey
import com.lastwave.app.data.repository.LocalListeningSummary
import com.lastwave.app.data.repository.LocalStatsRepository
import com.lastwave.app.data.network.LastFmApiService
import com.lastwave.app.data.network.LastFmRateGuard
import com.lastwave.app.data.scrobbler.ExtraScrobblerPreferences
import com.lastwave.app.data.scrobbler.ExtraService
import com.lastwave.app.data.scrobbler.LibreFmClient
import com.lastwave.app.data.scrobbler.ListenBrainzClient
import com.lastwave.app.data.scrobbler.ScrobblerAccount
import com.lastwave.app.data.scrobbler.listenBrainzSourceAccount
import com.lastwave.app.data.scrobbler.normalizeServer
import java.io.IOException
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.CacheControl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

private const val TAG = "WrappedSources"
const val SYNC_SOURCE_LASTFM = "lastfm"
const val SYNC_SOURCE_LIBREFM = "librefm"
private const val LASTFM_PLACEHOLDER_HASH = "2a96cbd8b46e442fc41c2b86b821562f"
private const val MAX_REMOTE_PAGES = 120

/** Wall-clock time at which history paging stops and keeps the pages already fetched. */
class FetchDeadline(val atMs: Long) : kotlin.coroutines.AbstractCoroutineContextElement(FetchDeadline) {
    companion object Key : kotlin.coroutines.CoroutineContext.Key<FetchDeadline>
}

private suspend fun pastFetchDeadline(): Boolean =
    currentCoroutineContext()[FetchDeadline]?.let { System.currentTimeMillis() >= it.atMs } == true

data class WrappedLocalLoad(
    val localEvents: List<RawWrappedEvent>,
    val dbImportedListenBrainzEvents: List<RawWrappedEvent>,
    val knownTrackDurationsMs: Map<String, Long>,
    val artworkByTrackKey: Map<String, String>,
    val videoIdByTrackKey: Map<String, String>,
    val revisionToken: String,
    val lifetimeSummary: LocalListeningSummary? = null,
)

data class WrappedProviderFetchResult(
    val source: WrappedSourceId,
    val events: List<RawWrappedEvent>,
    val coverage: WrappedSourceCoverage,
)

@Singleton
class WrappedSourceAdapters @Inject constructor(
    private val historyDao: ListeningHistoryDao,
    private val songPlayStatsDao: SongPlayStatsDao,
    private val sessionPreferences: SessionPreferences,
    private val lastFmApi: LastFmApiService,
    private val rateGuard: LastFmRateGuard,
    private val extraPrefs: ExtraScrobblerPreferences,
    private val listenBrainzClient: ListenBrainzClient,
    private val libreFmClient: LibreFmClient,
    private val localStatsRepository: LocalStatsRepository,
) {
    private val json = Json { ignoreUnknownKeys = true }

    data class ConnectedAccountsSnapshot(
        val lastFmSession: SessionData,
        val listenBrainzAccount: ScrobblerAccount,
        val libreFmAccount: ScrobblerAccount,
    ) {
        val signature: String
            get() = buildString {
                val lfm = if (lastFmSession.isAuthenticated && lastFmSession.hasApiKey) lastFmSession.username else ""
                val lb = if (listenBrainzAccount.connected) "${listenBrainzAccount.user}@${listenBrainzAccount.server}" else ""
                val lf = if (libreFmAccount.connected) "${libreFmAccount.user}@${libreFmAccount.server}" else ""
                append("lfm=$lfm|lb=$lb|lf=$lf")
            }
    }

    suspend fun loadConnectedAccounts(): ConnectedAccountsSnapshot = coroutineScope {
        val lfm = sessionPreferences.awaitLoadedSession()
        val lb = runCatching { extraPrefs.current(ExtraService.LISTENBRAINZ) }.getOrDefault(ScrobblerAccount())
        val lf = runCatching { extraPrefs.current(ExtraService.LIBREFM) }.getOrDefault(ScrobblerAccount())
        ConnectedAccountsSnapshot(lfm, lb, lf)
    }

    suspend fun loadLocalHistory(period: WrappedListeningPeriod): WrappedLocalLoad = withContext(Dispatchers.IO) {
        val (inRange, playStats, lifetimeSummary) = coroutineScope {
            val historyDef = async { historyDao.getInRange(period.startInclusiveMs, period.effectiveEndExclusiveMs) }
            val statsDef = async { songPlayStatsDao.getAll() }
            val lifetimeDef = async { localStatsRepository.loadFast(historyLimit = 1).listeningSummary }
            Triple(historyDef.await(), statsDef.await(), lifetimeDef.await())
        }

        val knownDurations = HashMap<String, Long>(playStats.size + inRange.size / 2)
        val artworkByKey = HashMap<String, String>(playStats.size)
        val videoIdsByKey = HashMap<String, String>(playStats.size + inRange.size / 2)

        for (row in inRange) {
            val vid = row.videoId?.takeIf(String::isNotBlank) ?: continue
            if (!period.contains(row.listenedAtMillis) || row.artist.equals("Podcast", ignoreCase = true)) continue
            val resolved = WrappedIdentityResolver.resolve(row.title, row.artist)
            videoIdsByKey.putIfAbsent(resolved.metadataTrackKey, vid)
            videoIdsByKey.putIfAbsent(listeningTrackKey(row.title, row.artist), vid)
            videoIdsByKey.putIfAbsent(row.trackKey, vid)
        }

        for (stat in playStats) {
            val resolved = WrappedIdentityResolver.resolve(stat.title, stat.artist)
            val legacyKey = listeningTrackKey(stat.title, stat.artist)
            stat.artworkUrl?.takeIf { isMusicServiceCover(it) }?.let { url ->
                artworkByKey.putIfAbsent(resolved.metadataTrackKey, url)
                artworkByKey.putIfAbsent(legacyKey, url)
            }
            stat.videoId?.takeIf(String::isNotBlank)?.let { vid ->
                videoIdsByKey.putIfAbsent(resolved.metadataTrackKey, vid)
                videoIdsByKey.putIfAbsent(legacyKey, vid)
            }
            if (stat.playCount == 1 && stat.totalPlayTimeMs > 0L) {
                knownDurations.putIfAbsent(resolved.metadataTrackKey, stat.totalPlayTimeMs)
                knownDurations.putIfAbsent(legacyKey, stat.totalPlayTimeMs)
            }
        }

        val localEvents = ArrayList<RawWrappedEvent>(inRange.size)
        val importedLbEvents = ArrayList<RawWrappedEvent>()

        for (row in inRange) {
            if (!period.contains(row.listenedAtMillis)) continue
            if (row.artist.equals("Podcast", ignoreCase = true)) continue
            val isLbImport = row.source.equals("listenbrainz", ignoreCase = true)
            // Scrobbler history synced onto the device keeps its origin, so dedup priority still applies.
            val source = when {
                isLbImport -> WrappedSourceId.LISTENBRAINZ
                row.source.equals(SYNC_SOURCE_LASTFM, ignoreCase = true) -> WrappedSourceId.LASTFM
                row.source.equals(SYNC_SOURCE_LIBREFM, ignoreCase = true) -> WrappedSourceId.LIBREFM
                else -> WrappedSourceId.LOCAL
            }
            val resolved = WrappedIdentityResolver.resolve(row.title, row.artist)
            val art = artworkByKey[resolved.metadataTrackKey] ?: artworkByKey[row.trackKey]
            val vid = row.videoId?.takeIf(String::isNotBlank)
                ?: videoIdsByKey[resolved.metadataTrackKey] ?: videoIdsByKey[row.trackKey]
            if (row.durationMs > 0L) {
                knownDurations.putIfAbsent(resolved.metadataTrackKey, row.durationMs)
            }
            val raw = RawWrappedEvent(
                source = source,
                sourceEventId = row.eventId,
                sourceAccount = row.sourceAccount,
                title = row.title,
                artist = row.artist,
                album = row.album,
                listenedAtMillis = row.listenedAtMillis,
                // Stored durations are track lengths, not time listened, so totals are marked estimated.
                measuredDurationMs = 0L,
                trackDurationMs = row.durationMs.coerceAtLeast(0L),
                videoId = vid,
                artworkUrl = art,
                qualifiedPlay = true,
                importProvenance = when {
                    row.source.equals("google_takeout", ignoreCase = true) -> "room_google_takeout"
                    source == WrappedSourceId.LOCAL -> "room_local"
                    else -> "room_${row.source}"
                },
            )
            if (isLbImport) importedLbEvents += raw else localEvents += raw
        }

        val newestMs = inRange.firstOrNull()?.listenedAtMillis ?: 0L
        WrappedLocalLoad(
            localEvents = localEvents,
            dbImportedListenBrainzEvents = importedLbEvents,
            knownTrackDurationsMs = knownDurations,
            artworkByTrackKey = artworkByKey,
            videoIdByTrackKey = videoIdsByKey,
            revisionToken = "${inRange.size}:$newestMs:${localEvents.size}:${importedLbEvents.size}",
            lifetimeSummary = lifetimeSummary,
        )
    }

    /**
     * Saves scrobbler history onto the device so Wrapped (and local stats) only ever read local
     * rows. Stable source/account identities make retries idempotent; cross-source matching within
     * [com.lastwave.app.data.local.db.SAME_PLAY_WINDOW_MS] avoids counting a scrobbled local play twice.
     */
    suspend fun saveRemoteToLocal(period: WrappedListeningPeriod, events: List<RawWrappedEvent>): Int =
        withContext(Dispatchers.IO) {
            val rows = events.mapNotNull { ev ->
                val tag = when (ev.source) {
                    WrappedSourceId.LASTFM -> SYNC_SOURCE_LASTFM
                    WrappedSourceId.LISTENBRAINZ -> "listenbrainz"
                    WrappedSourceId.LIBREFM -> SYNC_SOURCE_LIBREFM
                    else -> return@mapNotNull null
                }
                if (!period.contains(ev.listenedAtMillis)) return@mapNotNull null
                scrobbleListen(tag, ev.sourceAccount, ev.title, ev.artist, ev.album, ev.listenedAtMillis, ev.trackDurationMs)
            }
            historyDao.insertNewListens(rows)
        }

    suspend fun fetchLastFmHistory(
        period: WrappedListeningPeriod,
        session: SessionData,
    ): WrappedProviderFetchResult = withContext(Dispatchers.IO) {
        if (!session.isAuthenticated || !session.hasApiKey || session.username.equals("Guest User", ignoreCase = true)) {
            return@withContext WrappedProviderFetchResult(
                source = WrappedSourceId.LASTFM,
                events = emptyList(),
                coverage = WrappedSourceCoverage(WrappedSourceId.LASTFM, SourceCompleteness.NOT_CONNECTED),
            )
        }
        val username = session.username
        val events = ArrayList<RawWrappedEvent>()
        val seenKeys = HashSet<String>()
        var page = 1
        var totalPages = 1
        var hadError = false
        var errorNote: String? = null

        try {
            while (page <= totalPages && page <= MAX_REMOTE_PAGES && !pastFetchDeadline()) {
                currentCoroutineContext().ensureActive()
                if (!rateGuard.suspendAwaitClearance(8_000L)) {
                    hadError = true
                    errorNote = "Rate limited while reading Last.fm history"
                    break
                }
                val response = try {
                    withTimeoutOrNull(12_000L) {
                        lastFmApi.get(
                            mapOf(
                                "method" to "user.getrecenttracks",
                                "user" to username,
                                "from" to period.startInclusiveEpochSec.toString(),
                                "to" to period.effectiveEndExclusiveEpochSec.toString(),
                                "limit" to "200",
                                "page" to page.toString(),
                                "extended" to "0",
                                "api_key" to session.apiKey,
                                "format" to "json",
                            ),
                        )
                    }
                } catch (c: CancellationException) {
                    throw c
                } catch (e: Exception) {
                    Log.w(TAG, "Last.fm history page $page failed (${e.javaClass.simpleName})")
                    hadError = true
                    errorNote = "Network error on page $page"
                    break
                }

                if (response == null) {
                    hadError = true
                    errorNote = "Timed out fetching Last.fm page $page"
                    break
                }
                if (response.code() == 429) {
                    rateGuard.onRequestLimited()
                    hadError = true
                    errorNote = "Rate limited (HTTP 429)"
                    break
                }
                val bodyText = response.body()?.string().orEmpty()
                if (!response.isSuccessful || bodyText.isBlank()) {
                    hadError = true
                    errorNote = "Last.fm HTTP ${response.code()}"
                    break
                }
                val root = runCatching { json.parseToJsonElement(bodyText) as? JsonObject }.getOrNull()
                if (root == null) {
                    hadError = true
                    errorNote = "Malformed Last.fm response"
                    break
                }
                val apiError = (root["error"] as? JsonPrimitive)?.intOrNull
                if (apiError != null) {
                    if (apiError == 29) rateGuard.onRequestLimited()
                    hadError = true
                    errorNote = "Last.fm API error $apiError"
                    break
                }
                rateGuard.onRequestSucceeded()

                val recentObj = root["recenttracks"] as? JsonObject ?: break
                val attr = recentObj["@attr"] as? JsonObject
                totalPages = (attr?.text("totalPages")?.toIntOrNull() ?: 1).coerceAtLeast(page)
                val parsed = parseLastFmRecentPage(recentObj, username, period)
                var addedOnPage = 0
                for (ev in parsed) {
                    if (seenKeys.add(ev.sourceEventId)) {
                        events += ev
                        addedOnPage++
                    }
                }
                if (parsed.isEmpty() && page >= totalPages) break
                val oldestUts = parsed.minOfOrNull { it.listenedAtMillis }
                if (oldestUts != null && oldestUts < period.startInclusiveMs) break
                if (page > 1 && addedOnPage == 0 && totalPages == page) break
                page++
            }
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            Log.w(TAG, "Last.fm fetch aborted (${e.javaClass.simpleName})")
            hadError = true
            errorNote = "Last.fm history error"
        }

        val completeness = when {
            events.isEmpty() && hadError -> SourceCompleteness.UNAVAILABLE
            hadError || page <= totalPages -> SourceCompleteness.PARTIAL
            else -> SourceCompleteness.COMPLETE
        }
        WrappedProviderFetchResult(
            source = WrappedSourceId.LASTFM,
            events = events,
            coverage = WrappedSourceCoverage(
                source = WrappedSourceId.LASTFM,
                completeness = completeness,
                rawEventCount = events.size,
                accountLabel = username,
                note = errorNote,
            ),
        )
    }

    suspend fun fetchListenBrainzHistory(
        period: WrappedListeningPeriod,
        account: ScrobblerAccount,
        cachedDbEvents: List<RawWrappedEvent>,
    ): WrappedProviderFetchResult = withContext(Dispatchers.IO) {
        if (!account.connected) {
            return@withContext WrappedProviderFetchResult(
                source = WrappedSourceId.LISTENBRAINZ,
                events = emptyList(),
                coverage = WrappedSourceCoverage(WrappedSourceId.LISTENBRAINZ, SourceCompleteness.NOT_CONNECTED),
            )
        }

        val events = ArrayList<RawWrappedEvent>(cachedDbEvents.size + 128)
        val seenKeys = HashSet<String>(cachedDbEvents.size + 256)
        val newestCachedMs = cachedDbEvents.maxOfOrNull { it.listenedAtMillis } ?: 0L
        val oldestCachedMs = cachedDbEvents.minOfOrNull { it.listenedAtMillis } ?: Long.MAX_VALUE

        for (ev in cachedDbEvents) {
            val dedupKey = "${ev.listenedAtMillis}|${ev.title.lowercase(Locale.ROOT)}|${ev.artist.lowercase(Locale.ROOT)}"
            if (seenKeys.add(dedupKey)) {
                events += ev
            }
        }

        val resolvedAccount = resolveBrainzAccount(account)
        if (resolvedAccount == null) {
            val fallbackCompleteness = if (cachedDbEvents.isNotEmpty()) SourceCompleteness.CACHED else SourceCompleteness.UNAVAILABLE
            return@withContext WrappedProviderFetchResult(
                source = WrappedSourceId.LISTENBRAINZ,
                events = events,
                coverage = WrappedSourceCoverage(
                    source = WrappedSourceId.LISTENBRAINZ,
                    completeness = fallbackCompleteness,
                    rawEventCount = events.size,
                    accountLabel = account.user,
                    note = if (cachedDbEvents.isNotEmpty()) "Using imported cache" else "Could not reach ListenBrainz",
                ),
            )
        }

        var cursorMaxTs = period.effectiveEndExclusiveEpochSec
        var pagesFetched = 0
        var reachedPeriodStart = false
        var hadError = false
        var note: String? = null
        val encodedUser = "https://localhost/".toHttpUrl().newBuilder()
            .addPathSegment(resolvedAccount.user).build().encodedPath.removePrefix("/")
        val baseUrl = normalizeServer(resolvedAccount.server, ListenBrainzClient.DEFAULT_SERVER)
        val sourceAccount = listenBrainzSourceAccount(resolvedAccount)

        try {
            while (pagesFetched < MAX_REMOTE_PAGES && !pastFetchDeadline()) {
                currentCoroutineContext().ensureActive()
                val url = baseUrl.toHttpUrl().newBuilder()
                    .addEncodedPathSegments("1/user/$encodedUser/listens")
                    .addQueryParameter("count", "1000")
                    .addQueryParameter("max_ts", cursorMaxTs.toString())
                    .build()
                val req = Request.Builder()
                    .url(url)
                    .header("Authorization", "Token ${resolvedAccount.credential}")
                    .cacheControl(CacheControl.FORCE_NETWORK)
                    .build()
                val resp = withTimeoutOrNull(12_000L) { listenBrainzClient.call(req) }
                if (resp == null || !resp.successful || resp.body == null) {
                    hadError = true
                    note = "ListenBrainz HTTP ${resp?.code ?: 0}"
                    break
                }
                val payload = resp.body["payload"] as? JsonObject
                val listens = (payload?.get("listens") as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
                if (listens.isEmpty()) {
                    reachedPeriodStart = true
                    break
                }

                pagesFetched++
                var pageMinSec = Long.MAX_VALUE
                var newOnPage = 0
                for (item in listens) {
                    val parsed = parseListenBrainzItem(item, sourceAccount) ?: continue
                    val sec = parsed.listenedAtMillis / 1_000L
                    if (sec < pageMinSec) pageMinSec = sec
                    if (parsed.listenedAtMillis < period.startInclusiveMs) {
                        reachedPeriodStart = true
                        continue
                    }
                    if (!period.contains(parsed.listenedAtMillis)) continue
                    val dedupKey = "${parsed.listenedAtMillis}|${parsed.title.lowercase(Locale.ROOT)}|${parsed.artist.lowercase(Locale.ROOT)}"
                    if (seenKeys.add(dedupKey)) {
                        events += parsed
                        newOnPage++
                    }
                }

                if (reachedPeriodStart || pageMinSec == Long.MAX_VALUE) break
                // If local cache already spans seamlessly to period start and we caught up to newestCachedMs
                if (newestCachedMs > 0L && oldestCachedMs <= period.startInclusiveMs + 60_000L &&
                    pageMinSec * 1_000L <= newestCachedMs && newOnPage == 0
                ) {
                    reachedPeriodStart = true
                    break
                }
                if (listens.size < 100) {
                    reachedPeriodStart = true
                    break
                }
                // Include +1s overlap so multiple listens sharing pageMinSec are never dropped across page boundaries
                val nextCursor = if (pageMinSec + 1L < cursorMaxTs) pageMinSec + 1L else pageMinSec
                if (nextCursor >= cursorMaxTs) {
                    // All listens on this entire page shared the same timestamp; step past to prevent infinite loop
                    cursorMaxTs = pageMinSec - 1L
                } else {
                    cursorMaxTs = nextCursor
                }
                if (cursorMaxTs < period.startInclusiveEpochSec) {
                    reachedPeriodStart = true
                    break
                }
            }
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            Log.w(TAG, "ListenBrainz fetch failed (${e.javaClass.simpleName})")
            hadError = true
            note = "ListenBrainz history error"
        }

        val completeness = when {
            hadError && events.isEmpty() -> SourceCompleteness.UNAVAILABLE
            hadError && cachedDbEvents.isNotEmpty() && newCacheCoversMost(cachedDbEvents, period) -> SourceCompleteness.CACHED
            hadError || !reachedPeriodStart -> SourceCompleteness.PARTIAL
            else -> SourceCompleteness.COMPLETE
        }
        WrappedProviderFetchResult(
            source = WrappedSourceId.LISTENBRAINZ,
            events = events,
            coverage = WrappedSourceCoverage(
                source = WrappedSourceId.LISTENBRAINZ,
                completeness = completeness,
                rawEventCount = events.size,
                accountLabel = resolvedAccount.user,
                note = note,
            ),
        )
    }

    suspend fun fetchLibreFmHistory(
        period: WrappedListeningPeriod,
        account: ScrobblerAccount,
    ): WrappedProviderFetchResult = withContext(Dispatchers.IO) {
        if (!account.connected || account.user.isBlank()) {
            return@withContext WrappedProviderFetchResult(
                source = WrappedSourceId.LIBREFM,
                events = emptyList(),
                coverage = WrappedSourceCoverage(WrappedSourceId.LIBREFM, SourceCompleteness.NOT_CONNECTED),
            )
        }
        val events = ArrayList<RawWrappedEvent>()
        val seenKeys = HashSet<String>()
        var page = 1
        var totalPages = 1
        var hadError = false
        var note: String? = null
        var rangeExhausted = false
        val baseServer = normalizeServer(account.server, LibreFmClient.DEFAULT_SERVER)

        try {
            while (page <= totalPages && page <= MAX_REMOTE_PAGES && !pastFetchDeadline()) {
                currentCoroutineContext().ensureActive()
                val resp = withTimeoutOrNull(12_000L) {
                    libreFmClient.call(
                        baseServer,
                        mapOf(
                            "method" to "user.getRecentTracks",
                            "user" to account.user,
                            "sk" to account.credential,
                            "from" to period.startInclusiveEpochSec.toString(),
                            "to" to period.effectiveEndExclusiveEpochSec.toString(),
                            "page" to page.toString(),
                            "limit" to "200",
                        ),
                    )
                }
                if (resp == null || !resp.successful || resp.body == null || "error" in resp.body) {
                    hadError = true
                    note = if (page == 1) "Libre.fm history endpoint unavailable" else "Libre.fm page $page failed"
                    break
                }
                val root = resp.body["recenttracks"] as? JsonObject
                if (root == null) {
                    hadError = true
                    note = "Missing Libre.fm recenttracks payload"
                    break
                }
                val attr = root["@attr"] as? JsonObject
                totalPages = (attr?.text("totalPages")?.toIntOrNull() ?: page).coerceAtLeast(page)
                val items = parseLibreFmRecentPage(root, account.user, period)
                var added = 0
                var sawBeforePeriod = false
                val rawTracks = arrayOrSingle(root["track"])
                for (item in rawTracks) {
                    val utsSec = (item["date"] as? JsonObject)?.text("uts")?.toLongOrNull() ?: continue
                    if (utsSec * 1_000L < period.startInclusiveMs) sawBeforePeriod = true
                }
                for (ev in items) {
                    if (seenKeys.add(ev.sourceEventId)) {
                        events += ev
                        added++
                    }
                }
                if (sawBeforePeriod || (rawTracks.isEmpty() && page >= totalPages) || (page > 1 && added == 0)) {
                    rangeExhausted = true
                    break
                }
                page++
            }
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            Log.w(TAG, "Libre.fm fetch failed (${e.javaClass.simpleName})")
            hadError = true
            note = "Libre.fm history failed"
        }

        val completeness = when {
            events.isEmpty() && hadError -> SourceCompleteness.UNAVAILABLE
            // The page cap or time limit ended the loop before the year was covered.
            hadError || !(rangeExhausted || page > totalPages) -> SourceCompleteness.PARTIAL
            else -> SourceCompleteness.COMPLETE
        }
        WrappedProviderFetchResult(
            source = WrappedSourceId.LIBREFM,
            events = events,
            coverage = WrappedSourceCoverage(
                source = WrappedSourceId.LIBREFM,
                completeness = completeness,
                rawEventCount = events.size,
                accountLabel = account.user,
                note = note,
            ),
        )
    }

    internal fun parseLastFmRecentPage(
        recentObj: JsonObject,
        username: String,
        period: WrappedListeningPeriod,
    ): List<RawWrappedEvent> {
        val rawTracks = arrayOrSingle(recentObj["track"])
        val result = ArrayList<RawWrappedEvent>(rawTracks.size)
        for (item in rawTracks) {
            val isNowPlaying = (item["@attr"] as? JsonObject)?.text("nowplaying") == "true"
            if (isNowPlaying) continue
            val uts = (item["date"] as? JsonObject)?.text("uts")?.toLongOrNull() ?: continue
            val tsMs = uts * 1_000L
            if (!period.contains(tsMs)) continue
            val title = item.text("name")?.trim().orEmpty()
            if (title.isBlank()) continue
            val artist = extractTextOrName(item["artist"]).ifBlank { "Unknown Artist" }
            val album = extractTextOrName(item["album"])
            val mbid = item.text("mbid")?.takeIf(String::isNotBlank)
            val art: String? = null // Scrobblers are not cover providers; covers come from the music services.
            val key = WrappedIdentityResolver.resolve(title, artist, mbid).metadataTrackKey
            result += RawWrappedEvent(
                source = WrappedSourceId.LASTFM,
                sourceEventId = "lfm|$username|$tsMs|$key",
                sourceAccount = username,
                title = title,
                artist = artist,
                album = album,
                listenedAtMillis = tsMs,
                recordingMbid = mbid,
                artworkUrl = art,
                qualifiedPlay = true,
            )
        }
        return result
    }

    internal fun parseListenBrainzItem(
        item: JsonObject,
        sourceAccount: String,
    ): RawWrappedEvent? {
        val listenedAtSec = item["listened_at"]?.let { (it as? JsonPrimitive)?.longOrNull } ?: return null
        val tsMs = listenedAtSec * 1_000L
        val meta = item["track_metadata"] as? JsonObject ?: return null
        val title = meta.text("track_name")?.trim().orEmpty()
        if (title.isBlank()) return null
        val artist = meta.text("artist_name")?.trim().orEmpty().ifBlank { "Unknown Artist" }
        val album = meta.text("release_name")?.trim().orEmpty()
        val info = meta["additional_info"] as? JsonObject
        val mapping = meta["mbid_mapping"] as? JsonObject
        val durationMs = ((info?.get("duration_ms") as? JsonPrimitive)?.longOrNull)
            ?: ((info?.get("duration") as? JsonPrimitive)?.longOrNull?.times(1_000L))
            ?: ((mapping?.get("recording_ms") as? JsonPrimitive)?.longOrNull)
            ?: 0L
        val recordingMbid = mapping?.text("recording_mbid")
            ?: info?.text("recording_mbid")
            ?: item.text("recording_msid")
        val artistMbid = firstMbid(mapping, "artist_mbids", "artist_mbid")
            ?: firstMbid(info, "artist_mbids", "artist_mbid")
            ?: mapping?.text("caa_release_mbid")
            ?: mapping?.text("release_mbid")
            ?: info?.text("release_mbid")
        val art: String? = null // Scrobblers are not cover providers; covers come from the music services.
        val key = WrappedIdentityResolver.resolve(title, artist, recordingMbid).metadataTrackKey
        return RawWrappedEvent(
            source = WrappedSourceId.LISTENBRAINZ,
            sourceEventId = "lb|$sourceAccount|$tsMs|$key",
            sourceAccount = sourceAccount,
            title = title,
            artist = artist,
            album = album,
            listenedAtMillis = tsMs,
            measuredDurationMs = 0L,
            trackDurationMs = durationMs.coerceAtLeast(0L),
            recordingMbid = recordingMbid,
            artistMbid = artistMbid,
            artworkUrl = art,
            qualifiedPlay = true,
        )
    }

    internal fun parseLibreFmRecentPage(
        recentObj: JsonObject,
        username: String,
        period: WrappedListeningPeriod,
    ): List<RawWrappedEvent> {
        val rawTracks = arrayOrSingle(recentObj["track"])
        val result = ArrayList<RawWrappedEvent>(rawTracks.size)
        for (item in rawTracks) {
            val isNowPlaying = (item["@attr"] as? JsonObject)?.text("nowplaying") == "true"
            if (isNowPlaying) continue
            val uts = (item["date"] as? JsonObject)?.text("uts")?.toLongOrNull() ?: continue
            val tsMs = uts * 1_000L
            if (!period.contains(tsMs)) continue
            val title = item.text("name")?.trim().orEmpty()
            if (title.isBlank()) continue
            val artist = extractTextOrName(item["artist"]).ifBlank { "Unknown Artist" }
            val album = extractTextOrName(item["album"])
            val art: String? = null // Scrobblers are not cover providers; covers come from the music services.
            val key = WrappedIdentityResolver.resolve(title, artist).metadataTrackKey
            result += RawWrappedEvent(
                source = WrappedSourceId.LIBREFM,
                sourceEventId = "lf|$username|$tsMs|$key",
                sourceAccount = username,
                title = title,
                artist = artist,
                album = album,
                listenedAtMillis = tsMs,
                artworkUrl = art,
                qualifiedPlay = true,
            )
        }
        return result
    }

    private suspend fun resolveBrainzAccount(account: ScrobblerAccount): ScrobblerAccount? {
        if (account.user.isNotBlank()) return account
        return try {
            val base = normalizeServer(account.server, ListenBrainzClient.DEFAULT_SERVER)
            val resp = withTimeoutOrNull(8_000L) {
                listenBrainzClient.call(
                    Request.Builder()
                        .url("$base/1/validate-token")
                        .header("Authorization", "Token ${account.credential}")
                        .build(),
                )
            }
            val valid = resp?.body?.text("valid") == "true"
            val user = resp?.body?.text("user_name")?.takeIf(String::isNotBlank)
            if (valid && user != null) account.copy(user = user) else null
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            null
        }
    }

    private fun newCacheCoversMost(cached: List<RawWrappedEvent>, period: WrappedListeningPeriod): Boolean {
        val oldest = cached.minOfOrNull { it.listenedAtMillis } ?: return false
        return oldest <= period.startInclusiveMs + 24L * 3_600_000L
    }

    private fun arrayOrSingle(el: JsonElement?): List<JsonObject> = when (el) {
        is JsonArray -> el.mapNotNull { it as? JsonObject }
        is JsonObject -> listOf(el)
        else -> emptyList()
    }

    private fun extractTextOrName(el: JsonElement?): String = when (el) {
        is JsonPrimitive -> el.contentOrNull.orEmpty().trim()
        is JsonObject -> (el.text("#text") ?: el.text("name") ?: "").trim()
        else -> ""
    }

    private fun firstMbid(obj: JsonObject?, arrKey: String, scalarKey: String): String? {
        if (obj == null) return null
        val fromArr = (obj[arrKey] as? JsonArray)?.firstNotNullOfOrNull {
            (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotBlank)
        }
        return fromArr ?: obj.text(scalarKey)?.trim()?.takeIf(String::isNotBlank)
    }

    private fun JsonObject.text(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull
}
