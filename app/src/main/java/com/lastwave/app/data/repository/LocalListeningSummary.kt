package com.lastwave.app.data.repository

import kotlinx.serialization.Serializable

/** Lifetime counters cannot establish when the plays missing from dated history happened. */
@Serializable
data class LocalListeningSummary(
    val playCount: Long,
    val trackCount: Long,
    val undatedPlayCount: Long,
    val countsAreLowerBounds: Boolean = false,
) {
    val statusNote: String
        get() = buildString {
            append("All time on this device: ")
            if (countsAreLowerBounds) append("at least ")
            append("$playCount ${if (playCount == 1L) "play" else "plays"} across " +
                "$trackCount ${if (trackCount == 1L) "track" else "tracks"}.")
            if (undatedPlayCount > 0L) {
                append(" At least $undatedPlayCount ${if (undatedPlayCount == 1L) "play has" else "plays have"} no playback dates.")
                append(" Charts and Wrapped use dated listens.")
            }
        }
}
