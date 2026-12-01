package com.lastwave.wear.network

import android.util.Log
import com.lastwave.core.sync.WearTrackItem
import com.lastwave.core.sync.WearYtAuthPayload
import com.lastwave.wear.data.WearPreferences
import com.lastwave.wear.data.WearRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

private const val TAG = "WatchInnerTubeClient"

data class ResolvedWatchStream(
    val url: String,
    val mimeType: String? = null,
    val requestHeaders: Map<String, String> = emptyMap(),
    val bitrateKbps: Int? = null,
    val audioCodec: String? = null,
    val expiresAtEpochMs: Long = 0L,
)

private data class WatchPlayerClient(
    val name: String,
    val id: String,
    val version: String,
    val apiKey: String,
    val userAgent: String,
    val osName: String? = null,
    val osVersion: String? = null,
    val deviceMake: String? = null,
    val deviceModel: String? = null,
    val androidSdkVersion: String? = null,
)

/**
 * Lightweight, pure-OkHttp YouTube Music InnerTube client for standalone Wear OS
 * playback, search, Up Next radio, playlist browsing, and likes over Wi-Fi/LTE.
 *
 * Strictly uses no-cipher, no-PO-token audio clients (ANDROID_VR, VISIONOS,
 * ANDROID_TESTSUITE, TVHTML5) paired with <= 512 KB chunked range requests;
 * never uses IOS-family clients for audio.
 */
