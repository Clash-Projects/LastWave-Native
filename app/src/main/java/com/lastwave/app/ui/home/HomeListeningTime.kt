package com.lastwave.app.ui.home

import com.lastwave.app.data.repository.HomeStats

internal fun homeListeningTimeSeconds(stats: HomeStats?, isLocalStatsMode: Boolean, elapsedSeconds: Int): Long {
    stats ?: return 0L
    // Local snapshots already include recorded playback. Adding the session clock
    // again double-counts listens after a refresh; short listens are not 210 seconds.
    if (isLocalStatsMode) return stats.knownListeningSeconds ?: 0L
    val estimate = stats.scrobbles * 210L
    val known = stats.knownListeningSeconds ?: 0L
    val base = when {
        known > 0L && (stats.scrobbles <= 0L || known >= estimate / 2L) -> known
        stats.scrobbles > 0L -> estimate
        else -> stats.timerBaseSeconds
    }
    return base + elapsedSeconds.toLong()
}
