/*
 * Copyright (C) 2026 LastWave Authors (https://github.com/Clash-Projects/LastWave-Native)
 *
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * This file is part of LastWave.
 *
 * LastWave is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3 of the License.
 *
 * LastWave is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with LastWave. If not, see <https://www.gnu.org/licenses/>.
 */

package com.lastwave.app.playback

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.SystemClock
import androidx.annotation.MainThread
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import com.lastwave.app.data.local.musicHapticsConfig
import com.lastwave.app.data.lyrics.LyricLine
import com.lastwave.app.data.lyrics.LyricsResult
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.database.StandaloneDatabaseProvider
import android.media.MediaCodecList
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RendererCapabilities
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.drm.DrmSessionManager
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.extractor.ts.AdtsExtractor
import com.lastwave.app.R
import com.lastwave.app.data.download.Fmp4IndexBuilder
import com.lastwave.app.data.plugin.SegmentedMpdBuilder
import coil.imageLoader
import coil.request.ImageRequest
import com.lastwave.app.data.discover.DiscoverRepository
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.generate.youtubeVideoIdOrNull
import com.lastwave.app.data.local.MiscSettings
import com.lastwave.app.data.local.CacheStoragePolicy
import com.lastwave.app.data.local.AdaptiveCacheEvictor
import com.lastwave.app.data.local.EqualizerPreferences
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.local.db.DownloadedTrackEntity
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.music.ConfirmedUnplayableMediaException
import com.lastwave.app.data.music.YouTubeAudioStream
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.data.music.YOUTUBE_WEB_USER_AGENT
import com.lastwave.app.data.lossless.LosslessAudioStream
import com.lastwave.app.data.lossless.LosslessMusicApi
import com.lastwave.app.data.network.NetworkMonitor
import com.lastwave.app.data.playlist.PlaylistRepository
import com.lastwave.app.data.plugin.ModuleDrmFactory
import com.lastwave.app.data.plugin.SegmentedDashBridge
import com.lastwave.app.data.plugin.stableCacheKey
import com.lastwave.app.data.ytmusic.YtMusicAuthManager
import com.lastwave.app.playback.resolve.MetadataLog
import com.lastwave.app.playback.resolve.PlaybackStartupLog
import com.lastwave.app.playback.resolve.StreamCache
import com.lastwave.app.playback.resolve.StreamResolveCoordinator
import com.lastwave.app.playback.resolve.TrackIdentity
import com.lastwave.app.playback.resolve.playbackIdentity
import com.lastwave.app.playback.resolve.toYouTubeAudioStream
import com.lastwave.app.playback.usb.UsbExclusivePrefs
import com.lastwave.app.widget.WidgetUpdater
import kotlinx.coroutines.flow.first
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.isActive
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random


    /** Device key already prompted for USB access (deny = no nagging). */
    private var usbPermissionPromptedKey: String? = null

    /**
     * Asks for direct USB access when Bit-Perfect is on and a USB audio
     * peripheral is present but not yet granted. Once per device: a deny is
     * respected until the DAC is detached (which clears the key via null).
     * No peripheral / already granted / toggle off = silent no-op.
     */
internal fun MusicPlayer.maybeRequestUsbPermission() {
        if (isTvAudioOnly || !bitPerfectEnabled || !usbExclusivePrefEnabled) return
        val dac = usbDacMonitor.state.value.dac ?: run {
            usbPermissionPromptedKey = null
            return
        }
        if (!dac.hasUsbPeripheral || dac.usbPermissionGranted) return
        val key = "${dac.vendorId}:${dac.productId}:${dac.name}"
        if (usbPermissionPromptedKey == key) return
        usbPermissionPromptedKey = key
        runCatching { usbDacMonitor.requestPermission() }
    }

internal fun MusicPlayer.findOutputDevice(deviceId: Int): AudioDeviceInfo? = runCatching {
        audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            ?.firstOrNull { it.id == deviceId }
    }.getOrNull()

