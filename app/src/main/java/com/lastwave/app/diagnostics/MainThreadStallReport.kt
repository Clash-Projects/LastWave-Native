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
    // A "stall" this long is the process frozen in the background or in doze, not blocked code.
    private const val MAX_ACTIONABLE_STALL_MS = 5 * 60_000L

    fun isActionable(stalledMillis: Long): Boolean = stalledMillis in 0..MAX_ACTIONABLE_STALL_MS
    private const val APP_PACKAGE = "com.lastwave."
    private const val WATCHDOG_CLASS = "com.lastwave.app.diagnostics.AnrWatchdog"

    /**
     * Groups stalls by the first app frame on the blocked main thread, so each
     * distinct blocking call becomes its own issue. Falls back to the top frame
     * when no app code is on the stack (e.g. blocked inside a framework call).
     */
    fun fingerprint(mainThreadStack: Array<StackTraceElement>): List<String> {
        val frame = mainThreadStack.firstOrNull {
            it.className.startsWith(APP_PACKAGE) && !it.className.startsWith(WATCHDOG_CLASS)
        } ?: mainThreadStack.firstOrNull()
        val key = frame?.let { "${it.className}.${it.methodName}" } ?: "unknown"
        return listOf("main-thread-stall", key)
    }
}
