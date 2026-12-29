package com.lastwave.app.data.scrobbler

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import com.lastwave.app.BuildConfig
import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.local.db.ListeningHistoryDao
import com.lastwave.app.data.local.db.ListeningHistoryEntity
import com.lastwave.app.data.local.db.insertNewListens
import com.lastwave.app.data.local.db.scrobbleListen
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.io.Reader
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import okhttp3.CacheControl
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

data class LastFmTransferState(
    val running: Boolean = false,
    val imported: Int = 0,
    val total: Int = 0,
    val skipped: Int = 0,
    val message: String? = null,
)

/** Columns of the scrobble CSV that lastfm.ghan.nl and mainstream.ghan.nl export. */
internal val LASTFM_EXPORT_COLUMNS = listOf("uts", "utc_time", "artist", "artist_mbid", "album", "album_mbid", "track", "track_mbid")

// Limits from listenbrainz-server webserver/views/api_tools.py (MAX_LISTENS_PER_REQUEST,
// MAX_LISTEN_SIZE, LISTEN_MINIMUM_TS). A request is rejected whole when it is larger than
// count * MAX_LISTEN_SIZE, so each listen keeps headroom for the payload wrapper.
internal const val LB_MAX_LISTENS_PER_REQUEST = 1000
internal const val LB_MAX_LISTEN_BYTES = 10_000
internal const val LB_LISTEN_MINIMUM_TS = 1_033_410_600L

private val UUID = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")

internal fun csvLine(values: List<String>): String =
    values.joinToString(",") { "\"" + it.replace("\"", "\"\"") + "\"" } + "\r\n"

/** RFC 4180 rows: quoted fields may contain commas, doubled quotes and line breaks. */
internal suspend fun readCsv(reader: Reader, consume: suspend (List<String>) -> Unit) {
    val row = ArrayList<String>()
    val field = StringBuilder()
    var quoted = false
    var afterQuote = false
    suspend fun endRow() {
        row.add(field.toString())
        field.setLength(0)
        if (row.size > 1 || row[0].isNotBlank()) consume(row.toList())
        row.clear()
    }
    val input = reader.buffered()
    while (true) {
        val c = input.read()
        if (c < 0) break
        val ch = c.toChar()
        when {
            quoted && ch == '"' -> { quoted = false; afterQuote = true }
            quoted -> field.append(ch)
            ch == '"' -> { if (afterQuote) field.append('"'); quoted = true; afterQuote = false }
            ch == ',' -> { row.add(field.toString()); field.setLength(0); afterQuote = false }
            ch == '\n' -> { endRow(); afterQuote = false }
            ch == '\r' -> Unit
            else -> { field.append(ch); afterQuote = false }
        }
    }
    if (field.isNotEmpty() || row.isNotEmpty()) endRow()
}

/** One export row as a ListenBrainz import listen, or null when the server would reject it. */
internal fun importListen(columns: Map<String, String>, nowSec: Long): String? {
    fun value(name: String) = columns[name].orEmpty().replace("\u0000", "").trim()
    val listenedAt = value("uts").toLongOrNull()?.takeIf { it >= LB_LISTEN_MINIMUM_TS && it < nowSec } ?: return null
    val artist = value("artist").ifEmpty { return null }
    val track = value("track").ifEmpty { return null }
    val album = value("album")
    fun mbid(name: String) = value(name).takeIf { UUID.matches(it) }
    val listen = buildJsonObject {
        put("listened_at", listenedAt)
        put("track_metadata", buildJsonObject {
            put("artist_name", artist)
            put("track_name", track)
            if (album.isNotEmpty()) put("release_name", album)
            put("additional_info", buildJsonObject {
                put("submission_client", "LastWave")
                put("submission_client_version", BuildConfig.VERSION_NAME)
                put("original_submission_client", "Last.fm")
                mbid("artist_mbid")?.let { put("artist_mbids", buildJsonArray { add(JsonPrimitive(it)) }) }
                mbid("album_mbid")?.let { put("release_mbid", it) }
                mbid("track_mbid")?.let { put("track_mbid", it) }
            })
        })
    }.toString()
    return listen.takeIf { it.toByteArray(Charsets.UTF_8).size <= LB_MAX_LISTEN_BYTES }
}

