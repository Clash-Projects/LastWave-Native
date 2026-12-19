package com.lastwave.app.data.recognition

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.RequiresApi
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** Records a short clip from the microphone or internal playback as mono 16-bit PCM. */
object MicCapture {

    /** 44.1 kHz is the one rate every Android device must support for capture. */
    const val CAPTURE_RATE = 44_100

    class Clip(val samples: ShortArray, val sampleRate: Int)

    class CaptureException(message: String, cause: Throwable? = null) : Exception(message, cause)

    fun shouldUseInternalPlaybackCapture(context: Context): Boolean =
        AudioSourceDetector.shouldUseInternalPlaybackCapture(context)

    fun shouldUseInternalPlaybackCapture(audioManager: AudioManager): Boolean =
        AudioSourceDetector.shouldUseInternalPlaybackCapture(audioManager)

    fun shouldUseInternalPlaybackCapture(devices: Array<AudioDeviceInfo>): Boolean =
        AudioSourceDetector.shouldUseInternalPlaybackCapture(devices)

    /** Caller must already hold RECORD_AUDIO and obtain playback capture consent on API 29+. */
    @SuppressLint("MissingPermission")
    suspend fun record(
        durationMs: Long,
        mediaProjection: MediaProjection? = null,
        context: Context? = null,
        autoRoute: Boolean = true,
    ): Clip = withContext(Dispatchers.IO) {
        val minBuffer = AudioRecord.getMinBufferSize(
            CAPTURE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuffer <= 0) throw CaptureException("Microphone is not available")

        val audioManager = context?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val routeChanged = AtomicBoolean(true)
        val projectionAvailable = AtomicBoolean(mediaProjection != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        val handler = Handler(Looper.getMainLooper())
        val deviceCallback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<AudioDeviceInfo>) {
                routeChanged.set(true)
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<AudioDeviceInfo>) {
                routeChanged.set(true)
            }
        }
        val projectionCallback = object : MediaProjection.Callback() {
            override fun onStop() {
                projectionAvailable.set(false)
                routeChanged.set(true)
            }
        }
        var recorder: AudioRecord? = null
        var capturingPlayback = false
        val target = (CAPTURE_RATE * durationMs / 1000).toInt()
        val pcm = ShortArray(target)
        val chunk = ShortArray(minBuffer / 2)
        var filled = 0
        val deadline = SystemClock.elapsedRealtime() + durationMs + 3_000L
        try {
            mediaProjection?.registerCallback(projectionCallback, handler)
            audioManager?.registerAudioDeviceCallback(deviceCallback, handler)
            while (filled < target) {
                currentCoroutineContext().ensureActive()
                if (routeChanged.getAndSet(false)) {
                    val usePlayback = projectionAvailable.get() &&
                        (!autoRoute || audioManager == null || AudioSourceDetector.shouldUseInternalPlaybackCapture(audioManager))
                    if (recorder == null || usePlayback != capturingPlayback) {
                        recorder?.let { releaseRecorder(it) }
                        recorder = null
                        capturingPlayback = usePlayback
                        recorder = try {
                            val next = if (usePlayback && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                createPlaybackCaptureRecord(requireNotNull(mediaProjection), minBuffer)
                            } else {
                                createMicRecord(minBuffer, audioManager)
                            }
                            startRecorder(next)
                        } catch (e: Exception) {
                            if (!usePlayback) throw e
                            projectionAvailable.set(false)
                            capturingPlayback = false
                            startRecorder(createMicRecord(minBuffer, audioManager))
                        }
                    }
                }
                val read = requireNotNull(recorder).read(
                    chunk, 0, minOf(chunk.size, target - filled), AudioRecord.READ_NON_BLOCKING,
                )
                if (read < 0) {
                    if (!capturingPlayback) throw CaptureException("Microphone read failed ($read)")
                    projectionAvailable.set(false)
                    routeChanged.set(true)
                } else if (read > 0) {
                    System.arraycopy(chunk, 0, pcm, filled, read)
                    filled += read
                } else {
                    delay(10)
                }
                if (SystemClock.elapsedRealtime() >= deadline && filled < target) {
                    throw CaptureException("Audio capture timed out")
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: CaptureException) {
            throw e
        } catch (e: Exception) {
            throw CaptureException("Could not record audio", e)
        } finally {
            runCatching { audioManager?.unregisterAudioDeviceCallback(deviceCallback) }
            recorder?.let { releaseRecorder(it) }
            if (mediaProjection != null) {
                runCatching { mediaProjection.unregisterCallback(projectionCallback) }
                runCatching { mediaProjection.stop() }
            }
            context?.let { AudioPlaybackCaptureService.stop(it) }
        }
        Clip(pcm, CAPTURE_RATE)
    }

    @SuppressLint("MissingPermission")
    private fun startRecorder(recorder: AudioRecord): AudioRecord {
        try {
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                throw CaptureException("Audio recorder is busy or unavailable")
            }
            recorder.startRecording()
            if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                throw CaptureException("Could not start audio capture")
            }
            return recorder
        } catch (e: Exception) {
            releaseRecorder(recorder)
            throw e
        }
    }

    private fun releaseRecorder(recorder: AudioRecord) {
        runCatching { recorder.stop() }
        runCatching { recorder.release() }
    }

    @SuppressLint("MissingPermission")
    private fun createMicRecord(minBuffer: Int, audioManager: AudioManager?): AudioRecord {
        return AudioRecord(
            MediaRecorder.AudioSource.MIC,
            CAPTURE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minBuffer * 2,
        ).also { recorder ->
            // An output device cannot be a recorder input; keep room capture on the phone mic.
            runCatching {
                val builtInMic = audioManager?.getDevices(AudioManager.GET_DEVICES_INPUTS)
                    ?.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
                recorder.setPreferredDevice(builtInMic)
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    @SuppressLint("MissingPermission")
    private fun createPlaybackCaptureRecord(
        mediaProjection: MediaProjection,
        minBuffer: Int,
    ): AudioRecord {
        val config = AudioPlaybackCaptureConfiguration.Builder(mediaProjection)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .build()

        val audioFormat = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(CAPTURE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .build()

        return AudioRecord.Builder()
            .setAudioPlaybackCaptureConfig(config)
            .setAudioFormat(audioFormat)
            .setBufferSizeInBytes(minBuffer * 2)
            .build()
    }

    /** True when the clip never rises above background noise. */
    fun isSilent(samples: ShortArray, threshold: Int = 300): Boolean =
        samples.none { abs(it.toInt()) >= threshold }
}
