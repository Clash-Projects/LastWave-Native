package com.lastwave.app.playback

import android.content.Context
import android.content.pm.ApplicationInfo
import android.util.Log
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

/**
 * Process-wide playback audio diagnostics.
 *
 * Every notable engine event (stream open/restart, route rebuilds, native
 * fallbacks, underrun storms, decoder failures) is appended to a small
 * bounded in-memory ring that is cheap enough to record unconditionally —
 * comparing a perfectly working phone against a problematic one then needs
 * no reproduction steps, just [snapshot]. Logcat output stays gated behind
 * debuggable builds so production logging remains clean and lightweight.
 */
object PlaybackDiagnostics {
    private const val TAG = "LastWaveAudio"
    private const val MAX_EVENTS = 1200
    private const val MAX_MESSAGE_LENGTH = 320

    val streamOpens = AtomicLong()
    val streamRestarts = AtomicLong()
    val routeRebuilds = AtomicLong()
    val nativeFallbacks = AtomicLong()
    val underrunFallbacks = AtomicLong()
    val gaplessReuses = AtomicLong()

    // Wall-clock time, so a diagnostics export lines up with its logcat section.
    private class Event(val atWallMs: Long, val source: String, val message: String)

    private val lock = Any()
    private val events = ArrayDeque<Event>(MAX_EVENTS)

    @Volatile
    private var debuggable: Boolean? = null

    /** Called once from [com.lastwave.app.LastWaveApplication]. Safe to skip; logging stays off. */
    fun install(context: Context) {
        debuggable = try {
            (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        } catch (_: Throwable) {
            false
        }
    }

    fun event(source: String, message: String) {
        val truncated = if (message.length <= MAX_MESSAGE_LENGTH) {
            message
        } else {
            message.substring(0, MAX_MESSAGE_LENGTH) + "…"
        }
        synchronized(lock) {
            if (events.size >= MAX_EVENTS) events.pollFirst()
            events.addLast(Event(System.currentTimeMillis(), source, truncated))
        }
        if (debuggable == true) Log.d(TAG, "[$source] $truncated")
        if (isHighSignalAudioEvent(truncated)) {
            com.lastwave.app.diagnostics.SentryReporting.reportAudioAnomaly(source, truncated)
        } else {
            com.lastwave.app.diagnostics.SentryReporting.recordPlaybackBreadcrumb(source, truncated)
        }
    }

    private val NON_EMPTY_ERROR_FIELD = Regex("""\berror=(?!null\b|none\b|\s|$)\S""")
    private val BARE_ERROR_WORD = Regex("""\berror\b(?!=)""")

    /**
     * Identifies real playback, bit-perfect, mute/silent-output, underrun,
     * and audio-sink failures that should emit a structured Sentry log.
     */
    internal fun isHighSignalAudioEvent(message: String): Boolean {
        val lower = message.lowercase(Locale.ROOT)
        return lower.contains("silent") ||
            lower.contains("mute") ||
            (lower.contains("bit-perfect") && (lower.contains("fail") || lower.contains("fallback") || lower.contains("rejected") || lower.contains("silent") || lower.contains("skipped"))) ||
            lower.contains("fallback") ||
            lower.contains("underrun") ||
            lower.contains("failed") ||
            NON_EMPTY_ERROR_FIELD.containsMatchIn(lower) ||
            BARE_ERROR_WORD.containsMatchIn(lower) ||
            lower.contains("rejected")
    }

    fun counter(counter: AtomicLong, source: String, message: String) {
        counter.incrementAndGet()
        event(source, message)
    }

    /**
     * Newest-last human-readable journal for developer diagnostics screens. Formats outside
     * the lock: the audio sink records write failures under it and must not wait on an export.
     */
    fun snapshot(): List<String> {
        val copy = synchronized(lock) { events.toList() }
        val time = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
        return copy.map { "${time.format(Date(it.atWallMs))} [${it.source}] ${it.message}" }
    }

    fun countersSummary(): String =
        "streamOpens=${streamOpens.get()} streamRestarts=${streamRestarts.get()} " +
            "routeRebuilds=${routeRebuilds.get()} nativeFallbacks=${nativeFallbacks.get()} " +
            "underrunFallbacks=${underrunFallbacks.get()} gaplessReuses=${gaplessReuses.get()}"

    fun clear() = synchronized(lock) { events.clear() }
}
