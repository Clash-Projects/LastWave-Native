package com.lastwave.app.ui.voice

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import java.util.Locale

/**
 * Listens for one phrase and hands it to [onText]. Works with no connection: it uses the phone's on-device recognizer
 * (Android 12+), downloading its small speech pack once if it isn't installed. If the phone can't do that, it falls back to
 * the system speech pop-up, asking it to prefer offline too.
 */
@Composable
fun rememberListen(prompt: String, onText: (String) -> Unit): () -> Unit {
    val context = LocalContext.current
    val latest = rememberUpdatedState(onText)
    val recognizer = remember { arrayOfNulls<SpeechRecognizer>(1) }
    DisposableEffect(Unit) { onDispose { runCatching { recognizer[0]?.destroy() }; recognizer[0] = null } }

    val fallback = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let { latest.value(it) }
        }
    }
    fun systemPopup() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        try { fallback.launch(intent) } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "No speech recognition found on this phone.", Toast.LENGTH_SHORT).show()
        }
    }

    fun listenOnDevice() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) { systemPopup(); return }
        runCatching { recognizer[0]?.destroy() }
        val rec = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        recognizer[0] = rec
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        rec.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { Toast.makeText(context, "Listening…", Toast.LENGTH_SHORT).show() }
            override fun onResults(results: Bundle?) {
                val said = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (said.isNotBlank()) latest.value(said) else Toast.makeText(context, "Didn't catch that", Toast.LENGTH_SHORT).show()
            }
            override fun onError(error: Int) {
                when (error) {
                    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> downloadPack(context, rec, intent) { systemPopup() }
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> Toast.makeText(context, "Didn't catch that", Toast.LENGTH_SHORT).show()
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> Unit
                    else -> systemPopup()
                }
            }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        rec.startListening(intent)
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) listenOnDevice() else Toast.makeText(context, "Microphone permission is needed for voice control.", Toast.LENGTH_LONG).show()
    }
    return {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) listenOnDevice()
        else permission.launch(Manifest.permission.RECORD_AUDIO)
    }
}

/** The offline speech pack isn't installed: ask Android to download it (once), then use the system pop-up meanwhile. */
private fun downloadPack(context: Context, rec: SpeechRecognizer, intent: Intent, fallback: () -> Unit) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        runCatching {
            rec.checkRecognitionSupport(intent, ContextCompat.getMainExecutor(context), object : RecognitionSupportCallback {
                override fun onSupportResult(recognitionSupport: RecognitionSupport) {
                    val tag = Locale.getDefault().toLanguageTag()
                    val needs = recognitionSupport.supportedOnDeviceLanguages.contains(tag) || recognitionSupport.installedOnDeviceLanguages.isEmpty()
                    if (needs) {
                        Toast.makeText(context, "Downloading the offline speech pack… try again in a moment.", Toast.LENGTH_LONG).show()
                        rec.triggerModelDownload(intent)
                    } else fallback()
                }
                override fun onError(error: Int) { fallback() }
            })
        }.onFailure { fallback() }
    } else fallback()
}
