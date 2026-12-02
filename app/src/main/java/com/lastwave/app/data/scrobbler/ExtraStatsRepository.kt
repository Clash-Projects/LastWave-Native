package com.lastwave.app.data.scrobbler

import android.util.Log
import com.lastwave.app.data.repository.HomeAlbum
import com.lastwave.app.data.repository.HomeArtistItem
import com.lastwave.app.data.repository.HomeStats
import com.lastwave.app.data.repository.HomeTrack
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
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
    suspend fun fetch(service: ExtraService, account: ScrobblerAccount): Result<ExtraStatsData> = result(service) {
        require(account.connected) { "Connect ${service.displayName} to load stats." }
        when (service) {
            ExtraService.LIBREFM -> libreStats(account)
            ExtraService.LISTENBRAINZ -> brainzStats(resolveBrainzUser(account))
        }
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

    private suspend fun brainzRecent(account: ScrobblerAccount, page: Int, before: Long?): ExtraStatsPage {
        val payload = brainz(account, "1/user/${userPath(account)}/listens", buildMap {
            put("count", "1000")
            if (before != null) put("max_ts", before.toString())
        })!!
        if (payload["listens"] !is JsonArray) throw IOException("Missing listens array")
        val rawItems = payload.items("listens")
        val tracks = rawItems.mapNotNull(::brainzListen)
        val cursor = tracks.mapNotNull { it.timestampMillis?.div(1000) }.minOrNull()
        return ExtraStatsPage(tracks, page = page, totalPages = if (tracks.size >= 1000 && cursor != null) page + 1 else page, cursor = cursor,
            albums = rankAlbums(rawItems.mapNotNull { it.obj("track_metadata") }.mapNotNull { metadata ->
                metadata.text("release_name")?.takeIf(String::isNotBlank)?.let { Triple(it, metadata.text("artist_name").orEmpty(), null) }
            }))
    }

    private suspend fun brainzStats(account: ScrobblerAccount): ExtraStatsData {
        val recent = brainzRecent(account, 1, null)
        val warnings = mutableSetOf<String>()
        suspend fun optional(path: String, stats: Boolean = false): JsonObject? = try {
            val payload = brainz(account, path, if (stats) buildMap {
                put("range", "all_time")
                if (!path.endsWith("listening-activity")) put("count", "100")
            } else emptyMap(), stats)
            if (payload == null) warnings += "ListenBrainz is still calculating stats; fallback rankings use the latest 1,000 listens."
            else {
                val key = when (val endpoint = path.substringAfterLast('/')) {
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
            Log.w("ExtraStats", "LISTENBRAINZ ${path.substringAfterLast('/')} response failed (${error.javaClass.simpleName})")
            warnings += "Some ListenBrainz stats are unavailable; fallback rankings use the latest 1,000 listens."
            null
        }
        val path = userPath(account)
        val recordings = optional("1/stats/user/$path/recordings", true)
        val artists = optional("1/stats/user/$path/artists", true)
        val releases = optional("1/stats/user/$path/releases", true)
        val activity = optional("1/stats/user/$path/listening-activity", true)
        val count = optional("1/user/$path/listen-count")?.number("count")
        val now = optional("1/user/$path/playing-now")?.items("listens")?.firstOrNull()?.let(::brainzListen)?.copy(isNowPlaying = true)
        if (recent.totalPages > 1) warnings += "Rolling rankings use the latest 1,000 listens."
        val top = recordings?.items("recordings")?.mapNotNull { item -> brainzTrack(item, item.number("listen_count")?.toInt() ?: 0) }
            ?: rankTracks(recent.tracks)
        val topArtists = artists?.items("artists")?.mapNotNull { item ->
            item.text("artist_name")?.takeIf(String::isNotBlank)?.let { HomeArtistItem(it, item.number("listen_count") ?: 0L) }
        } ?: rankArtists(recent.tracks)
        val topAlbums = releases?.items("releases")?.mapNotNull { item ->
            item.text("release_name")?.takeIf(String::isNotBlank)?.let { HomeAlbum(it, item.text("artist_name").orEmpty(), playCount = item.number("listen_count") ?: 0L) }
        } ?: recent.albums
        // ListenBrainz calendar weeks/months are not rolling 7/30-day windows.
        return ExtraStatsData(
            HomeStats(maxOf(count ?: 0L, activity?.items("listening_activity")?.sumOf { it.number("listen_count") ?: 0L } ?: 0L, recent.tracks.size.toLong()),
                recordings?.number("total_recording_count") ?: top.size.toLong(),
                artists?.number("total_artist_count") ?: topArtists.size.toLong(),
                releases?.number("total_release_count") ?: topAlbums.size.toLong()),
            recent.tracks, now, top, rankTracks(within(recent.tracks, 7)), rankTracks(within(recent.tracks, 30)),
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
        return HomeTrack(name, item.text("artist_name").orEmpty(), null, null, count)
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
