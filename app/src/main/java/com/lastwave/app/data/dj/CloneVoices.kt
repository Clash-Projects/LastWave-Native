package com.lastwave.app.data.dj

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Your cloned voices. A clone is a name plus a few short clean recordings of one person talking (recorded here or taken
 * from a file); the Pocket voice copies that voice. It isn't trained in the machine-learning sense: it listens to the
 * recordings every time, so what improves a clone is better recordings (clean, 10 to 12 seconds, one speaker, no music or
 * echo), and several clips let it pick the best ones.
 */
class CloneVoices(context: Context) {
    data class Clone(val id: String, val name: String, val samples: List<File>) {
        val seconds: Float get() = samples.sumOf { (it.length().coerceAtLeast(44) - 44) / 2.0 / RATE }.toFloat()
    }

    private val root = File(context.filesDir, "dj-voice/clones")
    private val ctx = context.applicationContext

    fun list(): List<Clone> = root.listFiles { f -> f.isDirectory }.orEmpty().mapNotNull { d ->
        val name = runCatching { JSONObject(File(d, "meta.json").readText()).getString("name") }.getOrNull() ?: return@mapNotNull null
        Clone(d.name, name, d.listFiles { f -> f.name.endsWith(".wav") }.orEmpty().sortedBy { it.name })
    }.sortedBy { it.name.lowercase() }

    fun get(id: String?): Clone? = id?.let { i -> list().firstOrNull { it.id == i } }

    fun create(name: String): Clone {
        val id = UUID.randomUUID().toString().take(8)
        val d = File(root, id).also { it.mkdirs() }
        File(d, "meta.json").writeText(JSONObject().put("name", name.ifBlank { "My voice" }).toString())
        return Clone(id, name.ifBlank { "My voice" }, emptyList())
    }

    fun rename(id: String, name: String) { File(File(root, id), "meta.json").writeText(JSONObject().put("name", name.ifBlank { "My voice" }).toString()) }
    fun delete(id: String) { File(root, id).deleteRecursively() }
    fun removeSample(file: File) { file.delete() }

    /** Saves a clip (mono float samples at [rate]): trims leading and trailing quiet, caps at 12 seconds, stores 24 kHz 16-bit. */
    fun addSample(id: String, mono: FloatArray, rate: Int): Boolean {
        val r = resample(mono, rate, RATE)
        var a = 0; var b = r.size
        val th = 0.02f
        while (a < b && abs(r[a]) < th) a++
        while (b > a && abs(r[b - 1]) < th) b--
        val clip = r.copyOfRange(max(0, a - RATE / 20), minOf(r.size, b + RATE / 20)).let { if (it.size > RATE * 12) it.copyOf(RATE * 12) else it }
        if (clip.size < RATE * 3) return false // under 3 seconds is too little to copy a voice from
        val d = File(root, id).also { it.mkdirs() }
        writeWav(File(d, "s${System.currentTimeMillis()}.wav"), clip)
        return true
    }

    /** What the voice copies: the best clips first (healthy level, no clipping), joined, up to 12 seconds. */
    fun reference(id: String?): FloatArray? {
        val c = get(id) ?: return null
        val clips = c.samples.mapNotNull { f -> readWav(f)?.let { f to it } }
        if (clips.isEmpty()) return null
        fun score(x: FloatArray): Double {
            var peak = 0f; var sum = 0.0
            for (v in x) { peak = max(peak, abs(v)); sum += v * v }
            val rms = sqrt(sum / x.size)
            val clipped = x.count { abs(it) > 0.99f }.toDouble() / x.size
            return -abs(rms - 0.12) - clipped * 20 + if (peak > 0.2f) 0.0 else -0.5
        }
        val out = ArrayList<Float>()
        for ((_, x) in clips.sortedByDescending { score(it.second) }) {
            if (out.size >= RATE * 12) break
            if (out.isNotEmpty()) repeat(RATE / 5) { out += 0f }
            val peak = x.maxOf { abs(it) }.coerceAtLeast(1e-3f)
            for (v in x) { out += v * (0.9f / peak); if (out.size >= RATE * 12) break }
        }
        return out.toFloatArray()
    }

    /** Decodes up to 40 seconds of an audio or video file to mono. */
    fun decode(uri: Uri): Pair<FloatArray, Int>? {
        val ex = MediaExtractor(); var codec: MediaCodec? = null
        try {
            ex.setDataSource(ctx, uri, null)
            val idx = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true } ?: return null
            ex.selectTrack(idx)
            val fmt = ex.getTrackFormat(idx)
            codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
            codec.configure(fmt, null, null, 0); codec.start()
            var rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE); var ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val out = ArrayList<Float>(rate * 20)
            val info = MediaCodec.BufferInfo(); var inDone = false; var outDone = false
            val deadline = System.currentTimeMillis() + 15_000L
            while (!outDone && System.currentTimeMillis() < deadline && out.size < rate * 40) {
                if (!inDone) {
                    val i = codec.dequeueInputBuffer(5_000)
                    if (i >= 0) {
                        val size = ex.readSampleData(codec.getInputBuffer(i)!!, 0)
                        if (size < 0) { codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true }
                        else { codec.queueInputBuffer(i, 0, size, ex.sampleTime, 0); ex.advance() }
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 5_000)
                if (o >= 0) {
                    val sb = codec.getOutputBuffer(o)!!.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    val n = info.size / 2; var k = 0
                    while (k + ch <= n) { var s = 0; for (c in 0 until ch) s += sb.get(k + c).toInt(); out += s / ch / 32768f; k += ch }
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outDone = true
                } else if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    rate = codec.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE); ch = codec.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                }
            }
            return if (out.size < rate) null else out.toFloatArray() to rate
        } finally { runCatching { codec?.stop() }; runCatching { codec?.release() }; runCatching { ex.release() } }
    }

    private fun resample(x: FloatArray, from: Int, to: Int): FloatArray {
        if (from == to || x.isEmpty()) return x
        val n = (x.size.toLong() * to / from).toInt()
        return FloatArray(n) { i ->
            val p = i.toDouble() * from / to; val a = p.toInt().coerceAtMost(x.size - 1); val b = (a + 1).coerceAtMost(x.size - 1)
            val f = (p - a).toFloat(); x[a] * (1 - f) + x[b] * f
        }
    }

    private fun writeWav(f: File, x: FloatArray) {
        val data = ByteBuffer.allocate(x.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (v in x) data.putShort((v.coerceIn(-1f, 1f) * 32767).toInt().toShort())
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()).putInt(36 + x.size * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
            .putInt(RATE).putInt(RATE * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(x.size * 2)
        f.outputStream().use { it.write(h.array()); it.write(data.array()) }
    }

    private fun readWav(f: File): FloatArray? = runCatching {
        val b = f.readBytes(); if (b.size <= 44) return null
        val s = ByteBuffer.wrap(b, 44, b.size - 44).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        FloatArray(s.remaining()) { s.get(it) / 32768f }
    }.getOrNull()

    companion object { const val RATE = 24_000 }
}
