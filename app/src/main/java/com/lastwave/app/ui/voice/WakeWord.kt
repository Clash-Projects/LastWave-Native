package com.lastwave.app.ui.voice

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.Toast
import java.io.File
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener as VoskListener
import org.vosk.android.SpeechService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.lastwave.app.R
import com.lastwave.app.data.dj.DjController
import com.lastwave.app.playback.MusicPlayer
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Hands-free voice control: listens (on the phone, no connection needed) for "hey jelly" or "yo jelly". "Hey jelly, next" runs
 * the command straight away; "hey jelly" alone lowers the music, chimes, and waits for one command. Everything goes through
 * [VoiceControl], the same as the mic button. Runs as a microphone foreground service, so Android shows its mic indicator while it is on.
 */
@AndroidEntryPoint
class WakeWordService : Service() {
    @Inject lateinit var control: VoiceControl
    @Inject lateinit var player: MusicPlayer

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())
    private var rec: SpeechRecognizer? = null
    private var awaiting = false
    private var ducked = false
    private var busy = false
    private var failures = 0
    /** Vosk wake listener: a small offline recogniser that only knows "hey jelly" and "yo jelly". Null while the command is being heard. */
    private var wake: SpeechService? = null
    private var wakeRec: Recognizer? = null

    /**
     * Stops the Vosk listener safely. It must be stopped (its audio thread ended) BEFORE it is shut down: releasing the
     * microphone under a running thread makes Vosk throw "error reading audio buffer" on that thread, which crashes the app.
     */
    private fun killWake() {
        val s = wake; val r = wakeRec
        wake = null; wakeRec = null
        if (s != null) {
            runCatching { s.setPause(true) }
            runCatching { s.stop() }
            runCatching { s.shutdown() }
        }
        runCatching { r?.close() }
    }
    /** True when Vosk (not the speech-recogniser loop) is doing the waiting. */
    private var voskActive = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { setEnabled(this, false); stopSelf(); return START_NOT_STICKY }
        return START_NOT_STICKY
    }

    override fun onCreate() {
        super.onCreate()
        if (!startAsForeground()) { stopSelf(); return }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            toast("Hey Jelly needs the phone's offline speech recogniser (Android 12 or newer).")
            setEnabled(this, false); stopSelf(); return
        }
        create()
        if (!startVosk()) restart(0)
    }

    private fun startVosk(): Boolean {
        val dir = WakeModel.dir(this) ?: return false
        voskActive = true
        scope.launch {
            val m = withContext(Dispatchers.Default) { runCatching { model ?: Model(dir.absolutePath).also { model = it } }.getOrNull() }
            if (m == null) { voskActive = false; toast("The Hey Jelly model couldn't load. Using the basic listener."); restart(0) } else listenWake()
        }
        return true
    }

    private fun listenWake() {
        val m = model ?: return
        try {
            killWake()
            val r = Recognizer(m, 16000f, "[\"hey jelly\", \"yo jelly\", \"[unk]\"]")
            val s = SpeechService(r, 16000f)
            wake = s; wakeRec = r
            s.startListening(object : VoskListener {
                override fun onPartialResult(hypothesis: String?) = saw(hypothesis, "partial")
                override fun onResult(hypothesis: String?) = saw(hypothesis, "text")
                override fun onFinalResult(hypothesis: String?) = saw(hypothesis, "text")
                override fun onError(exception: Exception?) { handler.post { voskActive = false; restart(500) } }
                override fun onTimeout() {}
            })
        } catch (e: Exception) { voskActive = false; toast("Hey Jelly listener couldn't start (${e.message}). Using the basic listener."); restart(0) }
    }

    private fun saw(json: String?, field: String) {
        val t = runCatching { JSONObject(json.orEmpty()).optString(field) }.getOrDefault("")
        if (t.contains("jelly")) handler.post { onWake() }
    }

    /** The wake phrase was heard: free the mic, chime, lower the music and listen once for the command. */
    private fun onWake() {
        if (busy || awaiting) return
        killWake()
        awaiting = true; chime(); duck(); restart(300)
    }

    /** Goes back to waiting for the wake phrase: Vosk if it is set up, else the recogniser loop. */
    private fun next(delayMs: Long) {
        if (!voskActive) { restart(delayMs); return }
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ if (!busy) { runCatching { rec?.cancel() }; listenWake() } }, delayMs)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        scope.cancel()
        runCatching { rec?.destroy() }; rec = null
        killWake()
        if (ducked) runCatching { player.setSpeechVolume(player.state.value.appVolume) }
        super.onDestroy()
    }

    private fun startAsForeground(): Boolean {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Hey Jelly listening", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(
            this, 7, Intent(this, WakeWordService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_logo)
            .setContentTitle("Listening for \"Hey Jelly\"")
            .setContentText("Say \"hey jelly\" or \"yo jelly\", then what you want.")
            .setOngoing(true)
            .addAction(0, "Turn off", stop)
            .build()
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) startForeground(NOTE_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            else startForeground(NOTE_ID, n)
            true
        } catch (_: Exception) { false }
    }

    private fun toast(s: String) = Toast.makeText(applicationContext, s, Toast.LENGTH_LONG).show()

    private val intent: Intent by lazy {
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, OfflineSpeech.tag(this@WakeWordService))
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
    }

    private fun create() {
        runCatching { rec?.destroy() }
        val r = SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
        rec = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onPartialResults(b: Bundle?) {
                // Hearing the wake phrase: lower the music right away so the command that follows is heard clearly.
                val t = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (!awaiting && !ducked && wake(t) != null) duck()
            }
            override fun onResults(b: Bundle?) {
                failures = 0
                onHeard(b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty())
            }
            override fun onError(error: Int) = onFail(error)
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
    }

    private fun restart(delayMs: Long) {
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({
            if (busy) return@postDelayed
            val r = rec ?: return@postDelayed
            try { r.cancel(); r.startListening(intent) } catch (_: Exception) { create(); restart(1500) }
        }, delayMs)
    }

    private fun onHeard(text: String) {
        if (busy) return
        if (awaiting) {
            awaiting = false
            if (text.isBlank()) { finishCycle(); return }
            run(text); return
        }
        if (voskActive) { next(150); return } // Vosk mode: the recogniser only ever listens for a command
        val rest = wake(text)
        if (rest == null) { if (ducked) unduck(); next(150); return }
        if (rest.isNotBlank()) run(rest)
        else { awaiting = true; chime(); duck(); restart(80) }
    }

    private fun onFail(error: Int) {
        when (error) {
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE, SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                toast("Hey Jelly can't listen: the offline speech pack or the microphone permission is missing (see Settings > Player look).")
                setEnabled(this, false); stopSelf()
            }
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> { awaiting = false; next(1500) }
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> { awaiting = false; finishCycle() }
            else -> {
                awaiting = false
                if (++failures > 8) { toast("Hey Jelly stopped: the recogniser keeps failing."); setEnabled(this, false); stopSelf(); return }
                create(); next((1000L * failures).coerceAtMost(8000L))
            }
        }
    }

    private fun finishCycle() { if (ducked) unduck(); next(250) }

    private fun run(command: String) {
        busy = true
        scope.launch {
            val line = runCatching { control.handle(command) }.getOrDefault("That didn't work")
            if (Regex("^(Didn't|Couldn't|Say|That didn't)").containsMatchIn(line)) {
                runCatching { DjController.get(this@WakeWordService).voices.current().speak(line) }
            } else tone(ToneGenerator.TONE_PROP_ACK)
            unduck(); busy = false; next(300)
        }
    }

    private fun duck() { ducked = true; runCatching { player.setSpeechVolume(player.state.value.appVolume * 0.2f) } }
    private fun unduck() { ducked = false; runCatching { player.setSpeechVolume(player.state.value.appVolume) } }
    private fun chime() = tone(ToneGenerator.TONE_PROP_BEEP)

    private fun tone(t: Int) {
        runCatching {
            val g = ToneGenerator(AudioManager.STREAM_MUSIC, 70)
            g.startTone(t, 140)
            handler.postDelayed({ g.release() }, 400)
        }
    }

    companion object {
        private const val CHANNEL = "jw_wake"
        private const val NOTE_ID = 7421
        private const val ACTION_STOP = "com.lastwave.app.WAKE_STOP"
        private val WAKE = Regex("(?:^|\\b(?:hey|hay|yo|hi|okay|ok|ay)\\s+)(?:jelly|jellie|jeli|gelly|jally|yelly)\\b\\s*(.*)$")

        /** What followed "hey jelly" / "yo jelly" (empty if nothing), or null if the wake phrase wasn't said. */
        fun wake(said: String): String? = WAKE.find(VoiceGrammar.normalise(said))?.groupValues?.get(1)

        private fun prefs(c: Context) = c.getSharedPreferences("jw_voice", Context.MODE_PRIVATE)
        @Volatile private var model: Model? = null
        /** Applies new settings: if the listener is on, restart it. */
        fun refresh(c: Context) { if (enabled(c)) { c.stopService(Intent(c, WakeWordService::class.java)); android.os.Handler(Looper.getMainLooper()).postDelayed({ start(c) }, 500) } }
        fun enabled(c: Context) = prefs(c).getBoolean("wake", false)
        private fun granted(c: Context) = ContextCompat.checkSelfPermission(c, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

        /** Starts the listener if it is switched on (call while the app is on screen: Android only allows mic services from there). */
        fun start(c: Context) {
            if (!enabled(c) || !granted(c)) return
            runCatching { ContextCompat.startForegroundService(c, Intent(c, WakeWordService::class.java)) }
        }

        fun setEnabled(c: Context, on: Boolean) {
            prefs(c).edit().putBoolean("wake", on).apply()
            if (on) start(c) else c.stopService(Intent(c, WakeWordService::class.java))
        }
    }
}

