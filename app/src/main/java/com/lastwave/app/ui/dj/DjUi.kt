package com.lastwave.app.ui.dj

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headset
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.clip
import com.lastwave.app.ui.theme.liquidGlassChrome
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.dj.DjController
import com.lastwave.app.data.dj.DjRequest
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.ui.common.DjCover
import com.lastwave.app.ui.common.MoodStyle
import kotlinx.coroutines.launch

private val ERAS = listOf("60s" to 1960, "70s" to 1970, "80s" to 1980, "90s" to 1990, "00s" to 2000, "10s" to 2010, "20s" to 2020)

// The sheet wears the same colours as the DJ cover: dark ink, violet into magenta.
private val DjInk = Color(0xFF14121C)
private val DjViolet = Color(0xFF7B2FF7)
private val DjMagenta = Color(0xFFF107A3)
private val DjGradient = listOf(Color(0xFF2B1B7A), DjViolet, DjMagenta)
private val Glass = Color.White.copy(alpha = 0.08f)
private val GlassLine = Color.White.copy(alpha = 0.14f)

private class Quick(val label: String, val icon: ImageVector, val a: Color, val b: Color)

private val QUICK = listOf(
    Quick("Pick for me", Icons.Filled.AutoAwesome, Color(0xFF7B2FF7), Color(0xFFF107A3)),
    Quick("My tops", Icons.Filled.Star, Color(0xFFFFB347), Color(0xFFFF5E87)),
    Quick("Something new", Icons.Filled.Explore, Color(0xFF2EC4B6), Color(0xFF3A7BD5)),
    Quick("Back in time", Icons.Filled.History, Color(0xFFFF8A5B), Color(0xFFB4235A)),
)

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

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = DjInk,
        contentColor = Color.White,
        dragHandle = { BottomSheetDefaults.DragHandle(color = Color.White.copy(alpha = 0.3f)) },
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            DjHero(ui.active, ui.request)

            OutlinedTextField(
                value = text, onValueChange = { text = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                placeholder = { Text("A genre, decade, mood, artist or song", color = Color.White.copy(alpha = 0.5f)) },
                trailingIcon = {
                    Row {
                        IconButton(onClick = talk) { Icon(Icons.Filled.Mic, "Talk to the DJ", tint = Color.White.copy(alpha = 0.85f)) }
                        IconButton(onClick = { ask() }) { Icon(Icons.AutoMirrored.Filled.Send, "Ask the DJ", tint = DjMagenta) }
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Glass, unfocusedContainerColor = Glass,
                    focusedBorderColor = DjMagenta, unfocusedBorderColor = GlassLine,
                    cursorColor = DjMagenta, focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { ask() }),
            )
            if (ui.planning) LinearProgressIndicator(Modifier.fillMaxWidth().clip(CircleShape), color = DjMagenta, trackColor = Color.White.copy(alpha = 0.12f))
            ui.message?.let {
                Text(
                    it, style = MaterialTheme.typography.bodySmall, color = Color.White,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(DjMagenta.copy(alpha = 0.22f))
                        .clickable { dj.dismissMessage() }.padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }

            if (ui.active) OnAirCard(
                why = ui.nowPick?.why, thumb = ui.thumb, voiceOn = ui.voiceOn,
                onThumb = { dj.thumb(it) }, onSkip = { dj.skipCategory(player) },
                onVoice = { dj.setVoice(it) }, onStop = { dj.stop(); onDismiss() },
            )

            SectionLabel("START HERE")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QUICK.forEach { q ->
                    QuickTile(q, Modifier.weight(1f)) {
                        go(
                            when (q.label) {
                                "My tops" -> DjRequest.Tops
                                "Something new" -> DjRequest.Discover
                                "Back in time" -> DjRequest.BackInTime
                                else -> DjRequest.Auto
                            },
                        )
                    }
                }
            }

            SectionLabel("MOODS")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                dj.engine.moodNames.forEach { m -> MoodTile(m) { go(DjRequest.Mood(m)) } }
            }

            SectionLabel("DECADES")
            Pills(ERAS.map { it.first }) { label ->
                val from = ERAS.first { it.first == label }.second
                go(DjRequest.Era(from, from + 9, "the $label"))
            }

            if (genres.isNotEmpty()) {
                SectionLabel("GENRES")
                Pills(genres) { go(DjRequest.Genre(it)) }
            }
        }
    }
}