internal fun MusicPlayer.currentSourceRateHz(): Int? =
        if (isSpatialAudioCodec(_state.value.audioCodec)) 48000
        else _state.value.samplingRateKHz?.times(1000.0)?.toInt()?.takeIf { it > 0 }

internal fun MusicPlayer.dacRateFor(resolved: ResolvedStream): Int? =
        if (isSpatialAudioCodec(resolved.audioCodec) || isSpatialAudioCodec(_state.value.audioCodec)) 48000
        else resolved.samplingRateKHz?.times(1000.0)?.toInt()?.takeIf { it > 0 }
            ?: currentSourceRateHz()

internal fun MusicPlayer.applyDacRoutingFor(resolved: ResolvedStream) {
        applyDacRoutingFor(dacRateFor(resolved), resolved.audioCodec)
}

internal fun MusicPlayer.exclusiveUsbWanted(streamCodec: String? = null): Boolean {
        if (isTvAudioOnly || isCasting) return false
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) return false
        if (!bitPerfectEnabled || !usbExclusivePrefEnabled || usbReleasedWhilePaused) return false
        val dac = usbDacMonitor.state.value.dac
        return dac?.hasUsbPeripheral == true && dac.usbPermissionGranted
    }

private const val USB_PAUSE_RELEASE_DELAY_MS = 5_000L
private const val USB_TEARDOWN_WAIT_MS = 2_500L

/**
 * Re-arms USB Exclusive routing synchronously before ExoPlayer receives play().
 * Without this, player.play() starts an Android AudioTrack on the USB ALSA HAL
 * before onPlayWhenReadyChanged runs syncUsbHoldWithPlayback(), racing with
 * USBDEVFS_DISCONNECT when Exclusive USB re-claims the DAC moments later.
 */
internal fun MusicPlayer.reclaimUsbBeforePlay() {
    usbPauseReleaseJob?.cancel()
    usbPauseReleaseJob = null
    if (usbReleasedWhilePaused) {
        usbReleasedWhilePaused = false
        applyDacRoutingFor(currentSourceRateHz())
        updateSignalPath()
    }
}

/**
 * A paused player kept the DAC claimed over usbdevfs, so every other app got
 * silence until the DAC was replugged (#884). Hand it back to Android after a
 * short pause (at once on audio-focus loss); playing again re-claims it through
 * the normal route switch, so a quick pause/resume never pays the reopen cost.
 */
internal fun MusicPlayer.syncUsbHoldWithPlayback(p: Player, focusLost: Boolean = false) {
    fun idle() = !p.playWhenReady || p.playbackState == Player.STATE_ENDED
    if (!idle()) {
        reclaimUsbBeforePlay()
        return
    }
    if (usbReleasedWhilePaused || !exclusiveUsbOutput.isActive()) return
    if (!focusLost && usbPauseReleaseJob?.isActive == true) return
    usbPauseReleaseJob?.cancel()
    usbPauseReleaseJob = applicationScope.launch(Dispatchers.Main.immediate) {
        if (!focusLost) delay(USB_PAUSE_RELEASE_DELAY_MS)
        if (usbReleasedWhilePaused || !idle()) return@launch
        usbReleasedWhilePaused = true
        applyDacRoutingFor(currentSourceRateHz())
        updateSignalPath()
    }
}

    /** Consecutive 1 Hz ticks with an implausible clock on an unconfirmed DAC. */
    internal var exclusiveBadDriftTicks = 0

    /**
     * Fork safety guard. A DAC whose clock was never confirmed and that
     * consumes the stream several % away from the configured rate is playing
     * garbage (seen as loud distorted noise on a UAC1 dongle). Healthy DACs
     * stay within a few hundred PPM, so 2 % sustained for 2 s is unambiguous.
     * Only while PCM is actually flowing: a network stall must not trip it.
     */
