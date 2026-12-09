package com.lastwave.app.data.scrobbler

import android.util.Log
import com.lastwave.app.BuildConfig
import com.lastwave.app.data.lyrics.LrclibLyricsApi
import com.lastwave.app.util.ArtistHelper
import com.lastwave.app.data.network.LastFmSigner
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.CacheControl
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

data class Listen(
    val artist: String,
    val track: String,
    val album: String? = null,
    val startedAtSec: Long = 0L,
    val durationMs: Long = 0L,
) {
    internal val trackKey get() = listOf(artist, track).map { it.trim().lowercase(Locale.ROOT) }
    internal val submissionKey get() = trackKey to startedAtSec
}

internal fun normalizeServer(raw: String, fallback: String): String {
    val value = raw.trim().ifEmpty { fallback }
    val url = (if (value.contains("://")) value else "https://$value").toHttpUrlOrNull()
    require(url != null && url.username.isEmpty() && url.password.isEmpty() &&
        url.query == null && url.fragment == null) { "Enter a valid server address." }
    return url.toString().trimEnd('/')
}

private val json = Json { ignoreUnknownKeys = true }
private val USER_AGENT = "LastWave/${BuildConfig.VERSION_NAME} (https://github.com/Clash-Projects/LastWave-Native)"
private const val TAG = "ExtraScrobblers"

internal object ExtraScrobbleStamp {
    val version = AtomicLong(0L)
}

internal data class ApiResponse(
    val code: Int,
    val body: JsonObject?,
    val retryAfterMs: Long = 0L,
    val element: JsonElement? = body,
    val rateLimitRemaining: Int? = null,
) {
    val successful get() = code in 200..299
}

private suspend fun OkHttpClient.send(request: Request): ApiResponse? = suspendCancellableCoroutine { continuation ->
    val call = newCall(request.newBuilder().header("User-Agent", USER_AGENT).build())
    continuation.invokeOnCancellation { call.cancel() }
    call.enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isActive) continuation.resume(null)
        }

        override fun onResponse(call: Call, response: Response) {
            val result = try {
                response.use {
                    val text = it.body?.string().orEmpty()
                    val parsed = if (text.isBlank()) null else try {
                        json.parseToJsonElement(text)
                    } catch (_: Exception) {
                        null
                    }
                    val body = parsed as? JsonObject
                    val remaining = it.header("X-RateLimit-Remaining")?.toIntOrNull()
                    val limited = it.code == 429 || remaining == 0
                    val retryAfter = if (limited) {
                        (it.header("X-RateLimit-Reset-In") ?: it.header("Retry-After"))
                            ?.toLongOrNull()?.coerceIn(0L, 86_400L)?.times(1_000L) ?: 0L
                    } else 0L
                    ApiResponse(it.code, body, retryAfter, parsed, remaining)
                }
            } catch (_: IOException) {
                // A body read can fail after headers arrive; resume so callers can retry.
                null
            }
            if (continuation.isActive) continuation.resume(result)
        }
    })
}

private suspend fun <T> serviceResult(fallback: (Exception) -> T, block: suspend () -> T): T = try {
    block()
} catch (error: Exception) {
    currentCoroutineContext().ensureActive()
    fallback(error)
}

interface ExtraScrobbler {
    val service: ExtraService
    suspend fun nowPlaying(listen: Listen, account: ScrobblerAccount): Boolean
    suspend fun submit(listen: Listen, account: ScrobblerAccount): Boolean
}

