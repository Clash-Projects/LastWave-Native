package com.lastwave.app.data.sdui

import android.content.Context
import android.os.Build
import com.lastwave.app.BuildConfig
import com.lastwave.app.diagnostics.SentryReporting
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.json.addJsonArray
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Anonymous totals. The phone says "active today, last active N days ago" once a day and how often
 * a campaign was seen or tapped. It sends no identifier, and nothing at all when the user turned
 * off error reports.
 */
@Singleton
class SduiMetrics @Inject constructor(@ApplicationContext private val context: Context) {
    private val prefs by lazy { context.getSharedPreferences("sdui_counts", Context.MODE_PRIVATE) }

    /** Seen by the user. Counts once a day, and once ever as "reach". */
    fun view(campaign: SduiCampaign, now: Long) {
        if (campaign.preview) return
        val seen = SEEN + campaign.id
        val day = dayOf(now)
        if (prefs.getLong(seen, 0L) == day) return
        if (seen !in prefs) count(campaign, "reach")
        count(campaign, "view")
        prefs.edit().putLong(seen, day).apply()
    }

    @Synchronized
    fun count(campaign: SduiCampaign, kind: String) {
        if (campaign.preview || !SentryReporting.isEnabled(context)) return
        val key = "$COUNT${campaign.id}|$kind"
        prefs.edit().putInt(key, prefs.getInt(key, 0) + 1).apply()
    }

    /** Whether today still has to be reported. */
    fun isDue(now: Long) = SentryReporting.isEnabled(context) && prefs.getLong(ACTIVE, 0L) != dayOf(now)

    suspend fun send(http: OkHttpClient, tablet: Boolean, now: Long) {
        if (!SentryReporting.isEnabled(context)) return
        val today = dayOf(now)
        val due = isDue(now)
        val last = prefs.getLong(ACTIVE, 0L)
        val counts = prefs.all.filterKeys { it.startsWith(COUNT) }.mapValues { (it.value as? Int ?: 0).coerceAtMost(50) }
            .filterValues { it > 0 }.entries.take(50)
        if (!due && counts.isEmpty()) return
        val body = buildJsonObject {
            if (due) {
                put("active", if (last == 0L) 0L else (today - last).coerceAtLeast(1L))
                put("version", BuildConfig.VERSION_CODE)
                put("sdk", Build.VERSION.SDK_INT)
                put("form", if (tablet) "tablet" else "phone")
            }
            putJsonArray("events") {
                counts.forEach { (key, n) ->
                    val (id, kind) = key.removePrefix(COUNT).split('|')
                    addJsonArray { add(id); add(kind); add(n) }
                }
            }
        }.toString()
        val request = Request.Builder().url("$SDUI_HOST/v1/pulse").header("User-Agent", "LastWave/${BuildConfig.VERSION_NAME}")
            .post(body.toRequestBody("application/json".toMediaType())).build()
        runInterruptible { http.newCall(request).execute().use { check(it.isSuccessful) { "HTTP ${it.code}" } } }
        synchronized(this) {
            val edit = prefs.edit()
            if (due) edit.putLong(ACTIVE, today)
            counts.forEach { (key, sent) ->
                val left = prefs.getInt(key, 0) - sent
                if (left > 0) edit.putInt(key, left) else edit.remove(key)
            }
            edit.apply()
        }
    }

    private fun dayOf(now: Long) = Math.floorDiv(now, TimeUnit.DAYS.toMillis(1))

    private companion object {
        const val ACTIVE = "active_day"
        const val SEEN = "seen|"
        const val COUNT = "count|"
    }
}