internal fun MusicPlayer.checkExclusiveHealth(driftPpm: Double?) {
        if (driftPpm == null || exclusiveUsbOutput.isClockMatched() || !exclusiveUsbOutput.isStreamingAudio()) {
            exclusiveBadDriftTicks = 0
            return
        }
        if (kotlin.math.abs(driftPpm) < EXCLUSIVE_DRIFT_ABORT_PPM) {
            exclusiveBadDriftTicks = 0
            return
        }
        exclusiveBadDriftTicks++
        if (exclusiveBadDriftTicks < EXCLUSIVE_DRIFT_ABORT_TICKS) return
        exclusiveBadDriftTicks = 0
        val percent = String.format(java.util.Locale.ROOT, "%.1f", driftPpm / 10_000.0)
        exclusiveUsbOutput.abortUnhealthy("DAC clock off by $percent %")
        healthTracker.reset()
        applyDacRoutingFor(currentSourceRateHz())
        updateSignalPath()
    }

    /**
     * Fork: direct output without usbdevfs (direct AudioTrack, then AAudio
     * MMAP). Independent of Bit-Perfect Mode so speaker/jack/BT users don't
     * need USB Bit-Perfect on. On a USB DAC, usbdevfs and Android 14+ Bit-Perfect
     * Mixer both take priority when enabled; internal direct acts as fallback.
     */
internal fun MusicPlayer.internalDirectWanted(): Boolean {
        if (isTvAudioOnly || isCasting) return false
        if (!internalDirectPrefEnabled) return false
        return !isSpatialAudioCodec(_state.value.audioCodec)
    }

    /**
     * Effective USB exclusive wish, recomputed whenever an input changes. The
     * old code captured "enabled && bitPerfectEnabled" once: when the pref
     * flow emitted before the settings flow at startup, USB exclusive stayed
     * off for the whole session. It follows its own toggle only, so turning
     * "USB Exclusive Output" off always stops usbdevfs.
     */
internal fun MusicPlayer.recomputeUsbExclusivePref() {
        usbExclusivePrefEnabled = bitPerfectEnabled && usbExclusiveRawPref
    }

fun MusicPlayer.isSpatialAudioSupportedOnDevice(): Boolean = FfmpegCompat.isAtmosCapable()

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.S_V2)
internal object SpatializerHelper {
        fun registerListener(
            context: Context,
            audioManager: AudioManager,
            onChanged: () -> Unit,
        ) {
            val spatializer = audioManager.spatializer
            spatializer.addOnSpatializerStateChangedListener(
                ContextCompat.getMainExecutor(context),
                object : android.media.Spatializer.OnSpatializerStateChangedListener {
                    override fun onSpatializerEnabledChanged(sp: android.media.Spatializer, enabled: Boolean) {
                        android.util.Log.i("MusicPlayer", "System Spatializer enabled changed: $enabled")
                        onChanged()
                    }

                    override fun onSpatializerAvailableChanged(sp: android.media.Spatializer, available: Boolean) {
                        android.util.Log.i("MusicPlayer", "System Spatializer available changed: $available")
                        onChanged()
                    }
                }
            )
        }
    }

internal fun MusicPlayer.setupSpatializerListener() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S_V2) {
            val am = audioManager ?: return
            // Spatializer lookup and registration are binder calls; the callback still runs on the main executor.
            applicationScope.launch(Dispatchers.Default) {
                runCatching {
                    SpatializerHelper.registerListener(appContext, am) {
                        updateSignalPath()
                        if (isSpatialAudioCodec(_state.value.audioCodec)) {
                            applyDacRoutingFor(48000)
                        }
                    }
                }
            }
        }
    }

    /**
     * Routes ExoPlayer output to the USB DAC at the track's native rate.
     * Always active when a DAC is present (it can only improve delivery);
     * the Bit-Perfect toggle decides bypass, volume policy and verdict.
     * The SOURCE rate always drives the output-stream request (44.1/48/
     * 88.2/96/176.4/192/352.8/384 kHz) â€” never a fixed 48 kHz â€” so no
     * LastWave resampler runs when the route accepts the source format.
     */
