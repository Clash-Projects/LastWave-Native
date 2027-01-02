package com.lastwave.app.playback

/**
 * Sleep timer options shared by the playback engine and its UI.
 *
 * The timer is either a minute countdown or "end of track": pause as soon as
 * the currently playing track finishes.
 */
object SleepTimer {
    /** Sentinel option value for "End of track" in option lists. */
    const val END_OF_TRACK = -1

    /** Minute choices, with 0 meaning Off. */
    val MINUTES = intArrayOf(0, 15, 30, 60)

    /**
     * Next option when the user taps the floating timer pill or cycles it:
     * Off -> 15 -> 30 -> 60 -> End of track -> Off. A custom minute count
     * that is not in [MINUTES] advances to 15.
     */
    fun next(minutes: Int, endOfTrack: Boolean): Int {
        if (endOfTrack) return 0
        val index = MINUTES.indexOf(minutes).coerceAtLeast(0)
        return if (index >= MINUTES.lastIndex) END_OF_TRACK else MINUTES[index + 1]
    }
}
