package com.lastwave.app.ui.support

import android.app.KeyguardManager
import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import com.lastwave.app.data.support.SupportPromptAction
import com.lastwave.app.data.support.SupportPromptLimits
import com.lastwave.app.data.support.SupportPromptPreferences
import com.lastwave.app.diagnostics.AppLog
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.PlayableTrack
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.util.Calendar
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class SupportPromptSession(val shownAtElapsedMs: Long)

/** Observes playback; it never sends transport commands to the player. */
@Singleton
internal class SupportPromptController @Inject constructor(
    @ApplicationContext context: Context,
    private val player: MusicPlayer,
    private val preferences: SupportPromptPreferences,
    private val applicationScope: CoroutineScope,
) {
    private val power = context.getSystemService(PowerManager::class.java)
    private val keyguard = context.getSystemService(KeyguardManager::class.java)
    private val mutex = Mutex()
    private val _session = MutableStateFlow<SupportPromptSession?>(null)
    val session = _session.asStateFlow()
    private var foreground = false
    private var optedOut = false
    private var storageFailed = false
    private var pendingTrack: TrackIdentity? = null
    private var previousTrack: TrackIdentity? = null
    private var sampledAt = SystemClock.elapsedRealtime()
    private var wasPlaying = false
    private var playbackReady = false

    init {
        launchSafely {
            val saved = preferences.state.first()
            optedOut = saved.optedOut
            playbackReady = saved.playbackMs >= SupportPromptLimits.FIRST_PLAYBACK_MS
            launchSafely {
                while (!playbackReady && !optedOut && !storageFailed) {
                    delay(SupportPromptLimits.PLAYBACK_CHECKPOINT_MS)
                    mutex.withLock { accountPlayback() }
                }
            }
            player.state.map { state ->
                Observation(state.current?.identity(), state.isPlaying, state.isBuffering)
            }.distinctUntilChanged().collect { observation ->
                mutex.withLock {
                    accountPlayback()
                    wasPlaying = observation.playing && !observation.buffering
                    if (observation.track?.sameTrack(previousTrack) != true) {
                        pendingTrack = observation.track.takeIf {
                            previousTrack != null && canDisplay() && (observation.playing || observation.buffering)
                        }
                    }
                    previousTrack = observation.track
                    if (!canDisplay() || (!observation.playing && !observation.buffering)) {
                        _session.value = null
                        pendingTrack = null
                    } else if (observation.track?.sameTrack(pendingTrack) == true && observation.playing && !observation.buffering) {
                        pendingTrack = null
                        if (_session.value == null) {
                            val now = System.currentTimeMillis()
                            val localDay = TimeUnit.MILLISECONDS.toDays(now + Calendar.getInstance().timeZone.getOffset(now))
                            if (preferences.tryMarkShown(now, localDay)) {
                                val latest = player.state.value
                                if (canDisplay() && latest.isPlaying && !latest.isBuffering &&
                                    latest.current?.identity()?.sameTrack(observation.track) == true
                                ) {
                                    _session.value = SupportPromptSession(SystemClock.elapsedRealtime())
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    fun setForeground(visible: Boolean) {
        foreground = visible
        if (!visible || !canDisplay()) {
            pendingTrack = null
            _session.value = null
        }
    }

    fun dismiss() {
        val active = _session.value ?: return
        if (SystemClock.elapsedRealtime() - active.shownAtElapsedMs < SupportPromptLimits.CLOSE_DELAY_MS) return
        _session.value = null
        launchSafely { mutex.withLock { preferences.dismiss() } }
    }

    fun optOut() {
        optedOut = true
        pendingTrack = null
        _session.value = null
        launchSafely { mutex.withLock { preferences.optOut() } }
    }

    fun action(action: SupportPromptAction) {
        launchSafely { mutex.withLock { preferences.recordAction(action, System.currentTimeMillis()) } }
    }

    private fun canDisplay() = foreground && !optedOut && !storageFailed && power.isInteractive && !keyguard.isKeyguardLocked

    private fun launchSafely(block: suspend () -> Unit) {
        applicationScope.launch(Dispatchers.Main.immediate) {
            if (storageFailed) return@launch
            try {
                block()
            } catch (error: IOException) {
                // An optional support prompt must not crash playback when preferences cannot be written.
                storageFailed = true
                pendingTrack = null
                _session.value = null
                AppLog.w("SupportPrompt", "Preferences unavailable; support prompts disabled for this session", error)
            }
        }
    }

    private suspend fun accountPlayback() {
        val now = SystemClock.elapsedRealtime()
        val elapsed = if (wasPlaying) (now - sampledAt).coerceAtLeast(0L) else 0L
        sampledAt = now
        if (!playbackReady && !optedOut && !storageFailed && elapsed > 0L) {
            preferences.addPlayback(elapsed)
            playbackReady = preferences.state.first().playbackMs >= SupportPromptLimits.FIRST_PLAYBACK_MS
        }
    }

    private fun PlayableTrack.identity() = TrackIdentity(
        internalTrackId?.takeIf { it.isNotBlank() },
        videoId?.takeIf { it.isNotBlank() },
        title,
        artist,
    )

    private data class TrackIdentity(val internalId: String?, val videoId: String?, val title: String, val artist: String) {
        fun sameTrack(other: TrackIdentity?): Boolean = when {
            other == null -> false
            internalId != null && other.internalId != null -> internalId == other.internalId
            videoId != null && other.videoId != null -> videoId == other.videoId
            else -> title == other.title && artist == other.artist
        }
    }

    private data class Observation(val track: TrackIdentity?, val playing: Boolean, val buffering: Boolean)
}

@HiltViewModel
internal class SupportPromptViewModel @Inject constructor(val controller: SupportPromptController) : ViewModel()