internal fun MusicPlayer.applyDacRoutingFor(sourceRateHz: Int?, streamCodec: String? = null) {
        if (isTvAudioOnly) return
        val isSpatial = isSpatialAudioCodec(streamCodec) || isSpatialAudioCodec(_state.value.audioCodec)
        val effectiveRateHz = if (isSpatial) 48000 else sourceRateHz
        val dac = usbDacMonitor.state.value.dac
        val exclusiveWanted = exclusiveUsbWanted(streamCodec)
        val wasExclusive = exclusiveUsbOutput.isActive()
        exclusiveUsbOutput.setWanted(
            exclusiveWanted,
            onClosed = if (wasExclusive && !exclusiveWanted) {
                {
                    usbDacMonitor.refresh()
                    onMain {
                        applyDacRoutingFor(currentSourceRateHz())
                        updateSignalPath()
                    }
                }
            } else {
                null
            },
        )
        val internalWanted = !isSpatial && internalDirectWanted() && !usbReleasedWhilePaused
        internalDirectOutput.setWanted(internalWanted)
        // Both decks share the endpoint; only the playing one may hold it.
        val liveSink = activePlayer?.let { playerToSink[it] }
        audioSinks.forEach { sink ->
            sink.setBitPerfectRequested(!isSpatial && bitPerfectEnabled)
            sink.syncExclusiveUsb(exclusiveWanted)
            sink.syncInternalDirect(internalWanted && sink === liveSink)
        }
        val exclusive = exclusiveUsbOutput.isActive()
        usbExclusiveSinkActive = exclusive
        musicHapticsController.setUsbExclusiveModeActive(exclusive)
        // AudioFX on the player session would process nothing on either
        // exclusive path; the effects engine treats both the same way.
        val anyExclusive = exclusive || internalDirectOutput.isActive()
        runCatching { audioEffectsEngine.setUsbExclusiveActive(anyExclusive) }
        runCatching { secondaryEffects?.setUsbExclusiveActive(anyExclusive) }
        // Same-family fallback for DACs lacking the source rate (88.2 ->
        // 44.1 kHz): the exclusive stream opens at the supported rate with
        // native soxr conversion instead of failing onto the mixer. Null =
        // native rate (or no DAC / not exclusive): today's behavior.
        // The signal path stays honest automatically â€” the resampler check
        // fails, so a converted track can never report gold.
        val usbRates = if (exclusiveWanted && dac != null) {
            exclusiveUsbOutput.supportedHardwareRatesHz()
        } else {
            emptyList()
        }
        val platformRates = dac?.sampleRatesHz.orEmpty()
        exclusiveUsbOutput.setPlatformSupportedRatesHz(platformRates)
        // Android AudioDeviceInfo rates describe the mixer route and may be
        // incomplete for usbdevfs exclusive access (e.g. capping at 192 kHz on
        // a 384 kHz DAC). Only an open USB descriptor query may pre-select an
        // exclusive fallback; configureLocked still falls back to platformRates
        // if the USB descriptor query itself returns empty.
        val fallbackHz = if (exclusiveWanted && dac != null && usbRates.isNotEmpty()) {
            selectExclusiveRateFallback(effectiveRateHz, usbRates)
        } else {
            null
        }
        // Only a RUNNING exclusive stream (or one still tearing down / resetting
        // the kernel driver, or paused-released where Android playback isn't active)
        // may keep/unpin the route: pinning AudioTrack to the pre-reset USB
        // AudioDeviceInfo while teardownLocked() is still re-attaching
        // snd-usb-audio fails with ERROR_DEAD_OBJECT (-6) / Cannot create AudioTrack.
        val usbOutputPresent = if (!exclusive && !exclusiveWanted && dac?.hasUsbPeripheral == true) {
            audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.any { it.isUsbOutput() } == true
        } else {
            false
        }
        val handbackPending = !exclusive && !exclusiveWanted &&
            dac?.hasUsbPeripheral == true &&
            exclusiveUsbOutput.isAwaitingHandback(usbOutputPresent)
        val teardownPending = (wasExclusive && !exclusiveWanted) ||
            exclusiveUsbOutput.isAwaitingTeardown(USB_TEARDOWN_WAIT_MS) ||
            handbackPending
        val device = if (!exclusive && !teardownPending && !usbReleasedWhilePaused && (effectiveRateHz ?: 0) > 0) {
            val dacId = dac?.deviceId ?: -1
            (if (dacId > 0) findOutputDevice(dacId) else null)
                ?: audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.firstOrNull { it.isUsbOutput() }
        } else {
            null
        }
        val routedRates = if (dac != null) platformRates else emptyList()
        val androidRateOverride = if (isSpatial) {
            null
        } else if (routedRates.isNotEmpty() && effectiveRateHz != null && effectiveRateHz !in routedRates) {
            selectExclusiveRateFallback(effectiveRateHz, routedRates) ?: effectiveRateHz
        } else {
            effectiveRateHz
        }
        routedDacDeviceId = device?.id
        audioSinks.forEach { sink ->
            runCatching { sink.setPreferredDevice(if (exclusive || teardownPending) null else device) }
            runCatching { sink.setPreferredDeviceSupportedRates(routedRates) }
            runCatching { sink.setOutputSampleRateOverride(androidRateOverride) }
            runCatching { sink.setExclusiveFallbackRateHz(fallbackHz, effectiveRateHz) }
        }
        if (isSpatial && device == null && dac != null) {
            applicationScope.launch {
                delay(150)
                usbDacMonitor.refresh()
                val retryDevice = audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.firstOrNull { it.isUsbOutput() }
                if (retryDevice != null) {
                    onMain {
                        routedDacDeviceId = retryDevice.id
                        audioSinks.forEach { sink ->
                            runCatching { sink.setPreferredDevice(retryDevice) }
                        }
                        updateSignalPath()
                    }
                }
            }
        }
        android.util.Log.i(
            "MusicPlayer",
            "BIT-PERFECT OUTPUT REQUEST srcRate=$effectiveRateHz " +
                "dac=${dac?.name} routed=${device != null} exclusive=$exclusive " +
                "wanted=$exclusiveWanted bitPerfect=$bitPerfectEnabled isSpatial=$isSpatial " +
                "rateFallback=${fallbackHz?.let { "$effectiveRateHz->$it" } ?: "none"}",
        )
        usbDacMonitor.setRouteRequested(exclusive || device != null)
        exclusiveUsbOutput.syncListeningGain()
        audioSinks.forEach { sink -> runCatching { sink.syncPlatformListeningGain() } }
        manageDacSystemVolume(!isSpatial && bitPerfectEnabled)
        updateSystemEffectsState()
    }

    /**
     * Volume stays workable in Bit-Perfect: the app never forces the system
     * level to MAX, so the keys always do something and there is no ear-blast
     * on engage. Below-unity gain is applied in software on the direct sink
     * path (a granted BIT_PERFECT bypass ignores AudioTrack volume), and the
     * signal-path verdict honestly reports scaled output until unity â€” MAX
     * (or a hardware-volume route) is still the only bit-exact state.
     * A manual change mid-session is respected and never overwritten.
     *
     * The persisted session below only settles restores owed by older builds
     * that used to auto-max; this build never strands the level at max.
     */
