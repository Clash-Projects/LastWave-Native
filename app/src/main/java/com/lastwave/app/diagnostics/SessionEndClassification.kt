package com.lastwave.app.diagnostics

/**
 * Whether an unclean session end is the routine one.
 *
 * Android reclaims an idle background process constantly, and a swipe from
 * recents looks the same from here. Neither is a crash, but both used to land in
 * the crash list, because every unclean end was written as a crash record: one
 * device accumulated ten of them over three weeks with the app's own detail line
 * calling each one "a routine low-memory reclaim or swipe". A crash list that
 * mostly holds routine exits is a crash list nobody can trust.
 *
 * The marker records what the session was doing, so the idle case is exactly
 * recognisable: not playing, and not on screen. Everything else is still
 * recorded, including the ambiguous case where the UI was visible and the flags
 * are missing (an older marker format).
 */
internal fun isRoutineIdleBackgroundEnd(marker: String): Boolean =
    marker.contains("playing=false") && marker.contains("uiVisible=false")

/**
 * Whether a recorded exit is that same routine end, seen from the other side.
 *
 * Android 11+ reports an idle background reclaim as a low-memory kill, so the
 * exit history held the very entries the marker path had stopped filing. Both
 * now answer to one rule: routine only when the session was idle, and only for
 * the newest exit, because that is the session the marker describes.
 */
internal fun isRoutineIdleReclaim(
    routineIdleSession: Boolean,
    isNewestExit: Boolean,
    isLowMemory: Boolean,
): Boolean = routineIdleSession && isNewestExit && isLowMemory
