package com.lastwave.app.ui.dj

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Headset
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import com.lastwave.app.ui.theme.liquidGlassChrome
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.dj.DjController
import com.lastwave.app.data.dj.DjRequest
import com.lastwave.app.playback.MusicPlayer
import kotlinx.coroutines.launch

private val ERAS = listOf("60s" to 1960, "70s" to 1970, "80s" to 1980, "90s" to 1990, "00s" to 2000, "10s" to 2010, "20s" to 2020)

/** The DJ's request sheet: type or tap what you want; shows what the DJ is doing and lets you steer it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DjSheet(player: MusicPlayer, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val dj = remember { DjController.get(context) }
    val ui by dj.ui.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var genres by remember { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(Unit) { genres = dj.genreChips() }

    val talk = rememberDjTalk(player)
    fun go(r: DjRequest) = dj.start(player, r)
    fun ask() {
        val t = text.trim()
        if (t.isEmpty()) return
        text = ""
        scope.launch { go(dj.engine.parse(t)) }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Headset, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("DJ", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
                    Text(
                        if (ui.active) "On · ${ui.request}" else "Tell the DJ what you're in the mood for",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            OutlinedTextField(
                value = text, onValueChange = { text = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("A genre, decade, mood, artist or song") },
                trailingIcon = { Row { IconButton(onClick = talk) { Icon(Icons.Filled.Mic, "Talk to the DJ") }; IconButton(onClick = { ask() }) { Icon(Icons.AutoMirrored.Filled.Send, "Ask the DJ") } } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { ask() }),
            )
            if (ui.planning) LinearProgressIndicator(Modifier.fillMaxWidth())
            ui.message?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.clickable { dj.dismissMessage() })
            }

            Chips(listOf("Pick for me", "My tops", "Something new", "Back in time")) { label ->
                go(
                    when (label) {
                        "My tops" -> DjRequest.Tops
                        "Something new" -> DjRequest.Discover
                        "Back in time" -> DjRequest.BackInTime
                        else -> DjRequest.Auto
                    },
                )
            }
            Chips(dj.engine.moodNames.map { it.replaceFirstChar { c -> c.uppercase() } }) { go(DjRequest.Mood(it.lowercase())) }
            Chips(ERAS.map { it.first }) { label ->
                val from = ERAS.first { it.first == label }.second
                go(DjRequest.Era(from, from + 9, "the $label"))
            }
            if (genres.isNotEmpty()) Chips(genres) { go(DjRequest.Genre(it)) }

            if (ui.active) {
                Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            ui.nowPick?.let { "Now: ${it.why}" } ?: "Setting up…",
                            style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            ThumbButtons(ui.thumb, { dj.thumb(it) })
                            TextButton(onClick = { dj.skipCategory(player) }) {
                                Icon(Icons.Filled.SkipNext, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Skip category")
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("DJ voice", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = ui.voiceOn, onCheckedChange = { dj.setVoice(it) })
                        }
                        Button(onClick = { dj.stop(); onDismiss() }, modifier = Modifier.fillMaxWidth()) { Text("Stop DJ") }
                    }
                }
            }
        }
    }
}

@Composable
private fun Chips(labels: List<String>, onClick: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEach { SuggestionChip(onClick = { onClick(it) }, label = { Text(it) }) }
    }
}

@Composable
private fun ThumbButtons(thumb: Int, onThumb: (Boolean) -> Unit, tint: Color = MaterialTheme.colorScheme.onSurface) {
    IconButton(onClick = { onThumb(true) }) {
        Icon(if (thumb == 1) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp, "Good pick", tint = if (thumb == 1) MaterialTheme.colorScheme.primary else tint)
    }
    IconButton(onClick = { onThumb(false) }) {
        Icon(if (thumb == -1) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown, "Bad pick", tint = if (thumb == -1) MaterialTheme.colorScheme.error else tint)
    }
}

/** A slim bar on Now Playing while the DJ is on: why this song, thumbs, skip category. Tap the text for the full sheet. */
@Composable
fun DjStrip(player: MusicPlayer, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val dj = remember { DjController.get(context) }
    val ui by dj.ui.collectAsStateWithLifecycle()
    val talk = rememberDjTalk(player)
    if (!ui.active) return
    Row(
        modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(22.dp)).background(com.lastwave.app.ui.theme.liquidGlassContainerColor(Color.Black.copy(alpha = 0.30f))).liquidGlassChrome(RoundedCornerShape(22.dp), com.lastwave.app.ui.theme.LocalLiquidGlass.current, com.lastwave.app.ui.theme.LiquidGlassPreset.PlayerControls).padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Headset, null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            if (ui.planning) "DJ is picking…" else ui.nowPick?.why?.replaceFirstChar { it.uppercase() } ?: "DJ is on",
            Modifier.weight(1f).clickable { onOpen() },
            color = Color.White.copy(alpha = 0.92f), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        IconButton(onClick = talk) { Icon(Icons.Filled.Mic, "Talk to the DJ", tint = Color.White.copy(alpha = 0.9f)) }
        ThumbButtons(ui.thumb, { dj.thumb(it) }, tint = Color.White.copy(alpha = 0.9f))
        IconButton(onClick = { dj.skipCategory(player) }) { Icon(Icons.Filled.SkipNext, "Skip category", tint = Color.White.copy(alpha = 0.9f)) }
    }
}

/** Opens the DJ request sheet when [show] is true; used by the Playlists card and the home tile. */
@androidx.compose.runtime.Composable
fun DjLaunchHost(show: Boolean, onDismiss: () -> Unit) {
    if (show) DjSheet(player = com.lastwave.app.ui.player.LocalMusicPlayer.current, onDismiss = onDismiss)
}
