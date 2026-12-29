package com.lastwave.app.data.sdui

import android.content.Context
import android.util.AtomicFile
import com.lastwave.app.BuildConfig
import com.lastwave.app.data.network.NetworkMonitor
import com.lastwave.app.diagnostics.AppLog
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.Collections
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Keeps the campaigns that the server published. The app never waits for this class and every
 * failure ends in "show what we had" or "show nothing", which is the app as it is without it.
 */
@Singleton
class SduiRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val client: dagger.Lazy<OkHttpClient>,
    private val metrics: SduiMetrics,
    private val guard: SduiGuard,
    private val network: NetworkMonitor,
) {
    private val prefs by lazy { context.getSharedPreferences(SDUI_PREFS, Context.MODE_PRIVATE) }
    private val file by lazy { AtomicFile(File(context.noBackupFilesDir, "sdui.json")) }
    private val http by lazy { client.get().newBuilder().cache(null).callTimeout(15, TimeUnit.SECONDS).build() }
    /** The change stream stays open; the server writes to it at least every 50 seconds. */
    private val streaming by lazy { http.newBuilder().callTimeout(0, TimeUnit.SECONDS).readTimeout(120, TimeUnit.SECONDS).build() }
    private val state = MutableStateFlow(SduiState())
    private val restoring = Mutex()
    private var restored = false
    private val checking = Mutex()
    private val refreshes = MutableStateFlow(0)

    /** Entrances that already played since the app started. */
    val played: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())

    /** Home previews opened and not yet brought into view. */
    val homePreviews = Channel<Unit>(Channel.CONFLATED)

    fun shownNow(surface: String, device: SduiDevice) = state.value.shown(surface, device, System.currentTimeMillis())

    /** Follows the document, the user's choices and the clock. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun shown(surface: String, device: SduiDevice): Flow<List<SduiCampaign>> = state.transformLatest { current ->
        while (true) {
            val now = System.currentTimeMillis()
            emit(current.shown(surface, device, now))
            delay((current.nextChange(now) ?: break).coerceIn(500L, TimeUnit.HOURS.toMillis(1)))
        }
    }.distinctUntilChanged()

    /** The time according to the server. */
    fun now(): Long = System.currentTimeMillis() + state.value.clockOffset

    /** Runs while the app is on screen. Returns only when cancelled. */
    suspend fun keepFresh() {
        withContext(Dispatchers.IO) {
            guarded("restore") { restore() }
            guarded("schedule") { SduiReportWorker.schedule(context) }
            launch {
                // The first seconds belong to startup and Home.
                delay(3000L)
                while (true) {
                    guarded("report") {
                        metrics.opened()
                        metrics.send(client.get())
                    }
                    delay(60_000L)
                }
            }
            delay(1000L)
            // Another network or a pulled refresh starts over at once, with no waiting left from before.
            combine(network.activeRoute.map { it.network }.distinctUntilChanged(), refreshes) { _, _ -> }
                .collectLatest { follow() }
        }
    }

    /** Asks the server again now. Does nothing while the app is off screen; coming back asks anyway. */
    fun refresh() = refreshes.update { it + 1 }

    /** The server says when something changed. Without that stream, the phone asks once a minute. */
    private suspend fun follow() = coroutineScope {
        val connected = AtomicBoolean()
        launch {
            var wait = FIRST_RETRY_MS
            while (true) {
                guarded("stream") {
                    listen { version ->
                        // Before the download: a fallback queued behind a slow one could bring back an older document.
                        connected.set(true)
                        sync(version)
                        wait = FIRST_RETRY_MS
                    }
                }
                connected.set(false)
                // Spread out, so a restarted server is not met by every phone in the same second.
                delay(wait + Random.nextLong(wait))
                wait = (wait * 2).coerceAtMost(MAX_RETRY_MS)
            }
        }
        delay(STREAM_GRACE_MS)
        while (true) {
            if (!connected.get()) guarded("check") { check() }
            delay(POLL_MS + Random.nextLong(POLL_MS / 4))
        }
    }

    /** Calls [onVersion] with the current version of the document, now and after every change. */
    private suspend fun listen(onVersion: suspend (String) -> Unit) = coroutineScope {
        val call = streaming.newCall(request("/v1/events").header("Accept-Encoding", "identity").build())
        val reader = launch {
            call.execute().use { response ->
                check(response.isSuccessful) { "HTTP ${response.code}" }
                val source = checkNotNull(response.body).source()
                while (true) {
                    val line = source.readUtf8Line() ?: break
                    val version = line.removePrefix("data: ")
                    if (version != line && VERSION.matches(version)) onVersion(version)
                }
            }
        }
        // A blocked read does not notice cancellation; closing the call ends it.
        try {
            reader.join()
        } finally {
            call.cancel()
        }
    }

    private suspend fun sync(version: String) {
        if (state.value.checkedAt > 0L && prefs.getString(ETAG, null)?.contains(version) == true) {
            val now = System.currentTimeMillis()
            prefs.edit().putLong(CHECKED, now).apply()
            state.update { it.copy(checkedAt = now) }
        } else {
            // Every open app was told at the same moment.
            delay(Random.nextLong(SPREAD_MS))
            check(version)
        }
    }

    /** Closes a campaign: until tomorrow when it says it returns daily, unless [forGood]. */
    fun hide(campaign: SduiCampaign, forGood: Boolean = false) {
        if (campaign.preview) return state.update { it.copy(preview = null) }
        if (campaign.returnsDaily && !forGood) {
            state.update { it.copy(snoozed = it.snoozed + (campaign.id to SduiState.tomorrow(System.currentTimeMillis()))) }
            prefs.edit().putStringSet(SNOOZED, state.value.snoozed.map { "${it.key}=${it.value}" }.toSet()).apply()
        } else {
            state.update { it.copy(hidden = it.hidden + campaign.id) }
            prefs.edit().putStringSet(HIDDEN, state.value.hidden).apply()
        }
    }

    /** Shows a draft on this phone until the app closes. Returns its surface, or null when the code is no good. */
    suspend fun openPreview(code: String): String? = withContext(Dispatchers.IO) {
        if (!CODE.matches(code)) return@withContext null
        guarded("preview") {
            val body = runInterruptible {
                http.newCall(request("/v1/preview/$code").build()).execute().use {
                    if (it.isSuccessful) it.peekBody(MAX_BYTES).string() else ""
                }
            }
            val campaign = SduiSeal.open(body, KEY)?.let(SduiParser::document)?.campaigns?.firstOrNull()
                // A new revision each time, so the entrance plays and the crash guard starts over.
                ?.copy(preview = true, rev = System.currentTimeMillis())
            if (campaign != null) state.update { it.copy(preview = campaign) }
            if (campaign?.surface == "home") homePreviews.trySend(Unit)
            campaign?.surface
        }
    }

    private suspend fun restore() = restoring.withLock {
        if (restored) return@withLock
        restored = true
        val seed = prefs.getString(SEED, null) ?: UUID.randomUUID().toString().also { prefs.edit().putString(SEED, it).apply() }
        val hidden = prefs.getStringSet(HIDDEN, null).orEmpty().toSet()
        val now = System.currentTimeMillis()
        val snoozed = prefs.getStringSet(SNOOZED, null).orEmpty()
            .associate { it.substringBeforeLast('=') to (it.substringAfterLast('=').toLongOrNull() ?: 0L) }
            .filterValues { it > now }
        state.update { it.copy(seed = seed, hidden = hidden, snoozed = snoozed, blocked = guard.blocked(), clockOffset = prefs.getLong(OFFSET, 0L)) }
        if (!file.baseFile.exists()) return@withLock
        val document = SduiSeal.open(file.readFully().decodeToString(), KEY)?.let(SduiParser::document) ?: return@withLock
        state.update { it.copy(document = document, checkedAt = prefs.getLong(CHECKED, 0L)) }
    }

    /** [version] puts the announced version in the address, so the edge cache cannot answer with an older one. */
    private suspend fun check(version: String? = null) = checking.withLock { runInterruptible {
        val request = request("/v1/live.bin" + version?.let { "?v=$it" }.orEmpty())
        // Only trust the tag when the document it belongs to was restored.
        if (state.value.checkedAt > 0L) prefs.getString(ETAG, null)?.let { request.header("If-None-Match", it) }
        http.newCall(request.build()).execute().use { response ->
            val document = when {
                response.code == 304 -> null
                response.isSuccessful -> {
                    val body = response.peekBody(MAX_BYTES).string()
                    val fresh = checkNotNull(SduiSeal.open(body, KEY)?.let(SduiParser::document)) { "unreadable document" }
                    val out = file.startWrite()
                    try {
                        out.write(body.encodeToByteArray())
                        file.finishWrite(out)
                    } catch (e: Throwable) {
                        file.failWrite(out)
                        throw e
                    }
                    fresh
                }
                else -> error("HTTP ${response.code}")
            }
            val now = System.currentTimeMillis()
            val offset = response.headers.getDate("Date")?.let { it.time - now }?.takeIf { abs(it) > CLOCK_SLACK_MS } ?: 0L
            prefs.edit().putLong(CHECKED, now).putLong(OFFSET, offset)
                .apply { if (document != null) putString(ETAG, response.header("ETag")) }.apply()
            state.update { it.copy(document = document ?: it.document, checkedAt = now, clockOffset = offset) }
        }
    } }

    private fun request(path: String) =
        Request.Builder().url(SDUI_HOST + path).header("User-Agent", "LastWave/${BuildConfig.VERSION_NAME}")

    /** Nothing in here may reach the rest of the app. */
    private suspend fun <T> guarded(what: String, block: suspend () -> T): T? = try {
        block()
    } catch (e: Throwable) {
        if (e is CancellationException) currentCoroutineContext().ensureActive()
        AppLog.w("LastWaveSdui", "$what failed: ${e.javaClass.simpleName} ${e.message}")
        null
    }

    private companion object {
        const val FIRST_RETRY_MS = 1_000L
        val MAX_RETRY_MS = TimeUnit.MINUTES.toMillis(5)
        const val STREAM_GRACE_MS = 3_000L
        const val POLL_MS = 60_000L
        const val SPREAD_MS = 300L
        val VERSION = Regex("[0-9a-f]{24}")
        val CLOCK_SLACK_MS = TimeUnit.MINUTES.toMillis(2)
        const val MAX_BYTES = 4L * 1024 * 1024
        const val ETAG = "etag"
        const val CHECKED = "checked_at"
        const val OFFSET = "clock_offset"
        const val HIDDEN = "hidden"
        const val SNOOZED = "snoozed"
        const val SEED = "seed"
        val CODE = Regex("[a-z2-9]{10}")

        /** Public half of the server's signing key. */
        val KEY by lazy {
            SduiSeal.key(
                "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEUCIDd74joFp1wguVsPzlJ32Bi4OL4uUdekWYMWUwYHoVOacqtCPl2qdtvliPQcr2OJlTBs0v2n1iFSYmmuC+9w==",
            )
        }
    }
}
