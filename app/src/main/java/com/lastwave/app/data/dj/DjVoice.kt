package com.lastwave.app.data.dj

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume

/** Something that can speak a line out loud. Swappable, so a natural on-device voice can replace the system one. */
interface DjVoice {
    val name: String
    /** Speaks [text] and returns when it has finished (or was cut off). The music is ducked meanwhile. */
    suspend fun speak(text: String)
    /** Gets [text] ready ahead of time (for voices that take a moment to generate it). */
    suspend fun prepare(text: String) {}
    fun stop()
    fun release()
}

/** The phone's built-in text-to-speech. Works offline when an offline voice is installed. */
class AndroidDjVoice(private val context: Context) : DjVoice {
    override val name = "System voice"
    private var tts: TextToSpeech? = null
    /** 0 = quiet, 1 = normal, 2 = loud (the phone's voice can't go past full, so loud = normal). */
    @Volatile var level: Int = 1
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA) // the media volume, which is what the music uses
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private suspend fun engine(): TextToSpeech? {
        tts?.let { return it }
        return suspendCancellableCoroutine { cont ->
            var created: TextToSpeech? = null
            created = TextToSpeech(context) { status ->
                val t = created
                if (status == TextToSpeech.SUCCESS && t != null) {
                    t.language = Locale.getDefault()
                    t.setAudioAttributes(attrs)
                    tts = t
                    cont.resume(t)
                } else cont.resume(null)
            }
        }
    }

    override suspend fun speak(text: String) {
        val t = engine() ?: return
        // Each run in its own language (Russian names in a Russian voice if the phone has one), one after another.
        for ((lang, chunk) in VoiceLang.runs(text)) {
            val loc = if (lang == "ru") Locale("ru", "RU") else Locale.getDefault()
            runCatching { t.language = loc }
            val id = UUID.randomUUID().toString()
            suspendCancellableCoroutine<Unit> { cont ->
                t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) { if (utteranceId == id && cont.isActive) cont.resume(Unit) }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) { if (utteranceId == id && cont.isActive) cont.resume(Unit) }
                })
                cont.invokeOnCancellation { t.stop() }
                val bundle = android.os.Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, if (level == 0) 0.55f else 1f) }
                if (t.speak(chunk, TextToSpeech.QUEUE_FLUSH, bundle, id) != TextToSpeech.SUCCESS && cont.isActive) cont.resume(Unit)
            }
        }
    }

    override fun stop() { runCatching { tts?.stop() } }

    override fun release() { runCatching { tts?.shutdown() }; tts = null }
}
