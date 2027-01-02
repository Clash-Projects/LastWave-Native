package com.lastwave.app.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlin.math.ceil
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow

class ZeroVolumePlaybackObserver(
    private val context: Context? = null,
    private val audioManager: AudioManager? = null,
    private val isPauseOnZeroVolumeEnabled: () -> Boolean,
    private val isPlaying: () -> Boolean,
    private val onPausePlayback: () -> Unit,
    private val onResumePlayback: () -> Unit,
    initialVolume: Int? = null,
) {
    private val hasExplicitInitialVolume = initialVolume != null

    @Volatile
    var lastKnownVolume: Int = initialVolume ?: if (isPauseOnZeroVolumeEnabled()) {
        readEffectiveStreamVolume()
    } else {
        0
    }
        internal set

    @Volatile
    var pausedByZeroVolume: Boolean = false
        internal set

    private val blockedPlay = Channel<Unit>(Channel.CONFLATED)
    val snackbarEvent = blockedPlay.receiveAsFlow()

    internal fun getCurrentStreamVolume(): Int {
        return audioManager?.let {
            runCatching { it.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(0)
        } ?: lastKnownVolume
    }

    internal fun isStreamMuted(): Boolean {
        return audioManager?.let {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                runCatching { it.isStreamMute(AudioManager.STREAM_MUSIC) }.getOrDefault(false)
            } else {
                false
            }
        } ?: false
    }

    /** Nothing can be heard. Asks the audio service, so not for the main thread. */
    internal fun isSilent(): Boolean = audioManager != null && (isStreamMuted() || getCurrentStreamVolume() <= 0)

    private fun readEffectiveStreamVolume(): Int {
        if (audioManager == null) return 0
        return if (isStreamMuted()) 0 else getCurrentStreamVolume()
    }

    /**
     * Checks volume changes and handles auto-pause and auto-resume transitions.
     * When auto-resuming from zero volume, enforces a minimum 10% volume floor
     * so playback does not resume inaudibly.
     */
    fun onVolumeChanged(
        currentVolume: Int = getCurrentStreamVolume(),
        isMuted: Boolean = isStreamMuted()
    ) {
        val isZero = currentVolume <= 0 || isMuted
        val wasPositive = lastKnownVolume > 0
        var effectiveVolume = if (isZero) 0 else currentVolume

        if (isPauseOnZeroVolumeEnabled()) {
            if (wasPositive && isZero) {
                if (isPlaying()) {
                    pausedByZeroVolume = true
                    onPausePlayback()
                }
            } else if (lastKnownVolume <= 0 && !isZero) {
                if (pausedByZeroVolume) {
                    audioManager?.let { am ->
                        val maxVolume = runCatching { am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(0)
                        if (maxVolume > 0) {
                            val tenPercentVolume = ceil(maxVolume * 0.10).toInt().coerceIn(1, maxVolume)
                            if (currentVolume < tenPercentVolume) {
                                runCatching {
                                    am.setStreamVolume(AudioManager.STREAM_MUSIC, tenPercentVolume, 0)
                                }
                                effectiveVolume = tenPercentVolume
                            }
                        }
                    }
                    pausedByZeroVolume = false
                    onResumePlayback()
                }
            }
        } else {
            pausedByZeroVolume = false
        }

        lastKnownVolume = effectiveVolume
    }

    /**
     * Intercepts Play/Resume action if volume is 0 and pauseOnZeroVolume is enabled.
     * Returns true if the play action is blocked.
     */
    fun shouldBlockPlayAction(): Boolean {
        if (!isPauseOnZeroVolumeEnabled()) return false
        val currentVolume = getCurrentStreamVolume()
        val isMuted = isStreamMuted()
        if (currentVolume <= 0 || isMuted) {
            MediaControlDiagnostics.event("play-blocked reason=zero-volume volume=$currentVolume muted=$isMuted")
            blockedPlay.trySend(Unit)
            return true
        }
        return false
    }

    /**
     * Resets pausedByZeroVolume flag when user takes a manual transport action
     * or when playback is paused externally.
     */
    fun onManualAction() {
        pausedByZeroVolume = false
    }

    private var isRegistered = false
    private var volumeReceiver: BroadcastReceiver? = null
    private var contentObserver: ContentObserver? = null

    @Synchronized
    fun register() {
        if (isRegistered) return
        if (!hasExplicitInitialVolume && audioManager != null) {
            lastKnownVolume = readEffectiveStreamVolume()
        }
        val ctx = context ?: return
        isRegistered = true

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                if (intent?.action == "android.media.VOLUME_CHANGED_ACTION") {
                    onVolumeChanged()
                }
            }
        }
        volumeReceiver = receiver
        val filter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.registerReceiver(ctx, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
            } else {
                ctx.registerReceiver(receiver, filter)
            }
        } catch (_: Exception) {
            runCatching { ctx.registerReceiver(receiver, filter) }
        }

        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                // Fires for every system setting (brightness, rotation, ...); only volume needs the slow audio calls.
                if (uri?.lastPathSegment?.startsWith("volume") != false) onVolumeChanged()
            }
        }
        contentObserver = observer
        runCatching {
            ctx.contentResolver.registerContentObserver(
                Settings.System.CONTENT_URI,
                true,
                observer,
            )
        }
    }

    @Synchronized
    fun unregister() {
        onManualAction()
        if (!isRegistered) return
        isRegistered = false
        volumeReceiver?.let {
            runCatching { context?.unregisterReceiver(it) }
            volumeReceiver = null
        }
        contentObserver?.let {
            runCatching { context?.contentResolver?.unregisterContentObserver(it) }
            contentObserver = null
        }
    }
}
