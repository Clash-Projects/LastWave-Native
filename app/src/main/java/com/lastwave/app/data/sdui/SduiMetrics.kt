package com.lastwave.app.data.sdui

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Base64
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.lastwave.app.BuildConfig
import com.lastwave.app.data.local.AccentMode
import com.lastwave.app.data.local.FirstRun
import com.lastwave.app.data.local.ProfileImagePreferences
import com.lastwave.app.data.local.ThemePreferences
import com.lastwave.app.data.skin.SkinParser
import com.lastwave.app.data.skin.SkinStore
import com.lastwave.app.data.ytmusic.YtMusicAuthManager
import com.lastwave.app.data.ytmusic.YtMusicPreferences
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonPrimitive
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
 * Usage statistics: which days the app was used, how long it played, how often a campaign was seen
 * or tapped, the user's name, the look in use and the kind of device, sent at most once a day under
 * a hashed device id. Never what was played. The error report switch turns all of it off.
 */
@Singleton
class SduiMetrics @Inject constructor(
    @ApplicationContext private val context: Context,
    private val profile: ProfileImagePreferences,
    private val youTube: YtMusicPreferences,
    private val theme: ThemePreferences,
) {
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

    /** Used with a car ([AUTO]) or a watch ([WATCH]) since the last report. They belong to this phone and are no users of their own. */
    @Synchronized
    fun usedWith(device: Int) {
        val key = "$WITH$device"
        if (allowed() && key !in prefs) prefs.edit().putBoolean(key, true).apply()
    }

    /** Seen by the user. Counts once a day. */
    @Synchronized
    fun view(campaign: SduiCampaign) {
        val seen = SEEN + campaign.id
        if (campaign.preview || prefs.getLong(seen, -1L) == today() || !allowed()) return
        count(campaign, VIEW)
        prefs.edit().putLong(seen, today()).apply()
    }

    @Synchronized
    fun count(campaign: SduiCampaign, kind: Int) {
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
        val body = prefs.getString(BATCH, null) ?: (if (due()) freeze(userName(), look()) else null) ?: return@withLock
        retryAt = SystemClock.elapsedRealtime() + RETRY_MS
        val http = client.newBuilder().cache(null).callTimeout(15, TimeUnit.SECONDS).build()
        val request = Request.Builder().url("$SDUI_HOST/v1/report").header("User-Agent", "LastWave/${BuildConfig.VERSION_NAME}")
            .post(body.toRequestBody("application/json".toMediaType())).build()
        // A report the server cannot read will never get better, so it is dropped like a delivered one.
        val accepted = runInterruptible {
            http.newCall(request).execute().use { answer ->
                check(answer.isSuccessful || answer.code == 400) { "HTTP ${answer.code}" }
                answer.isSuccessful
            }
        }
        synchronized(this) {
            // Gone when the user opted out meanwhile; the name must then be sent again after opting in.
            val pending = prefs.getString(BATCH_NAME, null)
            prefs.edit().remove(BATCH).remove(BATCH_NAME).putLong(SENT, now())
                .apply { if (accepted && pending != null) putString(NAME, pending) }.apply()
        }
        retryAt = 0L
    }

    /** Each phone keeps its own 20 hour rhythm, so reports never arrive all at once. */
    private fun due() = now() - prefs.getLong(SENT, 0L) !in 0 until GAP_MS

    /** The name typed in the action menu or under the updated setup notice, else the YouTube Music account's, else empty. */
    private suspend fun userName(): String = (
        profile.savedDisplayName.first()
            ?: FirstRun(context).takeIf { it.shareName }?.name?.takeIf(String::isNotBlank)
            ?: youTube.connection.first().accountName.takeIf { it != YtMusicAuthManager.PLACEHOLDER_ACCOUNT_NAME }.orEmpty()
        ).trim().take(MAX_NAME).let { if (it.lastOrNull()?.isHighSurrogate() == true) it.dropLast(1) else it }

    /** The id of the skin that is on, or a number for the app's own look. The server's panel names the numbers. */
    private suspend fun look(): JsonPrimitive {
        SkinParser.safeId(SkinStore.wornId(context))?.let { return JsonPrimitive(it) }
        val prefs = theme.prefs.first()
        return JsonPrimitive(
            when {
                prefs.lastWaveTheme -> 2
                prefs.iosTheme -> 3
                prefs.accentMode == AccentMode.MANUAL -> 4
                prefs.accentMode == AccentMode.MONOCHROME -> 5
                else -> 1
            },
        )
    }

    /**
     * Moves what was counted into one numbered report, or null when there is nothing. Short keys: i device,
     * q number, v app, s SDK, f device types, t look, n name when it changed, d days, e campaign events.
     */
    @Synchronized
    private fun freeze(name: String, look: JsonPrimitive): String? {
        // The user may have opted out while the name was read.
        if (!allowed()) return null
        val device = deviceId() ?: return null
        val oldest = today() - KEEP_DAYS
        val all = prefs.all
        val days = all.keys.filter { it.startsWith(DAY) }
        val events = all.keys.filter { it.startsWith(EVENT) }.filterIndexed { i, _ -> i < MAX_EVENTS }
        if (days.isEmpty() && events.isEmpty()) return null
        val with = all.keys.filter { it.startsWith(WITH) }
        val newName = name.takeIf { it != prefs.getString(NAME, "") }
        val body = buildJsonObject {
            put("i", device)
            put("q", now() / 1000)
            put("v", BuildConfig.VERSION_CODE)
            put("s", Build.VERSION.SDK_INT)
            putJsonArray("f") {
                add(ownForm())
                with.forEach { add(it.removePrefix(WITH).toInt()) }
            }
            put("t", look)
            if (newName != null) put("n", newName)
            putJsonArray("d") {
                days.forEach { key ->
                    val day = key.removePrefix(DAY).toLong()
                    if (day >= oldest) addJsonArray { add(day); add((all[key] as Long).coerceAtMost(86_400L)) }
                }
            }
            if (events.isNotEmpty()) putJsonArray("e") {
                events.forEach { key ->
                    val (day, campaign, kind) = key.removePrefix(EVENT).split('|')
                    val times = (all[key] as Int).coerceAtMost(50)
                    // Counted by an app version that wrote the kind as a word.
                    val code = kind.toIntOrNull() ?: (listOf("view", "click", "dismiss").indexOf(kind) + 1)
                    if (day.toLong() >= oldest) addJsonArray { add(day.toLong()); add(campaign); add(code); if (times > 1) add(times) }
                }
            }
        }.toString()
        val edit = prefs.edit()
        (days + events + with).forEach(edit::remove)
        if (newName != null) edit.putString(BATCH_NAME, newName)
        // On disk before it is sent, or a killed process would report the same hours twice.
        edit.putString(BATCH, body).commit()
        return body
    }

    /** ANDROID_ID survives a reinstall and differs per signing key, and only its hash leaves the phone. */
    private fun deviceId(): String? = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        ?.takeIf { it.isNotBlank() }
        ?.let { MessageDigest.getInstance("SHA-256").digest("lastwave-analytics-v1:$it".encodeToByteArray()) }
        ?.let { Base64.encodeToString(it.copyOf(16), Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP) }

    private fun ownForm() = when {
        BuildConfig.ANDROID_TV || context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) -> 5
        context.resources.configuration.smallestScreenWidthDp >= 600 -> 2
        else -> 1
    }

    private fun allowed(): Boolean {
        val on = SentryReporting.isEnabled(context)
        if (!on && prefs.all.isNotEmpty()) forget(context)
        return on
    }

    /** The server's clock as the last document check measured it. */
    private fun now() = System.currentTimeMillis() + context.getSharedPreferences(SDUI_PREFS, Context.MODE_PRIVATE).getLong("clock_offset", 0L)

    private fun today() = Math.floorDiv(now(), TimeUnit.DAYS.toMillis(1))

    companion object {
        /** What happened to a campaign, as the report writes it. */
        const val VIEW = 1
        const val CLICK = 2
        const val DISMISS = 3

        /** Device types a phone is used with. The phone itself is 1, a tablet 2, a TV 5. */
        const val AUTO = 3
        const val WATCH = 4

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
        private const val WITH = "with|"

        /** The name the server has, and the one in the waiting report. */
        private const val NAME = "name"
        private const val BATCH_NAME = "batch_name"
        private const val MAX_NAME = 80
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
