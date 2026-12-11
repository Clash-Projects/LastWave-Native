package com.lastwave.app.data.scrobbler

import android.util.Log
import com.lastwave.app.data.repository.HomeAlbum
import com.lastwave.app.data.repository.HomeArtistItem
import com.lastwave.app.data.repository.HomeStats
import com.lastwave.app.data.repository.HomeTrack
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.CacheControl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

data class ExtraStatsPage(
    val tracks: List<HomeTrack>,
    val nowPlaying: HomeTrack? = null,
    val page: Int = 1,
    val totalPages: Int = 1,
    val cursor: Long? = null,
    val totalScrobbles: Long = 0L,
    val albums: List<HomeAlbum> = emptyList(),
)

data class ExtraStatsData(
    val stats: HomeStats,
    val recent: List<HomeTrack>,
    val nowPlaying: HomeTrack?,
    val topTracks: List<HomeTrack>,
    val topTracks7Days: List<HomeTrack>,
    val topTracks30Days: List<HomeTrack>,
    val topArtists: List<HomeArtistItem>,
    val topAlbums: List<HomeAlbum>,
    val warning: String? = null,
    val username: String? = null,
    val page: Int = 1,
    val totalPages: Int = 1,
    val cursor: Long? = null,
)

/** Provider reads share the submission clients' signing and rate limiters. No Last.fm key is used. */
@Singleton
class ExtraStatsRepository @Inject constructor(
    private val listenBrainz: ListenBrainzClient,
    private val libreFm: LibreFmClient,
) {
    private data class CachedStats(val data: ExtraStatsData, val cachedAtMs: Long, val stamp: Long)
    private val statsCache = ConcurrentHashMap<String, CachedStats>()
    private val inFlight = ConcurrentHashMap<String, Deferred<Result<ExtraStatsData>>>()
    private val requestScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val requestMutex = Mutex()
    private val brainzArtistsCache = ConcurrentHashMap<String, Pair<List<HomeArtistItem>, Long>>()

    private fun accountCacheKey(service: ExtraService, account: ScrobblerAccount): String =
        "${service.name}|${account.user}|${account.server}|${account.credential.hashCode()}"

    fun invalidate(service: ExtraService? = null) {
        if (service == null) {
            statsCache.clear()
            brainzArtistsCache.clear()
        } else {
            statsCache.keys.removeAll { it.startsWith("${service.name}|") }
            if (service == ExtraService.LISTENBRAINZ) brainzArtistsCache.clear()
        }
    }

    fun cachedStats(service: ExtraService, account: ScrobblerAccount): ExtraStatsData? =
        if (!account.connected) null else statsCache[accountCacheKey(service, account)]?.data

    suspend fun fetchFresh(service: ExtraService, account: ScrobblerAccount): Result<ExtraStatsData> {
        return fetch(service, account, forceRefresh = true)
    }

    suspend fun fetch(service: ExtraService, account: ScrobblerAccount, forceRefresh: Boolean = false): Result<ExtraStatsData> =
        fetchStats(service, account, forceRefresh)

    // Generators need taste samples, not the dashboard's 1000-item rankings and activity totals.
    suspend fun fetchBrainzTaste(account: ScrobblerAccount): Result<ExtraStatsData> {
        val saved = statsCache[accountCacheKey(ExtraService.LISTENBRAINZ, account)]
        if (saved != null && saved.stamp == ExtraScrobbleStamp.version.get() &&
            System.currentTimeMillis() - saved.cachedAtMs < STATS_CACHE_TTL_MS
        ) return Result.success(saved.data)
        return fetchStats(ExtraService.LISTENBRAINZ, account, tasteOnly = true)
    }

    private suspend fun fetchStats(
        service: ExtraService,
        account: ScrobblerAccount,
        forceRefresh: Boolean = false,
        tasteOnly: Boolean = false,
    ): Result<ExtraStatsData> {
        if (!account.connected) {
            return Result.failure(IOException("Connect ${service.displayName} to load stats."))
        }
        val stamp = ExtraScrobbleStamp.version.get()
        val key = accountCacheKey(service, account) + if (tasteOnly) "|taste" else ""
        val nowMs = System.currentTimeMillis()
        statsCache[key]?.takeIf { !forceRefresh && it.stamp == stamp && nowMs - it.cachedAtMs < STATS_CACHE_TTL_MS }?.let {
            return Result.success(it.data)
        }
        val deferred = requestMutex.withLock {
            inFlight[key]?.takeUnless { it.isCompleted } ?: requestScope.async(start = CoroutineStart.LAZY) {
                result(service) {
                    require(account.connected) { "Connect ${service.displayName} to load stats." }
                    when (service) {
                        ExtraService.LIBREFM -> libreStats(account)
                        ExtraService.LISTENBRAINZ -> {
                            val resolved = resolveBrainzUser(account)
                            if (tasteOnly) brainzTaste(resolved) else brainzStats(resolved)
                        }
                    }
                }.also { res ->
                    res.getOrNull()?.let { data ->
                        statsCache[key] = CachedStats(data, System.currentTimeMillis(), stamp)
                    }
                }.recoverCatching { error ->
                    statsCache[key]?.data?.copy(warning = "Showing saved ${service.displayName} stats. Refresh to try again.")
                        ?: throw error
                }
            }.also { pending ->
                inFlight[key] = pending
                pending.invokeOnCompletion { inFlight.remove(key, pending) }
            }
        }
        return deferred.await()
    }

    suspend fun fetchBrainzTopArtists(
        account: ScrobblerAccount,
        range: String = "all_time",
        count: Int = 30,
    ): List<HomeArtistItem> {
        if (!account.connected) return emptyList()
        val resolved = runCatching { resolveBrainzUser(account) }.getOrNull() ?: return emptyList()
        val cacheKey = "${accountCacheKey(ExtraService.LISTENBRAINZ, resolved)}|$range|$count"
        val nowMs = System.currentTimeMillis()
        brainzArtistsCache[cacheKey]?.takeIf { nowMs - it.second < STATS_CACHE_TTL_MS }?.let { return it.first }
        val payload = runCatching {
            brainz(
                resolved,
                "1/stats/user/${userPath(resolved)}/artists",
                mapOf("range" to range, "count" to count.toString()),
                stats = true,
            )
        }.getOrNull() ?: return emptyList()
        val artists = payload.items("artists").mapNotNull { item ->
            val name = item.text("artist_name")?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            HomeArtistItem(
                name = name,
                playCount = item.number("listen_count") ?: 0L,
                mbid = item.firstMbid("artist_mbids", "artist_mbid"),
            )
        }
        if (artists.isNotEmpty()) {
            brainzArtistsCache[cacheKey] = artists to nowMs
        }
        return artists
    }

    fun cachedBrainzStats(account: ScrobblerAccount): ExtraStatsData? =
        statsCache[accountCacheKey(ExtraService.LISTENBRAINZ, account)]?.data
            ?: statsCache[accountCacheKey(ExtraService.LISTENBRAINZ, account) + "|taste"]?.data

    suspend fun fetchBrainzTopTracks(
        account: ScrobblerAccount,
        range: String = "all_time",
        count: Int = 50,
    ): List<HomeTrack> {
        if (!account.connected) return emptyList()
        return result(ExtraService.LISTENBRAINZ) {
            val resolved = resolveBrainzUser(account)
            val payload = try {
                brainz(
                    resolved,
                    "1/stats/user/${userPath(resolved)}/recordings",
                    mapOf("range" to range, "count" to count.coerceIn(1, 1000).toString()),
                    stats = true,
                )
            } catch (error: Exception) {
                currentCoroutineContext().ensureActive()
                null
            }
            val ranked = payload?.items("recordings").orEmpty().mapNotNull { item ->
                brainzTrack(item, item.number("listen_count")?.toInt() ?: 0)
            }
            if (ranked.isNotEmpty()) return@result ranked
            val recent = brainzRecent(resolved, 1, null).tracks
            val days = when (range) {
                "week" -> 7
                "month" -> 30
                "quarter" -> 90
                "half_yearly" -> 180
                "year" -> 365
                else -> null
            }
            rankTracks(if (days == null) recent else within(recent, days)).take(count)
        }.getOrDefault(emptyList())
    }

    suspend fun fetchRecent(
        service: ExtraService,
        account: ScrobblerAccount,
        page: Int = 1,
        before: Long? = null,
    ): Result<ExtraStatsPage> = result(service) {
        require(account.connected)
        when (service) {
            ExtraService.LIBREFM -> libreRecent(account, page)
            ExtraService.LISTENBRAINZ -> brainzRecent(resolveBrainzUser(account), page, before)
        }
    }

    private suspend fun <T> result(service: ExtraService, block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (error: Exception) {
        currentCoroutineContext().ensureActive()
        // Exceptions from network libraries can contain URLs/headers. Never log them or return their text.
        Log.w("ExtraStats", "${service.name} stats failed (${error.javaClass.simpleName})")
        Result.failure(IOException("Couldn't load ${service.displayName} stats. Check your connection and account, then retry."))
    }

    private fun ApiResponse?.bodyOrThrow(service: String, operation: String, noContent: Boolean = false): JsonObject? {
        if (this == null) throw IOException("$service $operation network failure")
        if (code == 204 && noContent) return null
        if (!successful || body == null) {
            Log.w("ExtraStats", "$service $operation HTTP $code")
            throw IOException("$service $operation HTTP $code")
        }
        if ("error" in body) {
            val errorCode = body.number("error") ?: body.obj("error")?.number("code") ?: 0L
            Log.w("ExtraStats", "$service $operation API error $errorCode")
            throw IOException("$service $operation API error")
        }
        return body
    }

    private suspend fun libre(account: ScrobblerAccount, method: String, period: String = "overall", page: Int = 1): JsonObject {
        require(account.user.isNotBlank())
        return libreFm.call(normalizeServer(account.server, LibreFmClient.DEFAULT_SERVER), mapOf(
            "method" to method, "user" to account.user, "sk" to account.credential,
            "period" to period, "page" to page.toString(), "limit" to "100",
        )).bodyOrThrow("Libre.fm", method)!!
    }

    private suspend fun libreRecent(account: ScrobblerAccount, page: Int): ExtraStatsPage {
        val root = libre(account, "user.getRecentTracks", page = page).obj("recenttracks")
            ?: throw IOException("Missing recenttracks")
        val rawItems = root.items("track")
        if ("track" !in root && root.text("#text") != "") throw IOException("Missing track list")
        val items = rawItems.mapNotNull(::libreTrack)
        val attr = root.obj("@attr") ?: root
        return ExtraStatsPage(
            tracks = items.filterNot { it.isNowPlaying }, nowPlaying = items.firstOrNull { it.isNowPlaying },
            page = page, totalPages = (attr.number("totalPages")?.toInt() ?: page).coerceAtLeast(page),
            totalScrobbles = attr.number("total") ?: 0L,
            albums = rankAlbums(rawItems.filter { it.obj("@attr")?.text("nowplaying") != "true" }.mapNotNull { item ->
                artist(item["album"]).takeIf(String::isNotBlank)?.let { Triple(it, artist(item["artist"]), image(item)) }
            }),
        )
    }

    private suspend fun libreStats(account: ScrobblerAccount): ExtraStatsData {
        val recent = libreRecent(account, 1)
        val warnings = mutableSetOf<String>()
        suspend fun optional(method: String, period: String = "overall", root: String): JsonObject? = try {
            val payload = libre(account, method, period).obj(root) ?: throw IOException("Missing $root")
            val listKey = when (root) { "toptracks" -> "track"; "topartists" -> "artist"; "topalbums" -> "album"; else -> null }
            if (listKey != null && listKey !in payload && payload.text("#text") != "") throw IOException("Missing list")
            payload
        } catch (error: Exception) {
            currentCoroutineContext().ensureActive()
            Log.w("ExtraStats", "LIBREFM $method response failed (${error.javaClass.simpleName})")
            warnings += "Some Libre.fm rankings are unavailable; fallback rankings use the latest 100 listens."
            null
        }
        val info = optional("user.getInfo", root = "user")
        val tracks = optional("user.getTopTracks", root = "toptracks")
        val artists = optional("user.getTopArtists", root = "topartists")
        // GNU FM does not implement user.getTopAlbums on every server.
        val albums = optional("user.getTopAlbums", root = "topalbums")
        val week = optional("user.getTopTracks", "7day", "toptracks")
        val month = optional("user.getTopTracks", "1month", "toptracks")
        val top = tracks?.items("track")?.mapNotNull(::libreTrack) ?: rankTracks(recent.tracks)
        val topArtists = artists?.items("artist")?.mapNotNull { item ->
            item.text("name")?.takeIf(String::isNotBlank)?.let { HomeArtistItem(it, item.number("playcount") ?: 0L, image(item)) }
        } ?: rankArtists(recent.tracks)
        val albumSamples = recent.albums
        val topAlbums = albums?.items("album")?.mapNotNull { item ->
            val name = item.text("name")?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            HomeAlbum(name, artist(item["artist"]), image(item), item.number("playcount") ?: 0L)
        } ?: albumSamples
        return ExtraStatsData(
            stats = HomeStats(
                info?.number("playcount") ?: recent.totalScrobbles.takeIf { it > 0L } ?: recent.tracks.size.toLong(),
                info?.number("track_count") ?: tracks.total("total") ?: top.size.toLong(),
                info?.number("artist_count") ?: artists.total("total") ?: topArtists.size.toLong(),
                info?.number("album_count") ?: albums.total("total") ?: topAlbums.size.toLong(), image(info),
            ),
            recent = recent.tracks, nowPlaying = recent.nowPlaying, topTracks = top,
            topTracks7Days = week?.items("track")?.mapNotNull(::libreTrack) ?: rankTracks(within(recent.tracks, 7)),
            topTracks30Days = month?.items("track")?.mapNotNull(::libreTrack) ?: rankTracks(within(recent.tracks, 30)),
            topArtists = topArtists, topAlbums = topAlbums, warning = warnings.joinToString(" ").ifBlank { null },
            totalPages = recent.totalPages, username = account.user,
        )
    }

    private suspend fun resolveBrainzUser(account: ScrobblerAccount): ScrobblerAccount {
        if (account.user.isNotBlank()) return account
        val root = brainz(account, "1/validate-token") ?: throw IOException("Missing account")
        require(root.text("valid") == "true")
        val user = root.text("user_name")?.takeIf(String::isNotBlank) ?: throw IOException("Missing username")
        return account.copy(user = user)
    }

    private suspend fun brainz(account: ScrobblerAccount, path: String, params: Map<String, String> = emptyMap(), stats: Boolean = false): JsonObject? {
        val url = normalizeServer(account.server, ListenBrainzClient.DEFAULT_SERVER).toHttpUrl().newBuilder()
            .addEncodedPathSegments(path).apply { params.forEach { (k, v) -> addQueryParameter(k, v) } }.build()
        val root = listenBrainz.call(Request.Builder().url(url).header("Authorization", "Token ${account.credential}")
            .cacheControl(CacheControl.FORCE_NETWORK).build()).bodyOrThrow("ListenBrainz", path.substringAfterLast('/'), stats)
        if (root == null || path == "1/validate-token") return root
        return root.obj("payload") ?: throw IOException("Missing payload")
    }

    private fun userPath(account: ScrobblerAccount) = account.user.toHttpPathSegment()
    private fun String.toHttpPathSegment(): String = "https://localhost/".toHttpUrl().newBuilder().addPathSegment(this).build().encodedPath.removePrefix("/")

    private suspend fun brainzRecent(account: ScrobblerAccount, page: Int, before: Long?, count: Int = 1000): ExtraStatsPage {
        val payload = brainz(account, "1/user/${userPath(account)}/listens", buildMap {
            put("count", count.toString())
            if (before != null) put("max_ts", before.toString())
        })!!
        if (payload["listens"] !is JsonArray) throw IOException("Missing listens array")
        val rawItems = payload.items("listens")
        val tracks = rawItems.mapNotNull(::brainzListen)
        val cursor = tracks.mapNotNull { it.timestampMillis?.div(1000) }.minOrNull()
        return ExtraStatsPage(tracks, page = page, totalPages = if (tracks.size >= count && cursor != null) page + 1 else page, cursor = cursor,
            albums = rankAlbums(rawItems.mapNotNull { it.obj("track_metadata") }.mapNotNull { metadata ->
                val releaseName = metadata.text("release_name")?.takeIf(String::isNotBlank) ?: return@mapNotNull null
                val caa = metadata.text("caa_release_mbid")
                    ?: metadata.obj("mbid_mapping")?.text("caa_release_mbid")
                    ?: metadata.obj("mbid_mapping")?.text("release_mbid")
                    ?: metadata.obj("additional_info")?.text("release_mbid")
                Triple(releaseName, metadata.text("artist_name").orEmpty(), caaUrl(caa))
            }))
    }

    private suspend fun brainzTaste(account: ScrobblerAccount): ExtraStatsData = coroutineScope {
        val recentRequest = async {
            withTimeoutOrNull(8_000L) {
                result(ExtraService.LISTENBRAINZ) { brainzRecent(account, 1, null, count = 100) }.getOrNull()
            }
        }
        val tracksRequest = async {
            withTimeoutOrNull(4_000L) {
                result(ExtraService.LISTENBRAINZ) {
                    brainz(account, "1/stats/user/${userPath(account)}/recordings",
                        mapOf("range" to "all_time", "count" to "50"), stats = true)
                        ?.items("recordings").orEmpty().mapNotNull { item ->
                            brainzTrack(item, item.number("listen_count")?.toInt() ?: 0)
                        }
                }.getOrDefault(emptyList())
            }.orEmpty()
        }
        val artistsRequest = async {
            withTimeoutOrNull(4_000L) { fetchBrainzTopArtists(account) }.orEmpty()
        }
        val recentResult = recentRequest.await()
        val rankedTracks = tracksRequest.await()
        val rankedArtists = artistsRequest.await()
        if (recentResult == null && rankedTracks.isEmpty() && rankedArtists.isEmpty()) {
            throw IOException("ListenBrainz taste unavailable")
        }
        val recent = recentResult ?: ExtraStatsPage(emptyList())
        val tracks = rankedTracks.ifEmpty { rankTracks(recent.tracks) }
        val artists = rankedArtists.ifEmpty { rankArtists(recent.tracks) }
        ExtraStatsData(
            stats = HomeStats(recent.tracks.size.toLong(), tracks.size.toLong(), artists.size.toLong(), recent.albums.size.toLong()),
            recent = recent.tracks,
            nowPlaying = null,
            topTracks = tracks,
            topTracks7Days = rankTracks(within(recent.tracks, 7)),
            topTracks30Days = rankTracks(within(recent.tracks, 30)),
            topArtists = artists,
            topAlbums = recent.albums,
            username = account.user,
        )
    }

    private suspend fun brainzStats(account: ScrobblerAccount): ExtraStatsData = coroutineScope {
        val warnings = java.util.Collections.synchronizedSet(mutableSetOf<String>())
        val path = userPath(account)
        suspend fun optional(endpointPath: String, stats: Boolean = false): JsonObject? = try {
            val payload = withTimeout(6_000L) { brainz(account, endpointPath, if (stats) buildMap {
                put("range", "all_time")
                if (!endpointPath.endsWith("listening-activity")) put("count", "1000")
            } else emptyMap(), stats) }
            if (payload != null) {
                val key = when (val endpoint = endpointPath.substringAfterLast('/')) {
                    "listen-count" -> "count"
                    "playing-now" -> "listens"
                    "listening-activity" -> "listening_activity"
                    else -> endpoint
                }
                if (key == "count") {
                    if (payload.number(key) == null) throw IOException("Missing count")
                } else if (payload[key] !is JsonArray) throw IOException("Missing stats array")
            }
            payload
        } catch (error: Exception) {
            currentCoroutineContext().ensureActive()
            Log.w("ExtraStats", "LISTENBRAINZ ${endpointPath.substringAfterLast('/')} response failed (${error.javaClass.simpleName})")
            warnings += "Some ListenBrainz rankings are temporarily unavailable."
            null
        }
        val recentDeferred = async {
            withTimeoutOrNull(15_000L) { brainzRecent(account, 1, null, count = 1000) }
                ?: throw IOException("ListenBrainz listens timed out")
        }
        val recordingsDeferred = async { optional("1/stats/user/$path/recordings", true) }
        val artistsDeferred = async { optional("1/stats/user/$path/artists", true) }
        val releasesDeferred = async { optional("1/stats/user/$path/releases", true) }
        val activityDeferred = async { optional("1/stats/user/$path/listening-activity", true) }
        val countDeferred = async { optional("1/user/$path/listen-count")?.number("count") }
        val nowDeferred = async { optional("1/user/$path/playing-now")?.items("listens")?.firstOrNull()?.let(::brainzListen)?.copy(isNowPlaying = true) }

        val recent = recentDeferred.await()
        val recordings = recordingsDeferred.await()
        val artists = artistsDeferred.await()
        val releases = releasesDeferred.await()
        val activity = activityDeferred.await()
        val count = countDeferred.await()
        val now = nowDeferred.await()

        val activityCount = activity?.items("listening_activity")?.sumOf { it.number("listen_count") ?: 0L } ?: 0L
        val totalScrobbles = maxOf(count ?: 0L, activityCount, recent.tracks.size.toLong())

        val releaseArtworkByName = HashMap<String, String>()
        recent.albums.forEach { album ->
            val art = album.artworkUrl
            if (!art.isNullOrBlank()) {
                releaseArtworkByName["${album.artist}|${album.name}".lowercase()] = art
            }
        }
        val releasesList = releases?.items("releases")?.mapNotNull { item ->
            val name = item.text("release_name")?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            val artistName = item.text("artist_name").orEmpty()
            val art = caaUrl(item.text("caa_release_mbid"))
                ?: releaseArtworkByName["$artistName|$name".lowercase()]
            if (!art.isNullOrBlank()) {
                releaseArtworkByName["$artistName|$name".lowercase()] = art
            }
            HomeAlbum(name, artistName, art, item.number("listen_count") ?: 0L)
        }

        val topRaw = recordings?.items("recordings")?.mapNotNull { item ->
            val t = brainzTrack(item, item.number("listen_count")?.toInt() ?: 0) ?: return@mapNotNull null
            val art = t.artworkUrl ?: t.album.takeIf(String::isNotBlank)?.let { releaseArtworkByName["${t.artist}|$it".lowercase()] }
            if (art != null) t.copy(artworkUrl = art) else t
        }
        val topArtistsRaw = artists?.items("artists")?.mapNotNull { item ->
            item.text("artist_name")?.takeIf(String::isNotBlank)?.let {
                HomeArtistItem(
                    name = it,
                    playCount = item.number("listen_count") ?: 0L,
                    mbid = item.firstMbid("artist_mbids", "artist_mbid"),
                )
            }
        }

        // After Last.fm -> ListenBrainz imports, listen-count updates immediately while Spark batch
        // stats can lag for hours/days. When stats are missing or severely behind, page deeper
        // through /listens (up to 4,000) so track/artist/album rankings aren't artificially truncated.
        val sparkPlaySum = topRaw?.sumOf { it.playCount.toLong() } ?: 0L
        val reportedRecCount = recordings?.number("total_recording_count") ?: 0L
        val sparkLagging = topRaw == null || topArtistsRaw == null || releasesList == null ||
            (totalScrobbles > recent.tracks.size && sparkPlaySum < (totalScrobbles * 7L) / 10L &&
                reportedRecCount <= topRaw.size.toLong())
        val sampledTracks = ArrayList(recent.tracks)
        val sampledAlbums = ArrayList(recent.albums)
        if (sparkLagging && recent.tracks.size >= 1000 && recent.cursor != null) {
            var nextCursor = recent.cursor
            for (extraPage in 2..4) {
                val cursorTs = nextCursor ?: break
                val page = withTimeoutOrNull(8_000L) {
                    runCatching { brainzRecent(account, extraPage, cursorTs, count = 1000) }.getOrNull()
                } ?: break
                if (page.tracks.isEmpty()) break
                sampledTracks += page.tracks
                if (page.cursor == null || page.cursor >= cursorTs) break
                nextCursor = page.cursor
                if (page.tracks.size < 1000) break
            }
        }

        val fallbackTracks = rankTracks(sampledTracks)
        val fallbackArtists = rankArtists(sampledTracks)
        val fallbackAlbums = if (sampledTracks.size == recent.tracks.size) recent.albums else rankAlbums(
            sampledTracks.mapNotNull { t -> t.album.takeIf(String::isNotBlank)?.let { Triple(it, t.artist, t.artworkUrl) } },
        )

        val top = if (topRaw == null || (topRaw.sumOf { it.playCount.toLong() } < sampledTracks.size.toLong() && fallbackTracks.size > topRaw.size)) {
            fallbackTracks
        } else topRaw
        val topArtists = if (topArtistsRaw == null || (topArtistsRaw.sumOf { it.playCount } < sampledTracks.size.toLong() && fallbackArtists.size > topArtistsRaw.size)) {
            fallbackArtists
        } else topArtistsRaw
        val topAlbums = if (releasesList == null || (releasesList.sumOf { it.playCount } < sampledAlbums.sumOf { it.playCount } && fallbackAlbums.size > releasesList.size)) {
            fallbackAlbums
        } else releasesList

        val finalTotalScrobbles = maxOf(totalScrobbles, sampledTracks.size.toLong())
        val allSampledHaveDuration = sampledTracks.isNotEmpty() &&
            finalTotalScrobbles <= sampledTracks.size.toLong() &&
            sampledTracks.all { it.durationMs > 0L }
        val knownDurationSec = if (allSampledHaveDuration) {
            sampledTracks.sumOf { it.durationMs.coerceAtLeast(0L) } / 1_000L
        } else null
        // ListenBrainz calendar weeks/months are not rolling 7/30-day windows.
        ExtraStatsData(
            HomeStats(
                scrobbles = finalTotalScrobbles,
                trackCount = maxOf(recordings?.number("total_recording_count") ?: 0L, top.size.toLong()),
                artistCount = maxOf(artists?.number("total_artist_count") ?: 0L, topArtists.size.toLong()),
                albumCount = maxOf(releases?.number("total_release_count") ?: 0L, topAlbums.size.toLong()),
                knownListeningSeconds = knownDurationSec,
            ),
            recent.tracks, now, top, rankTracks(within(sampledTracks, 7)), rankTracks(within(sampledTracks, 30)),
            topArtists, topAlbums, warnings.joinToString(" ").ifBlank { null }, username = account.user, totalPages = recent.totalPages, cursor = recent.cursor,
        )
    }

    private fun libreTrack(item: JsonObject): HomeTrack? {
        val name = item.text("name")?.takeIf(String::isNotBlank) ?: return null
        val who = artist(item["artist"])
        return HomeTrack(name, who, image(item), item.obj("date")?.number("uts")?.times(1000), item.number("playcount")?.toInt() ?: 0,
            item.obj("@attr")?.text("nowplaying") == "true")
    }

    private fun brainzListen(item: JsonObject): HomeTrack? {
        val metadata = item.obj("track_metadata") ?: return null
        return brainzTrack(metadata, 0)?.copy(timestampMillis = item.number("listened_at")?.times(1000))
    }

    private fun brainzTrack(item: JsonObject, count: Int): HomeTrack? {
        val name = item.text("track_name")?.takeIf(String::isNotBlank) ?: return null
        val info = item.obj("additional_info")
        val mapping = item.obj("mbid_mapping")
        val album = item.text("release_name").orEmpty()
        val durationMs = info?.number("duration_ms")
            ?: info?.number("duration")?.times(1_000L)
            ?: mapping?.number("recording_ms")
            ?: 0L
        val caaMbid = item.text("caa_release_mbid")
            ?: mapping?.text("caa_release_mbid")
            ?: mapping?.text("release_mbid")
            ?: info?.text("release_mbid")
        val artistMbid = item.firstMbid("artist_mbids", "artist_mbid")
            ?: mapping?.firstMbid("artist_mbids", "artist_mbid")
            ?: info?.firstMbid("artist_mbids", "artist_mbid")
        return HomeTrack(
            name = name,
            artist = item.text("artist_name").orEmpty(),
            artworkUrl = caaUrl(caaMbid),
            timestampMillis = null,
            playCount = count,
            album = album,
            durationMs = durationMs.coerceAtLeast(0L),
            artistMbid = artistMbid,
        )
    }

    private fun caaUrl(mbid: String?): String? =
        mbid?.trim()?.takeIf { it.isNotBlank() && it.length >= 32 }?.let { "https://coverartarchive.org/release/$it/front-250" }

    private fun JsonObject.firstMbid(arrayKey: String, scalarKey: String): String? {
        val arr = (this[arrayKey] as? JsonArray)?.firstNotNullOfOrNull {
            (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotBlank)
        }
        return arr ?: text(scalarKey)?.trim()?.takeIf(String::isNotBlank)
    }

    companion object {
        private const val STATS_CACHE_TTL_MS = 120_000L
    }

    private fun rankTracks(tracks: List<HomeTrack>) = tracks.groupBy { it.key }.values
        .map { it.first().copy(playCount = it.size, timestampMillis = null) }.sortedByDescending { it.playCount }
    private fun rankArtists(tracks: List<HomeTrack>) = tracks.filter { it.artist.isNotBlank() }.groupBy { it.artist }
        .map { (artist, tracks) -> HomeArtistItem(artist, tracks.size.toLong()) }.sortedByDescending { it.playCount }
    private fun rankAlbums(samples: List<Triple<String, String, String?>>) = samples.groupBy { it.first to it.second }.map { (_, items) ->
        HomeAlbum(items.first().first, items.first().second, items.first().third, items.size.toLong())
    }.sortedByDescending { it.playCount }
    private fun within(tracks: List<HomeTrack>, days: Int): List<HomeTrack> {
        val cutoff = System.currentTimeMillis() - days * 86_400_000L
        return tracks.filter { (it.timestampMillis ?: 0L) >= cutoff }
    }
    private fun artist(value: JsonElement?): String = (value as? JsonPrimitive)?.contentOrNull
        ?: (value as? JsonObject)?.let { it.text("name") ?: it.text("#text") }.orEmpty()
    private fun image(obj: JsonObject?): String? = obj?.items("image")?.mapNotNull { it.text("#text") }?.lastOrNull {
        it.isNotBlank() && !it.contains("2a96cbd8b46e442fc41c2b86b821562f")
    }
    private fun JsonObject.obj(key: String) = this[key] as? JsonObject
    private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.number(key: String) = text(key)?.toLongOrNull()
    private fun JsonObject?.total(key: String): Long? = this?.let { (it.obj("@attr") ?: it).number(key) }
    private fun JsonObject.items(key: String): List<JsonObject> = when (val value = this[key]) {
        is JsonArray -> value.mapNotNull { it as? JsonObject }
        is JsonObject -> listOf(value)
        else -> emptyList()
    }
}
