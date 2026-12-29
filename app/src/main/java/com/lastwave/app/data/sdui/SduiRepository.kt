package com.lastwave.app.data.sdui

import android.content.Context
import android.os.SystemClock
import android.util.AtomicFile
import com.lastwave.app.BuildConfig
import com.lastwave.app.diagnostics.AppLog
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.Collections
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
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
    client: dagger.Lazy<OkHttpClient>,
    private val metrics: SduiMetrics,
    private val guard: SduiGuard,
) {
    private val prefs by lazy { context.getSharedPreferences(SDUI_PREFS, Context.MODE_PRIVATE) }
    private val file by lazy { AtomicFile(File(context.noBackupFilesDir, "sdui.json")) }
    private val http by lazy { client.get().newBuilder().cache(null).callTimeout(15, TimeUnit.SECONDS).build() }
    private val state = MutableStateFlow(SduiState())
    private val restoring = Mutex()
    private var restored = false
    private var retryAt = 0L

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
    suspend fun keepFresh(tablet: Boolean) = withContext(Dispatchers.IO) {
        guarded("restore") { restore() }
        // The first seconds belong to startup and Home.
        delay(3000L)
        while (true) {
            if (SystemClock.elapsedRealtime() >= retryAt) {
                val sinceCheck = System.currentTimeMillis() - state.value.checkedAt
                val due = sinceCheck !in 0 until state.value.document.pollSeconds * 1000
                if (due || metrics.isDue(now())) {
                    // Counted as failed until it worked, so a struggling server is left alone for a while.
                    retryAt = SystemClock.elapsedRealtime() + RETRY_MS
                    guarded("check") {
                        if (due) check()
                        metrics.send(http, tablet, now())
                        retryAt = 0L
                    }
                }
            }
            delay(60_000L)
        }
    }

    fun hide(campaign: SduiCampaign) {
        if (campaign.preview) return state.update { it.copy(preview = null) }
        state.update { it.copy(hidden = it.hidden + campaign.id) }
        prefs.edit().putStringSet(HIDDEN, state.value.hidden).apply()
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
        state.update { it.copy(seed = seed, hidden = hidden, blocked = guard.blocked(), clockOffset = prefs.getLong(OFFSET, 0L)) }
        if (!file.baseFile.exists()) return@withLock
        val document = SduiSeal.open(file.readFully().decodeToString(), KEY)?.let(SduiParser::document) ?: return@withLock
        state.update { it.copy(document = document, checkedAt = prefs.getLong(CHECKED, 0L)) }
    }

    private suspend fun check() = runInterruptible {
        val request = request("/v1/live.bin")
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
    }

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
        val RETRY_MS = TimeUnit.MINUTES.toMillis(10)
        val CLOCK_SLACK_MS = TimeUnit.MINUTES.toMillis(2)
        const val MAX_BYTES = 4L * 1024 * 1024
        const val ETAG = "etag"
        const val CHECKED = "checked_at"
        const val OFFSET = "clock_offset"
        const val HIDDEN = "hidden"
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