/** One export row as a play saved on this phone, or null when it lacks a date, artist or track. */
internal fun phoneListen(columns: Map<String, String>, account: String): ListeningHistoryEntity? {
    fun value(name: String) = columns[name].orEmpty().trim()
    val listenedAt = value("uts").toLongOrNull()?.takeIf { it > 0L } ?: return null
    val artist = value("artist").ifEmpty { return null }
    val track = value("track").ifEmpty { return null }
    // Same source and account as the recent-plays copy, so the two never double-count a play.
    return scrobbleListen("lastfm", account.lowercase(Locale.ROOT), track, artist, value("album"), listenedAt * 1000L)
}

internal fun importPayload(listens: List<String>): String =
    listens.joinToString(",", "{\"listen_type\":\"import\",\"payload\":[", "]}")

internal fun transferAuthorizationError(response: ApiResponse): String {
    val reason = response.body?.get("error").text().orEmpty()
    return when {
        reason.contains("verified email", ignoreCase = true) ->
            "ListenBrainz requires a verified email address. Verify your email at https://metabrainz.org/profile, then run the transfer again."
        reason.contains("paused", ignoreCase = true) ->
            "Your ListenBrainz account is paused and cannot accept listens. Contact https://metabrainz.org/contact before retrying."
        reason == "Invalid authorization token." || reason == "Invalid access token." ->
            "ListenBrainz no longer accepts your token. Reconnect ListenBrainz and run the transfer again."
        reason.contains("Insufficient scope", ignoreCase = true) ->
            "This token cannot submit listens. Connect with your ListenBrainz user token and run the transfer again."
        else -> "ListenBrainz refused permission to import (HTTP ${response.code}). Check your account at https://listenbrainz.org/settings/ before retrying."
    }
}

private class TransferStopped(message: String) : Exception(message)

/**
 * Copies a Last.fm history to ListenBrainz or to this phone. lastfm.ghan.nl and mainstream.ghan.nl build their CSV in
 * the browser from Last.fm's user.getRecentTracks; only mainstream.ghan.nl serves it through
 * its own keyless relay, so pages come from there and Last.fm API keys stay out of the app
 * (Last.fm no longer hands them to free accounts). Re-running is safe because
 * ListenBrainz drops listens whose user, listened_at and metadata already exist
 * (listenstore insert: "rows absent from the result were duplicates").
 */
