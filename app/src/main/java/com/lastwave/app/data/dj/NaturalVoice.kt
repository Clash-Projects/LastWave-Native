package com.lastwave.app.data.dj

import android.content.Context
import android.content.res.AssetManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** The voices the DJ can use. The two natural ones run entirely on the phone through sherpa-onnx. */
/** The English voices in Kokoro v1.0 worth offering, with the model's speaker number. */
val KOKORO_VOICES = listOf(
    3 to "Heart (US, woman)", 2 to "Bella (US, woman)", 6 to "Nicole (US, woman, calm)", 10 to "Sky (US, woman)", 7 to "Nova (US, woman)",
    9 to "Sarah (US, woman)", 11 to "Adam (US, man)", 16 to "Michael (US, man)", 13 to "Eric (US, man)", 18 to "Puck (US, man)",
    21 to "Emma (UK, woman)", 23 to "Lily (UK, woman)", 26 to "George (UK, man)", 25 to "Fable (UK, man)", 24 to "Daniel (UK, man)",
)

/** Supertonic's ten voices (speaker numbers 0 to 9). */
val SUPERTONIC_VOICES = (0..9).map { it to "Voice ${it + 1}" }

enum class VoiceKind(val id: String, val label: String, val note: String, val url: String?) {
    SYSTEM("system", "Phone's built-in voice", "Works right away", null),
    // The Android build of sherpa-onnx has no espeak text-to-phonemes step, so voices must come with a word lexicon.
    // Kokoro multi-language v1.0 does; the older Kokoro and Piper voices don't, so Piper is hidden in settings.
    KOKORO(
        "kokoro2", "Natural voice (Kokoro)", "Best quality. About 130 MB download, a few seconds to prepare each line",
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kokoro-int8-multi-lang-v1_0.tar.bz2",
    ),
    // Supertonic reads raw text (no word list), so names, acronyms and odd words come out right without respelling.
    SUPERTONIC(
        "supertonic", "Natural voice (Supertonic)", "Handles any word and name. A few hundred MB to download",
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/sherpa-onnx-supertonic-3-tts-int8-2026-05-11.tar.bz2",
    ),
    // Zero-shot voice cloning from a short recording. English only.
    POCKET(
        "pocket", "Cloned voices (Pocket)", "Speaks in a voice copied from your own recordings. English only. A few hundred MB",
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/sherpa-onnx-pocket-tts-int8-2026-01-26.tar.bz2",
    ),
    PIPER(
        "piper", "Natural voice, light (Piper)", "Good quality. About 65 MB download, quick",
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-lessac-medium.tar.bz2",
    );

    companion object { fun of(id: String?) = entries.firstOrNull { it.id == id } ?: SYSTEM }
}

/** True when the sherpa-onnx library has been added to the app (app/libs/sherpa-onnx-*.aar). */
object SherpaLib {
    private const val PKG = "com.k2fsa.sherpa.onnx."
    val available: Boolean by lazy { runCatching { Class.forName(PKG + "OfflineTts") }.isSuccess }
    fun cls(name: String): Class<*> = Class.forName(PKG + name)

    /** Builds one of sherpa's config data classes and sets its properties by name. */
    fun make(name: String, vararg props: Pair<String, Any>): Any {
        val o = cls(name).getDeclaredConstructor().newInstance()
        for ((k, v) in props) set(o, k, v)
        return o
    }

    fun set(o: Any, prop: String, value: Any) {
        val setter = "set" + prop.replaceFirstChar { it.uppercase() }
        val m = o.javaClass.methods.firstOrNull { it.name == setter && it.parameterTypes.size == 1 } ?: return
        m.invoke(o, value)
    }
}

/** Downloads and unpacks voice models into the app's private storage. */
class VoiceModels(private val context: Context, private val http: OkHttpClient) {
    fun dir(kind: VoiceKind) = File(context.filesDir, "dj-voice/${kind.id}")
    fun installed(kind: VoiceKind): Boolean = kind == VoiceKind.SYSTEM || File(dir(kind), ".ok").exists()

