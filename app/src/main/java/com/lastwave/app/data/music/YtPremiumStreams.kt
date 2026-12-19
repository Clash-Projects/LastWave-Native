package com.lastwave.app.data.music

import android.util.Log
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Auto-Premium playback, ported from LastWave-X: a signed-in YouTube Premium
 * account first asks InnerTubeX's Premium path for the 256 kbps streams
 * (itag 141 AAC / 774 Opus). Anything short of a real Premium stream falls
 * through to the normal resolve chain untouched.
 */
internal object YtPremiumDetector {
    val PREMIUM_AUDIO_ITAGS = setOf(774, 141)
    private const val PREMIUM_MIN_BITRATE = 240_000

    private val POSITIVE_MARKERS = listOf(
        "\"MUSIC_PREMIUM_LOGO\"",
        "\"YOUTUBE_MUSIC_PREMIUM_LOGO\"",
        "\"YOUTUBE_PREMIUM_LOGO\"",
    )
    private val NEGATIVE_MARKERS = listOf(
        "\"SPmusic_premium_upsell\"",
        "\"PApremium_upsell\"",
        "\"FEmusic_premium\"",
    )

    /** true / false when the response says so, null when it carries no marker. */
    fun detectFromJson(rawJson: String): Boolean? = when {
        rawJson.isEmpty() -> null
        POSITIVE_MARKERS.any { it in rawJson } -> true
        NEGATIVE_MARKERS.any { it in rawJson } -> false
        else -> null
    }

    fun isPremiumStream(stream: YouTubeAudioStream): Boolean =
        stream.itag in PREMIUM_AUDIO_ITAGS || stream.bitrate >= PREMIUM_MIN_BITRATE
}

/** Premium status per signed-in account (authScope), re-probed after [TTL_MS]. */
internal class YtPremiumState(private val nowMs: () -> Long = System::currentTimeMillis) {
    private class Entry(val premium: Boolean, val checkedAtMs: Long)

    private val entries = ConcurrentHashMap<String, Entry>()
    private val misses = ConcurrentHashMap<String, Int>()
    private val probing = ConcurrentHashMap<String, AtomicBoolean>()

    fun isPremium(scope: String): Boolean = entries[scope]?.premium == true

    fun isStale(scope: String): Boolean =
        entries[scope]?.let { nowMs() - it.checkedAtMs >= TTL_MS } ?: true

    fun publish(scope: String, premium: Boolean) {
        entries[scope] = Entry(premium, nowMs())
        misses.remove(scope)
    }

    /** A Premium attempt failed or came back ordinary; after [MISS_LIMIT] in a row stop trying until re-probe. */
    fun recordMiss(scope: String) {
        if (misses.merge(scope, 1) { a, b -> a + b }!! >= MISS_LIMIT) publish(scope, false)
    }

    fun recordHit(scope: String) = publish(scope, true)

    fun tryStartProbe(scope: String): Boolean =
        probing.getOrPut(scope) { AtomicBoolean(false) }.compareAndSet(false, true)

    fun endProbe(scope: String) {
        probing[scope]?.set(false)
    }

    companion object {
        const val TTL_MS = 6 * 60 * 60 * 1000L
        const val MISS_LIMIT = 3
    }
}

private const val PREMIUM_TAG = "YtPremium"
private const val PREMIUM_PROBE_TIMEOUT_MS = 8_000L
private const val PREMIUM_ATTEMPT_TIMEOUT_MS = 8_000L

/** Background probe of the signed-in home feed; never blocks playback. */
internal fun InnerTubeMusicApi.refreshPremiumStatusAsync(authScope: String) {
    if (authScope == ANONYMOUS_AUTH_SCOPE || !premiumState.isStale(authScope)) return
    if (!premiumState.tryStartProbe(authScope)) return
    apiScope.launch {
        try {
            val detected = withTimeoutOrNull(PREMIUM_PROBE_TIMEOUT_MS) {
                runCatching {
                    YtPremiumDetector.detectFromJson(browseRoot(YT_HOME_BROWSE_ID, authenticated = true).toString())
                }.getOrNull()
            }
            // Drop the answer if the account switched while probing.
            if (detected != null && playbackAuthScope() == authScope) {
                premiumState.publish(authScope, detected)
                Log.i(PREMIUM_TAG, "premium=$detected")
            }
        } finally {
            premiumState.endProbe(authScope)
        }
    }
}

/** Streams from the normal chain also prove Premium (a 141/774 showed up) without a probe. */
internal fun InnerTubeMusicApi.observePremiumStream(stream: YouTubeAudioStream, authScope: String) {
    if (authScope != ANONYMOUS_AUTH_SCOPE && YtPremiumDetector.isPremiumStream(stream) && !premiumState.isPremium(authScope)) {
        premiumState.recordHit(authScope)
    }
}

/**
 * Premium-first attempt. Returns null whenever it cannot deliver a verified
 * Premium stream, so the caller always continues with normal playback.
 */
internal suspend fun InnerTubeMusicApi.resolvePremiumFirst(
    videoId: String,
    authScope: String,
    maxBitrateBps: Int?,
): YouTubeAudioStream? {
    // Data Saver / MP3-320 caps exclude 256 kbps by definition.
    if (maxBitrateBps != null || authScope == ANONYMOUS_AUTH_SCOPE) return null
    refreshPremiumStatusAsync(authScope)
    if (!premiumState.isPremium(authScope)) return null
    val candidate = try {
        withTimeoutOrNull(PREMIUM_ATTEMPT_TIMEOUT_MS) {
            val visitorData = runCatching { getWebConfig().visitorData }.getOrNull()
            innerTubeXExtractor.resolve(videoId, visitorData, authScope, maxBitrateBps = null, premium = true)
        }
    } catch (failure: Throwable) {
        // Rethrow only our own cancellation; anything else falls through to normal playback.
        currentCoroutineContext().ensureActive()
        noteAttempt("premium=error ${failure.javaClass.simpleName}")
        null
    }
    // An ordinary stream here would bypass the tuned Opus-first chain, so it counts as a miss too.
    val outcome = when {
        candidate == null -> "empty"
        !YtPremiumDetector.isPremiumStream(candidate) -> "standard itag=${candidate.itag ?: -1}"
        !isCompatibleAudioCandidate(candidate) || !probeStream(candidate, "premium-probe") ->
            "rejected itag=${candidate.itag ?: -1}"
        else -> null
    }
    if (outcome != null || candidate == null) {
        // Misses in a row switch the attempt off so a flaky Premium path can't slow every song.
        premiumState.recordMiss(authScope)
        noteAttempt("premium=$outcome")
        return null
    }
    premiumState.recordHit(authScope)
    noteAttempt("premium=ok itag=${candidate.itag ?: -1} bitrate=${candidate.bitrate}")
    logStreamEvent("resolved", candidate)
    return candidate
}
