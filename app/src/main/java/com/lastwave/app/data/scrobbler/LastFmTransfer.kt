package com.lastwave.app.data.scrobbler

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import com.lastwave.app.BuildConfig
import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.local.awaitLoadedSession
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.io.Reader
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
import okhttp3.HttpUrl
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

internal fun importPayload(listens: List<String>): String =
    listens.joinToString(",", "{\"listen_type\":\"import\",\"payload\":[", "]}")

private class TransferStopped(message: String) : Exception(message)

/**
 * Last.fm → ListenBrainz transfer. The export sites build their CSV in the browser from
 * Last.fm's user.getRecentTracks, so this does the same on the device: the direct API with
 * the user's own key, else mainstream.ghan.nl's relay. Re-running is safe because
 * ListenBrainz drops listens whose user, listened_at and metadata already exist
 * (listenstore insert: "rows absent from the result were duplicates").
 */
@Singleton
class LastFmTransfer @Inject constructor(
    @ApplicationContext private val context: Context,
    http: OkHttpClient,
    private val listenBrainz: ListenBrainzClient,
    private val accounts: ExtraScrobblerPreferences,
    private val session: SessionPreferences,
    private val applicationScope: CoroutineScope,
) {
    private val http = http.newBuilder().callTimeout(60, TimeUnit.SECONDS).build()
    private val json = Json { ignoreUnknownKeys = true }
    private val exportFile get() = File(context.noBackupFilesDir, "lastfm-transfer.csv")
    private val _state = MutableStateFlow(LastFmTransferState())
    val state = _state.asStateFlow()
    private var job: Job? = null

    @Synchronized
    fun start(username: String) {
        val user = username.trim()
        if (job?.isActive == true || user.isEmpty()) return
        _state.value = LastFmTransferState(running = true, message = "Checking your ListenBrainz account")
        job = applicationScope.launch(Dispatchers.IO) {
            var progress = LastFmTransferState(running = true)
            try {
                val account = accounts.current(ExtraService.LISTENBRAINZ)
                if (!account.connected) throw TransferStopped("Connect ListenBrainz first.")
                validateToken(account)
                val total = download(user) { page, pages ->
                    _state.value = progress.copy(message = "Downloading Last.fm scrobbles: page $page of $pages")
                }
                if (total == 0) throw TransferStopped("No scrobbles found for $user on Last.fm.")
                progress = progress.copy(total = total)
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
                _state.value = progress.copy(running = false, message = "Transfer cancelled. Running it again is safe; ListenBrainz skips listens it already has.")
                throw cancelled
            } catch (_: Exception) {
                _state.value = progress.copy(running = false,
                    message = "Transfer stopped: couldn't reach Last.fm or ListenBrainz. Check your connection and try again; listens already imported are not duplicated.")
            } finally {
                exportFile.delete()
            }
        }
        runCatching { ContextCompat.startForegroundService(context, Intent(context, LastFmTransferService::class.java)) }
    }

    fun cancel() { job?.cancel() }

    private fun listenBrainzUrl(account: ScrobblerAccount, path: String) =
        "${normalizeServer(account.server, ListenBrainzClient.DEFAULT_SERVER)}/1/$path"

    private suspend fun validateToken(account: ScrobblerAccount) {
        val response = listenBrainz.call(Request.Builder().url(listenBrainzUrl(account, "validate-token"))
            .header("Authorization", "Token ${account.credential}").cacheControl(CacheControl.FORCE_NETWORK).build())
            ?: throw TransferStopped("No network connection. Connect to the internet and try again.")
        if (response.code == 401 || (response.successful && (response.body?.get("valid") as? JsonPrimitive)?.booleanOrNull != true)) {
            throw TransferStopped("ListenBrainz no longer accepts your token. Reconnect ListenBrainz and try again.")
        }
        if (!response.successful) throw IOException("validate-token HTTP ${response.code}")
    }

    /** Writes every dated scrobble to the private export file and returns how many were written. */
    private suspend fun download(user: String, onPage: (Int, Int) -> Unit): Int {
        val apiKey = session.awaitLoadedSession().apiKey
        // Freezing the upper bound keeps pages stable while new scrobbles arrive.
        val until = System.currentTimeMillis() / 1000L
        var viaRelay = apiKey.isBlank()
        var pages = 1
        var page = 1
        var rows = 0
        exportFile.bufferedWriter().use { out ->
            out.write(csvLine(LASTFM_EXPORT_COLUMNS))
            while (page <= pages) {
                val recent = try {
                    recentTracks(user, apiKey, page, until, viaRelay)
                } catch (primaryFailed: IOException) {
                    if (viaRelay) throw primaryFailed
                    viaRelay = true
                    recentTracks(user, apiKey, page, until, viaRelay = true)
                }
                if (page == 1) pages = (recent["@attr"] as? JsonObject)?.get("totalPages").text()?.toIntOrNull() ?: 0
                val tracks = when (val track = recent["track"]) {
                    is JsonArray -> track
                    is JsonObject -> listOf(track)
                    else -> emptyList()
                }
                for (element in tracks) {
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

    private suspend fun recentTracks(user: String, apiKey: String, page: Int, until: Long, viaRelay: Boolean): JsonObject {
        fun lastFm(base: String): HttpUrl.Builder = base.toHttpUrl().newBuilder()
            .addQueryParameter("method", "user.getRecentTracks").addQueryParameter("user", user)
            .addQueryParameter("limit", "200").addQueryParameter("page", page.toString())
            .addQueryParameter("to", until.toString()).addQueryParameter("extended", "0")
            .addQueryParameter("format", "json")
        // The relay is mainstream.ghan.nl's own proxy; it adds its API key and wraps the reply in "contents".
        val request = if (viaRelay) {
            Request.Builder().url("https://mainstream.ghan.nl/proxy.php".toHttpUrl().newBuilder()
                .addQueryParameter("mode", "json")
                .addQueryParameter("url", lastFm("http://ws.audioscrobbler.com/2.0/").build().toString()).build())
                .header("X-Requested-With", "XMLHttpRequest")
        } else {
            Request.Builder().url(lastFm("https://ws.audioscrobbler.com/2.0/").addQueryParameter("api_key", apiKey).build())
        }.header("User-Agent", "LastWave/${BuildConfig.VERSION_NAME}").build()
        var failure: IOException? = null
        repeat(3) { attempt ->
            if (attempt > 0) delay(2_000L shl attempt)
            try {
                val (code, text) = fetch(request)
                val parsed = runCatching { json.parseToJsonElement(text.substring(text.indexOf('{').coerceAtLeast(0))) }
                    .getOrNull() as? JsonObject ?: throw IOException("Last.fm HTTP $code")
                val body = if (viaRelay) parsed["contents"] as? JsonObject ?: throw IOException("Relay HTTP $code") else parsed
                when ((body["error"] as? JsonPrimitive)?.intOrNull) {
                    null -> return body["recenttracks"] as? JsonObject ?: throw IOException("Last.fm HTTP $code")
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

    private suspend fun submitAll(account: ScrobblerAccount, onProgress: (Int, Int) -> Unit) {
        var imported = 0
        var skipped = 0
        val batch = ArrayList<String>(LB_MAX_LISTENS_PER_REQUEST)
        suspend fun flush() {
            if (batch.isEmpty()) return
            val accepted = submit(account, batch.toList())
            imported += accepted
            skipped += batch.size - accepted
            batch.clear()
            onProgress(imported, skipped)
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

    /**
     * Returns how many listens ListenBrainz accepted. A 400 rejects the whole request, so the
     * batch is halved until the bad listen is isolated and counted as skipped.
     */
    private suspend fun submit(account: ScrobblerAccount, listens: List<String>): Int {
        var attempt = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            // call() serializes writes and waits out X-RateLimit-Reset-In / Retry-After before sending.
            val response = listenBrainz.call(Request.Builder().url(listenBrainzUrl(account, "submit-listens"))
                .header("Authorization", "Token ${account.credential}")
                .post(importPayload(listens).toRequestBody("application/json".toMediaType())).build())
            when {
                response?.successful == true -> return listens.size
                response?.code == 401 -> throw TransferStopped("ListenBrainz no longer accepts your token. Reconnect ListenBrainz and run the transfer again.")
                response?.code == 400 -> {
                    if (listens.size == 1) return 0
                    val half = listens.size / 2
                    return submit(account, listens.subList(0, half)) + submit(account, listens.subList(half, listens.size))
                }
                response?.code == 429 && response.retryAfterMs > 0L -> Unit
                ++attempt > 6 -> throw TransferStopped(
                    if (response == null) "No network connection. Reconnect and run the transfer again; imported listens are not duplicated."
                    else "ListenBrainz is unavailable (HTTP ${response.code}). Try again later; imported listens are not duplicated.")
                else -> delay(minOf(60_000L, 1_000L shl attempt))
            }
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
    fun start(username: String) = transfer.start(username)
    fun cancel() = transfer.cancel()
}
