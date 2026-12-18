package com.lastwave.app.diagnostics

import android.content.Context
import com.lastwave.app.BuildConfig
import android.os.Looper
import io.sentry.Breadcrumb
import io.sentry.Sentry
import io.sentry.SentryEvent
import io.sentry.SentryLevel
import io.sentry.android.core.SentryAndroid
import io.sentry.exception.ExceptionMechanismException
import io.sentry.protocol.Mechanism

/**
 * Crash and error reporting to Sentry. On by default; Settings > About turns it off.
 *
 * The switch lives in plain SharedPreferences (not DataStore) because it is read
 * synchronously in Application.onCreate, before anything else can report.
 */
object SentryReporting {
    private const val PREFS = "sentry_reporting"
    private const val KEY_ENABLED = "enabled"

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, true)

    fun start(context: Context) {
        if (!isEnabled(context) || BuildConfig.SENTRY_DSN.isBlank() || Sentry.isEnabled()) return
        // Repackaged copies keep our DSN but run under another package id; their crashes aren't ours.
        if (context.packageName != BuildConfig.APPLICATION_ID) return
        SentryAndroid.init(context.applicationContext) { options ->
            options.dsn = BuildConfig.SENTRY_DSN
            options.environment = if (BuildConfig.DEBUG) "debug" else "production"
            // Sized for ~50K users on the Sponsored Business quota (5M errors, 1B spans,
            // 5GB logs a month): every crash, a small slice of the rest.
            options.tracesSampleRate = if (BuildConfig.DEBUG) 1.0 else 0.02
            options.logs.isEnabled = true
            options.isAnrEnabled = true
            // No session replay: even "on error" mode captures the screen every second and walks
            // the whole Compose tree on the main thread to mask it (42% of UI-thread CPU, stutter).
            options.isSendDefaultPii = false
            com.lastwave.core.diagnostics.SentryPrivacy.install(options)
        }
    }

    /**
     * Reports a main-thread stall caught by [AnrWatchdog] with the main thread's
     * stack captured *during* the stall. Android's AppExitInfo ANR is often
     * dumped after the thread recovered and shows only an idle looper, which
     * leaves the blocking call unidentifiable.
     */
    fun reportMainThreadStall(stalledMillis: Long, mainThreadStack: Array<StackTraceElement>) {
        if (!Sentry.isEnabled() || !MainThreadStallReport.isActionable(stalledMillis)) return
        val mechanism = Mechanism().apply {
            type = MainThreadStallReport.MECHANISM
            isHandled = true
        }
        val error = ExceptionMechanismException(
            mechanism,
            MainThreadStallException(stalledMillis, mainThreadStack),
            Looper.getMainLooper().thread,
        )
        Sentry.addBreadcrumb(
            Breadcrumb().apply {
                category = "anr.watchdog"
                message = "Main thread stalled for ${stalledMillis}ms"
                level = SentryLevel.ERROR
            },
        )
        val event = SentryEvent(error).apply {
            level = SentryLevel.ERROR
            fingerprints = MainThreadStallReport.fingerprint(mainThreadStack)
            setTag("anr.source", "watchdog")
            setExtra("stalled_ms", stalledMillis)
        }
        Sentry.captureEvent(event)
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, enabled).apply()
        if (enabled) start(context) else Sentry.close()
    }
}
