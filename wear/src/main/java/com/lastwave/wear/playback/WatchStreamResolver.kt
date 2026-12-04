package com.lastwave.wear.playback

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

internal data class ResolvedWatchStream(
    val url: String,
    val requestHeaders: Map<String, String>,
    val expiresAtEpochMs: Long,
)

internal class WatchStreamResolver(client: OkHttpClient) {
    private val json = Json { ignoreUnknownKeys = true }
    private val http = client.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(18, TimeUnit.SECONDS)
        .build()
    private val streams = ConcurrentHashMap<String, ResolvedWatchStream>()

    suspend fun resolve(videoId: String): ResolvedWatchStream? = withContext(Dispatchers.IO) {
        if (!VIDEO_ID.matches(videoId)) return@withContext null
        val now = System.currentTimeMillis()
        streams[videoId]?.takeIf { it.expiresAtEpochMs - now > URL_EXPIRY_MARGIN_MS }?.let { return@withContext it }
        streams.remove(videoId)
        for (client in AUDIO_CLIENTS) {
            try {
                resolveWithClient(videoId, client)?.let { resolved ->
                    streams[videoId] = resolved
                    return@withContext resolved
                }
            } catch (error: Exception) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "${client.name} could not resolve watch audio", error)
            }
        }
        null
    }

    private fun resolveWithClient(videoId: String, client: PlayerClient): ResolvedWatchStream? {
        val context = buildJsonObject {
            put("client", buildJsonObject {
                put("clientName", client.name)
                put("clientVersion", client.version)
                put("hl", "en")
                put("gl", "US")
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
        val request = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/player?key=${client.apiKey}&prettyPrint=false")
            .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("Content-Type", "application/json; charset=utf-8")
            .header("User-Agent", client.userAgent)
            .header("X-YouTube-Client-Name", client.id)
            .header("X-YouTube-Client-Version", client.version)
            .header("Origin", MUSIC_ORIGIN)
            .header("Referer", "$MUSIC_ORIGIN/")
            .build()

        val root = http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            json.parseToJsonElement(response.body?.string() ?: return null).jsonObject
        }
        if (root["playabilityStatus"]?.jsonObject?.get("status")?.jsonPrimitive?.contentOrNull != "OK") return null
        val streaming = root["streamingData"]?.jsonObject ?: return null
        val expiresSeconds = streaming["expiresInSeconds"]?.jsonPrimitive?.longOrNull ?: 1800L
        val expiresAt = System.currentTimeMillis() + expiresSeconds.coerceAtLeast(60L) * 1000L
        val headers = mapOf("User-Agent" to client.userAgent, "Origin" to MUSIC_ORIGIN, "Referer" to "$MUSIC_ORIGIN/")

        val candidates = buildList {
            streaming["adaptiveFormats"]?.jsonArray?.forEach { add(it) }
            streaming["formats"]?.jsonArray?.forEach { add(it) }
        }.mapNotNull { value ->
            val format = value as? JsonObject ?: return@mapNotNull null
            val mime = format["mimeType"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            if (!mime.startsWith("audio/", ignoreCase = true)) return@mapNotNull null
            // Ciphered URLs need the app's registered signature decipherer; this watch resolver has none.
            val url = format["url"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("https://") }
                ?: return@mapNotNull null
            val bitrate = format["bitrate"]?.jsonPrimitive?.intOrNull ?: 0
            val containerPreference = if (mime.contains("mp4", ignoreCase = true)) 1 else 0
            Triple(url, containerPreference, bitrate)
        }.sortedWith(compareByDescending<Triple<String, Int, Int>> { it.second }.thenByDescending { it.third })

        for ((url, _, _) in candidates.take(2)) {
            if (probe(url, headers)) return ResolvedWatchStream(url, headers, expiresAt)
        }
        return null
    }

    private fun probe(url: String, headers: Map<String, String>): Boolean {
        val request = Request.Builder().url(url).header("Range", "bytes=0-1")
            .apply { headers.forEach { (key, value) -> header(key, value) } }.build()
        return http.newCall(request).execute().use { it.code == 200 || it.code == 206 }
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
    )

    companion object {
        private const val TAG = "WatchStreamResolver"
        private const val MUSIC_ORIGIN = "https://music.youtube.com"
        private const val URL_EXPIRY_MARGIN_MS = 120_000L
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
        private val AUDIO_CLIENTS = listOf(
            PlayerClient(
                name = "ANDROID_VR", id = "28", version = "1.60.19",
                apiKey = "AIzaSyD-p045F_WzU-vA_YgX20SCx4KAo",
                userAgent = "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12; en_US; Quest 3; Build/SQ3A.220605.009.A1) gzip",
                androidSdkVersion = "32", osName = "Android", osVersion = "12", deviceMake = "Oculus", deviceModel = "Quest 3",
            ),
            PlayerClient(
                name = "ANDROID_TESTSUITE", id = "30", version = "1.9",
                apiKey = "AIzaSyD-p045F_WzU-vA_YgX20SCx4KAo",
                userAgent = "com.google.android.youtube/1.9 (Linux; U; Android 12) gzip",
                osName = "Android", osVersion = "12",
            ),
            PlayerClient(
                name = "TVHTML5", id = "7", version = "7.20260308.08.00",
                apiKey = "AIzaSyAO_FJ2SlqAz8GlBg1fA54p0wDE7Xk80mU",
                userAgent = "Mozilla/5.0 (SMART-TV; Linux; Tizen 6.0) AppleWebKit/537.36 (KHTML, like Gecko) SamsungBrowser/4.0 Chrome/76.0.3809.146 TV Safari/537.36",
            ),
        )
    }
}