@Singleton
class LastFmTransfer @Inject constructor(
    @ApplicationContext private val context: Context,
    http: OkHttpClient,
    private val listenBrainz: ListenBrainzClient,
    private val extraStats: ExtraStatsRepository,
    private val accounts: ExtraScrobblerPreferences,
    private val history: ListeningHistoryDao,
    private val applicationScope: CoroutineScope,
) {
    private val http = http.newBuilder().callTimeout(60, TimeUnit.SECONDS).build()
    private val json = Json { ignoreUnknownKeys = true }
    private val exportFile get() = File(context.noBackupFilesDir, "lastfm-transfer.csv")
    private val _state = MutableStateFlow(LastFmTransferState())
    val state = _state.asStateFlow()
    private var job: Job? = null

    @Synchronized
    fun start(username: String, toPhone: Boolean = false) {
        val user = username.trim()
        if (job?.isActive == true || user.isEmpty()) return
        _state.value = LastFmTransferState(running = true, message = if (toPhone) "Starting" else "Checking your ListenBrainz account")
        job = applicationScope.launch(Dispatchers.IO) {
            var progress = LastFmTransferState(running = true)
            try {
                val account = if (toPhone) null else accounts.current(ExtraService.LISTENBRAINZ).also {
                    if (!it.connected) throw TransferStopped("Connect ListenBrainz first.")
                    validateToken(it)
                    validateImportPermission(it)
                }
                val total = download(user) { page, pages ->
                    _state.value = progress.copy(message = "Downloading Last.fm scrobbles: page $page of $pages")
                }
                if (total == 0) throw TransferStopped("No scrobbles found for $user on Last.fm.")
                progress = progress.copy(total = total)
                if (account == null) {
                    saveToPhone(user) { saved, other ->
                        progress = progress.copy(imported = saved, skipped = other)
                        _state.value = progress.copy(message = "Saving on this phone: ${saved + other} / $total")
                    }
                    _state.value = progress.copy(running = false, message = "Saved on this phone: ${progress.imported} new plays" +
                        if (progress.skipped > 0) " · ${progress.skipped} already saved or missing artist, track or date" else "")
                    return@launch
                }
                _state.value = progress.copy(message = "Importing into ListenBrainz")
                submitAll(account) { imported, skipped ->
                    progress = progress.copy(imported = imported, skipped = skipped)
                    _state.value = progress.copy(message = "Importing into ListenBrainz: $imported / $total")
                }
                _state.value = progress.copy(running = false, message = "Transfer completed: ${progress.imported} songs imported" +
                    if (progress.skipped > 0) " · ${progress.skipped} skipped (missing artist, track or date)" else "")
            } catch (stopped: TransferStopped) {
                _state.value = progress.copy(running = false, message = stopped.message)
            } catch (cancelled: CancellationException) {
                _state.value = progress.copy(running = false, message = "Transfer cancelled. Running it again is safe; plays already copied are skipped.")
                throw cancelled
            } catch (_: Exception) {
                _state.value = progress.copy(running = false,
                    message = "Transfer stopped: couldn't reach Last.fm or ListenBrainz. Check your connection and try again; listens already imported are not duplicated.")
            } finally {
                if (!toPhone && progress.imported > 0) {
                    ExtraScrobbleStamp.version.incrementAndGet()
                    extraStats.invalidate(ExtraService.LISTENBRAINZ)
                }
                exportFile.delete()
            }
        }
        runCatching { ContextCompat.startForegroundService(context, Intent(context, LastFmTransferService::class.java)) }
    }

    fun cancel() { job?.cancel() }

    /** Stops a running transfer and waits, so nothing it saves can land after history is cleared. */
    suspend fun cancelAndJoin() { job?.cancelAndJoin() }

    private fun listenBrainzUrl(account: ScrobblerAccount, path: String) =
        "${normalizeServer(account.server, ListenBrainzClient.DEFAULT_SERVER)}/1/$path"

    private suspend fun brainzRequest(account: ScrobblerAccount, path: String, listens: List<String>? = null): ApiResponse {
        val request = Request.Builder().url(listenBrainzUrl(account, path))
            .header("Authorization", "Token ${account.credential}").cacheControl(CacheControl.FORCE_NETWORK)
            .apply { if (listens != null) post(importPayload(listens).toRequestBody("application/json".toMediaType())) }
            .build()
        var attempt = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            val response = listenBrainz.call(request)
            if (response?.code == 401 || response?.code == 403) {
                throw TransferStopped(transferAuthorizationError(response))
            }
            if (response != null && response.code != 408 && response.code != 429 && response.code !in 500..599) return response
            if (++attempt > 6) throw TransferStopped(
                if (response == null) "No network connection. Reconnect and run the transfer again; imported listens are not duplicated."
                else "ListenBrainz is unavailable (HTTP ${response.code}). Try again later; imported listens are not duplicated.")
            // call() also waits out server rate limits, including long reset windows.
            delay(minOf(60_000L, 1_000L shl attempt))
        }
    }

    private suspend fun validateToken(account: ScrobblerAccount) {
        val response = brainzRequest(account, "validate-token")
        if (!response.successful) throw IOException("validate-token HTTP ${response.code}")
        when ((response.body?.get("valid") as? JsonPrimitive)?.booleanOrNull) {
            true -> Unit
            false -> throw TransferStopped("ListenBrainz no longer accepts your token. Reconnect ListenBrainz and run the transfer again.")
            null -> throw IOException("Invalid token validation response")
        }
    }

    private suspend fun validateImportPermission(account: ScrobblerAccount) {
        // Token validation skips email/pause checks. An empty import checks those first,
        // then rejects the empty payload without storing any listens (server api.py).
        val response = brainzRequest(account, "submit-listens", emptyList())
        if (response.successful || (response.code == 400 &&
                response.body?.get("error").text() == "JSON document does not contain any listens")) return
        throw TransferStopped("ListenBrainz could not check upload permission (HTTP ${response.code}). Try again later.")
    }

    /** Writes every dated scrobble to the private export file and returns how many were written. */
    private suspend fun download(user: String, onPage: (Int, Int) -> Unit): Int {
        // Freezing the upper bound keeps pages stable while new scrobbles arrive.
        val until = System.currentTimeMillis() / 1000L
        var pages = 1
        var page = 1
        var rows = 0
        exportFile.bufferedWriter().use { out ->
            out.write(csvLine(LASTFM_EXPORT_COLUMNS))
            while (page <= pages) {
                val recent = recentTracks(user, page, until)
                if (page == 1) pages = (recent["@attr"] as JsonObject).getValue("totalPages").text()!!.toInt()
                val tracks = when (val track = recent["track"]) {
                    is JsonArray -> track
                    is JsonObject -> listOf(track)
                    else -> emptyList()
                }
                for (element in tracks) {
                    currentCoroutineContext().ensureActive()
                    val track = element as? JsonObject ?: continue
                    val date = track["date"] as? JsonObject ?: continue // now playing has no date
                    val artist = track["artist"] as? JsonObject
                    val album = track["album"] as? JsonObject
                    out.write(csvLine(listOf(
                        date["uts"].text().orEmpty(), date["#text"].text().orEmpty(),
                        artist?.get("#text").text().orEmpty(), artist?.get("mbid").text().orEmpty(),
                        album?.get("#text").text().orEmpty(), album?.get("mbid").text().orEmpty(),
                        track["name"].text().orEmpty(), track["mbid"].text().orEmpty(),
                    )))
                    rows++
                }
                onPage(page, pages)
                page++
            }
        }
        return rows
    }

    private suspend fun recentTracks(user: String, page: Int, until: Long): JsonObject {
        val lastFm = "http://ws.audioscrobbler.com/2.0/".toHttpUrl().newBuilder()
            .addQueryParameter("method", "user.getRecentTracks").addQueryParameter("user", user)
            .addQueryParameter("limit", "200").addQueryParameter("page", page.toString())
            .addQueryParameter("to", until.toString()).addQueryParameter("extended", "0")
            .addQueryParameter("format", "json").build()
        // The relay adds its own API key and wraps Last.fm's reply in "contents". Without
        // X-Requested-With (sent by the site's jQuery) it prefixes the JSON with PHP warnings.
        val request = Request.Builder().url("https://mainstream.ghan.nl/proxy.php".toHttpUrl().newBuilder()
            .addQueryParameter("mode", "json").addQueryParameter("url", lastFm.toString()).build())
            .header("X-Requested-With", "XMLHttpRequest")
            .header("User-Agent", "LastWave/${BuildConfig.VERSION_NAME}").build()
        var failure: IOException? = null
        repeat(5) { attempt ->
            if (attempt > 0) delay(2_000L shl attempt)
            try {
                val (code, text) = fetch(request)
                val parsed = runCatching { json.parseToJsonElement(text.substring(text.indexOf('{').coerceAtLeast(0))) }
                    .getOrNull() as? JsonObject ?: throw IOException("Last.fm HTTP $code")
                val body = parsed["contents"] as? JsonObject ?: throw IOException("Relay HTTP $code")
                when ((body["error"] as? JsonPrimitive)?.intOrNull) {
                    null -> {
                        val recent = body["recenttracks"] as? JsonObject ?: throw IOException("Last.fm HTTP $code")
                        val attr = recent["@attr"] as? JsonObject
                        val totalPages = attr?.get("totalPages").text()?.toIntOrNull()
                        val returnedPage = attr?.get("page").text()?.toIntOrNull()
                        val tracks = recent["track"]
                        // A malformed or missing page must be retried, not reported as a completed export.
                        if (code !in 200..299 || totalPages == null || totalPages < 0 || returnedPage != page ||
                            (tracks !is JsonArray && tracks !is JsonObject) ||
                            (page <= totalPages && tracks is JsonArray && tracks.isEmpty())) {
                            throw IOException("Incomplete Last.fm page $page")
                        }
                        return recent
                    }
                    6 -> throw TransferStopped("Last.fm user \"$user\" was not found.")
                    17 -> throw TransferStopped("$user hides their recent listening on Last.fm. Turn it on in Last.fm privacy settings and try again.")
                    else -> throw IOException("Last.fm error")
                }
            } catch (error: IOException) {
                currentCoroutineContext().ensureActive()
                failure = error
            }
        }
        throw failure ?: IOException("Last.fm request failed")
    }

    private suspend fun fetch(request: Request): Pair<Int, String> = suspendCancellableCoroutine { continuation ->
        val call = http.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) continuation.resumeWith(Result.failure(e))
            }
            override fun onResponse(call: Call, response: Response) {
                val result = runCatching { response.use { it.code to it.body?.string().orEmpty() } }
                if (continuation.isActive) continuation.resumeWith(result)
            }
        })
    }

    private suspend fun saveToPhone(user: String, onProgress: (Int, Int) -> Unit) {
        var processed = 0
        var saved = 0
        val batch = ArrayList<ListeningHistoryEntity>(500)
        suspend fun flush() {
            if (batch.isNotEmpty()) saved += history.insertNewListens(batch)
            batch.clear()
            onProgress(saved, processed - saved)
        }
        var header: List<String>? = null
        exportFile.bufferedReader().use { reader ->
            readCsv(reader) { row ->
                currentCoroutineContext().ensureActive()
                val names = header ?: run { header = row; return@readCsv }
                processed++
                phoneListen(names.zip(row).toMap(), user)?.let(batch::add)
                if (batch.size == 500) flush()
            }
        }
        flush()
    }

    private suspend fun submitAll(account: ScrobblerAccount, onProgress: (Int, Int) -> Unit) {
        var imported = 0
        var skipped = 0
        val batch = ArrayList<String>(LB_MAX_LISTENS_PER_REQUEST)
        suspend fun flush() {
            if (batch.isEmpty()) return
            submit(account, batch) { accepted, rejected ->
                imported += accepted
                skipped += rejected
                onProgress(imported, skipped)
            }
            batch.clear()
        }
        val nowSec = System.currentTimeMillis() / 1000L
        var header: List<String>? = null
        exportFile.bufferedReader().use { reader ->
            readCsv(reader) { row ->
                currentCoroutineContext().ensureActive()
                val names = header ?: run { header = row; return@readCsv }
                val listen = importListen(names.zip(row).toMap(), nowSec)
                if (listen == null) skipped++ else batch.add(listen)
                if (batch.size == LB_MAX_LISTENS_PER_REQUEST) flush()
            }
        }
        flush()
        onProgress(imported, skipped)
    }

    private suspend fun submit(account: ScrobblerAccount, listens: List<String>, onProgress: (Int, Int) -> Unit) {
        val response = brainzRequest(account, "submit-listens", listens)
        when {
            response.successful -> onProgress(listens.size, 0)
            response.code == 400 || response.code == 413 -> {
                if (listens.size == 1) {
                    onProgress(0, 1)
                } else {
                    val half = listens.size / 2
                    // Record each accepted half immediately, even if a later half fails or is cancelled.
                    submit(account, listens.subList(0, half), onProgress)
                    submit(account, listens.subList(half, listens.size), onProgress)
                }
            }
            else -> throw TransferStopped("ListenBrainz rejected the import (HTTP ${response.code}). Try again later; imported listens are not duplicated.")
        }
    }
}

private fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.contentOrNull

@HiltViewModel
class LastFmTransferViewModel @Inject constructor(
    private val transfer: LastFmTransfer,
    session: SessionPreferences,
) : ViewModel() {
    val state = transfer.state
    val session = session.session
    fun start(username: String, toPhone: Boolean = false) = transfer.start(username, toPhone)
    fun cancel() = transfer.cancel()
}