@Singleton
class ListenBrainzClient @Inject constructor(
    private val http: OkHttpClient,
    private val prefs: ExtraScrobblerPreferences,
) : ExtraScrobbler {
    override val service = ExtraService.LISTENBRAINZ
    private val writeMutex = Mutex()
    private val mbMutex = Mutex()
    private val readGate = Semaphore(6)
    private val rateLimitUntilMs = AtomicLong(0L)
    private val mbNextCallAtMs = AtomicLong(0L)
    private val artistTagsCache = ConcurrentHashMap<String, List<String>>()
    private val mbidTagsCache = ConcurrentHashMap<String, List<String>>()
    private val genreArtistsCache = ConcurrentHashMap<String, List<String>>()

    private data class ReadKey(val url: String, val authorization: String?)
    private data class CachedRead(val response: ApiResponse, val expiresAtMs: Long)
    private val readCache = ConcurrentHashMap<ReadKey, CachedRead>()
    private val pendingReads = ConcurrentHashMap<ReadKey, Deferred<ApiResponse?>>()
    private val pendingReadMutex = Mutex()
    private val readScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    internal suspend fun call(request: Request): ApiResponse? {
        val path = request.url.encodedPath
        val cacheable = request.method == "GET" &&
            ("/metadata/" in path || "/cf/recommendation/" in path || "/feedback/" in path)
        if (!cacheable) return sendRequest(request)
        val key = ReadKey(request.url.toString(), request.header("Authorization"))
        val now = System.nanoTime() / 1_000_000L
        readCache[key]?.takeIf { it.expiresAtMs > now }?.let { return it.response }
        val pending = pendingReadMutex.withLock {
            readCache[key]?.takeIf { it.expiresAtMs > System.nanoTime() / 1_000_000L }?.let { return it.response }
            pendingReads[key]?.takeUnless { it.isCompleted } ?: readScope.async(start = CoroutineStart.LAZY) {
                withTimeoutOrNull(10_000L) { sendRequest(request) }?.also { response ->
                    if (response.successful) {
                        val finished = System.nanoTime() / 1_000_000L
                        readCache.entries.removeAll { it.value.expiresAtMs <= finished }
                        if (readCache.size >= 200) readCache.keys.firstOrNull()?.let(readCache::remove)
                        readCache[key] = CachedRead(response, finished + 120_000L)
                    }
                }
            }.also { deferred ->
                pendingReads[key] = deferred
                deferred.invokeOnCompletion { pendingReads.remove(key, deferred) }
            }
        }
        return pending.await()
    }

    // Honor explicit server rate limits while letting normal read requests burst concurrently.
    private suspend fun sendRequest(request: Request): ApiResponse? {
        val waitRateLimit = suspend {
            val nowMs = System.nanoTime() / 1_000_000L
            val until = rateLimitUntilMs.get()
            if (until > nowMs) delay(until - nowMs)
        }
        val response = if (request.method.equals("GET", ignoreCase = true) || request.method.equals("HEAD", ignoreCase = true)) {
            readGate.withPermit {
                waitRateLimit()
                var response = http.send(request)
                var attempt = 0
                while (attempt < 2 && (response == null || response.code == 429 || response.code in 500..599)) {
                    val backoff = maxOf(response?.retryAfterMs ?: 0L, 400L shl attempt)
                    if (backoff > 10_000L) break
                    delay(backoff)
                    waitRateLimit()
                    response = http.send(request)
                    attempt++
                }
                response
            }
        } else {
            writeMutex.withLock {
                waitRateLimit()
                http.send(request).also {
                    val cooldown = maxOf(1_000L, it?.retryAfterMs ?: 0L)
                    rateLimitUntilMs.set(System.nanoTime() / 1_000_000L + cooldown)
                }
            }
        }
        if (response != null && (response.retryAfterMs > 0L || (response.rateLimitRemaining != null && response.rateLimitRemaining <= 1))) {
            val backoff = maxOf(response.retryAfterMs, 1_000L)
            val candidate = System.nanoTime() / 1_000_000L + backoff
            while (true) {
                val cur = rateLimitUntilMs.get()
                if (candidate <= cur || rateLimitUntilMs.compareAndSet(cur, candidate)) break
            }
        }
        return response
    }

    suspend fun connect(token: String, server: String): String? = serviceResult(
        { if (it is IllegalArgumentException) "Enter a valid server address and token." else "Could not connect to ListenBrainz." },
    ) {
        val credential = token.trim()
        if (credential.isEmpty()) return@serviceResult "Paste your user token."
        val base = normalizeServer(server, DEFAULT_SERVER)
        val response = call(Request.Builder().url("$base/1/validate-token")
            .header("Authorization", "Token $credential").cacheControl(CacheControl.FORCE_NETWORK).build())
            ?: return@serviceResult "Could not reach $base."
        if (!response.successful || (response.body?.get("valid") as? JsonPrimitive)?.booleanOrNull != true) {
            return@serviceResult "The token was not accepted."
        }
        val username = (response.body?.get("user_name") as? JsonPrimitive)?.contentOrNull?.trim()
        if (username.isNullOrBlank()) return@serviceResult "ListenBrainz did not return a username. Please try again."
        prefs.save(service, ScrobblerAccount(credential, username, server.trim()))
        null
    }

    override suspend fun nowPlaying(listen: Listen, account: ScrobblerAccount) = post("playing_now", listen, account)
    override suspend fun submit(listen: Listen, account: ScrobblerAccount) = post("single", listen, account)

    private fun extractTagsFromElement(root: JsonElement?): List<String> {
        if (root == null) return emptyList()
        val scored = linkedMapOf<String, Int>()
        fun addTag(raw: String?, weight: Int) {
            val clean = raw?.trim().orEmpty()
            if (clean.isBlank() || clean.equals("seen live", ignoreCase = true)) return
            val key = clean.lowercase(Locale.ROOT)
            scored[key] = maxOf(scored[key] ?: 0, weight)
        }
        val displayNames = hashMapOf<String, String>()
        fun record(raw: String?, count: Int = 1) {
            val clean = raw?.trim().orEmpty()
            if (clean.isBlank() || clean.equals("seen live", ignoreCase = true)) return
            val key = clean.lowercase(Locale.ROOT)
            displayNames.putIfAbsent(key, clean)
            addTag(clean, count.coerceAtLeast(1))
        }
        fun collectTag(element: JsonElement) {
            when (element) {
                is JsonObject -> {
                    val count = (element["count"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: 1
                    val label = (element["tag"] as? JsonPrimitive)?.contentOrNull
                        ?: (element["name"] as? JsonPrimitive)?.contentOrNull
                    if (label != null) record(label, count)
                    element["tag"]?.let { if (it !is JsonPrimitive) collectTag(it) }
                    element["tags"]?.let(::collectTag)
                    element["artist"]?.let(::collectTag)
                    element["genres"]?.let(::collectTag)
                }
                is JsonArray -> element.forEach(::collectTag)
                is JsonPrimitive -> element.contentOrNull?.let { record(it) }
                else -> Unit
            }
        }
        fun findTags(element: JsonElement) {
            when (element) {
                is JsonObject -> element.forEach { (key, value) ->
                    if (key.equals("tag", true) || key.equals("tags", true) ||
                        key.equals("genre", true) || key.equals("genres", true)) {
                        collectTag(value)
                    } else {
                        findTags(value)
                    }
                }
                is JsonArray -> element.forEach(::findTags)
                else -> Unit
            }
        }
        findTags(root)
        return scored.entries
            .sortedByDescending { it.value }
            .mapNotNull { displayNames[it.key] }
            .take(8)
    }

    private suspend fun musicBrainzRequest(url: String): ApiResponse? = mbMutex.withLock {
        val nowMs = System.nanoTime() / 1_000_000L
        val nextAllowed = mbNextCallAtMs.get()
        if (nextAllowed > nowMs) delay(nextAllowed - nowMs)
        val resp = http.send(Request.Builder().url(url).build())
        val pause = if (resp?.code == 503 || resp?.code == 429) 1_100L else 280L
        mbNextCallAtMs.set(System.nanoTime() / 1_000_000L + pause)
        resp
    }

    internal data class MusicBrainzRecordingRelease(
        val recordingMbid: String?,
        val title: String,
        val firstReleaseDate: String?,
        val earliestNonCompilationDate: String?,
        val hadNetworkFailure: Boolean = false,
    )

    internal suspend fun lookupListenBrainzRecordingMbid(
        title: String,
        artist: String,
        account: ScrobblerAccount = ScrobblerAccount(),
    ): String? {
        val cleanTitle = title.trim()
        val cleanArtist = artist.trim()
        if (cleanTitle.isBlank() || cleanArtist.isBlank()) return null
        val base = normalizeServer(account.server, DEFAULT_SERVER).toHttpUrlOrNull() ?: return null
        val url = base.newBuilder()
            .addPathSegments("1/metadata/lookup/")
            .addQueryParameter("recording_name", cleanTitle)
            .addQueryParameter("artist_name", cleanArtist)
            .addQueryParameter("metadata", "true")
            .build()
        val req = Request.Builder().url(url).apply {
            if (account.connected) header("Authorization", "Token ${account.credential}")
        }.build()
        val resp = call(req) ?: return null
        if (!resp.successful) return null
        val body = resp.body ?: return null
        val mbid = (body["recording_mbid"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotBlank)
            ?: return null
        val matchedName = ((body["metadata"] as? JsonObject)?.get("recording") as? JsonObject)
            ?.get("name")?.let { (it as? JsonPrimitive)?.contentOrNull }
        // Never adopt an MBID if ListenBrainz mapped a remaster/remix/live query onto a different version.
        if (!matchedName.isNullOrBlank() && !LrclibLyricsApi.sameVersion(cleanTitle, matchedName)) {
            return null
        }
        return mbid
    }

    internal suspend fun lookupMusicBrainzRecordingRelease(mbid: String): MusicBrainzRecordingRelease? {
        val clean = mbid.trim()
        if (clean.isBlank()) return null
        val resp = musicBrainzRequest(
            "https://musicbrainz.org/ws/2/recording/$clean?inc=releases+release-groups&fmt=json",
        ) ?: return MusicBrainzRecordingRelease(null, "", null, null, hadNetworkFailure = true)
        if (resp.code == 429 || resp.code >= 500) {
            return MusicBrainzRecordingRelease(null, "", null, null, hadNetworkFailure = true)
        }
        if (!resp.successful) return null
        val body = resp.body ?: return null
        return parseMusicBrainzRecording(body, fallbackMbid = clean)
    }

    internal suspend fun searchMusicBrainzRecordingRelease(
        title: String,
        artist: String,
    ): MusicBrainzRecordingRelease? {
        val cleanTitle = LrclibLyricsApi.cleanTrackTitle(title).replace("\"", "").trim()
        val cleanArtist = ArtistHelper.primaryArtist(artist).ifBlank { artist }.replace("\"", "").trim()
        if (cleanTitle.isBlank() || cleanArtist.isBlank()) return null
        val q = URLEncoder.encode("recording:\"$cleanTitle\" AND artist:\"$cleanArtist\"", StandardCharsets.UTF_8.name())
        val resp = musicBrainzRequest(
            "https://musicbrainz.org/ws/2/recording/?query=$q&limit=5&fmt=json",
        ) ?: return MusicBrainzRecordingRelease(null, "", null, null, hadNetworkFailure = true)
        if (resp.code == 429 || resp.code >= 500) {
            return MusicBrainzRecordingRelease(null, "", null, null, hadNetworkFailure = true)
        }
        if (!resp.successful) return null
        val recordings = (resp.body?.get("recordings") as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
        val matched = recordings.firstOrNull { cand ->
            val score = (cand["score"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: 0
            val candTitle = (cand["title"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            if (score < 85 || candTitle.isBlank()) return@firstOrNull false
            if (!LrclibLyricsApi.sameVersion(title, candTitle)) return@firstOrNull false
            val candClean = LrclibLyricsApi.cleanTrackTitle(candTitle)
            val titleMatch = candClean.equals(cleanTitle, ignoreCase = true) ||
                LrclibLyricsApi.isSimilar(candClean, cleanTitle)
            if (!titleMatch) return@firstOrNull false
            val credits = (cand["artist-credit"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
            credits.any { c ->
                val cName = (c["name"] as? JsonPrimitive)?.contentOrNull
                    ?: ((c["artist"] as? JsonObject)?.get("name") as? JsonPrimitive)?.contentOrNull.orEmpty()
                cName.equals(cleanArtist, ignoreCase = true) ||
                    ArtistHelper.primaryArtist(cName).equals(cleanArtist, ignoreCase = true) ||
                    cName.contains(cleanArtist, ignoreCase = true)
            }
        } ?: return null
        return parseMusicBrainzRecording(matched, fallbackMbid = null)
    }

    private fun parseMusicBrainzRecording(
        obj: JsonObject,
        fallbackMbid: String?,
    ): MusicBrainzRecordingRelease {
        val mbid = (obj["id"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotBlank) ?: fallbackMbid
        val recTitle = (obj["title"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val firstRelease = (obj["first-release-date"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotBlank)
        val releases = (obj["releases"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
        var earliestDate: String? = null
        for (rel in releases) {
            val rg = rel["release-group"] as? JsonObject
            val secondaryTypes = (rg?.get("secondary-types") as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.lowercase(Locale.ROOT) }
                .orEmpty()
            // Do not let Greatest Hits/compilations override original studio/single dates.
            if ("compilation" in secondaryTypes || "dj-mix" in secondaryTypes) continue
            val candDate = (rg?.get("first-release-date") as? JsonPrimitive)?.contentOrNull?.trim()
                ?.takeIf(String::isNotBlank)
                ?: (rel["date"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotBlank)
            if (candDate != null && (earliestDate == null || candDate < earliestDate)) {
                earliestDate = candDate
            }
        }
        return MusicBrainzRecordingRelease(
            recordingMbid = mbid,
            title = recTitle,
            firstReleaseDate = firstRelease,
            earliestNonCompilationDate = earliestDate,
        )
    }

    private suspend fun lookupMetadataByMbids(
        mbids: List<String>,
        account: ScrobblerAccount = ScrobblerAccount(),
    ): Map<String, List<String>> {
        val clean = mbids.map { it.trim() }.filter { it.isNotBlank() && !mbidTagsCache.containsKey(it) }.distinct()
        if (clean.isEmpty()) return emptyMap()
        val base = normalizeServer(account.server, DEFAULT_SERVER).toHttpUrlOrNull() ?: return emptyMap()
        val resolved = hashMapOf<String, List<String>>()
        for (chunk in clean.chunked(25)) {
            val url = base.newBuilder()
                .addPathSegments("1/metadata/artist/")
                .addQueryParameter("artist_mbids", chunk.joinToString(","))
                .addQueryParameter("inc", "tag")
                .build()
            val req = Request.Builder().url(url).apply {
                if (account.connected) header("Authorization", "Token ${account.credential}")
            }.build()
            val response = call(req) ?: continue
            if (!response.successful) continue
            val entries = when (val el = response.element) {
                is JsonArray -> el.mapNotNull { it as? JsonObject }
                is JsonObject -> (el["payload"] as? JsonArray)?.mapNotNull { it as? JsonObject }
                    ?: (el["artists"] as? JsonArray)?.mapNotNull { it as? JsonObject }
                    ?: listOf(el)
                else -> emptyList()
            }
            for (obj in entries) {
                val mbid = (obj["artist_mbid"] as? JsonPrimitive)?.contentOrNull?.trim()
                val tags = extractTagsFromElement(obj)
                if (!mbid.isNullOrBlank() && tags.isNotEmpty()) {
                    mbidTagsCache[mbid] = tags
                    resolved[mbid] = tags
                }
                val name = (obj["name"] as? JsonPrimitive)?.contentOrNull?.trim()?.lowercase(Locale.ROOT)
                if (!name.isNullOrBlank() && tags.isNotEmpty()) {
                    artistTagsCache[name] = tags
                }
            }
        }
        return resolved
    }

    /**
     * Resolves artist genres from ListenBrainz metadata (MBID batch endpoint or
     * recording+artist lookup) and MusicBrainz artist tags, without requiring a
     * Last.fm API key.
     */
    suspend fun artistTags(
        artist: String,
        account: ScrobblerAccount = ScrobblerAccount(),
        mbid: String? = null,
        trackName: String? = null,
    ): List<String> = serviceResult({ emptyList() }) {
        val cleanArtist = artist.trim()
        if (cleanArtist.isBlank()) return@serviceResult emptyList()
        val cacheKey = cleanArtist.lowercase(Locale.ROOT)
        artistTagsCache[cacheKey]?.takeIf { it.isNotEmpty() }?.let { return@serviceResult it }

        val cleanMbid = mbid?.trim()?.takeIf { it.isNotBlank() }
        if (cleanMbid != null) {
            mbidTagsCache[cleanMbid]?.takeIf { it.isNotEmpty() }?.let { cached ->
                artistTagsCache[cacheKey] = cached
                return@serviceResult cached
            }
            lookupMetadataByMbids(listOf(cleanMbid), account)[cleanMbid]?.takeIf { it.isNotEmpty() }?.let { tags ->
                artistTagsCache[cacheKey] = tags
                return@serviceResult tags
            }
        }

        val cleanTrack = trackName?.trim()?.takeIf { it.isNotBlank() }
        if (cleanTrack != null) {
            val base = normalizeServer(account.server, DEFAULT_SERVER).toHttpUrlOrNull()
            if (base != null) {
                val lookupUrl = base.newBuilder()
                    .addPathSegments("1/metadata/lookup/")
                    .addQueryParameter("artist_name", cleanArtist)
                    .addQueryParameter("recording_name", cleanTrack)
                    .addQueryParameter("metadata", "true")
                    .addQueryParameter("inc", "artist")
                    .build()
                val req = Request.Builder().url(lookupUrl).apply {
                    if (account.connected) header("Authorization", "Token ${account.credential}")
                }.build()
                val response = call(req)
                if (response?.successful == true) {
                    val directTags = extractTagsFromElement(response.element)
                    if (directTags.isNotEmpty()) {
                        artistTagsCache[cacheKey] = directTags
                        return@serviceResult directTags
                    }
                    val lookupMbids = (response.body?.get("artist_mbids") as? JsonArray)
                        ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim() }
                        .orEmpty()
                    if (lookupMbids.isNotEmpty()) {
                        val mbidTags = lookupMetadataByMbids(lookupMbids, account).values.firstOrNull().orEmpty()
                        if (mbidTags.isNotEmpty()) {
                            artistTagsCache[cacheKey] = mbidTags
                            return@serviceResult mbidTags
                        }
                    }
                }
            }
        }

        // MusicBrainz artist search directly returns community genre tags and the artist MBID.
        val encoded = URLEncoder.encode("artist:\"$cleanArtist\"", StandardCharsets.UTF_8.name())
        val mbResp = musicBrainzRequest("https://musicbrainz.org/ws/2/artist/?query=$encoded&limit=3&fmt=json")
        val mbArtists = (mbResp?.body?.get("artists") as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
        val match = mbArtists.firstOrNull { candidate ->
            val candName = (candidate["name"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            candName.equals(cleanArtist, ignoreCase = true) ||
                ((candidate["score"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: 0) >= 90
        } ?: mbArtists.firstOrNull { candidate ->
            ((candidate["score"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: 0) >= 80
        }
        if (match != null) {
            val mbTags = extractTagsFromElement(match)
            if (mbTags.isNotEmpty()) {
                artistTagsCache[cacheKey] = mbTags
                return@serviceResult mbTags
            }
            val matchedMbid = (match["id"] as? JsonPrimitive)?.contentOrNull?.trim()
            if (!matchedMbid.isNullOrBlank()) {
                val lbTags = lookupMetadataByMbids(listOf(matchedMbid), account)[matchedMbid].orEmpty()
                if (lbTags.isNotEmpty()) {
                    artistTagsCache[cacheKey] = lbTags
                    return@serviceResult lbTags
                }
            }
        }
        emptyList()
    }

    /** Batch-resolves tags for many artists at once using ListenBrainz MBID metadata + MusicBrainz search. */
    suspend fun artistTagsBatch(
        artists: List<Pair<String, String?>>,
        account: ScrobblerAccount = ScrobblerAccount(),
    ): Map<String, List<String>> = artistTagsBatch(artists, account, emptyMap())

    suspend fun artistTagsBatch(
        artists: List<Pair<String, String?>>,
        account: ScrobblerAccount = ScrobblerAccount(),
        trackHints: Map<String, String>,
    ): Map<String, List<String>> = serviceResult({ emptyMap() }) {
        if (artists.isEmpty()) return@serviceResult emptyMap()
        val result = ConcurrentHashMap<String, List<String>>()
        // Return completed artists even when one fallback server stalls.
        withTimeoutOrNull(3_000L) {
            val pendingByMbid = mutableListOf<Pair<String, String>>()
            val pendingNames = mutableListOf<Pair<String, String?>>()
            for ((rawName, rawMbid) in artists) {
                val name = rawName.trim()
                if (name.isBlank()) continue
                val key = name.lowercase(Locale.ROOT)
                val cached = artistTagsCache[key] ?: rawMbid?.trim()?.let { mbidTagsCache[it] }
                if (!cached.isNullOrEmpty()) {
                    result[key] = cached
                } else {
                    val mbid = rawMbid?.trim()?.takeIf { it.isNotBlank() }
                    if (mbid != null) pendingByMbid += key to mbid else pendingNames += name to null
                }
            }
            suspend fun resolveNames(names: List<Pair<String, String?>>) {
                val pending = names.distinctBy { it.first.lowercase(Locale.ROOT) }
                val hinted = pending.filter { !trackHints[it.first.lowercase(Locale.ROOT)].isNullOrBlank() }
                coroutineScope {
                    hinted.take(12).map { (name, mbid) ->
                        async(Dispatchers.IO) {
                            val key = name.lowercase(Locale.ROOT)
                            val tags = lookupTagsByHint(name, trackHints[key].orEmpty(), account, mbid)
                            if (tags.isNotEmpty()) {
                                artistTagsCache[key] = tags
                                result[key] = tags
                            }
                        }
                    }.awaitAll()
                }
                coroutineScope {
                    pending.filter { !result.containsKey(it.first.lowercase(Locale.ROOT)) }.take(4).map { (name, mbid) ->
                        async(Dispatchers.IO) {
                            val key = name.lowercase(Locale.ROOT)
                            // Hinted lookups already ran above; only the artist fallback is missing.
                            artistTags(name, account, mbid).takeIf { it.isNotEmpty() }?.let { result[key] = it }
                        }
                    }.awaitAll()
                }
            }
            coroutineScope {
                val namesRequest = async { resolveNames(pendingNames) }
                val mbidsRequest = async {
                    if (pendingByMbid.isNotEmpty()) {
                        val resolved = lookupMetadataByMbids(pendingByMbid.map { it.second }, account)
                        val unresolved = pendingByMbid.filter { (key, mbid) ->
                            val tags = resolved[mbid] ?: mbidTagsCache[mbid]
                            if (!tags.isNullOrEmpty()) {
                                artistTagsCache[key] = tags
                                result[key] = tags
                                false
                            } else true
                        }
                        resolveNames(unresolved)
                    }
                }
                namesRequest.await()
                mbidsRequest.await()
            }
        }
        result.toMap()
    }

    private suspend fun lookupTagsByHint(
        artist: String,
        trackName: String,
        account: ScrobblerAccount,
        mbid: String?,
    ): List<String> {
        val base = normalizeServer(account.server, DEFAULT_SERVER).toHttpUrlOrNull() ?: return emptyList()
        val lookupUrl = base.newBuilder()
            .addPathSegments("1/metadata/lookup/")
            .addQueryParameter("artist_name", artist.trim())
            .addQueryParameter("recording_name", trackName.trim())
            .addQueryParameter("metadata", "true")
            .addQueryParameter("inc", "artist")
            .build()
        val req = Request.Builder().url(lookupUrl).apply {
            if (account.connected) header("Authorization", "Token ${account.credential}")
        }.build()
        val response = call(req) ?: return emptyList()
        if (!response.successful) return emptyList()
        val directTags = extractTagsFromElement(response.element)
        if (directTags.isNotEmpty()) return directTags
        val lookupMbids = (response.body?.get("artist_mbids") as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim() }
            .orEmpty()
            .ifEmpty { listOfNotNull(mbid?.takeIf(String::isNotBlank)) }
        if (lookupMbids.isNotEmpty()) {
            val mbidTags = lookupMetadataByMbids(lookupMbids, account).values.firstOrNull().orEmpty()
            if (mbidTags.isNotEmpty()) return mbidTags
        }
        return emptyList()
    }

    /** Personal CF recording recommendations `(title, artist)` from ListenBrainz. */
    suspend fun userRecommendations(
        account: ScrobblerAccount,
        count: Int = 40,
    ): List<Pair<String, String>> = serviceResult({ emptyList() }) {
        if (!account.connected) return@serviceResult emptyList()
        val base = normalizeServer(account.server, DEFAULT_SERVER).toHttpUrlOrNull() ?: return@serviceResult emptyList()
        val user = URLEncoder.encode(account.user.trim(), StandardCharsets.UTF_8.name()).replace("+", "%20")
        val url = base.newBuilder()
            .addPathSegments("1/cf/recommendation/user/$user/recording")
            .addQueryParameter("count", count.coerceIn(1, 100).toString())
            .build()
        val recResp = call(Request.Builder().url(url).header("Authorization", "Token ${account.credential}").build())
        val payload = recResp?.body?.get("payload") as? JsonObject ?: return@serviceResult emptyList()
        val mbids = (payload["mbids"] as? JsonArray)
            ?.mapNotNull { (it as? JsonObject)?.get("recording_mbid")?.let { el -> (el as? JsonPrimitive)?.contentOrNull?.trim() } }
            ?.filter { it.isNotBlank() }
            ?.distinct()
            .orEmpty()
        if (mbids.isEmpty()) return@serviceResult emptyList()
        coroutineScope {
            mbids.take(100).chunked(25).map { chunk ->
                async(Dispatchers.IO) {
                    val metaUrl = base.newBuilder()
                        .addPathSegments("1/metadata/recording/")
                        .addQueryParameter("recording_mbids", chunk.joinToString(","))
                        .addQueryParameter("inc", "artist")
                        .build()
                    val metaResp = call(Request.Builder().url(metaUrl).header("Authorization", "Token ${account.credential}").build())
                    val obj = metaResp?.body ?: return@async emptyList<Pair<String, String>>()
                    chunk.mapNotNull { mbid ->
                        val entry = obj[mbid] as? JsonObject ?: return@mapNotNull null
                        val recording = entry["recording"] as? JsonObject
                        val artistObj = entry["artist"] as? JsonObject
                        val title = (recording?.get("name") as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                        val artist = (artistObj?.get("name") as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotBlank() }
                            ?: ((artistObj?.get("artists") as? JsonArray)?.firstOrNull() as? JsonObject)
                                ?.get("name")?.let { (it as? JsonPrimitive)?.contentOrNull?.trim() }.orEmpty()
                        if (title.isNotBlank() && artist.isNotBlank()) title to artist else null
                    }
                }
            }.awaitAll().flatten()
        }
    }

    /** Personal loved recordings `(title, artist)` from ListenBrainz feedback API. */
    suspend fun userLovedTracks(
        account: ScrobblerAccount,
        count: Int = 100,
    ): List<Pair<String, String>> = serviceResult({ emptyList() }) {
        if (!account.connected) return@serviceResult emptyList()
        val base = normalizeServer(account.server, DEFAULT_SERVER).toHttpUrlOrNull() ?: return@serviceResult emptyList()
        val user = URLEncoder.encode(account.user.trim(), StandardCharsets.UTF_8.name()).replace("+", "%20")
        val url = base.newBuilder()
            .addPathSegments("1/feedback/user/$user/get-feedback")
            .addQueryParameter("score", "1")
            .addQueryParameter("count", count.coerceIn(1, 200).toString())
            .addQueryParameter("metadata", "true")
            .build()
        val resp = call(Request.Builder().url(url).header("Authorization", "Token ${account.credential}").build())
        val items = (resp?.body?.get("feedback") as? JsonArray).orEmpty()
        items.mapNotNull { el ->
            val meta = (el as? JsonObject)?.get("track_metadata") as? JsonObject ?: return@mapNotNull null
            val title = (meta["track_name"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val artist = (meta["artist_name"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            if (title.isNotBlank() && artist.isNotBlank()) title to artist else null
        }
    }

    /** Returns top artists tagged with [genre] via MusicBrainz tag search (works without Last.fm). */
    suspend fun genreArtists(genre: String, limit: Int = 20): List<String> = serviceResult({ emptyList() }) {
        val clean = genre.trim()
        if (clean.isBlank()) return@serviceResult emptyList()
        val cacheKey = "${clean.lowercase(Locale.ROOT)}:$limit"
        genreArtistsCache[cacheKey]?.let { return@serviceResult it }
        val encoded = URLEncoder.encode("tag:\"$clean\"", StandardCharsets.UTF_8.name())
        val resp = musicBrainzRequest(
            "https://musicbrainz.org/ws/2/artist/?query=$encoded&limit=${limit.coerceIn(1, 50)}&fmt=json",
        )
        val artists = (resp?.body?.get("artists") as? JsonArray)
            ?.mapNotNull { obj -> (obj as? JsonObject)?.get("name")?.let { (it as? JsonPrimitive)?.contentOrNull?.trim() } }
            ?.filter { it.isNotBlank() }
            ?.distinctBy { it.lowercase(Locale.ROOT) }
            .orEmpty()
        if (artists.isNotEmpty()) genreArtistsCache[cacheKey] = artists
        artists
    }

    private suspend fun post(type: String, listen: Listen, account: ScrobblerAccount): Boolean = serviceResult({ false }) {
        if (!account.connected) return@serviceResult false
        val payload = buildJsonObject {
            put("listen_type", type)
            put("payload", buildJsonArray {
                add(buildJsonObject {
                    if (type == "single") put("listened_at", listen.startedAtSec)
                    put("track_metadata", buildJsonObject {
                        put("artist_name", listen.artist)
                        put("track_name", listen.track)
                        if (!listen.album.isNullOrBlank()) put("release_name", listen.album)
                        put("additional_info", buildJsonObject {
                            put("media_player", "LastWave")
                            put("submission_client", "LastWave Android")
                            put("submission_client_version", BuildConfig.VERSION_NAME)
                            if (listen.durationMs > 0L) put("duration_ms", listen.durationMs)
                        })
                    })
                })
            })
        }
        val response = call(Request.Builder().url("${normalizeServer(account.server, DEFAULT_SERVER)}/1/submit-listens")
            .header("Authorization", "Token ${account.credential}")
            .post(payload.toString().toRequestBody("application/json".toMediaType())).build())
        val ok = response?.successful == true
        if (!ok) Log.i(TAG, "listenbrainz $type http=${response?.code ?: 0}")
        // The single-listen payload cannot become valid by retrying unchanged metadata.
        ok || (type == "single" && response?.code == 400)
    }

    companion object { const val DEFAULT_SERVER = "https://api.listenbrainz.org" }
}

@Singleton
class LibreFmClient @Inject constructor(
    private val http: OkHttpClient,
    private val prefs: ExtraScrobblerPreferences,
) : ExtraScrobbler {
    override val service = ExtraService.LIBREFM

    internal suspend fun call(base: String, params: Map<String, String>): ApiResponse? {
        val signed = params + ("api_key" to API_KEY)
        val form = FormBody.Builder().apply {
            (signed + ("api_sig" to LastFmSigner.sign(signed, API_SECRET)) + ("format" to "json"))
                .forEach { (key, value) -> add(key, value) }
        }.build()
        return http.send(Request.Builder().url("$base/2.0/").post(form).build())
    }

    suspend fun connect(user: String, password: String, server: String): String? = serviceResult(
        { if (it is IllegalArgumentException) "Enter a valid server address." else "Could not connect to Libre.fm." },
    ) {
        val username = user.trim()
        if (username.isEmpty() || password.isEmpty()) return@serviceResult "Enter your username and password."
        val base = normalizeServer(server, DEFAULT_SERVER)
        val response = call(base, mapOf(
            "method" to "auth.getMobileSession",
            "username" to username,
            "authToken" to LastFmSigner.md5(username.lowercase(Locale.ROOT) + LastFmSigner.md5(password)),
        )) ?: return@serviceResult "Could not reach $base."
        val body = response.body
        val session = body?.get("session") as? JsonObject
        val key = (session?.get("key") as? JsonPrimitive)?.contentOrNull
        if (!response.successful || key.isNullOrEmpty() || body?.containsKey("error") == true) {
            return@serviceResult (body?.get("message") as? JsonPrimitive)?.contentOrNull ?: "Sign-in was not accepted."
        }
        prefs.save(service, ScrobblerAccount(key,
            (session?.get("name") as? JsonPrimitive)?.contentOrNull ?: username, server.trim()))
        null
    }

    override suspend fun nowPlaying(listen: Listen, account: ScrobblerAccount) = write("track.updateNowPlaying", account,
        mapOf("artist" to listen.artist, "track" to listen.track, "album" to listen.album.orEmpty()))

    override suspend fun submit(listen: Listen, account: ScrobblerAccount) = write("track.scrobble", account, mapOf(
        "artist[0]" to listen.artist,
        "track[0]" to listen.track,
        "album[0]" to listen.album.orEmpty(),
        "timestamp[0]" to listen.startedAtSec.toString(),
    ))

    private suspend fun write(method: String, account: ScrobblerAccount, params: Map<String, String>): Boolean = serviceResult({ false }) {
        if (!account.connected) return@serviceResult false
        val response = call(normalizeServer(account.server, DEFAULT_SERVER),
            mapOf("method" to method, "sk" to account.credential) + params.filterValues { it.isNotEmpty() })
        val body = response?.body
        if (response?.successful != true || body == null || "error" in body) {
            Log.i(TAG, "librefm $method http=${response?.code ?: 0}")
            return@serviceResult false
        }
        val result = if (method == "track.scrobble") {
            (body["scrobbles"] as? JsonObject)?.get("scrobble") as? JsonObject
        } else body["nowplaying"] as? JsonObject
        val code = ((result?.get("ignoredMessage") as? JsonObject)?.get("code") as? JsonPrimitive)?.contentOrNull?.toIntOrNull()
        // Retrying permanently rejected metadata would block all later queued listens.
        val permanentRejection = code != null && code in 1..4
        if (permanentRejection) Log.i(TAG, "librefm $method ignored=$code")
        code == 0 || code == 91 || permanentRejection
    }

    companion object {
        const val DEFAULT_SERVER = "https://libre.fm"
        // GNU FM validates only the lengths; it cannot verify Last.fm API secrets.
        private const val API_KEY = "00000000000000000000000000000000"
        private const val API_SECRET = "00000000000000000000000000000000"
    }
}

@Singleton
class ExtraScrobblers internal constructor(
    private val prefs: ExtraScrobblerPreferences,
    private val services: List<ExtraScrobbler>,
    private val scope: CoroutineScope,
) {
    @Inject constructor(prefs: ExtraScrobblerPreferences, listenBrainz: ListenBrainzClient, libreFm: LibreFmClient) :
        this(prefs, listOf(listenBrainz, libreFm), CoroutineScope(SupervisorJob() + Dispatchers.IO))

    private class ServiceState {
        val mutex = Mutex()
        var account = ScrobblerAccount()
        val queue = ArrayDeque<Listen>()
        val submitted = linkedSetOf<Pair<List<String>, Long>>()
        var nowPlaying: Pair<Long, List<String>>? = null
    }

    private val states = services.associate { it.service to ServiceState() }
    private val nowPlayingGeneration = AtomicLong()
    private val _scrobbleEvents = MutableSharedFlow<ExtraService>(extraBufferCapacity = 1)
    val scrobbleEvents = _scrobbleEvents.asSharedFlow()

    init {
        services.forEach { service ->
            scope.launch {
                prefs.account(service.service).collect { account ->
                    val state = states.getValue(service.service)
                    state.mutex.withLock { updateAccount(state, account) }
                }
            }
        }
    }

    fun resetNowPlaying() { nowPlayingGeneration.incrementAndGet() }

    fun nowPlaying(listen: Listen) {
        if (listen.artist.isBlank() || listen.track.isBlank()) return
        val generation = nowPlayingGeneration.get()
        forEachConnected { service, state ->
            flush(service, state)
            val key = generation to listen.trackKey
            if (generation == nowPlayingGeneration.get() && state.nowPlaying != key && service.nowPlaying(listen, state.account)) {
                state.nowPlaying = key
            }
        }
    }

    fun submit(listen: Listen) {
        if (listen.artist.isBlank() || listen.track.isBlank() || listen.startedAtSec <= 0L) return
        forEachConnected { service, state ->
            // Last.fm retries must not enqueue or resend the same listen to a successful service.
            if (listen.submissionKey !in state.submitted && state.queue.none { it.submissionKey == listen.submissionKey }) {
                state.queue.addLast(listen)
                while (state.queue.size > MAX_QUEUE) state.queue.removeFirst()
            }
            flush(service, state)
        }
    }

    private suspend fun flush(service: ExtraScrobbler, state: ServiceState) {
        while (state.queue.isNotEmpty()) {
            val account = prefs.current(service.service)
            if (account != state.account) {
                updateAccount(state, account)
                return
            }
            val listen = state.queue.first()
            if (!service.submit(listen, account)) return
            state.queue.removeFirst()
            ExtraScrobbleStamp.version.incrementAndGet()
            _scrobbleEvents.tryEmit(service.service)
            state.submitted.add(listen.submissionKey)
            if (state.submitted.size > MAX_QUEUE) state.submitted.remove(state.submitted.first())
        }
    }

    private fun forEachConnected(block: suspend (ExtraScrobbler, ServiceState) -> Unit) {
        services.forEach { service ->
            scope.launch {
                serviceResult({ Log.i(TAG, "${service.service.displayName} submission failed"); Unit }) {
                    val state = states.getValue(service.service)
                    state.mutex.withLock {
                        updateAccount(state, prefs.current(service.service))
                        if (state.account.connected) block(service, state)
                    }
                }
            }
        }
    }

    private fun updateAccount(state: ServiceState, account: ScrobblerAccount) {
        if (state.account == account) return
        // Pending listens belong to the old account, never to its replacement.
        state.account = account
        state.queue.clear()
        state.submitted.clear()
        state.nowPlaying = null
    }

    private companion object { const val MAX_QUEUE = 200 }
}
