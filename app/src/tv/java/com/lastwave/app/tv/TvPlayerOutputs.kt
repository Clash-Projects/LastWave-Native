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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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

@Composable
internal fun TvPlayerSignalPathDialog(player: MusicPlayer, onDismiss: () -> Unit) {
    val report by player.signalPath.collectAsStateWithLifecycle()
    val usb by player.usbDacState.collectAsStateWithLifecycle()
    val availability by player.internalDirectAvailability.collectAsStateWithLifecycle()
    LaunchedEffect(player) { player.refreshInternalDirectAvailability() }
    TvPlayerDialog("Audio signal path", onDismiss) {
        item { Text(report.outputEngineName, style = MaterialTheme.typography.headlineSmall) }
        item { TvButton("Source: ${report.sourceLabel}", {}, Modifier.fillMaxWidth()) }
        item { TvButton("Output: ${report.outputRateHz} Hz · ${report.outputBits}-bit · ${report.outputLatencyMs} ms", {}, Modifier.fillMaxWidth()) }
        item { TvButton("Volume: ${report.volumeMode} · ${report.volumeDetail}", {}, Modifier.fillMaxWidth()) }
        item { TvButton("DSP: ${report.dspSummary} · ${if (report.bitPerfect) "Bit-perfect" else if (report.directToHal) "Direct to HAL" else "System output"}", {}, Modifier.fillMaxWidth()) }
        report.checks.forEachIndexed { index, check ->
            item(key = "check:$index") {
                val detail = stringResource(check.detailRes, *check.detailArgs.toTypedArray())
                TvButton("${if (check.passed) "Pass" else "Check"} · ${stringResource(check.labelRes)}: $detail", {}, Modifier.fillMaxWidth())
            }
        }
        val dac = usb.dac
        if (dac != null) {
            item { Text(dac.name, style = MaterialTheme.typography.titleMedium) }
            if (dac.hasUsbPeripheral && !dac.usbPermissionGranted) {
                item { TvButton("Grant USB DAC access", player::requestUsbPermission, Modifier.fillMaxWidth()) }
            } else if (dac.hasUsbPeripheral && !report.usbExclusiveActive) {
                item { TvButton("Engage exclusive USB output", player::engageExclusiveUsb, Modifier.fillMaxWidth()) }
            }
            if (report.usbExclusiveActive) {
                item { TvButton("Release exclusive USB output", player::releaseExclusiveUsb, Modifier.fillMaxWidth()) }
            }
            item { TvButton(player.usbDiagnosticReport(), {}, Modifier.fillMaxWidth()) }
        }
        item { TvButton("Internal direct availability: $availability", {}, Modifier.fillMaxWidth()) }
        report.driftPpm?.let { item { Text("Clock drift: %.1f ppm · glitches: ${report.glitchCount}".format(it), style = MaterialTheme.typography.bodyLarge) } }
    }
}
