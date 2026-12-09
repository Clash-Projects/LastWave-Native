package com.lastwave.app.diagnostics

import android.content.Context
import com.lastwave.app.BuildConfig
import com.lastwave.app.diagnostics.core.LogLevel
import io.sentry.Sentry
import io.sentry.android.core.SentryAndroid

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
        SentryAndroid.init(context.applicationContext) { options ->
            options.dsn = BuildConfig.SENTRY_DSN
            options.environment = if (BuildConfig.DEBUG) "debug" else "production"
            // Every trace while developing; 10% in production.
            options.tracesSampleRate = if (BuildConfig.DEBUG) 1.0 else 0.1
            options.logs.isEnabled = true
            options.isAnrEnabled = true
            // Replays mask text and images by default; always kept for sessions with an error.
            options.sessionReplay.onErrorSampleRate = 1.0
            options.sessionReplay.sessionSampleRate = if (BuildConfig.DEBUG) 1.0 else 0.1
            options.isSendDefaultPii = false
        }
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, enabled).apply()
        if (enabled) start(context) else Sentry.close()
    }

    /** Sends the app's warnings and errors to Sentry Logs while reporting is on. */
    internal fun log(level: LogLevel, tag: String, message: String) {
        if (!Sentry.isEnabled()) return
        runCatching {
            when (level) {
                LogLevel.WARN -> Sentry.logger().warn("[%s] %s", tag, message)
                LogLevel.ERROR -> Sentry.logger().error("[%s] %s", tag, message)
                else -> Unit
            }
        }
    }
}
