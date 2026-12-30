package com.lastwave.app.diagnostics

import android.content.Context
import android.os.Build
import android.os.Looper
import com.lastwave.app.BuildConfig
import com.lastwave.core.diagnostics.SentryPrivacy
import io.sentry.BackfillingEventProcessor
import io.sentry.Breadcrumb
import io.sentry.Hint
import io.sentry.Sentry
import io.sentry.SentryAttribute
import io.sentry.SentryAttributes
import io.sentry.SentryEvent
import io.sentry.SentryLevel
import io.sentry.SentryLogLevel
import io.sentry.android.core.SentryAndroid
import io.sentry.exception.ExceptionMechanismException
import io.sentry.hints.AbnormalExit
import io.sentry.logger.SentryLogParameters
import io.sentry.protocol.Mechanism
import io.sentry.util.HintUtils

/**
 * Crash and error reporting to Sentry. On by default; Settings > About turns it off.
 *
 * The switch lives in plain SharedPreferences (not DataStore) because it is read
 * synchronously in Application.onCreate, before anything else can report.
 */
object SentryReporting {
    private const val PREFS = "sentry_reporting"
    private const val KEY_ENABLED = "enabled"
    const val AUDIO_LOG_PREFIX = "LastWaveAudio "

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(
            KEY_ENABLED, com.lastwave.app.data.local.FirstRun(context).let { it.step == null && !it.completed },
        )

    fun start(context: Context) {
        if (!isEnabled(context) || BuildConfig.SENTRY_DSN.isBlank() || Sentry.isEnabled()) return
        // Repackaged copies keep our DSN but run under another package id; their crashes aren't ours.
        if (context.packageName != BuildConfig.APPLICATION_ID) return
        // Robolectric unit tests start the real Application; their test errors reached the live project.
        if (Build.MODEL == "robolectric") return
        SentryAndroid.init(context.applicationContext) { options ->
            options.dsn = BuildConfig.SENTRY_DSN
            options.release = "${BuildConfig.APPLICATION_ID}@${BuildConfig.VERSION_NAME}+${BuildConfig.VERSION_CODE}"
            options.environment = if (BuildConfig.DEBUG) "debug" else "production"
            // Focus Sentry on real crashes, ANRs, tombstones, and structured audio anomalies.
            options.sampleRate = 1.0
            options.tracesSampleRate = if (BuildConfig.DEBUG) 1.0 else 0.0
            options.isAttachServerName = false
            options.isEnableUncaughtExceptionHandler = true
            options.isEnableAutoSessionTracking = true
            options.isAnrEnabled = true
            options.isAttachAnrThreadDump = false
            options.isTombstoneEnabled = true
            options.isAttachRawTombstone = true
            options.addInAppInclude("com.lastwave")
            options.logs.isEnabled = true
            // No session replay: even "on error" mode captures the screen every second and walks
            // the whole Compose tree on the main thread to mask it (42% of UI-thread CPU, stutter).
            options.isSendDefaultPii = false
            SentryPrivacy.install(options)
            options.addEventProcessor(AnrReasonProcessor(context.applicationContext))
            // Keep Sentry Logs high-signal: only structured audio/playback anomalies pass through.
            options.logs.setBeforeSend { log ->
                val clean = SentryPrivacy.scrub(log.body) ?: return@setBeforeSend null
                if (!clean.startsWith(AUDIO_LOG_PREFIX)) return@setBeforeSend null
                log.body = clean
                log
            }
        }
    }

    /** Records routine playback/audio state transitions as breadcrumbs for crash context. */
    fun recordPlaybackBreadcrumb(source: String, message: String) {
        if (!Sentry.isEnabled()) return
        runCatching {
            Sentry.addBreadcrumb(
                Breadcrumb().apply {
                    category = "audio.${source.lowercase()}"
                    this.message = SentryPrivacy.scrub(message)
                    level = SentryLevel.INFO
                },
            )
        }
    }

    /**
     * Emits a high-signal structured log and error breadcrumb for real playback,
     * bit-perfect, silent-output/mute, underrun, or audio-sink failures.
     */
    fun reportAudioAnomaly(source: String, message: String) {
        if (!Sentry.isEnabled()) return
        val clean = SentryPrivacy.scrub(message) ?: return
        runCatching {
            Sentry.addBreadcrumb(
                Breadcrumb().apply {
                    category = "audio.${source.lowercase()}"
                    this.message = clean
                    level = SentryLevel.WARNING
                },
            )
            Sentry.logger().log(
                SentryLogLevel.WARN,
                SentryLogParameters.create(
                    SentryAttributes.of(
                        SentryAttribute.stringAttribute("audio.source", source),
                    ),
                ),
                "$AUDIO_LOG_PREFIX[$source] $clean",
            )
        }
    }

    /**
     * Reports a sustained main-thread stall caught by [AnrWatchdog] with the main thread's
     * stack captured *during* the stall. Stalls under 10s are skipped so transient GC or
     * cold-start pauses don't drown real ANRs.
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
        if (enabled) {
            start(context)
        } else {
            Sentry.close()
            com.lastwave.app.data.sdui.SduiMetrics.forget(context)
        }
    }
}

/**
 * Sentry drops the reason Android gives for an ANR (input, broadcast or service timeout). Without
 * it an ANR whose main thread was already idle again cannot be explained.
 *
 * Must be a [BackfillingEventProcessor]: Sentry skips every other kind for ANRs of a past process.
 */
internal class AnrReasonProcessor(private val context: Context) : BackfillingEventProcessor {
    override fun process(event: SentryEvent, hint: Hint): SentryEvent {
        val exitedAt = (HintUtils.getSentrySdkHint(hint) as? AbnormalExit)?.timestamp() ?: return event
        ExitReasonReader.systemReasonAt(context, exitedAt)?.let { event.setExtra("anr.reason", it) }
        return event
    }
}
