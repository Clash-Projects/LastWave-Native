package com.lastwave.app.diagnostics

/**
 * A main-thread stall seen by [AnrWatchdog], shaped so Sentry shows *where* the
 * main thread was blocked.
 *
 * Android's own ANR report (AppExitInfo) is often taken after the main thread
 * has recovered, so its stack shows an idle looper. The watchdog's stack is
 * captured during the stall, so this exception carries that stack instead of
 * the watchdog thread's own.
 */
class MainThreadStallException(
    val stalledMillis: Long,
    mainThreadStack: Array<StackTraceElement>,
) : RuntimeException("Main thread stalled for ${stalledMillis}ms") {
    init {
        stackTrace = mainThreadStack
    }

    // The stack is the main thread's, set above; never overwrite it with the reporter's.
    override fun fillInStackTrace(): Throwable = this
}

internal object MainThreadStallReport {
    const val MECHANISM = "AnrWatchdog"
    // Match Android's real input-dispatch ANR ceiling (10s) so brief 5s GC/cold-start
    // pauses don't drown real stalls in thousands of low-signal Sentry issues.
    internal const val MIN_ACTIONABLE_STALL_MS = 10_000L
    // A "stall" this long is the process frozen in the background or in doze, not blocked code.
    private const val MAX_ACTIONABLE_STALL_MS = 5 * 60_000L

    fun isActionable(stalledMillis: Long): Boolean =
        stalledMillis in MIN_ACTIONABLE_STALL_MS..MAX_ACTIONABLE_STALL_MS

    private const val APP_PACKAGE = "com.lastwave."
    private const val WATCHDOG_CLASS = "com.lastwave.app.diagnostics.AnrWatchdog"

    /**
     * Groups stalls by coarse app subsystem so a single slow boot or GC wave
     * doesn't open hundreds of issues keyed on whatever random method was on top.
     * The exact stack trace is still preserved on every event.
     */
    fun fingerprint(mainThreadStack: Array<StackTraceElement>): List<String> {
        val frame = mainThreadStack.firstOrNull {
            it.className.startsWith(APP_PACKAGE) && !it.className.startsWith(WATCHDOG_CLASS)
        }
        val bucket = when {
            mainThreadStack.isEmpty() -> "unknown"
            frame == null -> "framework"
            frame.className.startsWith("com.lastwave.app.playback.") -> "playback"
            frame.className.startsWith("com.lastwave.app.data.") -> "data"
            frame.className.startsWith("com.lastwave.app.ui.") -> "ui"
            frame.className.startsWith("com.lastwave.app.diagnostics.") -> "diagnostics"
            else -> "app"
        }
        return listOf("main-thread-stall", bucket)
    }
}
