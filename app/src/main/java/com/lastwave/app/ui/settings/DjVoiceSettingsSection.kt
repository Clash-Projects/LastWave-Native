package com.lastwave.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Headset
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.dj.DjController
import com.lastwave.app.data.dj.KOKORO_VOICES
import com.lastwave.app.data.dj.SUPERTONIC_VOICES
import com.lastwave.app.data.dj.SherpaLib
import com.lastwave.app.data.dj.VoiceKind
import kotlinx.coroutines.launch

/** Settings > DJ voice: pick the phone's voice or download a natural on-device one. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun DjVoiceSettingsSection() {
    val context = LocalContext.current
    val voices = remember { DjController.get(context).voices }
    val selected by voices.selected.collectAsStateWithLifecycle()
    val progress by voices.progress.collectAsStateWithLifecycle()
    val error by voices.error.collectAsStateWithLifecycle()
    val info by voices.info.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val primary = MaterialTheme.colorScheme.primaryContainer
    val onPrimary = MaterialTheme.colorScheme.onPrimaryContainer
    val kinds = VoiceKind.entries.filter { it != VoiceKind.PIPER }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel("DJ voice")
        SettingsGroup(rowCount = kinds.size) { index, position ->
            val kind = kinds[index]
            val installed = voices.models.installed(kind)
            val downloading = progress?.first == kind
            val subtitle = when {
                downloading -> "Downloading… ${((progress?.second ?: 0f) * 100).toInt()}%"
                kind == selected && (kind == VoiceKind.SYSTEM || (installed && SherpaLib.available)) -> "In use. ${kind.note}"
                kind != VoiceKind.SYSTEM && !SherpaLib.available -> "Needs the sherpa-onnx library (see below). ${kind.note}"
                installed -> "Downloaded. Tap to use"
                else -> "Tap to download. ${kind.note}"
            }
            SettingsActionCard(
                icon = if (kind == VoiceKind.SYSTEM) Icons.Filled.Headset else Icons.Filled.RecordVoiceOver,
                iconContainer = primary, iconTint = onPrimary, title = kind.label, subtitle = subtitle,
                onClick = {
                    when {
                        downloading || progress != null -> Unit
                        kind == VoiceKind.SYSTEM || installed -> voices.select(kind)
                        SherpaLib.available -> scope.launch { voices.download(kind) }
                    }
                },
                position = position,
            )
        }
        run {
            val level by voices.level.collectAsStateWithLifecycle()
            val talk by voices.talk.collectAsStateWithLifecycle()
            Text("DJ volume", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 4.dp))
            androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Quiet" to 0, "Normal" to 1, "Loud" to 2).forEach { (label, v) ->
                    androidx.compose.material3.FilterChip(selected = level == v, label = { Text(label) }, onClick = { voices.setLevel(v); scope.launch { voices.test() } })
                }
            }
            Text("When the DJ talks", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 4.dp))
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("start" to "Over the start of a song", "overlap" to "Over the end and start", "between" to "Between songs").forEach { (id, label) ->
                    androidx.compose.material3.FilterChip(selected = talk == id, label = { Text(label) }, onClick = { voices.setTalk(id) })
                }
            }
            com.lastwave.app.ui.player.JwPlayerPrefs.init(context)
            Text("DJ bar on Now Playing", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 4.dp))
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("top" to "Under the header", "seek" to "Under the seek bar", "controls" to "Under the controls").forEach { (id, label) ->
                    androidx.compose.material3.FilterChip(
                        selected = com.lastwave.app.ui.player.JwPlayerPrefs.djBar == id, label = { Text(label) },
                        onClick = { com.lastwave.app.ui.player.JwPlayerPrefs.saveDjBar(id) },
                    )
                }
            }
        }
        if ((selected == VoiceKind.KOKORO || selected == VoiceKind.SUPERTONIC) && voices.models.installed(selected)) {
            val sid by (if (selected == VoiceKind.SUPERTONIC) voices.superSid else voices.sid).collectAsStateWithLifecycle()
            val speed by voices.speed.collectAsStateWithLifecycle()
            Text("Voice", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 4.dp))
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (if (selected == VoiceKind.SUPERTONIC) SUPERTONIC_VOICES else KOKORO_VOICES).forEach { (id, label) ->
                    androidx.compose.material3.FilterChip(
                        selected = sid == id, label = { Text(label) },
                        onClick = { if (selected == VoiceKind.SUPERTONIC) voices.setSuperSid(id) else voices.setSid(id); scope.launch { voices.test() } },
                    )
                }
            }
            Text("Speed", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 4.dp))
            androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Slower" to 0.92f, "Normal" to 1.05f, "Faster" to 1.18f).forEach { (label, v) ->
                    androidx.compose.material3.FilterChip(
                        selected = kotlin.math.abs(speed - v) < 0.01f, label = { Text(label) },
                        onClick = { voices.setSpeed(v); scope.launch { voices.test() } },
                    )
                }
            }
        }
        if (selected == VoiceKind.POCKET && voices.models.installed(selected)) CloneVoicesSection(voices)
        if ((selected == VoiceKind.KOKORO || selected == VoiceKind.SUPERTONIC || selected == VoiceKind.POCKET) && voices.models.installed(selected)) {
            val pron by voices.pronunciations.collectAsStateWithLifecycle()
            Text("Say names differently", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 4.dp))
            androidx.compose.material3.OutlinedTextField(
                value = pron, onValueChange = { voices.setPronunciations(it) }, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("One per line, like:\nBillie Eilish = billy eye lish") }, minLines = 2,
            )
        }
        progress?.let { LinearProgressIndicator(progress = { it.second }, modifier = Modifier.fillMaxWidth()) }
        androidx.compose.material3.TextButton(onClick = { scope.launch { voices.test() } }) { Text("Test the voice") }
        info?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        if (!SherpaLib.available) {
            Text(
                "Natural voices need the sherpa-onnx library once: download sherpa-onnx-<version>.aar from github.com/k2-fsa/sherpa-onnx/releases, " +
                    "put it in app/libs/ and rebuild. Until then the DJ uses the phone's voice.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}
