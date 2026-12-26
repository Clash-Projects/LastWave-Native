package com.lastwave.app.playback

import android.os.Build
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Experimental Qualcomm `direct_pcm_out` output via Android's private C++
 * `android::AudioTrack` with `AUDIO_OUTPUT_FLAG_DIRECT` (0x1), implemented in
 * `QualcommDirectBridge.cpp`.
 *
 * Requires Android 14+ (API 34+) and arm64-v8a; fails closed cleanly otherwise.
 */
class QualcommDirectStream(private val packageName: String) {

    // Freed by [release] from another thread, so every native call holds the lock, as in InternalDirectStream.
    private var handle: Long = 0L
    @Volatile private var dead = false

    var halSampleRateHz: Int = 0
        private set
    var halFormat: Int = 0
        private set
    var bufferFrames: Int = 0
        private set
    var channelCount: Int = 0
        private set

    private var scratch: ByteBuffer? = null

    @Synchronized
    fun open(sampleRateHz: Int, channels: Int): Boolean {
        release()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || !InternalDirectStream.nativeLoaded) return false
        val h = runCatching { nativeOpen(sampleRateHz, channels, packageName) }.getOrDefault(-1L)
        // Native arm64 heap pointers may be negative as Long (TBI): only -3..0 are errors.
        if (h in -3L..0L) {
            Log.w(TAG, "Qualcomm DIRECT open(${sampleRateHz}Hz, ch=$channels) refused: code=$h")
            return false
        }
        val info = runCatching { nativeInfo(h) }.getOrNull()
        handle = h
        dead = false
        channelCount = channels
        halSampleRateHz = info?.getOrNull(0)?.takeIf { it > 0 } ?: sampleRateHz
        halFormat = info?.getOrNull(1) ?: 0x6
        bufferFrames = info?.getOrNull(2)?.coerceAtLeast(0) ?: 0
        return true
    }

    fun isAlive(): Boolean = handle != 0L && !dead

    fun markDead() {
        dead = true
    }

    /**
     * Writes interleaved PCM in [srcEncoding] (`InternalDirectStream.ENC_*`),
     * converted to 24-bit packed in native code. Returns true when all of [src] was taken.
     */
    @Synchronized
    fun write(src: ByteBuffer, srcEncoding: Int, srcChannels: Int): Boolean {
        val h = handle
        if (h == 0L || dead) return false
        if (!src.hasRemaining()) return true
        val direct = if (src.isDirect) src else directCopyOf(src)
        val taken = runCatching {
            nativeWrite(h, direct, direct.position(), direct.remaining(), srcEncoding, srcChannels)
        }.getOrDefault(-1)
        if (taken < 0) {
            Log.w(TAG, "Qualcomm DIRECT write error $taken")
            dead = true
            return false
        }
        if (taken > 0) {
            src.position(src.position() + taken)
        }
        return !src.hasRemaining()
    }

    @Synchronized
    fun play() {
        val h = handle
        if (h != 0L && !dead) runCatching { nativeStart(h) }
    }

    @Synchronized
    fun pause() {
        val h = handle
        if (h != 0L) runCatching { nativePause(h) }
    }

    @Synchronized
    fun flush() {
        val h = handle
        if (h != 0L) runCatching { nativeFlush(h) }
    }

    @Synchronized
    fun playedFrames(): Long {
        val h = handle
        return if (h == 0L) 0L else runCatching { nativePlayed(h) }.getOrDefault(0L)
    }

    @Synchronized
    fun hasPendingData(): Boolean {
        val h = handle
        return h != 0L && !dead && runCatching { nativeHasPending(h) }.getOrDefault(false)
    }

    @Synchronized
    fun underruns(): Long {
        val h = handle
        return if (h == 0L) 0L else runCatching { nativeUnderruns(h) }.getOrDefault(0L)
    }

    @Synchronized
    fun release() {
        val h = handle
        handle = 0L
        dead = true
        if (h != 0L) runCatching { nativeRelease(h) }
    }

    private fun directCopyOf(buffer: ByteBuffer): ByteBuffer {
        val size = buffer.remaining()
        val existing = scratch
        val target = if (existing != null && existing.capacity() >= size) existing
        else ByteBuffer.allocateDirect(maxOf(size, 64 * 1024)).order(ByteOrder.nativeOrder()).also { scratch = it }
        target.clear()
        target.put(buffer.duplicate())
        target.flip()
        return target
    }

    companion object {
        private const val TAG = "QualcommDirect"

        @JvmStatic private external fun nativeOpen(sampleRate: Int, channels: Int, packageName: String): Long
        @JvmStatic private external fun nativeInfo(handle: Long): IntArray
        @JvmStatic private external fun nativeWrite(
            handle: Long,
            buffer: ByteBuffer,
            offset: Int,
            size: Int,
            srcEnc: Int,
            srcChannels: Int,
        ): Int
        @JvmStatic private external fun nativeStart(handle: Long)
        @JvmStatic private external fun nativePause(handle: Long)
        @JvmStatic private external fun nativeFlush(handle: Long)
        @JvmStatic private external fun nativePlayed(handle: Long): Long
        @JvmStatic private external fun nativeHasPending(handle: Long): Boolean
        @JvmStatic private external fun nativeUnderruns(handle: Long): Long
        @JvmStatic private external fun nativeRelease(handle: Long)
    }
}
