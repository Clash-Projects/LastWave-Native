package com.lastwave.app.tv

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.mediarouter.app.MediaRouteButton
import com.google.android.gms.cast.framework.CastButtonFactory
import com.lastwave.app.playback.MusicPlayer

@Composable
internal fun TvPlayerCastDialog(player: MusicPlayer, onDismiss: () -> Unit) {
    var available by remember(player) { mutableStateOf(player.isCastInitialized) }
    LaunchedEffect(player) {
        if (!available) available = player.initializeCastAsync()
    }
    var routeButton by remember { mutableStateOf<MediaRouteButton?>(null) }
    TvPlayerDialog("Cast audio", onDismiss) {
        item {
            if (available) {
                TvButton("Choose Cast device", { routeButton?.performClick() }, Modifier.fillMaxWidth())
                // The native route chooser supplies discovery, volume and disconnect semantics.
                Box(Modifier.size(1.dp).alpha(0f)) {
                    AndroidView(factory = { context ->
                        MediaRouteButton(context).apply {
                            isFocusable = false
                            importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
                            CastButtonFactory.setUpMediaRouteButton(context, this)
                            routeButton = this
                        }
                    })
                }
            } else {
                Text("Google Cast is unavailable on this device. Playback remains available on the current audio output.", style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
