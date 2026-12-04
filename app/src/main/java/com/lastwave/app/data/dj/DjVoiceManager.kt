package com.lastwave.app.data.dj

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton

/** Chooses which voice the DJ uses and handles downloading the natural voice models. */
@Singleton
class DjVoiceManager @Inject constructor(@ApplicationContext private val context: Context, http: OkHttpClient) {
    val models = VoiceModels(context, http)
    val clones = CloneVoices(context)
    private val _clone = MutableStateFlow(prefs0().getString("clone_id", null))
    /** Which cloned voice the Pocket voice copies. */
    val cloneId: StateFlow<String?> = _clone.asStateFlow()
    fun setClone(id: String?) { prefs0().edit().putString("clone_id", id).apply(); _clone.value = id }
    private fun prefs0() = context.getSharedPreferences("jw_dj", Context.MODE_PRIVATE)
    private val prefs = context.getSharedPreferences("jw_dj", Context.MODE_PRIVATE)
    private val _sid = MutableStateFlow(prefs.getInt("kokoro_sid", 3))
    /** Which Kokoro voice speaks. */
    val sid: StateFlow<Int> = _sid.asStateFlow()
    private val _speed = MutableStateFlow(prefs.getFloat("voice_speed", 1.05f))
    val speed: StateFlow<Float> = _speed.asStateFlow()
    private val _superSid = MutableStateFlow(prefs.getInt("super_sid", 6))
    /** Which Supertonic voice speaks (0 to 9). */
    val superSid: StateFlow<Int> = _superSid.asStateFlow()
    fun setSuperSid(v: Int) { prefs.edit().putInt("super_sid", v).apply(); _superSid.value = v }
    fun setSid(v: Int) { prefs.edit().putInt("kokoro_sid", v).apply(); _sid.value = v }
    fun setSpeed(v: Float) { prefs.edit().putFloat("voice_speed", v).apply(); _speed.value = v }

    private val _level = MutableStateFlow(prefs.getInt("voice_level", 1))
    /** How loud the DJ is: 0 quiet, 1 normal, 2 loud. */
    val level: StateFlow<Int> = _level.asStateFlow()
    fun setLevel(v: Int) { prefs.edit().putInt("voice_level", v).apply(); _level.value = v }
    private val _talk = MutableStateFlow(prefs.getString("talk_mode", "start") ?: "start")
    /** When the DJ talks: "start" over the first seconds of a song, "overlap" over the end of one and the start of the next, "between" with the music paused. */
    val talk: StateFlow<String> = _talk.asStateFlow()
    fun setTalk(v: String) { prefs.edit().putString("talk_mode", v).apply(); _talk.value = v }

    private val _pron = MutableStateFlow(prefs.getString("pronunciations", "") ?: "")
    /** The user's own "name = how to say it" lines. */
    val pronunciations: StateFlow<String> = _pron.asStateFlow()
    fun setPronunciations(text: String) { prefs.edit().putString("pronunciations", text).apply(); _pron.value = text; SpeechText.overrides = SpeechText.parse(text) }
    init { SpeechText.overrides = SpeechText.parse(_pron.value) }

    private val _selected = MutableStateFlow(VoiceKind.of(prefs.getString("voice_kind", null)))
    val selected: StateFlow<VoiceKind> = _selected.asStateFlow()
    private val _progress = MutableStateFlow<Pair<VoiceKind, Float>?>(null)
    /** The model being downloaded and how far along it is, or null. */
    val progress: StateFlow<Pair<VoiceKind, Float>?> = _progress.asStateFlow()
    private val _info = MutableStateFlow<String?>(null)
    /** A positive status, e.g. after a successful voice test. */
    val info: StateFlow<String?> = _info.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val system by lazy { AndroidDjVoice(context) }
    private var sherpa: SherpaDjVoice? = null
    private var sherpaKind: VoiceKind? = null

