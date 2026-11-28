package com.lastwave.app.ui.connect

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.connect.JellyConnect
import com.lastwave.app.data.connect.RemoteHook
import com.lastwave.app.data.connect.RemoteSession
import com.lastwave.app.ui.theme.LiquidGlassPreset
import com.lastwave.app.ui.theme.LiquidGlassSurface
import com.lastwave.app.ui.theme.LocalLiquidGlass
import com.lastwave.app.ui.theme.liquidGlassChrome
import com.lastwave.app.ui.theme.liquidGlassContainerColor
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject

/** Open/closed state of the device sheet, so the Now Playing button and the "Playing on" bar share it. */
object ConnectUi {
    val sheet = MutableStateFlow(false)
    fun open() { sheet.value = true }
    fun close() { sheet.value = false }
}

@HiltViewModel
class ConnectViewModel @Inject constructor(val connect: JellyConnect) : ViewModel() {
    init { connect.start() }
}

/** Hosted once in the player host: starts Jelly Connect, shows the "Playing on" bar and the device sheet. */
@Composable
fun ConnectHost(bottomPadding: Dp, modifier: Modifier = Modifier, barVisible: Boolean = true, onExpand: () -> Unit = {}, vm: ConnectViewModel = hiltViewModel()) {
    val target by vm.connect.targetSession.collectAsStateWithLifecycle()
    val sheetOpen by ConnectUi.sheet.collectAsStateWithLifecycle()
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_START) vm.connect.foreground = true
            if (e == androidx.lifecycle.Lifecycle.Event.ON_STOP) vm.connect.foreground = false
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    if (barVisible) target?.let { PlayingOnBar(it, bottomPadding, modifier, onExpand) }
    if (sheetOpen) ConnectSheet(vm.connect)
}

@Composable
private fun PlayingOnBar(t: RemoteSession, bottomPadding: Dp, modifier: Modifier, onExpand: () -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = bottomPadding).clickable { onExpand() },
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
    ) {
        Column {
            Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (t.cover != null) coil.compose.AsyncImage(
                    model = t.cover, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)),
                ) else Icon(Icons.Filled.Devices, null, Modifier.size(44.dp).padding(8.dp), tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text(t.title ?: "Nothing playing", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Devices, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "Playing on ${t.name}" + (t.artist?.let { " · $it" } ?: ""),
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                IconButton(onClick = { RemoteHook.handler?.control(RemoteHook.Cmd.TOGGLE, 0L) }) {
                    Icon(if (t.paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, if (t.paused) "Play" else "Pause")
                }
                IconButton(onClick = { RemoteHook.handler?.control(RemoteHook.Cmd.NEXT, 0L) }) { Icon(Icons.Filled.SkipNext, "Next") }
                IconButton(onClick = ConnectUi::open) { Icon(Icons.Filled.Devices, "Devices", tint = MaterialTheme.colorScheme.primary) }
            }
            if (t.durationMs > 0) LinearProgressIndicator(
                progress = { (t.positionMs.toFloat() / t.durationMs).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(2.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConnectSheet(connect: JellyConnect) {
    val sessions by connect.sessions.collectAsStateWithLifecycle()
    val target by connect.target.collectAsStateWithLifecycle()
    val connected by connect.connected.collectAsStateWithLifecycle()
    DisposableEffect(Unit) { connect.sheetOpen = true; onDispose { connect.sheetOpen = false } }
    ModalBottomSheet(onDismissRequest = ConnectUi::close) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
            Text("Jelly Connect", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp))
            Text(
                if (connected) "Choose where to play" else "Connecting to your server…",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
            LazyColumn(Modifier.padding(top = 8.dp)) {
                item {
                    DeviceRow(Icons.Filled.PhoneAndroid, "This device", "Play here", target == null) {
                        connect.playHere(); ConnectUi.close()
                    }
                }
                items(sessions, key = { it.id }) { d ->
                    DeviceRow(
                        if (d.video) Icons.Filled.Tv else Icons.Filled.Devices, d.name,
                        listOfNotNull(d.client.ifBlank { null }, if (d.video) "Watching a film or show" else d.title?.let { t -> d.artist?.let { "$it – $t" } ?: t } ?: "Idle").joinToString(" · "),
                        target == d.id,
                    ) { connect.playOn(d); ConnectUi.close() }
                }
                if (sessions.isEmpty()) item {
                    Text(
                        "No other devices yet. Open Jellyfin or JellyWave on another device signed in to the same server.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun DeviceRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(icon, null, tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (selected) Icon(Icons.Filled.Check, "Selected", tint = MaterialTheme.colorScheme.primary)
    }
}

/** The round glass button in the top right of Now Playing. Tinted while another device is playing. */
@Composable
fun ConnectNowPlayingButton(isThemeLight: Boolean, vm: ConnectViewModel = hiltViewModel()) {
    val remoteOn by RemoteHook.active.collectAsStateWithLifecycle()
    val deviceName = vm.connect.targetSession.collectAsStateWithLifecycle().value?.name
    LiquidGlassSurface(
        onClick = ConnectUi::open,
        shape = androidx.compose.foundation.shape.CircleShape,
        color = if (remoteOn) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
        else liquidGlassContainerColor(if (isThemeLight) androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.12f) else androidx.compose.ui.graphics.Color.White.copy(alpha = 0.14f)),
        contentColor = if (remoteOn) MaterialTheme.colorScheme.primary
        else (if (isThemeLight) androidx.compose.ui.graphics.Color(0xFF222226) else androidx.compose.ui.graphics.Color.White.copy(alpha = 0.94f)),
        glassModifier = Modifier.liquidGlassChrome(androidx.compose.foundation.shape.CircleShape, LocalLiquidGlass.current, LiquidGlassPreset.FloatingControls),
        modifier = Modifier.height(44.dp).width(if (remoteOn && deviceName != null) (58 + minOf(deviceName.length, 14) * 7).dp else 44.dp),
    ) {
        // While another device plays, the button grows leftwards into a pill with that device's name.
        Row(
            Modifier.fillMaxHeight().padding(horizontal = if (remoteOn && deviceName != null) 14.dp else 11.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
        ) {
            Icon(Icons.Filled.Devices, "Jelly Connect", modifier = Modifier.size(22.dp))
            if (remoteOn && deviceName != null) {
                Spacer(Modifier.width(6.dp))
                Text(deviceName, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge, modifier = Modifier.widthIn(max = 100.dp))
            }
        }
    }
}

/** Beside the lyrics button on Now Playing: while another device plays, jumps back to the phone's own queue. */
@Composable
fun BackToPhoneButton(vm: ConnectViewModel = hiltViewModel()) {
    val remoteOn by RemoteHook.active.collectAsStateWithLifecycle()
    val hasQueue by vm.connect.phoneHasQueue.collectAsStateWithLifecycle()
    if (!remoteOn || !hasQueue) return
    LiquidGlassSurface(
        onClick = vm.connect::backToPhone,
        shape = androidx.compose.foundation.shape.CircleShape,
        color = liquidGlassContainerColor(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.14f)),
        contentColor = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.90f),
        glassModifier = Modifier.liquidGlassChrome(androidx.compose.foundation.shape.CircleShape, LocalLiquidGlass.current, LiquidGlassPreset.PlayerControls),
        modifier = Modifier.size(46.dp),
    ) {
        androidx.compose.foundation.layout.Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.PhoneAndroid, "Back to phone queue", modifier = Modifier.size(24.dp))
        }
    }
}