internal fun MusicPlayer.manageDacSystemVolume(engaged: Boolean) {
        if (engaged) return
        val manager = audioManager ?: return
        if (dacVolumeManaged || persistedVolumeManaged()) {
            dacVolumeManaged = false
            val saved = savedSystemVolume.takeIf { it >= 0 } ?: persistedSavedVolume()
            val max = if (cachedSysMaxVolume > 0) cachedSysMaxVolume else {
                runCatching { manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(0).also {
                    if (it > 0) cachedSysMaxVolume = it
                }
            }
            val current = runCatching { manager.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(-1)
            if (saved in 0 until max && current == max) {
                runCatching { manager.setStreamVolume(AudioManager.STREAM_MUSIC, saved, 0) }
            }
            savedSystemVolume = -1
            persistVolumeSession(saved = -1, managed = false)
        }
    }

internal fun MusicPlayer.volumeSessionPrefs() =
        appContext.getSharedPreferences("lastwave_bitperfect_volume", Context.MODE_PRIVATE)

internal fun MusicPlayer.persistedVolumeManaged(): Boolean = runCatching {
        volumeSessionPrefs().getBoolean(KEY_VOLUME_MANAGED, false)
    }.getOrDefault(false)

internal fun MusicPlayer.persistedSavedVolume(): Int = runCatching {
        volumeSessionPrefs().getInt(KEY_VOLUME_SAVED, -1)
    }.getOrDefault(-1)

internal fun MusicPlayer.persistVolumeSession(saved: Int, managed: Boolean) {
        runCatching {
            volumeSessionPrefs().edit()
                .putInt(KEY_VOLUME_SAVED, saved)
                .putBoolean(KEY_VOLUME_MANAGED, managed)
                .apply()
        }
    }

    /** Queries AudioManager/AudioTrack Binder IPC off the main thread so AudioService locks
     *  never stall updateSignalPath() (LASTWAVE-ANDROID-20). */
    private fun MusicPlayer.refreshPlatformAudioCacheAsync() {
        val manager = audioManager ?: return
        if (!audioStateRefreshInFlight.compareAndSet(false, true)) return
        applicationScope.launch(Dispatchers.IO) {
            var changed = false
            try {
                val rate = runCatching { manager.mixerRateHz() }.getOrNull() ?: 0
                if (rate > 0 && rate != cachedMixerRateHz) {
                    cachedMixerRateHz = rate
                    changed = true
                }
                if (cachedSysMaxVolume <= 0) {
                    val max = runCatching { manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }.getOrNull()
                    if (max != null && max > 0) {
                        cachedSysMaxVolume = max
                        changed = true
                    }
                }
                val vol = runCatching { manager.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrNull()
                if (vol != null && vol != lastCachedSysVolume) {
                    lastCachedSysVolume = vol
                    changed = true
                }
                if (cachedSysFixedVolume == null) {
                    val fixed = runCatching { manager.isVolumeFixed() }.getOrNull()
                    if (fixed != null) {
                        cachedSysFixedVolume = fixed
                        changed = true
                    }
                }
                lastSysVolumeCheckMs = SystemClock.elapsedRealtime()
            } finally {
                audioStateRefreshInFlight.set(false)
            }
            if (changed && _state.value.current != null) {
                onMain { updateSignalPath() }
            }
        }
    }

    /** Rebuilds the verified signal-path report; main thread (reads player). */
internal fun MusicPlayer.updateSignalPath() {
        val snapshot = _state.value
        val trackKey = snapshot.current?.let { track ->
            track.videoId?.takeIf { id -> id.isNotBlank() }
                ?: "${track.title}|${track.artist}"
        }
        if (trackKey != lastHealthTrackKey) {
            lastHealthTrackKey = trackKey
            healthTracker.reset()
        }
        val initialized = playerDelegate.isInitialized()
        val exclusive = exclusiveUsbOutput.isActive() || audioSinks.any { sink ->
            runCatching { sink.isExclusiveUsbActive() }.getOrDefault(false)
        }
        val isConverting = audioSinks.any { sink ->
            runCatching { sink.isExclusiveConverting() }.getOrDefault(false)
        } || exclusiveUsbOutput.isClockFallbackActive()
        val clockFallback = exclusive && isConverting
        val exclusiveRate = exclusiveUsbOutput.currentRateHz()
        val appRateHz = if (exclusive && exclusiveRate > 0) {
            exclusiveRate
        } else {
            audioSinks.firstNotNullOfOrNull { sink ->
                runCatching { sink.currentOutputSampleRateHz() }.getOrNull()?.takeIf { it > 0 }
            } ?: 0
        }
        val sourceRateHz = if (isSpatialAudioCodec(snapshot.audioCodec)) 48000
        else snapshot.samplingRateKHz?.times(1000.0)?.toInt()?.takeIf { it > 0 }
            ?: (if (!clockFallback) appRateHz.takeIf { exclusive && it > 0 } else null)
            ?: audioSinks.firstNotNullOfOrNull { sink ->
                runCatching { sink.exclusiveSourceSampleRateHz() }.getOrNull()?.takeIf { it > 0 }
            }
        // Backfill the MEASURED rate into state when metadata omitted it
        // (rate only â€” never depth). Without this a stream that reported only
        // a depth would render as a bare "24-BIT FLAC" for audio the pipeline
        // proves is running at 96kHz.
        // Spatial is excluded: its 48kHz here is a forced pipeline rate.
        if (snapshot.samplingRateKHz == null && (sourceRateHz ?: 0) > 0 &&
            !isSpatialAudioCodec(snapshot.audioCodec)
        ) {
            _state.update { it.copy(samplingRateKHz = sourceRateHz!! / 1000.0) }
        }
        val nowMs = SystemClock.elapsedRealtime()
        if (lastSysVolumeCheckMs == 0L || nowMs - lastSysVolumeCheckMs >= 2500L) {
            lastSysVolumeCheckMs = nowMs
            refreshPlatformAudioCacheAsync()
        }
        val platformRateHz = cachedMixerRateHz
        val speed = if (initialized) {
            runCatching { player.playbackParameters.speed }.getOrDefault(snapshot.speed)
        } else {
            snapshot.speed
        }
        val playerUnity = if (initialized) {
            runCatching { player.volume == 1f }.getOrDefault(true)
        } else {
            true
        }
        // Effective gain is what the sinks forwarded to AudioTrack: ducking
        // scales it without touching player.volume, so observe the sinks.
        val appVolume = if (initialized) {
            val activeSinks = if (outgoingPlayer != null) {
                audioSinks
            } else {
                listOfNotNull(activePlayer?.let { playerToSink[it] }).ifEmpty { audioSinks }
            }
            val sinkVolume = activeSinks.minOfOrNull { sink ->
                runCatching { sink.currentVolume() }.getOrDefault(1f)
            } ?: 1f
            minOf(if (playerUnity) 1f else 0f, sinkVolume)
        } else {
            1f
        }
        val sysMax = cachedSysMaxVolume.coerceAtLeast(0)
        val sysVol = lastCachedSysVolume
        val sysFixed = cachedSysFixedVolume ?: false
        val dac = usbDacMonitor.state.value.dac
        val srcLabel = snapshot.audioCodec
            ?: if (snapshot.isLossless) "LOSSLESS" else "Audio"
        usbExclusiveSinkActive = exclusive
        musicHapticsController.setUsbExclusiveModeActive(exclusive)
        val sinkDirect = exclusive || audioSinks.any { sink ->
            runCatching { sink.isBitPerfectBypassActive() }.getOrDefault(false)
        }
        val sinkStale = !exclusive && audioSinks.any { sink ->
            runCatching { sink.isBitPerfectConfigStale() }.getOrDefault(false)
        }
        val internalSession = internalDirectOutput.session.value?.takeIf {
            audioSinks.any { sink -> runCatching { sink.isInternalDirectActive() }.getOrDefault(false) }
        }
        val dspBypassActuallyActive = !clockFallback &&
            (exclusive || internalSession != null || (bitPerfectEnabled && nativeBitPerfectApplied && sinkDirect && !sinkStale))
        val platformSink = if (!exclusive && internalSession == null) {
            audioSinks.firstOrNull { runCatching { it.isPlatformBitPerfectConfigured() }.getOrDefault(false) }
        } else {
            null
        }
        val mixerBypassGranted = platformSink != null
        val routedRequested = exclusive ||
            (routedDacDeviceId != null && routedDacDeviceId == dac?.deviceId)
        val platformRoutedToTarget = platformSink != null &&
            runCatching { platformSink.isPlatformBitPerfectRouted() }.getOrDefault(false)
        val platformFormatExact = platformSink == null ||
            runCatching { platformSink.isPlatformFormatLossless() }.getOrDefault(false)
        val platformBitPerfectVerified = !exclusive && internalSession == null &&
            mixerBypassGranted && routedRequested && !clockFallback && dspBypassActuallyActive &&
            platformRoutedToTarget
        val platformBits = if (platformBitPerfectVerified) {
            runCatching { platformSink?.platformBitPerfectBits() ?: 0 }.getOrDefault(0)
        } else {
            0
        }
        val platformHardwareVolume = platformSink != null &&
            runCatching { platformSink.usesPlatformHardwareVolume() }.getOrDefault(false)
        val platformFixedVolume = platformSink != null &&
            runCatching { platformSink.isPlatformFixedVolume() }.getOrDefault(false)
        val hardwareVolume = (exclusive && exclusiveUsbOutput.usesHardwareVolume()) || platformHardwareVolume
        val exclusiveAppVolume = if (exclusive) exclusiveUsbOutput.softwareGain() else appVolume
        exclusiveUsbOutput.syncListeningGain()
        audioSinks.forEach { sink -> runCatching { sink.syncPlatformListeningGain() } }
        val internalPrefOn = !isTvAudioOnly && internalDirectPrefEnabled
        val internalFailure = if (!internalPrefOn || internalSession != null || exclusive) {
            null
        } else {
            val availability = internalDirectOutput.availability.value
            when (availability.reason) {
                InternalDirectReason.USB -> availability.reason
                else -> internalDirectOutput.lastFailure
                    ?: availability.reason.takeUnless {
                        it == InternalDirectReason.AVAILABLE || it == InternalDirectReason.ACTIVE
                    }
            }
        }
        _signalPath.value = evaluateSignalPath(
            SignalPathInput(
                internalDirect = internalSession,
                internalDirectWanted = internalPrefOn,
                internalDirectFailure = internalFailure,
                bypassRequested = bitPerfectEnabled,
                parametricEqActive = com.lastwave.app.playback.eq.ParametricEqNative.isEngaged(),
                sourceLabel = srcLabel,
                streamSource = if (initialized) {
                    runCatching { player.currentMediaItem?.mediaMetadata?.extras?.getString("sourceName") }.getOrNull()
                } else null,
                sourceRateHz = sourceRateHz,
                // The source row follows the same shared hi-res rule as the pill
                // (resolveDepthForDisplay), so the dialog can never disagree
                // with the badge. Only when that yields nothing do we fall back
                // to parsing an explicit depth out of the label; the sample
                // rate alone still never asserts a depth here.
                sourceBitDepth = resolveDepthForDisplay(
                    snapshot.bitDepth,
                    snapshot.samplingRateKHz,
                )
                    ?: parseQualityFromCodec(srcLabel)?.substringBefore('/')?.toIntOrNull()
                    ?: parseQualityFromCodec(snapshot.audioCodec)?.substringBefore('/')?.toIntOrNull()
                    ?: inferBitDepth(snapshot, allowRateGuess = false),
                isLossless = snapshot.isLossless,
                appOutputRateHz = appRateHz,
                platformMixerRateHz = platformRateHz,
                platformBitPerfectConfigured = mixerBypassGranted,
                platformFormatExact = platformFormatExact,
                dspBypassEnabled = dspBypassActuallyActive,
                crossfadeMixing = outgoingPlayer != null,
                speed = speed,
                appVolume = exclusiveAppVolume,
                systemVolume = sysVol,
                systemVolumeMax = sysMax,
                systemVolumeFixed = sysFixed || hardwareVolume ||
                    (exclusive && exclusiveUsbOutput.isFixedBitPerfectVolume()) ||
                    platformFixedVolume,
                dac = dac,
                routedToDac = routedRequested,
                routeVerified = (exclusive && !clockFallback && exclusiveUsbOutput.isClockMatched()) ||
                    platformBitPerfectVerified,
                driftPpm = healthTracker.driftPpm,
                glitchCount = healthTracker.glitchCount,
                isPlaying = snapshot.isPlaying,
                usbExclusiveActive = exclusive,
                exclusiveClockMatched = exclusive && !clockFallback && exclusiveUsbOutput.isClockMatched(),
                exclusiveHardwareVolume = hardwareVolume,
                exclusiveFailureReason = exclusiveUsbOutput.lastFailureReason.takeIf { !exclusive },
                clockFallbackResampled = clockFallback,
                wireBits = if (exclusive) exclusiveUsbOutput.activeWireBits() else platformBits,
            ),
        )
    }
