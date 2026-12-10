package com.lastwave.app.playback

import android.content.Context
import android.content.Intent
import android.media.audiofx.AudioEffect
import androidx.media3.common.C

/**
 * Publishes ExoPlayer's audio session to Android's standard effect-control
 * protocol so external equalizer apps (Wavelet, Poweramp EQ, …) and OEM
 * Dolby panels can attach to LastWave playback.
 *
 * Active on every mixer route: [setModeActive] follows route state (bypass
 * routes, where effects cannot apply, suspend it). Every
 * broadcast is fire-and-forget and exception-proof — a missing effect panel
 * or a hostile ROM must never disturb playback.
 */
class SystemEffectsBridge(private val appContext: Context) {

    @Volatile private var lastSessionId: Int = C.AUDIO_SESSION_ID_UNSET
    @Volatile private var modeActive: Boolean = false
    @Volatile private var publishedSessionId: Int = C.AUDIO_SESSION_ID_UNSET

    /** Follows ExoPlayer whenever Android creates or replaces its session. */
    @Synchronized
    fun onSessionChanged(audioSessionId: Int) {
        lastSessionId = audioSessionId
        publishIfNeededLocked()
    }

    /** True on a mixer route, false on bypass routes. Publishes or retracts. */
    @Synchronized
    fun setModeActive(active: Boolean) {
        // Called on every settings write: re-announcing an unchanged session makes
        // external equalizers detach and reattach mid-song.
        if (modeActive == active) return
        modeActive = active
        publishIfNeededLocked()
    }

    @Synchronized
    fun close() {
        closePublishedLocked()
        lastSessionId = C.AUDIO_SESSION_ID_UNSET
        modeActive = false
    }

    private fun publishIfNeededLocked() {
        if (!modeActive || lastSessionId == C.AUDIO_SESSION_ID_UNSET) {
            closePublishedLocked()
            return
        }
        if (publishedSessionId == lastSessionId) return
        closePublishedLocked()
        val open = Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION).apply {
            putExtra(AudioEffect.EXTRA_AUDIO_SESSION, lastSessionId)
            putExtra(AudioEffect.EXTRA_PACKAGE_NAME, appContext.packageName)
            putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
        }
        // Always broadcast: effect apps listen with receivers (not activities)
        // that package visibility hides, so any "is one installed?" probe says no.
        runCatching { appContext.sendBroadcast(open) }
            .onSuccess {
                publishedSessionId = lastSessionId
                android.util.Log.i(
                    "SystemEffects",
                    "Published audio session $lastSessionId for external effects",
                )
            }
            .onFailure {
                android.util.Log.w("SystemEffects", "Session publish failed", it)
            }
    }

    private fun closePublishedLocked() {
        val published = publishedSessionId
        if (published == C.AUDIO_SESSION_ID_UNSET) return
        publishedSessionId = C.AUDIO_SESSION_ID_UNSET
        val close = Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION).apply {
            putExtra(AudioEffect.EXTRA_AUDIO_SESSION, published)
            putExtra(AudioEffect.EXTRA_PACKAGE_NAME, appContext.packageName)
        }
        runCatching { appContext.sendBroadcast(close) }
    }
}