    suspend fun install(kind: VoiceKind, onProgress: (Float) -> Unit): Boolean = withContext(Dispatchers.IO) {
        val url = kind.url ?: return@withContext true
        val target = dir(kind)
        runCatching {
            target.deleteRecursively(); target.mkdirs()
            val req = Request.Builder().url(url).build()
            http.newBuilder().readTimeout(java.time.Duration.ofMinutes(2)).build().newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val body = resp.body ?: error("empty")
                val total = body.contentLength().coerceAtLeast(1L)
                val counting = object : java.io.FilterInputStream(body.byteStream()) {
                    var read = 0L
                    override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) { read += it; onProgress((read.toFloat() / total).coerceAtMost(0.99f)) } }
                }
                TarArchiveInputStream(BZip2CompressorInputStream(counting.buffered())).use { tar ->
                    val root = target.canonicalPath + File.separator
                    while (true) {
                        val entry = tar.nextEntry ?: break
                        val rel = entry.name.substringAfter('/', "")
                        if (rel.isBlank()) continue
                        val out = File(target, rel)
                        if (!out.canonicalPath.startsWith(root)) continue
                        if (entry.isDirectory) out.mkdirs() else {
                            out.parentFile?.mkdirs()
                            out.outputStream().use { tar.copyTo(it) }
                            if (entry.size >= 0 && out.length() != entry.size) error("${out.name} was cut short (${out.length()} of ${entry.size} bytes)")
                        }
                    }
                }
            }
            problem(kind)?.let { error(it) }
            File(target, ".ok").writeText("1")
            onProgress(1f)
            true
        }.getOrElse { target.deleteRecursively(); false }
    }

    fun remove(kind: VoiceKind) { dir(kind).deleteRecursively() }

    /** What's wrong with an unpacked voice (a file missing or empty), or null when it looks complete. */
    fun problem(kind: VoiceKind): String? {
        val d = dir(kind)
        val need = if (kind == VoiceKind.SUPERTONIC) listOf("duration_predictor.int8.onnx", "text_encoder.int8.onnx", "vector_estimator.int8.onnx", "vocoder.int8.onnx", "tts.json", "unicode_indexer.bin", "voice.bin")
        else if (kind == VoiceKind.POCKET) listOf("lm_flow.int8.onnx", "lm_main.int8.onnx", "encoder.onnx", "decoder.int8.onnx", "text_conditioner.onnx", "vocab.json", "token_scores.json")
        else if (kind == VoiceKind.KOKORO) listOf("model.int8.onnx", "voices.bin", "tokens.txt", "lexicon-us-en.txt")
        else listOf("tokens.txt", d.listFiles { f -> f.name.endsWith(".onnx") }?.firstOrNull()?.name ?: "model.onnx")
        return need.firstOrNull { File(d, it).let { f -> !f.exists() || f.length() == 0L } }?.let { "voice file missing or empty: $it" }
    }
}

/**
 * A natural-sounding voice that runs on the phone (sherpa-onnx with Kokoro or Piper). The library is reached through
 * reflection so the app builds without it; when it's missing the DJ falls back to the system voice.
 */
