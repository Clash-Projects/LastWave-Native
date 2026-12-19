package com.lastwave.app.playback

import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.MainThread

/** One request survives deck swaps; an abandoned request can never resume a newer transport. */
@MainThread
internal class PlaybackAudioFocus(
    private val manager: AudioManager?,
    private val onChange: (AudioFocusAction) -> Unit,
    private val onAcquired: () -> Unit = {},
) {
    private class Request(val listener: AudioManager.OnAudioFocusChangeListener) {
        var platform: AudioFocusRequest? = null
        var granted = false
    }

    private val handler = Handler(Looper.getMainLooper())
    private var current: Request? = null

    fun request(): Boolean {
        val audio = manager ?: return false
        if (current?.granted == true) return true
        abandon()
        lateinit var pending: Request
        pending = Request(AudioManager.OnAudioFocusChangeListener { change ->
            handler.post {
                if (current !== pending) return@post
                val action = AudioFocusPolicy.actionFor(change)
                when (action) {
                    AudioFocusAction.Restore -> pending.granted = true
                    AudioFocusAction.PauseTransiently -> pending.granted = false
                    AudioFocusAction.PausePermanently -> abandon()
                    else -> Unit
                }
                onChange(action)
            }
        })
        current = pending
        val result = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attributes = android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                    .apply {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) setHapticChannelsMuted(false)
                    }
                    .build()
                val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(attributes)
                    .setOnAudioFocusChangeListener(pending.listener, handler)
                    // Receive CAN_DUCK so direct/USB output is attenuated along with Android output.
                    .setWillPauseWhenDucked(true)
                    .build()
                pending.platform = request
                audio.requestAudioFocus(request)
            } else {
                @Suppress("DEPRECATION")
                audio.requestAudioFocus(pending.listener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
            }
        }.getOrDefault(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        pending.granted = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (pending.granted) {
            onAcquired()
        } else {
            abandon()
            android.util.Log.w("MusicPlayer", "Audio focus request refused ($result)")
        }
        return pending.granted
    }

    /**
     * Marks the active request as needing reacquisition without abandoning it.
     * Used when playback pauses on CAN_DUCK (e.g. DoP/DSD) so a later system
     * AUDIOFOCUS_GAIN can still auto-resume while a manual Play tap requests
     * full focus and restores gain.
     */
    fun markRequiresReacquire() {
        current?.granted = false
    }

    fun abandon() {
        val previous = current ?: return
        current = null
        val audio = manager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                previous.platform?.let(audio::abandonAudioFocusRequest)
            } else {
                @Suppress("DEPRECATION")
                audio.abandonAudioFocus(previous.listener)
            }
        }
    }
}
