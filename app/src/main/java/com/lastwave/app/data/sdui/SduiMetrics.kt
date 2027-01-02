package com.lastwave.app.data.sdui

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.lastwave.app.BuildConfig
import com.lastwave.app.diagnostics.SentryReporting
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Usage statistics: which days the app was used, how long it played and how often a campaign was
 * seen or tapped, sent at most once a day under a hashed device id. Never what was played.
 * The error report switch turns all of it off.
 */
@Singleton
class SduiMetrics @Inject constructor(@ApplicationContext private val context: Context) {
    private val prefs by lazy { context.getSharedPreferences("sdui_counts", Context.MODE_PRIVATE) }
    private val sending = Mutex()
    private var retryAt = 0L

    /** The app is on screen, so today is a day of use. Forgets everything when the user opted out. */
    @Synchronized
    fun opened() {
        if (!allowed()) return
        val key = "$DAY${today()}"
        if (key !in prefs) prefs.edit().putLong(key, 0L).apply()
    }

    /** Playback moved on by [ms]. Written in half-minute steps, the player calls this many times a second. */
    @Synchronized
    fun listened(ms: Long) {
        // Checked before adding, so time played while opted out is never counted later.
        unsaved = if (allowed()) unsaved + ms else 0L
        if (unsaved < SAVE_STEP_MS) return
        val key = "$DAY${today()}"
        prefs.edit().putLong(key, prefs.getLong(key, 0L) + unsaved / 1000).apply()
        unsaved %= 1000
    }

    /** Seen by the user. Counts once a day. */
    @Synchronized
    fun view(campaign: SduiCampaign) {
        val seen = SEEN + campaign.id
        if (campaign.preview || prefs.getLong(seen, -1L) == today() || !allowed()) return
        count(campaign, "view")
        prefs.edit().putLong(seen, today()).apply()
    }

    @Synchronized
    fun count(campaign: SduiCampaign, kind: String) {
        if (campaign.preview || !allowed()) return
        val key = "$EVENT${today()}|${campaign.id}|$kind"
        prefs.edit().putInt(key, prefs.getInt(key, 0) + 1).apply()
    }

    /**
     * Sends the waiting report, or makes one when the last is old enough. A report is frozen before
     * it leaves and repeated unchanged until the server has it, which counts its number only once.
     */
    suspend fun send(client: OkHttpClient) = sending.withLock {
        if (!allowed() || SystemClock.elapsedRealtime() < retryAt) return@withLock
        val body = prefs.getString(BATCH, null) ?: freeze() ?: return@withLock
        retryAt = SystemClock.elapsedRealtime() + RETRY_MS
        val http = client.newBuilder().cache(null).callTimeout(15, TimeUnit.SECONDS).build()
        val request = Request.Builder().url("$SDUI_HOST/v1/report").header("User-Agent", "LastWave/${BuildConfig.VERSION_NAME}")
            .post(body.toRequestBody("application/json".toMediaType())).build()
        // A report the server cannot read will never get better, so it is dropped like a delivered one.
        runInterruptible { http.newCall(request).execute().use { check(it.isSuccessful || it.code == 400) { "HTTP ${it.code}" } } }
        synchronized(this) { prefs.edit().remove(BATCH).putLong(SENT, now()).apply() }
        retryAt = 0L
    }

    /** Moves what was counted into one numbered report, or null when it is too early or there is nothing. */
    @Synchronized
    private fun freeze(): String? {
        val now = now()
        // Each phone keeps its own 20 hour rhythm, so reports never arrive all at once.
        if (now - prefs.getLong(SENT, 0L) in 0 until GAP_MS) return null
        val device = deviceId() ?: return null
        val oldest = today() - KEEP_DAYS
        val all = prefs.all
        val days = all.keys.filter { it.startsWith(DAY) }
        val events = all.keys.filter { it.startsWith(EVENT) }.filterIndexed { i, _ -> i < MAX_EVENTS }
        if (days.isEmpty() && events.isEmpty()) return null
        val body = buildJsonObject {
            put("id", device)
            put("seq", now)
            put("v", BuildConfig.VERSION_CODE)
            put("sdk", Build.VERSION.SDK_INT)
            put("form", if (context.resources.configuration.smallestScreenWidthDp >= 600) "tablet" else "phone")
            putJsonArray("days") {
                days.forEach { key ->
                    val day = key.removePrefix(DAY).toLong()
                    if (day >= oldest) addJsonArray { add(day); add((all[key] as Long).coerceAtMost(86_400L)) }
                }
            }
            putJsonArray("events") {
                events.forEach { key ->
                    val (day, campaign, kind) = key.removePrefix(EVENT).split('|')
                    if (day.toLong() >= oldest) addJsonArray { add(day.toLong()); add(campaign); add(kind); add((all[key] as Int).coerceAtMost(50)) }
                }
            }
        }.toString()
        val edit = prefs.edit()
        (days + events).forEach(edit::remove)
        // On disk before it is sent, or a killed process would report the same hours twice.
        edit.putString(BATCH, body).commit()
        return body
    }

    /** ANDROID_ID survives a reinstall and differs per signing key, and only its hash leaves the phone. */
    private fun deviceId(): String? = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        ?.takeIf { it.isNotBlank() }
        ?.let { MessageDigest.getInstance("SHA-256").digest("lastwave-analytics-v1:$it".encodeToByteArray()) }
        ?.take(16)?.joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun allowed(): Boolean {
        val on = SentryReporting.isEnabled(context)
        if (!on && prefs.all.isNotEmpty()) forget(context)
        return on
    }

    /** The server's clock as the last document check measured it. */
    private fun now() = System.currentTimeMillis() + context.getSharedPreferences(SDUI_PREFS, Context.MODE_PRIVATE).getLong("clock_offset", 0L)

    private fun today() = Math.floorDiv(now(), TimeUnit.DAYS.toMillis(1))

    companion object {
        /** Drops everything waiting to be sent. Called the moment the user opts out. */
        fun forget(context: Context) {
            unsaved = 0L
            context.getSharedPreferences("sdui_counts", Context.MODE_PRIVATE).edit().clear().apply()
        }

        /** Listened time not yet on disk. Here so that [forget] reaches it. */
        private var unsaved = 0L

        private const val DAY = "day|"
        private const val EVENT = "event|"
        private const val SEEN = "seen|"
        private const val BATCH = "batch"
        private const val SENT = "sent_at"
        private const val KEEP_DAYS = 30
        private const val MAX_EVENTS = 100
        private const val SAVE_STEP_MS = 30_000L
        private val GAP_MS = TimeUnit.HOURS.toMillis(20)
        private val RETRY_MS = TimeUnit.MINUTES.toMillis(10)
    }
}

/** Reports for someone who listens without opening the app. */
class SduiReportWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun sduiMetrics(): SduiMetrics
        fun okHttpClient(): OkHttpClient
    }

    override suspend fun doWork(): Result {
        // The next period tries again; a failure here is nobody's problem.
        runCatching {
            val deps = EntryPointAccessors.fromApplication(applicationContext, Dependencies::class.java)
            deps.sduiMetrics().send(deps.okHttpClient())
        }
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<SduiReportWorker>(8, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("sdui_report", ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
