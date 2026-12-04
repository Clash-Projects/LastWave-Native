package com.lastwave.app.ui.settings

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.dj.CloneVoices
import com.lastwave.app.data.dj.DjVoiceManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

private const val READ_ME = "Hey, it's your DJ. Up next is something I think you'll really love, so turn it up, sit back, and let the music take over for a while. " +
    "Then we'll keep the good times going with a few more favourites, picked just for you."

/** Settings > DJ voice > cloned voices: make several clones, add recordings to each, pick which one the DJ uses. */
@Composable
fun CloneVoicesSection(voices: DjVoiceManager) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = voices.clones
    var version by remember { mutableIntStateOf(0) }
    val active by voices.cloneId.collectAsStateWithLifecycle()
    var newName by remember { mutableStateOf("") }
    var recordingFor by remember { mutableStateOf<String?>(null) }
    val stop = remember { AtomicBoolean(false) }
    var pendingFile by remember { mutableStateOf<String?>(null) }
    val clones = remember(version) { store.list() }
    val effective = active?.takeIf { id -> clones.any { it.id == id } } ?: clones.firstOrNull()?.id

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val id = pendingFile ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.Default) { store.decode(uri)?.let { (x, r) -> store.addSample(id, x, r) } == true }
            Toast.makeText(context, if (ok) "Recording added" else "Couldn't use that: it needs at least 3 seconds of clear speech", Toast.LENGTH_LONG).show()
            version++
        }
    }

    fun record(id: String) {
        recordingFor = id; stop.set(false)
        scope.launch {
            val pcm = withContext(Dispatchers.IO) { recordMic(stop) }
            recordingFor = null
            val ok = pcm != null && withContext(Dispatchers.Default) { store.addSample(id, pcm, CloneVoices.RATE) }
            Toast.makeText(context, if (ok) "Recording added" else "Too short or too quiet: try again, 5 to 12 seconds", Toast.LENGTH_LONG).show()
            version++
        }
    }
    var recordAfterPermission by remember { mutableStateOf<String?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val id = recordAfterPermission; recordAfterPermission = null
        if (granted && id != null) record(id) else if (!granted) Toast.makeText(context, "Microphone permission is needed to record.", Toast.LENGTH_LONG).show()
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Cloned voices", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 4.dp))
        Text(
            "Each clone copies one speaker from a few short recordings. For the best copy: 10 to 12 seconds of one person talking clearly, " +
                "no music, no echo, no background noise. Add several different clips and it uses the best ones. " +
                "It doesn't train in the machine-learning sense, so a clone gets better when its recordings do. Only clone your own voice or someone who agreed.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp),
        )
        clones.forEach { c ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = c.id == effective, onClick = { voices.setClone(c.id) })
                        Column(Modifier.weight(1f)) {
                            Text(c.name, style = MaterialTheme.typography.titleSmall)
                            val q = when { c.samples.isEmpty() -> "No recordings yet"; c.seconds < 6 -> "Short: add more"; c.seconds < 10 -> "OK"; else -> "Good" }
                            Text("${c.samples.size} recording(s), ${"%.0f".format(c.seconds)} s. $q", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = { store.delete(c.id); if (active == c.id) voices.setClone(null); version++ }) { Text("Delete") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (recordingFor == c.id) {
                            Button(onClick = { stop.set(true) }) { Text("Stop") }
                        } else OutlinedButton(enabled = recordingFor == null, onClick = {
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) record(c.id)
                            else { recordAfterPermission = c.id; permission.launch(Manifest.permission.RECORD_AUDIO) }
                        }) { Text("Record") }
                        OutlinedButton(enabled = recordingFor == null, onClick = { pendingFile = c.id; picker.launch(arrayOf("audio/*", "video/*")) }) { Text("From a file") }
                    }
                    if (recordingFor == c.id) Text("Recording (up to 12 s). Read: \"$READ_ME\"", style = MaterialTheme.typography.bodySmall)
                    c.samples.forEachIndexed { i, f ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Recording ${i + 1}  (${"%.0f".format((f.length() - 44) / 2f / CloneVoices.RATE)} s)", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = { store.removeSample(f); version++ }) { Text("Remove") }
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(value = newName, onValueChange = { newName = it }, modifier = Modifier.weight(1f), singleLine = true, placeholder = { Text("Name for a new clone") })
            Button(onClick = { val c = store.create(newName.trim()); newName = ""; if (clones.isEmpty()) voices.setClone(c.id); version++ }) { Text("Add") }
        }
    }
}

/** Records the microphone at 24 kHz until [stop] is set or 12 seconds pass; null when the mic can't be opened. */
private fun recordMic(stop: AtomicBoolean): FloatArray? {
    val rate = CloneVoices.RATE
    val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
    if (min <= 0) return null
    val rec = try { AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, min * 2) } catch (_: SecurityException) { return null }
    if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); return null }
    val out = FloatArray(rate * 12); var n = 0
    val buf = ShortArray(min)
    try {
        rec.startRecording()
        while (!stop.get() && n < out.size) {
            val r = rec.read(buf, 0, buf.size)
            if (r <= 0) break
            for (i in 0 until r) { if (n < out.size) out[n++] = buf[i] / 32768f }
        }
    } finally { runCatching { rec.stop() }; rec.release() }
    return out.copyOf(n)
}
