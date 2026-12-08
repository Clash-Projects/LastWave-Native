package com.lastwave.app.data.dj

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.lastwave.app.data.jellyfin.JellyfinRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min

/**
 * How energetic each downloaded song actually sounds, measured on the phone (no data used): loudness, how busy the
 * beat is, tempo and brightness over ~40 seconds from the middle of the file. Genre tags can't tell a quiet song from
 * a loud one; this can. Moods use it as a percentile of your own library, so "chill" means the calmer part of YOUR songs.
 */
@Singleton
class TrackEnergy @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repo: JellyfinRepository,
) {
    /** [loud], [busy], [bright] and [beat] (how steady the pulse is) are 0..1, or -1 for songs measured before they were kept. */
    data class E(val energy: Float, val bpm: Int, val loud: Float = -1f, val busy: Float = -1f, val bright: Float = -1f, val beat: Float = -1f)

    private val prefs by lazy { context.getSharedPreferences("jw_energy", Context.MODE_PRIVATE) }
    @Volatile private var sorted: FloatArray? = null

    private val _progress = MutableStateFlow(Pair(0, 0))
    /** (songs measured, downloaded songs). */
    val progress: StateFlow<Pair<Int, Int>> = _progress
    @Volatile private var running = false

    fun get(key: String?): E? {
        key ?: return null
        val p = prefs.getString(key, null)?.split(',') ?: return null
        return runCatching { if (p.size >= 6) E(p[0].toFloat(), p[1].toInt(), p[2].toFloat(), p[3].toFloat(), p[4].toFloat(), p[5].toFloat()) else E(p[0].toFloat(), p[1].toInt()) }.getOrNull()
    }

    private fun values(): FloatArray = sorted ?: prefs.all.values.mapNotNull { (it as? String)?.substringBefore(',')?.toFloatOrNull() }
        .sorted().toFloatArray().also { sorted = it }

    /** Measured with every feature (older results only have energy and tempo and get measured again). */
    private fun complete(key: String): Boolean = prefs.getString(key, null)?.let { it.startsWith("-1,") || it.count { c -> c == ',' } >= 5 } == true

    /** Enough songs measured for percentiles to mean something. */
    fun usable(): Boolean = values().size >= 15

    /** 0 = calmest song of your library, 1 = most energetic. */
    fun rank(energy: Float): Float {
        val v = values()
        if (v.isEmpty()) return 0.5f
        var lo = 0; var hi = v.size
        while (lo < hi) { val m = (lo + hi) / 2; if (v[m] < energy) lo = m + 1 else hi = m }
        return lo / v.size.toFloat()
    }

    /** Measures up to [limit] downloaded songs that have no value yet. Safe to call often; only one run at a time. */
    suspend fun analyzePending(limit: Int = 40) = withContext(Dispatchers.Default) {
        if (running) return@withContext
        running = true
        try {
            val all = runCatching { repo.downloadedTracks() }.getOrDefault(emptyList())
            var done = all.count { it.internalTrackId?.let { k -> complete(k) } == true }
            _progress.value = done to all.size
            var n = 0
            for (t in all) {
                val key = t.internalTrackId ?: continue
                if (complete(key)) continue
                if (n++ >= limit) break
                val uri = t.playbackUrl ?: continue
                val e = runCatching { analyze(Uri.parse(uri)) }.getOrNull()
                // A song that can't be read is stored as unknown (-1) so it isn't retried forever.
                prefs.edit().putString(key, if (e != null) "${e.energy},${e.bpm},${e.loud},${e.busy},${e.bright},${e.beat}" else "-1,0").apply()
                if (e != null) { done++; sorted = null }
                _progress.value = done to all.size
            }
        } finally { running = false }
    }

    private fun analyze(uri: Uri): E? {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            ex.setDataSource(context, uri, null)
            val idx = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true } ?: return null
            ex.selectTrack(idx)
            val fmt = ex.getTrackFormat(idx)
            val durUs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) fmt.getLong(MediaFormat.KEY_DURATION) else 0L
            if (durUs > 70_000_000L) ex.seekTo((durUs * 0.3).toLong().coerceAtMost(durUs - 50_000_000L), MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
            codec.configure(fmt, null, null, 0)
            codec.start()
            var rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val rms = ArrayList<Float>(5000)
            var zc = 0L; var total = 0L
            var hopLen = rate / 100
            var acc = 0.0; var inHop = 0
            var prev = 0
            val info = MediaCodec.BufferInfo()
            var inputDone = false; var outDone = false
            var samplesSeen = 0L
            val deadline = System.currentTimeMillis() + 8_000L
            while (!outDone && System.currentTimeMillis() < deadline && samplesSeen < rate.toLong() * 40) {
                if (!inputDone) {
                    val i = codec.dequeueInputBuffer(5_000)
                    if (i >= 0) {
                        val buf = codec.getInputBuffer(i)!!
                        val size = ex.readSampleData(buf, 0)
                        if (size < 0) { codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true }
                        else { codec.queueInputBuffer(i, 0, size, ex.sampleTime, 0); ex.advance() }
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 5_000)
                if (o >= 0) {
                    val out = codec.getOutputBuffer(o)!!.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    val n = info.size / 2
                    var k = 0
                    while (k + ch <= n) {
                        var s = 0
                        for (c in 0 until ch) s += out.get(k + c).toInt()
                        s /= ch
                        k += ch
                        acc += (s.toDouble() * s) / (32768.0 * 32768.0); inHop++
                        if ((s >= 0) != (prev >= 0)) zc++
                        prev = s; total++; samplesSeen++
                        if (inHop >= hopLen) { rms.add(kotlin.math.sqrt(acc / inHop).toFloat()); acc = 0.0; inHop = 0 }
                    }
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outDone = true
                } else if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val nf = codec.outputFormat
                    rate = nf.getInteger(MediaFormat.KEY_SAMPLE_RATE); ch = nf.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    hopLen = rate / 100
                }
            }
            if (rms.size < 800) return null // under 8 seconds of audio: not enough to judge
            return features(rms, zc.toFloat() / max(1L, total))
        } finally {
            runCatching { codec?.stop() }; runCatching { codec?.release() }; runCatching { ex.release() }
        }
    }

    /** [rms] is one value per 10 ms. */
    private fun features(rms: List<Float>, zcr: Float): E {
        val n = rms.size
        val mean = rms.average().toFloat()
        val db = 20f * log10(mean + 1e-6f)
        val loud = ((db + 35f) / 25f).coerceIn(0f, 1f)
        val onset = FloatArray(n)
        var sum = 0f
        for (i in 1 until n) { onset[i] = max(0f, rms[i] - rms[i - 1]); sum += onset[i] }
        val density = (sum / n) / (mean + 1e-6f)
        val busy = (density / 0.35f).coerceIn(0f, 1f)
        // Tempo from how the onsets repeat (60 to 200 BPM = every 30 to 100 hops).
        var ac0 = 0.0
        for (i in 0 until n) ac0 += onset[i] * onset[i]
        var bestLag = 0; var best = 0.0
        for (lag in 30..100) {
            var s = 0.0
            for (i in lag until n) s += onset[i] * onset[i - lag]
            if (s > best) { best = s; bestLag = lag }
        }
        val strength = if (ac0 > 0) (best / ac0).toFloat() else 0f
        val bpm = if (bestLag > 0) (6000f / bestLag).toInt() else 0
        val tempo = if (strength > 0.12f) ((bpm - 70f) / 90f).coerceIn(0f, 1f) else 0.4f
        val bright = ((zcr - 0.03f) / 0.12f).coerceIn(0f, 1f)
        val energy = 0.35f * loud + 0.25f * busy + 0.25f * tempo + 0.15f * bright
        return E(energy, bpm, loud, busy, bright, strength.coerceIn(0f, 1f))
    }
}