class WatchInnerTubeClient(
    private val okHttpClient: OkHttpClient,
    private val preferences: WearPreferences,
    private val repository: WearRepository,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val apiClient = okHttpClient.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(18, TimeUnit.SECONDS)
        .build()

    private val visitorMutex = Mutex()
    @Volatile private var cachedVisitorData: String? = null
    @Volatile private var cachedWebVersion: String = FALLBACK_WEB_VERSION
    @Volatile private var cachedWebKey: String = FALLBACK_WEB_KEY
    @Volatile private var lastVisitorAttemptMs: Long = 0L

    private val streamCache = ConcurrentHashMap<String, ResolvedWatchStream>()

    fun isYouTubeVideoId(id: String?): Boolean =
        !id.isNullOrBlank() && VIDEO_ID_REGEX.matches(id)

    suspend fun resolveAudioStream(videoId: String): ResolvedWatchStream? = withContext(Dispatchers.IO) {
        if (!isYouTubeVideoId(videoId)) return@withContext null

        val now = System.currentTimeMillis()
        streamCache[videoId]?.let { cached ->
            if (cached.expiresAtEpochMs - now > URL_EXPIRY_MARGIN_MS) {
                return@withContext cached
            }
            streamCache.remove(videoId, cached)
        }

        val visitorData = ensureVisitorData()
        for (client in AUDIO_CLIENTS) {
            val resolved = runCatching {
                resolveWithClient(videoId, client, visitorData)
            }.onFailure { e ->
                Log.w(TAG, "Client ${client.name} failed for $videoId: ${e.message}")
            }.getOrNull()

            if (resolved != null) {
                streamCache[videoId] = resolved
                return@withContext resolved
            }
        }
        null
    }

    private fun resolveWithClient(
        videoId: String,
        client: WatchPlayerClient,
        visitorData: String?,
    ): ResolvedWatchStream? {
        val clientObj = buildJsonObject {
            put("clientName", client.name)
            put("clientVersion", client.version)
            put("hl", "en")
            put("gl", "US")
            if (!visitorData.isNullOrBlank()) put("visitorData", visitorData)
            client.osName?.let { put("osName", it) }
            client.osVersion?.let { put("osVersion", it) }
            client.deviceMake?.let { put("deviceMake", it) }
            client.deviceModel?.let { put("deviceModel", it) }
            client.androidSdkVersion?.let { put("androidSdkVersion", it) }
        }
        val body = buildJsonObject {
            put("context", buildJsonObject { put("client", clientObj) })
            put("videoId", videoId)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }

        val req = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/player?key=${client.apiKey}&prettyPrint=false")
            .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("Content-Type", "application/json; charset=utf-8")
            .header("User-Agent", client.userAgent)
            .header("X-YouTube-Client-Name", client.id)
            .header("X-YouTube-Client-Version", client.version)
            .header("Origin", YOUTUBE_MUSIC_ORIGIN)
            .header("Referer", "$YOUTUBE_MUSIC_ORIGIN/")
            .apply {
                if (!visitorData.isNullOrBlank()) header("X-Goog-Visitor-Id", visitorData)
            }
            .build()

        val root = apiClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val raw = resp.body?.string() ?: return null
            json.parseToJsonElement(raw).jsonObject
        }

        val streaming = root["streamingData"]?.jsonObject ?: return null
        val expiresSec = streaming["expiresInSeconds"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 1800L
        val expiresAt = System.currentTimeMillis() + expiresSec.coerceAtLeast(60L) * 1000L

        val allFormats = buildList {
            streaming["adaptiveFormats"]?.jsonArray?.forEach { add(it) }
            streaming["formats"]?.jsonArray?.forEach { add(it) }
        }.mapNotNull { it as? JsonObject }

        val candidates = allFormats.mapNotNull { fmt ->
            val mime = fmt["mimeType"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            if (!mime.startsWith("audio/", ignoreCase = true)) return@mapNotNull null
            val url = fmt["url"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("http") }
                ?: return@mapNotNull null
            val bitrate = fmt["bitrate"]?.jsonPrimitive?.intOrNull ?: 0
            val prefScore = when {
                mime.contains("mp4", ignoreCase = true) -> 2
                mime.contains("webm", ignoreCase = true) -> 1
                else -> 0
            }
            Triple(fmt, url, prefScore * 10_000_000 + bitrate)
        }.sortedByDescending { it.third }

        val headers = buildMap {
            put("User-Agent", client.userAgent)
            put("Origin", YOUTUBE_MUSIC_ORIGIN)
            put("Referer", "$YOUTUBE_MUSIC_ORIGIN/")
            if (!visitorData.isNullOrBlank()) put("X-Goog-Visitor-Id", visitorData)
        }

        for ((fmt, url, _) in candidates.take(2)) {
            if (probeRange(url, headers)) {
                val mime = fmt["mimeType"]?.jsonPrimitive?.contentOrNull
                val bitrate = fmt["bitrate"]?.jsonPrimitive?.intOrNull
                val codec = CODEC_REGEX.find(mime.orEmpty())?.groupValues?.getOrNull(1)
                return ResolvedWatchStream(
                    url = url,
                    mimeType = mime?.substringBefore(';')?.trim(),
                    requestHeaders = headers,
                    bitrateKbps = bitrate?.let { it / 1000 },
                    audioCodec = codec,
                    expiresAtEpochMs = expiresAt,
                )
            }
        }
        return null
    }

    private fun probeRange(url: String, headers: Map<String, String>): Boolean = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("Range", "bytes=0-1")
            .apply {
                headers.forEach { (k, v) -> header(k, v) }
            }
            .build()
        apiClient.newCall(req).execute().use { resp ->
            resp.code == 200 || resp.code == 206
        }
    }.getOrDefault(false)

    suspend fun searchSongs(query: String, limit: Int = 20): List<WearTrackItem> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@withContext emptyList()
        val visitorData = ensureVisitorData()

        fun runSearch(params: String?): List<WearTrackItem> {
            val body = buildJsonObject {
                put("context", webRemixContext(visitorData))
                put("query", trimmed)
                if (params != null) put("params", params)
            }
            val root = postWebRemix("search", body, visitorData, authenticated = false) ?: return emptyList()
            return parseResponsiveTrackRenderers(root, limit)
        }

        val songs = runCatching { runSearch(SONGS_SEARCH_FILTER) }.getOrDefault(emptyList())
        if (songs.isNotEmpty()) return@withContext songs
        runCatching { runSearch(null) }.getOrDefault(emptyList())
    }

    suspend fun fetchUpNextRadio(seedVideoId: String, limit: Int = 20): List<WearTrackItem> = withContext(Dispatchers.IO) {
        if (!isYouTubeVideoId(seedVideoId)) return@withContext emptyList()
        val visitorData = ensureVisitorData()
        val body = buildJsonObject {
            put("context", webRemixContext(visitorData))
            put("videoId", seedVideoId)
            put("playlistId", "RDAMVM$seedVideoId")
            put("isAudioOnly", true)
        }
        val root = postWebRemix("next", body, visitorData, authenticated = true) ?: return@withContext emptyList()
        parsePanelTracks(root, excludeVideoId = seedVideoId, limit = limit)
    }

    suspend fun fetchPlaylistTracks(remotePlaylistId: String, limit: Int = 60): List<WearTrackItem> =
        withContext(Dispatchers.IO) {
            if (remotePlaylistId.isBlank()) return@withContext emptyList()
            val browseId = if (remotePlaylistId.startsWith("VL") || remotePlaylistId == "VLLM") {
                remotePlaylistId
            } else {
                "VL$remotePlaylistId"
            }
            val visitorData = ensureVisitorData()
            val body = buildJsonObject {
                put("context", webRemixContext(visitorData))
                put("browseId", browseId)
            }
            val root = postWebRemix("browse", body, visitorData, authenticated = true) ?: return@withContext emptyList()
            parseResponsiveTrackRenderers(root, limit)
        }

    suspend fun setVideoLike(videoId: String, liked: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (!isYouTubeVideoId(videoId)) return@withContext false
        val auth = repository.ytAuth.value ?: return@withContext false
        if (!auth.isConnected) return@withContext false
        val visitorData = ensureVisitorData()
        val endpoint = if (liked) "like/like" else "like/removelike"
        val body = buildJsonObject {
            put("context", webRemixContext(visitorData, auth.onBehalfOfUser))
            put("target", buildJsonObject { put("videoId", videoId) })
        }
        postWebRemix(endpoint, body, visitorData, authenticated = true) != null
    }

    private suspend fun ensureVisitorData(): String? {
        cachedVisitorData?.takeIf { isValidVisitorData(it) }?.let { return it }
        return visitorMutex.withLock {
            cachedVisitorData?.takeIf { isValidVisitorData(it) }?.let { return@withLock it }
            preferences.getVisitorData()?.takeIf { isValidVisitorData(it) }?.let { stored ->
                cachedVisitorData = stored
                return@withLock stored
            }
            val now = System.currentTimeMillis()
            if (now - lastVisitorAttemptMs < VISITOR_COOLDOWN_MS) return@withLock null
            lastVisitorAttemptMs = now

            val fetched = runCatching {
                val req = Request.Builder()
                    .url("$YOUTUBE_MUSIC_ORIGIN/")
                    .header("User-Agent", WEB_USER_AGENT)
                    .header("Accept-Language", "en-US,en;q=0.9")
                    .build()
                apiClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val html = resp.body?.string() ?: return@use null
                    WEB_VERSION_REGEX.find(html)?.groupValues?.getOrNull(1)?.let { cachedWebVersion = it }
                    WEB_KEY_REGEX.find(html)?.groupValues?.getOrNull(1)?.let { cachedWebKey = it }
                    VISITOR_REGEX.find(html)?.groupValues?.getOrNull(1)
                }
            }.getOrNull()

            if (isValidVisitorData(fetched)) {
                cachedVisitorData = fetched
                preferences.setVisitorData(fetched)
                fetched
            } else {
                null
            }
        }
    }

    private fun webRemixContext(visitorData: String?, onBehalfOfUser: String? = null): JsonObject = buildJsonObject {
        put("client", buildJsonObject {
            put("clientName", "WEB_REMIX")
            put("clientVersion", cachedWebVersion)
            put("hl", "en")
            put("gl", "US")
            if (!visitorData.isNullOrBlank()) put("visitorData", visitorData)
        })
        if (!onBehalfOfUser.isNullOrBlank()) {
            put("user", buildJsonObject { put("onBehalfOfUser", onBehalfOfUser) })
        }
    }

    private fun postWebRemix(
        endpoint: String,
        body: JsonObject,
        visitorData: String?,
        authenticated: Boolean,
    ): JsonObject? {
        val auth = if (authenticated) repository.ytAuth.value?.takeIf { it.isConnected } else null
        val reqBuilder = Request.Builder()
            .url("https://music.youtube.com/youtubei/v1/$endpoint?key=$cachedWebKey&prettyPrint=false")
            .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("Content-Type", "application/json; charset=utf-8")
            .header("User-Agent", WEB_USER_AGENT)
            .header("X-YouTube-Client-Name", "67")
            .header("X-YouTube-Client-Version", cachedWebVersion)
            .header("Origin", YOUTUBE_MUSIC_ORIGIN)
            .header("X-Origin", YOUTUBE_MUSIC_ORIGIN)
            .header("Referer", "$YOUTUBE_MUSIC_ORIGIN/")
        if (!visitorData.isNullOrBlank()) {
            reqBuilder.header("X-Goog-Visitor-Id", visitorData)
        }
        if (auth != null) {
            applyAuthHeaders(reqBuilder, auth)
        }
        return runCatching {
            apiClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val raw = resp.body?.string() ?: return@use null
                json.parseToJsonElement(raw).jsonObject
            }
        }.getOrNull()
    }

    private fun applyAuthHeaders(builder: Request.Builder, auth: WearYtAuthPayload) {
        val cookieHeader = auth.cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
        if (cookieHeader.isNotBlank()) {
            builder.header("Cookie", cookieHeader)
        }
        val sapisid = auth.cookies["SAPISID"]
            ?: auth.cookies["__Secure-3PAPISID"]
            ?: auth.cookies["APISID"]
        if (!sapisid.isNullOrBlank()) {
            val ts = System.currentTimeMillis() / 1000L
            val digest = MessageDigest.getInstance("SHA-1")
                .digest("$ts $sapisid $YOUTUBE_MUSIC_ORIGIN".toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
            builder.header("Authorization", "SAPISIDHASH ${ts}_$digest")
        }
        if (auth.pageId.isNotBlank()) {
            builder.header("X-Goog-PageId", auth.pageId)
            builder.header("X-Goog-AuthUser", (auth.authUserIndex ?: 0).toString())
        } else if (auth.authUserIndex != null) {
            builder.header("X-Goog-AuthUser", auth.authUserIndex.toString())
        }
    }

    private fun isValidVisitorData(token: String?): Boolean =
        !token.isNullOrBlank() && token.length >= 15 && token.all { it.isLetterOrDigit() || it in "+/=-_%~" }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val VIDEO_ID_REGEX = Regex("[A-Za-z0-9_-]{11}")
        private val VISITOR_REGEX = Regex("\"VISITOR_DATA\":\"([^\"]+)\"")
        private val WEB_VERSION_REGEX = Regex("\"INNERTUBE_CLIENT_VERSION\":\"([^\"]+)\"")
        private val WEB_KEY_REGEX = Regex("\"INNERTUBE_API_KEY\":\"([^\"]+)\"")
        private val CODEC_REGEX = Regex("""codecs?=[\"']([^\"']+)[\"']""", RegexOption.IGNORE_CASE)

        private const val YOUTUBE_MUSIC_ORIGIN = "https://music.youtube.com"
        private const val WEB_USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"
        private const val FALLBACK_WEB_KEY = "AIzaSyC9XL3ZjWddXya6X74dJoCTL-WEYFDNX30"
        private const val FALLBACK_WEB_VERSION = "1.20260707.12.00"
        private const val SONGS_SEARCH_FILTER = "EgWKAQIIAWoKEAkQBRAKEAMQBA=="
        private const val URL_EXPIRY_MARGIN_MS = 2 * 60 * 1000L
        private const val VISITOR_COOLDOWN_MS = 30_000L

        private val AUDIO_CLIENTS = listOf(
            WatchPlayerClient(
                name = "ANDROID_VR",
                id = "28",
                version = "1.60.19",
                apiKey = "AIzaSyD-p045F_WzU-vA_YgX20SCx4KAo",
                userAgent = "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12; en_US; Quest 3; Build/SQ3A.220605.009.A1) gzip",
                osName = "Android",
                osVersion = "12",
                deviceMake = "Oculus",
                deviceModel = "Quest 3",
                androidSdkVersion = "32",
            ),
            WatchPlayerClient(
                name = "VISIONOS",
                id = "101",
                version = "0.1",
                apiKey = "AIzaSyB-63vPrdThhKuerbB2N_l7Kwwcxj6yUAc",
                userAgent = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Safari/605.1.15",
                osName = "visionOS",
                osVersion = "1.3.21O771",
                deviceMake = "Apple",
                deviceModel = "RealityDevice14,1",
            ),
            WatchPlayerClient(
                name = "ANDROID_TESTSUITE",
                id = "30",
                version = "1.9",
                apiKey = "AIzaSyD-p045F_WzU-vA_YgX20SCx4KAo",
                userAgent = "com.google.android.youtube/1.9 (Linux; U; Android 12) gzip",
                osName = "Android",
                osVersion = "12",
            ),
            WatchPlayerClient(
                name = "TVHTML5",
                id = "7",
                version = "7.20260308.08.00",
                apiKey = "AIzaSyAO_FJ2SlqAz8GlBg1fA54p0wDE7Xk80mU",
                userAgent = "Mozilla/5.0 (SMART-TV; Linux; Tizen 6.0) AppleWebKit/537.36 (KHTML, like Gecko) SamsungBrowser/4.0 Chrome/76.0.3809.146 TV Safari/537.36",
            ),
        )

        internal fun parseResponsiveTrackRenderers(root: JsonObject, limit: Int): List<WearTrackItem> {
            val renderers = mutableListOf<JsonObject>()
            collectObjectsByKey(root, "musicResponsiveListItemRenderer", renderers)
            val seen = HashSet<String>()
            val out = mutableListOf<WearTrackItem>()
            for (r in renderers) {
                val item = parseResponsiveRenderer(r) ?: continue
                if (seen.add(item.id)) {
                    out.add(item)
                    if (out.size >= limit) break
                }
            }
            return out
        }

        internal fun parsePanelTracks(
            root: JsonObject,
            excludeVideoId: String?,
            limit: Int,
        ): List<WearTrackItem> {
            val renderers = mutableListOf<JsonObject>()
            collectObjectsByKey(root, "playlistPanelVideoRenderer", renderers)
            val seen = HashSet<String>()
            val out = mutableListOf<WearTrackItem>()
            for (r in renderers) {
                val vid = r["videoId"]?.jsonPrimitive?.contentOrNull ?: continue
                if (vid == excludeVideoId || !VIDEO_ID_REGEX.matches(vid) || !seen.add(vid)) continue
                val title = extractRunsText(r["title"]) ?: continue
                val artist = extractRunsText(r["longBylineText"])
                    ?.substringBefore("•")?.trim()
                    ?: extractRunsText(r["shortBylineText"])
                    ?: ""
                val artwork = extractThumbnailUrl(r["thumbnail"])
                val durationMs = parseDurationMs(extractRunsText(r["lengthText"]))
                out.add(
                    WearTrackItem(
                        id = vid,
                        title = title,
                        artist = artist,
                        artworkUrl = artwork,
                        durationMs = durationMs,
                    )
                )
                if (out.size >= limit) break
            }
            return out
        }

        private fun parseResponsiveRenderer(r: JsonObject): WearTrackItem? {
            val videoId = r["playlistItemData"]?.jsonObject?.get("videoId")?.jsonPrimitive?.contentOrNull
                ?: r["overlay"]?.jsonObject
                    ?.get("musicItemThumbnailOverlayRenderer")?.jsonObject
                    ?.get("content")?.jsonObject
                    ?.get("musicPlayButtonRenderer")?.jsonObject
                    ?.get("playNavigationEndpoint")?.jsonObject
                    ?.get("watchEndpoint")?.jsonObject
                    ?.get("videoId")?.jsonPrimitive?.contentOrNull
                ?: return null
            if (!VIDEO_ID_REGEX.matches(videoId)) return null

            val cols = r["flexColumns"]?.jsonArray ?: return null
            val title = cols.getOrNull(0)?.jsonObject
                ?.get("musicResponsiveListItemFlexColumnRenderer")?.jsonObject
                ?.get("text")?.let(::extractRunsText)
                ?.takeIf { it.isNotBlank() } ?: return null

            val metaRuns = cols.getOrNull(1)?.jsonObject
                ?.get("musicResponsiveListItemFlexColumnRenderer")?.jsonObject
                ?.get("text")?.jsonObject
                ?.get("runs")?.jsonArray
                ?.mapNotNull { (it as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull }
                .orEmpty()

            val cleanMeta = metaRuns.filter { it.trim() != "•" && it.isNotBlank() }
            val durationMs = cleanMeta.lastOrNull { it.contains(":") }?.let(::parseDurationMs) ?: 0L
            val artist = cleanMeta.firstOrNull { !it.contains(":") && !it.equals("Song", ignoreCase = true) }
                ?: cleanMeta.firstOrNull().orEmpty()
            val artwork = extractThumbnailUrl(
                r["thumbnail"]?.jsonObject
                    ?.get("musicThumbnailRenderer")?.jsonObject
                    ?.get("thumbnail")
            )

            return WearTrackItem(
                id = videoId,
                title = title,
                artist = artist.trim(),
                artworkUrl = artwork,
                durationMs = durationMs,
            )
        }

        private fun collectObjectsByKey(node: JsonElement, targetKey: String, out: MutableList<JsonObject>) {
            when (node) {
                is JsonObject -> {
                    node[targetKey]?.let { child ->
                        if (child is JsonObject) out.add(child)
                    }
                    for ((_, v) in node) {
                        collectObjectsByKey(v, targetKey, out)
                    }
                }
                is JsonArray -> {
                    for (item in node) collectObjectsByKey(item, targetKey, out)
                }
                is JsonPrimitive -> Unit
            }
        }

        private fun extractRunsText(el: JsonElement?): String? {
            val obj = el as? JsonObject ?: return null
            obj["simpleText"]?.jsonPrimitive?.contentOrNull?.let { return it }
            val runs = obj["runs"] as? JsonArray ?: return null
            return runs.mapNotNull { (it as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull }
                .joinToString("")
                .takeIf { it.isNotBlank() }
        }

        private fun extractThumbnailUrl(el: JsonElement?): String? {
            val thumbs = (el as? JsonObject)?.get("thumbnails") as? JsonArray ?: return null
            return thumbs.mapNotNull { it as? JsonObject }
                .maxByOrNull { it["width"]?.jsonPrimitive?.intOrNull ?: 0 }
                ?.get("url")?.jsonPrimitive?.contentOrNull
        }

        private fun parseDurationMs(text: String?): Long {
            if (text.isNullOrBlank()) return 0L
            val parts = text.trim().split(":").mapNotNull { it.toLongOrNull() }
            return when (parts.size) {
                2 -> (parts[0] * 60 + parts[1]) * 1000L
                3 -> (parts[0] * 3600 + parts[1] * 60 + parts[2]) * 1000L
                else -> 0L
            }
        }
    }
}