    init {
        // Voices from earlier builds (Piper, old Kokoro) can't run on this library: free their space.
        runCatching { listOf("kokoro", "piper").forEach { java.io.File(context.filesDir, "dj-voice/$it").deleteRecursively() } }
    }

    val libraryMissing: Boolean get() = !SherpaLib.available

    /** The voice to speak with right now: the chosen natural voice when it's installed and usable, else the phone's. */
    fun current(): DjVoice {
        val kind = _selected.value
        system.level = _level.value
        if (kind == VoiceKind.SYSTEM || !SherpaLib.available || !models.installed(kind)) return system
        if (sherpa == null || sherpaKind != kind) {
            sherpa?.release()
            sherpa = SherpaDjVoice(context, kind, models.dir(kind)); sherpaKind = kind; resilient = null
        }
        if (kind == VoiceKind.POCKET) sherpa?.let { v ->
            val id = _clone.value ?: clones.list().firstOrNull()?.id
            val c = clones.get(id)
            val tag = (id ?: "") + ":" + (c?.samples?.joinToString { it.name } ?: "")
            if (v.referenceId != tag) { v.reference = clones.reference(id); v.referenceId = tag }
        }
        sherpa?.let { it.sid = if (kind == VoiceKind.SUPERTONIC) _superSid.value else _sid.value; it.speed = _speed.value; it.level = _level.value }
        return resilient!!
    }

    private var resilient: DjVoice? = null
        get() { if (field == null || resilientFor !== sherpa) { field = Resilient(sherpa!!); resilientFor = sherpa }; return field }
    private var resilientFor: SherpaDjVoice? = null

    /** Tries the natural voice and quietly uses the phone's voice when it fails, noting why. */
    private inner class Resilient(val s: SherpaDjVoice) : DjVoice {
        override val name get() = s.name
        override suspend fun speak(text: String) {
            if (s.speakOk(text)) { _error.value = null } else {
                _error.value = "${s.name} failed: ${s.lastError ?: "unknown"}. Using the phone's voice instead."
                system.speak(text)
            }
        }
        override suspend fun prepare(text: String) = s.prepare(text)
        override fun stop() { s.stop(); system.stop() }
        override fun release() = s.release()
    }

    /** Plays a short sample so a broken voice shows up with its error right in settings. */
    suspend fun test() {
        _error.value = null; _info.value = null
        val kind = _selected.value
        if (kind != VoiceKind.SYSTEM && !SherpaLib.available) { _error.value = "The sherpa-onnx library isn't in this build, so the natural voices can't run."; return }
        if (kind != VoiceKind.SYSTEM && !models.installed(kind)) { _error.value = "That voice isn't downloaded yet."; return }
        if (kind != VoiceKind.SYSTEM) models.problem(kind)?.let { p ->
            models.remove(kind); select(VoiceKind.SYSTEM)
            _error.value = "The ${kind.label} files were incomplete ($p). I removed them: tap the voice to download it again."
            return
        }
        _info.value = "Preparing the voice… the first line can take several seconds."
        current().speak("Hey, it's your DJ. Up next, some Radiohead, picked for you.")
        _info.value = if (_error.value == null) "That was ${kind.label}." + (sherpa?.oovNote()?.let { " Words it couldn't pronounce: $it" } ?: "") else null
    }

    fun select(kind: VoiceKind) {
        prefs.edit().putString("voice_kind", kind.id).apply()
        _selected.value = kind
    }

    suspend fun download(kind: VoiceKind) {
        if (_progress.value != null) return
        _error.value = null
        _progress.value = kind to 0f
        val ok = models.install(kind) { p -> _progress.value = kind to p }
        _progress.value = null
        if (ok) select(kind) else _error.value = "Download failed. Check your connection and try again."
    }

    fun remove(kind: VoiceKind) {
        if (sherpaKind == kind) { sherpa?.release(); sherpa = null; sherpaKind = null }
        models.remove(kind)
        if (_selected.value == kind) select(VoiceKind.SYSTEM)
    }
}