/** Settings switch for hands-free "Hey Jelly". */
@Composable
fun WakeWordRow() {
    val context = LocalContext.current
    var on by remember { mutableStateOf(WakeWordService.enabled(context)) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) { WakeWordService.setEnabled(context, true); on = true }
        else Toast.makeText(context, "Microphone permission is needed for Hey Jelly.", Toast.LENGTH_LONG).show()
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Hey Jelly (hands-free)", style = MaterialTheme.typography.bodyLarge)
            Text(
                "Say \"hey jelly\" or \"yo jelly\" then a command, e.g. \"hey jelly, play something chill\". Listens on the phone with no connection. " +
                    "Keeps the mic on (and a notification showing) while on; needs Android 12+ and the offline speech pack.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = on, onCheckedChange = { want ->
            when {
                !want -> { WakeWordService.setEnabled(context, false); on = false }
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> { WakeWordService.setEnabled(context, true); on = true }
                else -> permission.launch(Manifest.permission.RECORD_AUDIO)
            }
        })
    }
    WakeEngineRow()
}

/** The small offline model "Hey Jelly" listens with (about 40 MB, downloaded once, from the Vosk project). */
object WakeModel {
    private const val NAME = "vosk-model-small-en-us-0.15"
    private const val URL = "https://alphacephei.com/vosk/models/$NAME.zip"
    private val _status = MutableStateFlow("")
    val status: StateFlow<String> = _status.asStateFlow()

