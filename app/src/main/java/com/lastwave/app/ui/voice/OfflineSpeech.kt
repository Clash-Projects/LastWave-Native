package com.lastwave.app.ui.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.speech.ModelDownloadListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/** State of the phone's offline speech pack, so progress can be seen (Settings > Player look). */
object OfflineSpeech {
    private val _status = MutableStateFlow("Not checked yet")
    val status: StateFlow<String> = _status.asStateFlow()
    private val _canDownload = MutableStateFlow(false)
    val canDownload: StateFlow<Boolean> = _canDownload.asStateFlow()

    /** The language the offline recogniser actually supports for this phone (e.g. en-NZ is often missing, en-US works). */
    fun tag(context: Context): String =
        context.getSharedPreferences("jw_voice", Context.MODE_PRIVATE).getString("tag", null) ?: Locale.getDefault().toLanguageTag()

    private fun intent(context: Context) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag(context))
    }

    /** Picks the closest language the recogniser supports: exact, else the same language (prefer -US / -GB). */
    private fun pick(s: RecognitionSupport): String? {
        val want = Locale.getDefault()
        val all = (s.installedOnDeviceLanguages + s.supportedOnDeviceLanguages).distinct()
        all.firstOrNull { it.equals(want.toLanguageTag(), true) }?.let { return it }
        val same = all.filter { it.substringBefore('-').equals(want.language, true) }
        return same.firstOrNull { it.endsWith("-US", true) || it.endsWith("-GB", true) } ?: same.firstOrNull()
    }

    private fun save(context: Context, tag: String) {
        context.getSharedPreferences("jw_voice", Context.MODE_PRIVATE).edit().putString("tag", tag).apply()
    }

    private fun recognizer(context: Context): SpeechRecognizer? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
            _status.value = "This phone has no offline recogniser. Voice control uses the system pop-up, which needs internet unless Google's offline speech is installed (Settings > Google > Settings for Google apps > Search & Assistant > Voice > Offline speech recognition)."
            _canDownload.value = false
            return null
        }
        return runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(context) }.getOrNull()
    }

    fun check(context: Context) {
        val rec = recognizer(context) ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            _status.value = "Offline recogniser available. This Android version can't report whether its speech pack is installed."
            _canDownload.value = false
            rec.destroy(); return
        }
        runCatching {
            rec.checkRecognitionSupport(intent(context), ContextCompat.getMainExecutor(context), object : RecognitionSupportCallback {
                override fun onSupportResult(s: RecognitionSupport) {
                    val chosen = pick(s)
                    if (chosen == null) {
                        _status.value = "Android's offline recogniser doesn't support ${Locale.getDefault().displayLanguage}. It supports: ${(s.supportedOnDeviceLanguages + s.installedOnDeviceLanguages).distinct().joinToString().ifBlank { "nothing reported" }}."
                        _canDownload.value = false; rec.destroy(); return
                    }
                    save(context, chosen)
                    val have = s.installedOnDeviceLanguages.any { it.equals(chosen, true) }
                    _status.value = if (have) "Ready: $chosen works with no connection."
                    else "Not downloaded yet for $chosen."
                    _canDownload.value = !have
                    rec.destroy()
                }
                override fun onError(error: Int) { _status.value = "Couldn't check (code $error)."; rec.destroy() }
            })
        }.onFailure { _status.value = "Couldn't check: ${it.message}"; rec.destroy() }
    }

    fun download(context: Context, onReady: () -> Unit = {}) {
        val rec = recognizer(context) ?: return
        _status.value = "Asking Android to download the speech pack…"
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            runCatching { rec.triggerModelDownload(intent(context)) }
            _status.value = "Requested. This Android version doesn't report progress: wait a minute or two on Wi-Fi, then press Check again."
            return
        }
        // Find the language Android really supports first: code 12 means the one asked for isn't offered (not a network problem).
        runCatching {
            rec.checkRecognitionSupport(intent(context), ContextCompat.getMainExecutor(context), object : RecognitionSupportCallback {
                override fun onSupportResult(s: RecognitionSupport) {
                    val chosen = pick(s)
                    if (chosen == null) {
                        _status.value = "Android's offline recogniser doesn't support ${Locale.getDefault().displayLanguage}. It supports: ${(s.supportedOnDeviceLanguages + s.installedOnDeviceLanguages).distinct().joinToString().ifBlank { "nothing reported" }}."
                        rec.destroy(); return
                    }
                    save(context, chosen)
                    if (s.installedOnDeviceLanguages.any { it.equals(chosen, true) }) {
                        _status.value = "Ready: $chosen works with no connection."; _canDownload.value = false; rec.destroy(); onReady(); return
                    }
                    startDownload(context, rec, chosen)
                }
                override fun onError(error: Int) { _status.value = "Couldn't check the speech pack (code $error)."; rec.destroy() }
            })
        }.onFailure { _status.value = "Couldn't start the download: ${it.message}"; rec.destroy() }
    }

    private fun startDownload(context: Context, rec: SpeechRecognizer, tag: String) {
        _status.value = "Downloading the $tag speech pack…"
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                rec.triggerModelDownload(intent(context), ContextCompat.getMainExecutor(context), object : ModelDownloadListener {
                    override fun onProgress(completedPercent: Int) { _status.value = "Downloading $tag… $completedPercent%" }
                    override fun onSuccess() { _status.value = "Downloaded. Offline voice control is ready."; _canDownload.value = false; rec.destroy() }
                    override fun onScheduled() { _status.value = "Queued. Android will download it in the background (often only on Wi-Fi or while charging). Press Check later." }
                    override fun onError(error: Int) {
                        _status.value = if (error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED || error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)
                            "Android says $tag can't be downloaded on this phone (code $error). That's not a Wi-Fi problem; voice control keeps using the system pop-up."
                        else "Download failed (code $error)."
                        rec.destroy()
                    }
                })
            } else {
                rec.triggerModelDownload(intent(context))
                _status.value = "Requested $tag. Wait a minute on Wi-Fi, then press Check."
            }
        }.onFailure { _status.value = "Couldn't start the download: ${it.message}"; rec.destroy() }
    }
}

/** Settings row: where the offline speech pack stands, with Check and Download. */
@Composable
fun OfflineSpeechRow() {
    val context = LocalContext.current
    val status by OfflineSpeech.status.collectAsState()
    val can by OfflineSpeech.canDownload.collectAsState()
    LaunchedEffect(Unit) { OfflineSpeech.check(context) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text("Offline voice recognition", style = MaterialTheme.typography.bodyLarge)
        Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { OfflineSpeech.check(context) }) { Text("Check") }
            if (can) TextButton(onClick = { OfflineSpeech.download(context) }) { Text("Download") }
        }
    }
    WakeWordRow()
}