class SherpaDjVoice(private val context: Context, private val kind: VoiceKind, private val dir: File, private val initialSid: Int = 3) : DjVoice {
    /** Which of the model's voices speaks (Kokoro v1.0: 3 = af_heart) and how fast. */
    @Volatile var sid: Int = if (kind == VoiceKind.KOKORO || kind == VoiceKind.SUPERTONIC) initialSid else 0
    @Volatile var speed: Float = 1.0f
    /** Pocket only: the recording the voice copies, and which clone it belongs to. */
    @Volatile var reference: FloatArray? = null
    @Volatile var referenceId: String = ""
    /** 0 = quiet, 1 = normal, 2 = loud. */
    @Volatile var level: Int = 1
    override val name = kind.label
    private var engine: Any? = null
    private val gate = Mutex()
    private val cache = object : LinkedHashMap<String, FloatArray>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, FloatArray>?) = size > 6
    }
    @Volatile private var sampleRate = 24_000
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    @Volatile private var track: AudioTrack? = null
    /** Why the last attempt failed (shown in settings), or null. */
    @Volatile var lastError: String? = null

    private fun create(): Any {
        System.loadLibrary("sherpa-onnx-jni")
        val tokens = File(dir, "tokens.txt").path
        if (kind != VoiceKind.SUPERTONIC && kind != VoiceKind.POCKET && !File(tokens).exists()) error("tokens.txt missing in ${dir.path}: ${dir.list()?.joinToString()}")
        val data = File(dir, "espeak-ng-data").path
        val modelCfg = SherpaLib.make("OfflineTtsModelConfig")
        if (kind == VoiceKind.POCKET) {
            val pc = runCatching { SherpaLib.cls("OfflineTtsPocketModelConfig") }.getOrNull()
                ?: error("this version of the sherpa-onnx library has no Pocket support: use a newer sherpa-onnx AAR in app/libs")
            fun f(n: String) = File(dir, n).path
            val o = pc.getDeclaredConstructor().newInstance()
            SherpaLib.set(o, "lmFlow", f("lm_flow.int8.onnx")); SherpaLib.set(o, "lmMain", f("lm_main.int8.onnx"))
            SherpaLib.set(o, "encoder", f("encoder.onnx")); SherpaLib.set(o, "decoder", f("decoder.int8.onnx"))
            SherpaLib.set(o, "textConditioner", f("text_conditioner.onnx")); SherpaLib.set(o, "vocabJson", f("vocab.json"))
            SherpaLib.set(o, "tokenScoresJson", f("token_scores.json")); SherpaLib.set(o, "voiceEmbeddingCacheCapacity", 8)
            SherpaLib.set(modelCfg, "pocket", o)
        } else if (kind == VoiceKind.SUPERTONIC) {
            val cfgClass = runCatching { SherpaLib.cls("OfflineTtsSupertonicModelConfig") }.getOrNull()
                ?: error("this version of the sherpa-onnx library has no Supertonic support: use a newer sherpa-onnx AAR in app/libs")
            fun f(n: String) = File(dir, n).path
            val sc = cfgClass.getDeclaredConstructor().newInstance()
            SherpaLib.set(sc, "durationPredictor", f("duration_predictor.int8.onnx"))
            SherpaLib.set(sc, "textEncoder", f("text_encoder.int8.onnx"))
            SherpaLib.set(sc, "vectorEstimator", f("vector_estimator.int8.onnx"))
            SherpaLib.set(sc, "vocoder", f("vocoder.int8.onnx"))
            SherpaLib.set(sc, "ttsJson", f("tts.json"))
            SherpaLib.set(sc, "unicodeIndexer", f("unicode_indexer.bin"))
            SherpaLib.set(sc, "voiceStyle", f("voice.bin"))
            SherpaLib.set(modelCfg, "supertonic", sc)
        } else if (kind == VoiceKind.KOKORO) {
            SherpaLib.set(modelCfg, "kokoro", SherpaLib.make(
                "OfflineTtsKokoroModelConfig",
                "model" to File(dir, "model.int8.onnx").path, "voices" to File(dir, "voices.bin").path, "tokens" to tokens,
                "lexicon" to File(dir, "lexicon-us-en.txt").path, "dictDir" to File(dir, "dict").path, "dataDir" to data, "lang" to "en-us",
            ))
        } else {
            val onnx = dir.listFiles { f -> f.name.endsWith(".onnx") }?.firstOrNull() ?: error("model missing")
            SherpaLib.set(modelCfg, "vits", SherpaLib.make("OfflineTtsVitsModelConfig", "model" to onnx.path, "tokens" to tokens, "dataDir" to data))
        }
        SherpaLib.set(modelCfg, "numThreads", 3)
        SherpaLib.set(modelCfg, "debug", true) // logs to Logcat under "sherpa-onnx" so problems can be seen
        val cfg = SherpaLib.make("OfflineTtsConfig")
        SherpaLib.set(cfg, "model", modelCfg)
        val c = SherpaLib.cls("OfflineTts").getConstructor(AssetManager::class.java, SherpaLib.cls("OfflineTtsConfig"))
        return c.newInstance(null, cfg)
    }

    private fun generate(e: Any, text: String, gc: Any): FloatArray? {
        val m = e.javaClass.methods.firstOrNull { it.name == "generateWithConfig" && it.parameterTypes.size >= 2 }
            ?: error("this sherpa-onnx library can't take generation settings: use a newer AAR")
        val args = arrayOfNulls<Any>(m.parameterTypes.size).also { it[0] = text; it[1] = gc }
        val a = m.invoke(e, *args) ?: return null
        sampleRate = a.javaClass.getMethod("getSampleRate").invoke(a) as Int
        return a.javaClass.getMethod("getSamples").invoke(a) as FloatArray
    }

    private fun samplesFor(text: String): FloatArray? {
        val key = "$sid|$speed|$referenceId|$text"
        cache[key]?.let { return it }
        val e = engine ?: create().also { engine = it }
        if (kind == VoiceKind.POCKET) {
            val ref = reference ?: error("no voice sample yet: add a recording in Settings > DJ voice > Cloned voices")
            val gc = SherpaLib.make(
                "GenerationConfig", "speed" to speed, "referenceAudio" to ref, "referenceSampleRate" to CloneVoices.RATE, "numSteps" to 5,
                "extra" to mapOf("max_reference_audio_len" to "12"),
            )
            // Pocket speaks English only, so Russian names are written out in Latin letters.
            val s = generate(e, VoiceLang.translit(SpeechText.userRespell(text)), gc) ?: return null
            if (s.isNotEmpty()) cache[key] = s
            return s
        }
        if (kind == VoiceKind.SUPERTONIC) {
            // Russian names and titles are spoken in Russian, the rest in English, then joined.
            val parts = ArrayList<FloatArray>()
            for ((lang, chunk) in VoiceLang.runs(text)) {
                val spoken = if (lang == "en") SpeechText.userRespell(chunk) else chunk
                val gc = SherpaLib.make("GenerationConfig", "sid" to sid.coerceIn(0, 9), "speed" to speed, "numSteps" to 8, "extra" to mapOf("lang" to lang))
                // If the library silently ignored the language setting, Russian would come out read as English. Say so instead.
                val applied = runCatching { (gc.javaClass.getMethod("getExtra").invoke(gc) as? Map<*, *>)?.get("lang") }.getOrNull()
                if (lang != "en" && applied != lang) error("this sherpa-onnx library can't choose a language (GenerationConfig has no working 'extra'): use a newer AAR in app/libs")
                val s = generate(e, spoken, gc) ?: continue
                if (s.isEmpty()) continue
                if (parts.isNotEmpty()) parts += FloatArray((sampleRate * 0.11f).toInt())
                parts += trimSilence(s)
            }
            val all = FloatArray(parts.sumOf { it.size }).also { out -> var p = 0; for (x in parts) { x.copyInto(out, p); p += x.size } }
            if (all.isNotEmpty()) cache[key] = all
            return all
        }
        val gen = e.javaClass.getMethod("generate", String::class.java, Int::class.javaPrimitiveType, Float::class.javaPrimitiveType)
        // These voices only speak English (Russian would be skipped or garbled), so Russian is written out in Latin letters.
        val spoken = VoiceLang.translit(if (kind == VoiceKind.KOKORO) SpeechText.fix(text, File(dir, "lexicon-us-en.txt")) else text)
        var audioObj = gen.invoke(e, spoken, sid, speed) ?: return null
        var samples = audioObj.javaClass.getMethod("getSamples").invoke(audioObj) as FloatArray
        if (samples.isEmpty() && sid != 0) {
            audioObj = gen.invoke(e, spoken, 0, speed) ?: return null
            samples = audioObj.javaClass.getMethod("getSamples").invoke(audioObj) as FloatArray
        }
        sampleRate = audioObj.javaClass.getMethod("getSampleRate").invoke(audioObj) as Int
        if (samples.isNotEmpty()) cache[key] = samples
        return samples
    }

    /** Cuts the quiet lead-in and tail the voice puts around each piece, leaving a hair of air, so language swaps don't gap. */
    private fun trimSilence(x: FloatArray): FloatArray {
        val th = 0.012f
        var a = 0; while (a < x.size && kotlin.math.abs(x[a]) < th) a++
        var b = x.size; while (b > a && kotlin.math.abs(x[b - 1]) < th) b--
        if (a >= b) return x
        val pad = (sampleRate * 0.025f).toInt()
        return x.copyOfRange((a - pad).coerceAtLeast(0), (b + pad).coerceAtMost(x.size))
    }

    private fun diagnose(): String {
        val e = engine
        val speakers = runCatching { e?.javaClass?.getMethod("numSpeakers")?.invoke(e) }.getOrNull()
        val rate = runCatching { e?.javaClass?.getMethod("sampleRate")?.invoke(e) }.getOrNull()
        val d = File(dir, "espeak-ng-data")
        val sizes = listOf("phontab", "phondata", "phonindex").joinToString(" ") { "$it=${File(d, it).length()}" }
        return "[engine rate=$rate speakers=$speakers, ${problem() ?: "files ok"}, $sizes] Engine log: ${engineLog()}"
    }

    /** The engine's own messages from this app's Logcat (an app may read its own log), most recent last. */
    private fun engineLog(): String = runCatching {
        val p = ProcessBuilder("logcat", "-d", "-t", "400", "-s", "sherpa-onnx:*").redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        p.destroy()
        val lines = out.lines().filter { it.isNotBlank() && !it.startsWith("---") }
            .map { it.substringAfter("sherpa-onnx", it).trim(' ', ':') }
        // The last handful of messages are the ones about the failed line.
        lines.takeLast(8).joinToString(" | ").take(900).ifBlank { "(nothing logged)" }
    }.getOrElse { "(couldn't read: ${it.message})" }

    /** Words the engine had to skip (names it has no pronunciation for), from its own log. */
    fun oovNote(): String? = runCatching {
        val p = ProcessBuilder("logcat", "-d", "-t", "300", "-s", "sherpa-onnx:*").redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText(); p.destroy()
        out.lines().filter { it.contains("OOV") }.takeLast(3).joinToString(" | ") { it.substringAfter("sherpa-onnx").trim(' ', ':') }.ifBlank { null }
    }.getOrNull()

    private fun problem(): String? = VoiceModels(context, okhttp3.OkHttpClient()).problem(kind)

    private fun attempt(text: String): FloatArray? = try {
        samplesFor(text).also { if (it == null || it.isEmpty()) lastError = "The voice produced no audio. " + diagnose() else lastError = null }
    } catch (t: Throwable) {
        val c = (t as? java.lang.reflect.InvocationTargetException)?.cause ?: t
        lastError = c.javaClass.simpleName + ": " + (c.message ?: "")
        android.util.Log.e("DjVoice", "natural voice failed", c)
        engine = null
        null
    }

    override suspend fun prepare(text: String) {
        withContext(Dispatchers.Default) { gate.withLock { attempt(text) } }
    }

    /** Speaks [text]; false when the voice couldn't (so the caller can use another one). */
    suspend fun speakOk(text: String): Boolean {
        val samples = withContext(Dispatchers.Default) { gate.withLock { attempt(text) } }?.takeIf { it.isNotEmpty() } ?: return false
        play(samples)
        return true
    }

    override suspend fun speak(text: String) { speakOk(text) }

    /** Brings the voice up to full level: normalise to the loudest peak, then gently compress so quiet parts carry too. */
    private fun louder(samples: FloatArray): FloatArray {
        var peak = 0f
        for (x in samples) peak = maxOf(peak, kotlin.math.abs(x))
        if (peak < 1e-4f) return samples
        val g = 0.98f / peak
        val k = if (level == 2) 4.5f else 2.2f
        val norm = Math.tanh(k.toDouble()).toFloat()
        return FloatArray(samples.size) { i -> (Math.tanh((samples[i] * g * k).toDouble()).toFloat() / norm) }
    }

    private suspend fun play(raw: FloatArray) {
        val samples = louder(raw)
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attrs).build()
        // No audio-focus request: the DJ controller fades the music itself.
        val t = AudioTrack.Builder()
            .setAudioAttributes(attrs)
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(sampleRate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(samples.size * 4)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        runCatching { t.setVolume(if (level == 0) 0.55f else 1f) }
        track = t
        try {
            t.write(samples, 0, samples.size, AudioTrack.WRITE_BLOCKING)
            t.play()
            while (t.playState == AudioTrack.PLAYSTATE_PLAYING && t.playbackHeadPosition < samples.size) delay(60)
            delay(150)
        } finally {
            runCatching { t.stop() }; t.release()
            if (track === t) track = null
        }
    }

    override fun stop() { runCatching { track?.stop() } }

    override fun release() {
        stop()
        runCatching { engine?.let { it.javaClass.getMethod("release").invoke(it) } }
        engine = null
    }
}
