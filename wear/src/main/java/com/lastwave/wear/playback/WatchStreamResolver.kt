package com.lastwave.wear.playback

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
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
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

internal data class ResolvedWatchStream(
    val url: String,
    val requestHeaders: Map<String, String>,
    val expiresAtEpochMs: Long,
    val clientName: String = "",
)

internal sealed interface WatchStreamResult {
    data class Success(val stream: ResolvedWatchStream) : WatchStreamResult
    data class Failure(val reason: String, val isNetworkError: Boolean = false) : WatchStreamResult
}

private val SIDE_NOTE = Regex("""[(\[](feat|ft|with|official|remaster|\d{4} remaster)[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)

private fun String.plain(): String = replace(SIDE_NOTE, "").lowercase().filter(Char::isLetterOrDigit)

/** The id of the first search result with exactly this title by this artist, so a cover or a live take is never played instead. */
internal fun matchingSong(answer: JsonElement, title: String, artist: String): String? {
    val wantedTitle = title.plain()
    val wantedArtists = artist.split(",", "&", ";", " feat", " ft.", " x ").map { it.plain() }.filter { it.isNotEmpty() }
    if (wantedTitle.isEmpty() || wantedArtists.isEmpty()) return null
    val rows = ArrayDeque(listOf(answer))
    while (rows.isNotEmpty()) {
        when (val node = rows.removeFirst()) {
            is JsonArray -> rows.addAll(0, node)
            is JsonObject -> {
                val row = node["musicResponsiveListItemRenderer"] as? JsonObject
                if (row == null) { rows.addAll(0, node.values); continue }
                val id = (row["playlistItemData"] as? JsonObject)?.get("videoId")?.jsonPrimitive?.contentOrNull ?: continue
                val columns = (row["flexColumns"] as? JsonArray).orEmpty().map { column ->
                    column.jsonObject["musicResponsiveListItemFlexColumnRenderer"]?.jsonObject?.get("text")?.jsonObject?.get("runs")
                        ?.jsonArray.orEmpty().joinToString("") { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull.orEmpty() }
                }
                val about = columns.drop(1).joinToString(" ").plain()
                if (columns.firstOrNull()?.plain() == wantedTitle && wantedArtists.any { it in about }) return id
            }
            else -> Unit
        }
    }
    return null
}

internal class WatchStreamResolver(client: OkHttpClient) {
    private val json = Json { ignoreUnknownKeys = true }
    private val http = client.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(18, TimeUnit.SECONDS)
        .build()
    private val streams = ConcurrentHashMap<String, ResolvedWatchStream>()
    @Volatile private var cachedVisitorData: String? = null

    /** The YouTube ids found for songs that came without one, such as the phone's downloads. */
    private val matches = ConcurrentHashMap<String, String>()

    fun invalidate(trackId: String) {
        streams.remove(matches[trackId] ?: trackId)
    }

    suspend fun resolveResult(trackId: String, title: String = "", artist: String = ""): WatchStreamResult = withContext(Dispatchers.IO) {
        val videoId = try {
            trackId.takeIf(VIDEO_ID::matches) ?: matches[trackId] ?: findSong(title, artist)?.also { matches[trackId] = it }
        } catch (error: IOException) {
            Log.w(TAG, "Could not search for $trackId", error)
            return@withContext WatchStreamResult.Failure(OFFLINE, isNetworkError = true)
        }
        if (videoId == null) {
            return@withContext WatchStreamResult.Failure(
                if (trackId.startsWith("local:")) "Local phone tracks can't play on the watch" else "This song can't play on the watch",
            )
        }
        val now = System.currentTimeMillis()
        streams[videoId]?.takeIf { it.expiresAtEpochMs - now > URL_EXPIRY_MARGIN_MS }?.let {
            return@withContext WatchStreamResult.Success(it)
        }
        streams.remove(videoId)

        val visitorData = cachedVisitorData ?: fetchVisitorData()?.also { cachedVisitorData = it }
        var lastReason: String? = null
        var sawNetworkError = false

        for (client in AUDIO_CLIENTS) {
            try {
                when (val outcome = resolveWithClient(videoId, client, visitorData)) {
                    is ClientOutcome.Success -> {
                        streams[videoId] = outcome.stream
                        Log.i(TAG, "Resolved $videoId via ${client.name}")
                        return@withContext WatchStreamResult.Success(outcome.stream)
                    }
                    is ClientOutcome.Rejected -> {
                        Log.w(TAG, "${client.name} rejected $videoId: ${outcome.reason}")
                        if (lastReason == null) lastReason = outcome.reason
                    }
                }
            } catch (error: IOException) {
                sawNetworkError = true
                Log.w(TAG, "${client.name} network error resolving $videoId", error)
            } catch (error: Exception) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "${client.name} could not resolve watch audio", error)
            }
        }

        val message = when {
            sawNetworkError && lastReason == null -> OFFLINE
            lastReason != null -> lastReason
            else -> "Track unavailable for standalone watch playback"
        }
        WatchStreamResult.Failure(message, isNetworkError = sawNetworkError && lastReason == null)
    }

    /** Looks for the same song on YouTube Music. Null when nothing there is certainly that song. */
    private fun findSong(title: String, artist: String): String? {
        if (title.isBlank() || artist.isBlank()) return null
        val body = buildJsonObject {
            put("context", buildJsonObject {
                put("client", buildJsonObject {
                    put("clientName", "WEB_REMIX")
                    put("clientVersion", WEB_VERSION)
                    put("hl", "en")
                    put("gl", "US")
                })
            })
            put("query", "$title $artist")
            put("params", SONGS_ONLY)
        }.toString().toRequestBody(JSON_MEDIA_TYPE)
        val request = Request.Builder()
            .url("$MUSIC_ORIGIN/youtubei/v1/search?prettyPrint=false")
            .post(body)
            .header("User-Agent", WEB_USER_AGENT)
            .header("Origin", MUSIC_ORIGIN)
            .header("Referer", "$MUSIC_ORIGIN/")
            .header("Cookie", CONSENT_COOKIE)
            .build()
        val answer = http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Search HTTP ${response.code}")
            response.body?.string().orEmpty()
        }
        return runCatching { matchingSong(json.parseToJsonElement(answer), title, artist) }.getOrNull()
    }

    private fun fetchVisitorData(): String? {
        val body = buildJsonObject {
            put("context", buildJsonObject {
                put("client", buildJsonObject {
                    put("clientName", "WEB_REMIX")
                    put("clientVersion", WEB_VERSION)
                    put("hl", "en")
                    put("gl", "US")
                })
            })
        }.toString().toRequestBody(JSON_MEDIA_TYPE)
        for (host in listOf("https://music.youtube.com", "https://www.youtube.com")) {
            val request = Request.Builder()
                .url("$host/youtubei/v1/visitor_id?prettyPrint=false")
                .post(body)
                .header("Content-Type", "application/json; charset=utf-8")
                .header("User-Agent", WEB_USER_AGENT)
                .header("Origin", host)
                .header("Referer", "$host/")
                .header("Cookie", CONSENT_COOKIE)
                .build()
            val token = runCatching {
                http.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val obj = json.parseToJsonElement(response.body?.string() ?: return@use null).jsonObject
                    obj["responseContext"]?.jsonObject?.get("visitorData")?.jsonPrimitive?.contentOrNull
                }
            }.getOrNull()
            if (!token.isNullOrBlank()) return token
        }
        return null
    }

    private fun resolveWithClient(
        videoId: String,
        client: PlayerClient,
        visitorData: String?,
    ): ClientOutcome {
        val context = buildJsonObject {
            put("client", buildJsonObject {
                put("clientName", client.name)
                put("clientVersion", client.version)
                put("hl", "en")
                put("gl", "US")
                if (!visitorData.isNullOrBlank()) put("visitorData", visitorData)
                client.androidSdkVersion?.let { put("androidSdkVersion", it) }
                client.osName?.let { put("osName", it) }
                client.osVersion?.let { put("osVersion", it) }
                client.deviceMake?.let { put("deviceMake", it) }
                client.deviceModel?.let { put("deviceModel", it) }
            })
        }
        val body = buildJsonObject {
            put("context", context)
            put("videoId", videoId)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }
        val baseHost = if (client.useMusicPlayerEndpoint) MUSIC_ORIGIN else "https://www.youtube.com"
        val reqBuilder = Request.Builder()
            .url("$baseHost/youtubei/v1/player?key=${client.apiKey}&prettyPrint=false")
            .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("Content-Type", "application/json; charset=utf-8")
            .header("User-Agent", client.userAgent)
            .header("X-YouTube-Client-Name", client.id)
            .header("X-YouTube-Client-Version", client.version)
        if (!visitorData.isNullOrBlank()) {
            reqBuilder.header("X-Goog-Visitor-Id", visitorData)
        }
        if (!client.omitOriginHeaders) {
            reqBuilder.header("Origin", MUSIC_ORIGIN)
            reqBuilder.header("Referer", "$MUSIC_ORIGIN/")
        }

        val root = http.newCall(reqBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) return ClientOutcome.Rejected("HTTP ${response.code}")
            json.parseToJsonElement(response.body?.string() ?: return ClientOutcome.Rejected("Empty response")).jsonObject
        }
        val playability = root["playabilityStatus"]?.jsonObject
        val status = playability?.get("status")?.jsonPrimitive?.contentOrNull
        if (status != "OK") {
            val reason = playability?.get("reason")?.jsonPrimitive?.contentOrNull
            val friendly = when (status) {
                "LOGIN_REQUIRED" -> "Sign-in required on YouTube for this track"
                "UNPLAYABLE", "ERROR" -> reason ?: "Track unavailable"
                else -> reason ?: status ?: "Playback blocked"
            }
            return ClientOutcome.Rejected(friendly)
        }

        val streaming = root["streamingData"]?.jsonObject ?: return ClientOutcome.Rejected("No streaming data")
        val expiresSeconds = streaming["expiresInSeconds"]?.jsonPrimitive?.longOrNull ?: 1800L
        val expiresAt = System.currentTimeMillis() + expiresSeconds.coerceAtLeast(60L) * 1000L
        val headers = buildMap {
            put("User-Agent", client.userAgent)
            put("Accept", "*/*")
            if (!client.omitOriginHeaders) {
                put("Origin", MUSIC_ORIGIN)
                put("Referer", "$MUSIC_ORIGIN/")
            }
        }

        val candidates = buildList {
            streaming["adaptiveFormats"]?.jsonArray?.forEach { add(it) }
            streaming["formats"]?.jsonArray?.forEach { add(it) }
        }.mapNotNull { value ->
            val format = value as? JsonObject ?: return@mapNotNull null
            val mime = format["mimeType"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            if (!mime.startsWith("audio/", ignoreCase = true)) return@mapNotNull null
            val url = format["url"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("https://") }
                ?: return@mapNotNull null
            val bitrate = format["bitrate"]?.jsonPrimitive?.intOrNull ?: 0
            val containerPreference = if (mime.contains("mp4", ignoreCase = true)) 1 else 0
            Triple(url, containerPreference, bitrate)
        }.sortedWith(compareByDescending<Triple<String, Int, Int>> { it.second }.thenByDescending { it.third })

        if (candidates.isEmpty()) {
            return ClientOutcome.Rejected("Only ciphered streams returned")
        }
        for ((url, _, _) in candidates.take(2)) {
            if (probe(url, headers)) {
                return ClientOutcome.Success(ResolvedWatchStream(url, headers, expiresAt, client.name))
            }
        }
        return ClientOutcome.Rejected("Stream probe failed")
    }

    private fun probe(url: String, headers: Map<String, String>): Boolean {
        val request = Request.Builder().url(url).header("Range", "bytes=0-1")
            .apply { headers.forEach { (key, value) -> header(key, value) } }.build()
        return http.newCall(request).execute().use { it.code == 200 || it.code == 206 }
    }

    private sealed interface ClientOutcome {
        data class Success(val stream: ResolvedWatchStream) : ClientOutcome
        data class Rejected(val reason: String) : ClientOutcome
    }

    private data class PlayerClient(
        val name: String,
        val id: String,
        val version: String,
        val apiKey: String,
        val userAgent: String,
        val androidSdkVersion: String? = null,
        val osName: String? = null,
        val osVersion: String? = null,
        val deviceMake: String? = null,
        val deviceModel: String? = null,
        val useMusicPlayerEndpoint: Boolean = false,
        val omitOriginHeaders: Boolean = false,
    )

    companion object {
        private const val TAG = "WatchStreamResolver"
        private const val MUSIC_ORIGIN = "https://music.youtube.com"
        private const val OFFLINE = "Watch is offline or can't reach YouTube Music"
        private const val WEB_VERSION = "1.20260304.01.00"
        private const val SONGS_ONLY = "EgWKAQIIAWoKEAkQBRAKEAMQBA=="
        private const val URL_EXPIRY_MARGIN_MS = 120_000L
        private const val WEB_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        private const val CONSENT_COOKIE =
            "CONSENT=YES+cb.20210328-17-p0.en+FX+100; SOCS=CAISEwgDEgk0ODE3Nzk3MjQaAmVuIAEaBgiA_LyaBg"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
        private val AUDIO_CLIENTS = listOf(
            PlayerClient(
                name = "VISIONOS", id = "101", version = "1.02",
                apiKey = "AIzaSyB-63vPrdThhKuerbB2N_l7Kwwcxj6yUAc",
                userAgent = "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15",
                osName = "visionOS", osVersion = "26.5.23O471", deviceMake = "Apple", deviceModel = "RealityDevice17,1",
                useMusicPlayerEndpoint = true, omitOriginHeaders = true,
            ),
            PlayerClient(
                name = "ANDROID_VR", id = "28", version = "1.65.10",
                apiKey = "AIzaSyD-p045F_WzU-vA_YgX20SCx4KAo",
                userAgent = "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
                androidSdkVersion = "32", osName = "Android", osVersion = "12L", deviceMake = "Oculus", deviceModel = "Quest 3",
                useMusicPlayerEndpoint = true, omitOriginHeaders = true,
            ),
            PlayerClient(
                name = "TVHTML5_SIMPLY", id = "75", version = "1.0",
                apiKey = "AIzaSyAO_FJ2SlqAz8GlBg1fA54p0wDE7Xk80mU",
                userAgent = "Mozilla/5.0 (ChromiumStylePlatform) Cobalt/25.lts.30.1034943-gold (unlike Gecko), Unknown_TV_Unknown_0/Unknown (Unknown, Unknown)",
                useMusicPlayerEndpoint = true, omitOriginHeaders = true,
            ),
            PlayerClient(
                name = "ANDROID_TESTSUITE", id = "30", version = "1.9",
                apiKey = "AIzaSyD-p045F_WzU-vA_YgX20SCx4KAo",
                userAgent = "com.google.android.youtube/1.9 (Linux; U; Android 12) gzip",
                osName = "Android", osVersion = "12", omitOriginHeaders = true,
            ),
        )
    }
}