/** The top of the sheet: the spinning-record cover on the cover's own gradient, with an ON AIR light when the DJ is running. */
@Composable
private fun DjHero(active: Boolean, request: String) {
    val pulse = rememberInfiniteTransition(label = "onair")
    val dot by pulse.animateFloat(0.3f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "dot")
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(DjGradient, Offset.Zero, Offset.Infinite)),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            DjCover(Modifier.size(96.dp).clip(RoundedCornerShape(22.dp)).border(1.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(22.dp)))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (active) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(Color.White.copy(alpha = dot)))
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        if (active) "ON AIR" else "YOUR PERSONAL DJ",
                        style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                }
                Text("DJ", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Black, color = Color.White)
                Text(
                    if (active) request else "Tell me what you're in the mood for",
                    style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.9f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** What the DJ is doing right now, with thumbs, skip category, voice and stop. */
@Composable
private fun OnAirCard(
    why: String?, thumb: Int, voiceOn: Boolean,
    onThumb: (Boolean) -> Unit, onSkip: () -> Unit, onVoice: (Boolean) -> Unit, onStop: () -> Unit,
) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(Glass).border(1.5.dp, Brush.linearGradient(DjGradient), shape).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(Brush.linearGradient(DjGradient, Offset.Zero, Offset.Infinite)),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.GraphicEq, null, tint = Color.White, modifier = Modifier.size(22.dp)) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("NOW", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp, color = Color.White.copy(alpha = 0.55f))
                Text(
                    why?.replaceFirstChar { it.uppercase() } ?: "Setting up…",
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            ThumbButtons(thumb, onThumb, tint = Color.White.copy(alpha = 0.85f))
            Spacer(Modifier.weight(1f))
            Row(
                Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).clickable(onClick = onSkip).padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.SkipNext, null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Skip category", style = MaterialTheme.typography.labelLarge, color = Color.White)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("DJ voice", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.9f))
            Switch(
                checked = voiceOn, onCheckedChange = onVoice,
                colors = SwitchDefaults.colors(checkedTrackColor = DjMagenta, checkedThumbColor = Color.White, uncheckedTrackColor = Color.White.copy(alpha = 0.15f), uncheckedBorderColor = GlassLine),
            )
        }
        Row(
            Modifier.fillMaxWidth().clip(CircleShape).background(Brush.horizontalGradient(DjGradient)).clickable(onClick = onStop).padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Stop, null, tint = Color.White, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text("Stop DJ", fontWeight = FontWeight.Bold, color = Color.White)
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp,
        color = Color.White.copy(alpha = 0.55f), modifier = Modifier.padding(start = 4.dp),
    )
}

@Composable
private fun QuickTile(q: Quick, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(20.dp)).background(Brush.linearGradient(listOf(q.a, q.b), Offset.Zero, Offset.Infinite))
            .clickable(onClick = onClick).heightIn(min = 92.dp).padding(10.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Icon(q.icon, null, tint = Color.White, modifier = Modifier.size(26.dp))
        Text(q.label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 2)
    }
}

@Composable
private fun MoodTile(mood: String, onClick: () -> Unit) {
    val look = MoodStyle.of(mood)
    Column(
        Modifier.width(96.dp).clip(RoundedCornerShape(20.dp)).background(Brush.linearGradient(listOf(look.a, look.b), Offset.Zero, Offset.Infinite))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(look.emoji, fontSize = 26.sp)
        Text(mood.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
    }
}

@Composable
private fun Pills(labels: List<String>, onClick: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEach { label ->
            Text(
                label, style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.92f),
                modifier = Modifier.clip(CircleShape).background(Glass).border(1.dp, GlassLine, CircleShape)
                    .clickable { onClick(label) }.padding(horizontal = 14.dp, vertical = 9.dp),
            )
        }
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
