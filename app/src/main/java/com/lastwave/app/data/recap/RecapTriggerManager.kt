package com.lastwave.app.data.recap

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.stateIn
import java.time.YearMonth
import java.time.ZoneId

/** Number of qualified plays required before a monthly recap is unlocked. */
const val RECAP_MIN_QUALIFIED_PLAYS = 5

@Singleton
class RecapTriggerManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dataStore: DataStore<Preferences>,
    private val externalScope: CoroutineScope,
) {

    private object Keys {
        val LAST_VIEWED_RECAP_MONTH = stringPreferencesKey("lw_last_viewed_recap_month")
    }

    private val lastViewedMonth: Flow<String?> = dataStore.data.map { prefs ->
        prefs.asMap().entries.firstOrNull { it.key.name == Keys.LAST_VIEWED_RECAP_MONTH.name }?.value as? String
    }

    /** Emits the last viewed recap month ("YYYY-MM") or null when never viewed. */
    val lastViewedRecapMonth: kotlinx.coroutines.flow.StateFlow<String?> =
        lastViewedMonth.stateIn(
            scope = externalScope,
            started = SharingStarted.Eagerly,
            initialValue = null,
        )

    /** The most recent fully-completed month ("YYYY-MM"), i.e. the month before now. */
    fun latestCompletedMonth(): String =
        YearMonth.now(ZoneId.systemDefault()).minusMonths(1).toString()

    /** True when a completed month is available and hasn't been viewed/dismissed yet. */
    fun isBannerEligible(): kotlinx.coroutines.flow.Flow<Boolean> =
        lastViewedMonth.map { viewed ->
            val latest = latestCompletedMonth()
            viewed == null || viewed != latest
        }

    /** Marks [yearMonth] as viewed so the banner does not reappear for it. */
    suspend fun markViewed(yearMonth: String) {
        dataStore.edit { prefs -> prefs[Keys.LAST_VIEWED_RECAP_MONTH] = yearMonth }
    }

    /**
     * True during the final two days of the current month. The current month is
     * not yet finalized, so this is a "nearly ready" teaser only — it is never
     * cached or presented as complete.
     */
    fun isCurrentMonthNearlyReady(): Boolean {
        val nowYearMonth = YearMonth.now(ZoneId.systemDefault())
        val today = java.time.LocalDate.now(ZoneId.systemDefault())
        val lastDay = nowYearMonth.atEndOfMonth()
        return !today.isBefore(lastDay.minusDays(1))
    }
}
