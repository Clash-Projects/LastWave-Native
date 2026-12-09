package com.lastwave.app.diagnostics

import android.content.Context
import com.lastwave.app.BuildConfig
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
            // Sized for ~50K users on the Sponsored Business quota (5M errors, 1B spans,
            // 100K replays, 5GB logs a month): every crash, a small slice of the rest.
            options.tracesSampleRate = if (BuildConfig.DEBUG) 1.0 else 0.02
            options.logs.isEnabled = true
            options.isAnrEnabled = true
            // Replays (text and images masked) only around errors, and only a quarter of those.
            options.sessionReplay.onErrorSampleRate = if (BuildConfig.DEBUG) 1.0 else 0.25
            options.sessionReplay.sessionSampleRate = if (BuildConfig.DEBUG) 1.0 else 0.0
            options.isSendDefaultPii = false
            com.lastwave.core.diagnostics.SentryPrivacy.install(options)
        }
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, enabled).apply()
        if (enabled) start(context) else Sentry.close()
    }
}
