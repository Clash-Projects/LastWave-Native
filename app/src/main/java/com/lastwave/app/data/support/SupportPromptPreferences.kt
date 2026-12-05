package com.lastwave.app.data.support

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.lastwave.app.data.local.readSafely
import com.lastwave.app.data.local.recoverPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SupportPromptPreferences @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    private object Keys {
        val LAST_SHOWN = longPreferencesKey("support_last_shown_ms")
        val LAST_DAY = longPreferencesKey("support_last_shown_day")
        val TODAY_COUNT = intPreferencesKey("support_today_count")
        val DISMISS_COUNT = intPreferencesKey("support_dismiss_count")
        val LAST_ACTION = stringPreferencesKey("support_last_action")
        val LAST_ACTION_TIME = longPreferencesKey("support_last_action_ms")
        val OPT_OUT = booleanPreferencesKey("support_permanent_opt_out")
        val PLAYBACK = longPreferencesKey("support_cumulative_playback_ms")
    }

    private val policy = SupportPromptPolicy()

    val state: Flow<SupportPromptState> = dataStore.data
        .recoverPreferences("SupportPromptPreferences")
        .map { it.supportState() }
        .distinctUntilChanged()

    suspend fun addPlayback(elapsedMs: Long) {
        if (elapsedMs <= 0L) return
        dataStore.edit { preferences ->
            val played = (preferences.readSafely(Keys.PLAYBACK) ?: 0L)
                .coerceIn(0L, SupportPromptLimits.FIRST_PLAYBACK_MS)
            preferences[Keys.PLAYBACK] = played + minOf(
                elapsedMs,
                SupportPromptLimits.FIRST_PLAYBACK_MS - played,
            )
        }
    }

    suspend fun tryMarkShown(nowMs: Long, localEpochDay: Long): Boolean {
        var shown = false
        dataStore.edit { preferences ->
            val current = preferences.supportState()
            if (policy.canShow(current, nowMs, localEpochDay)) {
                // Checking and recording together prevents overlapping track events from showing twice.
                preferences[Keys.LAST_SHOWN] = nowMs
                preferences[Keys.LAST_DAY] = localEpochDay
                preferences[Keys.TODAY_COUNT] = if (current.lastShownEpochDay == localEpochDay) {
                    current.todayCount + 1
                } else {
                    1
                }
                shown = true
            }
        }
        return shown
    }

    suspend fun dismiss() {
        dataStore.edit { preferences ->
            val count = (preferences.readSafely(Keys.DISMISS_COUNT) ?: 0).coerceAtLeast(0)
            preferences[Keys.DISMISS_COUNT] = count.coerceAtMost(Int.MAX_VALUE - 1) + 1
        }
    }

    suspend fun recordAction(action: SupportPromptAction, nowMs: Long) {
        dataStore.edit { preferences ->
            preferences[Keys.LAST_ACTION] = action.name
            preferences[Keys.LAST_ACTION_TIME] = nowMs.coerceAtLeast(0L)
        }
    }

    suspend fun optOut() {
        dataStore.edit { it[Keys.OPT_OUT] = true }
    }

    private fun Preferences.supportState() = SupportPromptState(
        lastShownAtMs = readSafely(Keys.LAST_SHOWN)?.takeIf { it >= 0L },
        lastShownEpochDay = readSafely(Keys.LAST_DAY),
        todayCount = (readSafely(Keys.TODAY_COUNT) ?: 0).coerceAtLeast(0),
        dismissCount = (readSafely(Keys.DISMISS_COUNT) ?: 0).coerceAtLeast(0),
        lastAction = SupportPromptAction.entries.firstOrNull { it.name == readSafely(Keys.LAST_ACTION) },
        lastActionAtMs = readSafely(Keys.LAST_ACTION_TIME)?.takeIf { it >= 0L },
        optedOut = readSafely(Keys.OPT_OUT) ?: false,
        playbackMs = (readSafely(Keys.PLAYBACK) ?: 0L).coerceIn(0L, SupportPromptLimits.FIRST_PLAYBACK_MS),
    )
}