    fun dir(c: Context): File? = File(c.filesDir, "vosk/$NAME").takeIf { File(it, "am/final.mdl").exists() }

    fun refresh(c: Context) { _status.value = if (dir(c) != null) "Ready: light keyword listener" else "Not downloaded: using the basic listener (heavier on battery)" }

    suspend fun download(c: Context) = withContext(Dispatchers.IO) {
        try {
            _status.value = "Downloading…"
            val root = File(c.filesDir, "vosk").apply { mkdirs() }
            val zip = File(root, "model.zip")
            val client = okhttp3.OkHttpClient()
            client.newCall(okhttp3.Request.Builder().url(URL).build()).execute().use { r ->
                if (!r.isSuccessful) { _status.value = "Download failed (${r.code})"; return@withContext }
                val body = r.body ?: run { _status.value = "Download failed"; return@withContext }
                val total = body.contentLength().coerceAtLeast(1L)
                var done = 0L
                body.byteStream().use { i -> zip.outputStream().use { o ->
                    val buf = ByteArray(64 * 1024); var n: Int; var last = 0
                    while (i.read(buf).also { n = it } > 0) { o.write(buf, 0, n); done += n; val pct = (done * 100 / total).toInt(); if (pct != last) { last = pct; _status.value = "Downloading… $pct%" } }
                } }
            }
            _status.value = "Unpacking…"
            val rootPath = root.canonicalPath
            java.util.zip.ZipInputStream(zip.inputStream().buffered()).use { z ->
                var e = z.nextEntry
                while (e != null) {
                    val out = File(root, e.name)
                    if (!out.canonicalPath.startsWith(rootPath + File.separator)) { e = z.nextEntry; continue } // never write outside the folder
                    if (e.isDirectory) out.mkdirs() else { out.parentFile?.mkdirs(); out.outputStream().use { z.copyTo(it) } }
                    e = z.nextEntry
                }
            }
            zip.delete()
            refresh(c)
        } catch (e: Exception) { _status.value = "Download failed: ${e.message}" }
    }
}

@Composable
private fun WakeEngineRow() {
    val context = LocalContext.current
    val status by WakeModel.status.collectAsState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    androidx.compose.runtime.LaunchedEffect(Unit) { WakeModel.refresh(context) }
    var working by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (WakeModel.dir(context) == null) {
            androidx.compose.material3.TextButton(enabled = !working, onClick = {
                working = true
                scope.launch { WakeModel.download(context); working = false; WakeWordService.refresh(context) }
            }) { Text("Download wake model (about 40 MB)") }
        }
    }
}
