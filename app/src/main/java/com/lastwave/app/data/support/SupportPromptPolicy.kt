package com.lastwave.app.data.support

object SupportPromptLimits {
    const val FIRST_PLAYBACK_MS = 5 * 60_000L
    const val MIN_INTERVAL_MS = 4 * 60 * 60_000L
    const val DAILY_LIMIT = 2
    const val REDUCED_DAILY_LIMIT = 1
    const val REDUCED_FREQUENCY_DISMISSALS = 5
    const val RARE_FREQUENCY_DISMISSALS = 10
    const val RARE_INTERVAL_MS = 3 * 24 * 60 * 60_000L
    const val ACTION_COOLDOWN_MS = 14 * 24 * 60 * 60_000L
    const val CLOSE_DELAY_MS = 10_000L
    const val PLAYBACK_CHECKPOINT_MS = 15_000L
}

enum class SupportPromptAction { DONATE, STAR }

data class SupportPromptState(
    val lastShownAtMs: Long? = null,
    val lastShownEpochDay: Long? = null,
    val todayCount: Int = 0,
    val dismissCount: Int = 0,
    val lastAction: SupportPromptAction? = null,
    val lastActionAtMs: Long? = null,
    val optedOut: Boolean = false,
    val playbackMs: Long = 0L,
)

/** Wall-clock time and the local calendar day come from the caller, keeping this policy pure. */
class SupportPromptPolicy {
    fun canShow(state: SupportPromptState, nowMs: Long, localEpochDay: Long): Boolean {
        if (nowMs < 0L || state.optedOut || state.playbackMs < SupportPromptLimits.FIRST_PLAYBACK_MS) return false
        val lastDay = state.lastShownEpochDay
        // Moving the clock back must not reset today's allowance or shorten a cooldown.
        if (lastDay != null && localEpochDay < lastDay) return false
        val todayCount = if (lastDay == localEpochDay) state.todayCount else 0
        val dailyLimit = if (state.dismissCount >= SupportPromptLimits.REDUCED_FREQUENCY_DISMISSALS) {
            SupportPromptLimits.REDUCED_DAILY_LIMIT
        } else {
            SupportPromptLimits.DAILY_LIMIT
        }
        if (todayCount >= dailyLimit) return false
        val interval = if (state.dismissCount >= SupportPromptLimits.RARE_FREQUENCY_DISMISSALS) {
            SupportPromptLimits.RARE_INTERVAL_MS
        } else {
            SupportPromptLimits.MIN_INTERVAL_MS
        }
        return elapsed(state.lastShownAtMs, nowMs, interval) &&
            elapsed(state.lastActionAtMs, nowMs, SupportPromptLimits.ACTION_COOLDOWN_MS)
    }

    private fun elapsed(sinceMs: Long?, nowMs: Long, intervalMs: Long): Boolean =
        sinceMs == null || (nowMs >= sinceMs && nowMs - sinceMs >= intervalMs)
}
