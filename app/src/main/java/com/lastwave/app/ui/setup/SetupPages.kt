package com.lastwave.app.ui.setup

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.R
import com.lastwave.app.data.scrobbler.ExtraService
import com.lastwave.app.diagnostics.SentryReporting
import com.lastwave.app.ui.settings.ScrobblerConnectionState
import com.lastwave.app.ui.settings.ScrobblerIntegrationCard
import com.lastwave.app.ui.settings.SettingsViewModel
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val Tau = (2 * PI).toFloat()
private const val MaxName = 24

/** Sound rings spreading from whatever sits in the middle. */
@Composable
private fun Ripples(modifier: Modifier) {
    val color = MaterialTheme.colorScheme.primary
    val phase = rememberPhase(5200)
    Canvas(modifier) {
        repeat(3) { i ->
            val p = (phase.value / Tau + i / 3f) % 1f
            drawCircle(
                color.copy(alpha = (1f - p) * .32f), size.minDimension / 2f * (.42f + .58f * p),
                style = Stroke(2.dp.toPx()),
            )
        }
    }
}

@Composable
private fun Centred(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.fillMaxWidth(),
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WelcomePage(imported: Boolean, onImport: () -> Unit) {
    ScrollPage {
        Box(Modifier.size(240.dp).align(Alignment.CenterHorizontally), contentAlignment = Alignment.Center) {
            Ripples(Modifier.fillMaxSize())
            WaveLogo(Modifier.size(140.dp), intro = true)
        }
        Spacer(Modifier.height(16.dp))
        Headline(
            stringResource(R.string.setup_welcome), Modifier.fillMaxWidth().reveal(6),
            size = 44.sp, align = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        Centred(stringResource(R.string.setup_intro), Modifier.reveal(8))
        Spacer(Modifier.height(24.dp))
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                Icons.Rounded.Explore to R.string.setup_feature_discover,
                Icons.Rounded.LibraryMusic to R.string.setup_feature_library,
                Icons.Rounded.PlayCircle to R.string.setup_feature_player,
            ).forEachIndexed { i, (icon, label) ->
                Row(
                    Modifier.reveal(10 + i).glass().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(label), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        if (imported) Centred(stringResource(R.string.setup_imported))
        else TextButton(onImport, Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp).reveal(14)) {
            Text(stringResource(R.string.setup_import))
        }
    }
}

@Composable
internal fun NamePage(name: String, onName: (String) -> Unit, done: () -> Unit) {
    ScrollPage {
        WaveLogo(Modifier.size(96.dp).align(Alignment.CenterHorizontally), energy = 1.4f, beat = name.length)
        Spacer(Modifier.height(24.dp))
        PageHeader(stringResource(R.string.setup_name), stringResource(R.string.setup_name_hint))
        val greeting = if (name.isBlank()) stringResource(R.string.setup_hello_blank)
        else stringResource(R.string.setup_hello, name.trim().replace("*", ""))
        Headline("*$greeting*", Modifier.reveal(2), size = 34.sp)
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = name,
            onValueChange = { onName(it.replace('\n', ' ').take(MaxName)) },
            label = { Text(stringResource(R.string.setup_name_label)) },
            textStyle = MaterialTheme.typography.titleLarge,
            shape = MaterialTheme.shapes.extraLarge,
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { done() }),
            modifier = Modifier.fillMaxWidth().reveal(3),
        )
    }
}

@Composable
internal fun AccountPage(connected: Boolean, name: String, guest: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val phase = rememberPhase(16_000)
    ScrollPage {
        Box(Modifier.size(200.dp).align(Alignment.CenterHorizontally), contentAlignment = Alignment.Center) {
            Ripples(Modifier.fillMaxSize())
            Box(Modifier.size(104.dp).glass(corner = 52), contentAlignment = Alignment.Center) {
                WaveLogo(Modifier.size(60.dp))
            }
            // Your library in orbit around the app.
            listOf(Icons.Rounded.QueueMusic, Icons.Rounded.Favorite, Icons.Rounded.AutoAwesome).forEachIndexed { i, icon ->
                Box(
                    Modifier.graphicsLayer {
                        val angle = phase.value + i * Tau / 3 - Tau / 4
                        translationX = cos(angle) * 80.dp.toPx()
                        translationY = sin(angle) * 80.dp.toPx()
                    }.size(44.dp).glass(selected = true, corner = 22),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, null, Modifier.size(22.dp), tint = colors.onPrimaryContainer)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        PageHeader(stringResource(R.string.setup_account), stringResource(R.string.setup_library))
        if (connected) Row(
            Modifier.fillMaxWidth().glass(selected = true).padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.set_scrobbler_connected, name), Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
            )
            CheckBadge(true, Modifier, colors.primary, colors.onPrimary)
        } else {
            Column(Modifier.fillMaxWidth().reveal(2).glass().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Benefit(Icons.Rounded.QueueMusic, R.string.setup_playlists)
                Benefit(Icons.Rounded.Favorite, R.string.setup_liked)
                Benefit(Icons.Rounded.AutoAwesome, R.string.setup_recommendations)
            }
            TextButton(guest, Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp).heightIn(min = 48.dp)) {
                Text(stringResource(R.string.login_guest))
            }
        }
    }
}

@Composable
private fun Benefit(icon: ImageVector, label: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(16.dp))
        Text(stringResource(label), style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
internal fun ServicesPage(vm: SettingsViewModel, login: () -> Unit) {
    val spotify by vm.spotifyConnected.collectAsStateWithLifecycle()
    val brainz by vm.listenBrainzAccount.collectAsStateWithLifecycle()
    val connections by vm.scrobblerConnections.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    ScrollPage {
        PageHeader(stringResource(R.string.setup_services), stringResource(R.string.setup_optional))
        Column(Modifier.fillMaxWidth().reveal(2).burst(spotify).glass(selected = spotify).padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_spotify), null, Modifier.size(32.dp), tint = colors.primary)
                Spacer(Modifier.width(12.dp))
                Text(
                    "Spotify", Modifier.weight(1f),
                    fontFamily = DisplayFont, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp,
                )
                CheckBadge(spotify, Modifier, colors.primary, colors.onPrimary)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(if (spotify) R.string.setup_spotify_connected else R.string.setup_canvas),
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
            )
            if (!spotify) FilledTonalButton(login, Modifier.padding(top = 12.dp).heightIn(min = 48.dp)) {
                Text(stringResource(R.string.setup_spotify))
            }
        }
        Spacer(Modifier.height(16.dp))
        val service = ExtraService.LISTENBRAINZ
        Box(Modifier.fillMaxWidth().reveal(3)) {
            ScrobblerIntegrationCard(
                service = service,
                account = brainz,
                connection = connections[service] ?: ScrobblerConnectionState(),
                onConnect = { _, token, server -> vm.connectListenBrainz(token, server) },
                onDisconnect = { vm.disconnectScrobbler(service) },
                onOpenTokenPage = {
                    runCatching {
                        CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse("https://listenbrainz.org/settings/"))
                    }.onFailure { Toast.makeText(context, R.string.set_scrobbler_browser_error, Toast.LENGTH_LONG).show() }
                },
            )
        }
    }
}

@Composable
internal fun AccessPage() {
    val context = LocalContext.current
    var reports by remember { mutableStateOf(SentryReporting.isEnabled(context)) }
    fun unavailable() = Toast.makeText(context, R.string.setup_unavailable, Toast.LENGTH_SHORT).show()
    ScrollPage {
        PageHeader(stringResource(R.string.setup_access), stringResource(R.string.setup_optional_access))
        if (Build.VERSION.SDK_INT >= 33) {
            val permission = Manifest.permission.POST_NOTIFICATIONS
            var allowed by remember { mutableStateOf(context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) }
            val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
            AccessCard(Icons.Rounded.Notifications, R.string.setup_notifications, R.string.setup_alerts, allowed, 2) {
                runCatching { request.launch(permission) }.onFailure { unavailable() }
            }
        }
        if (Build.VERSION.SDK_INT >= 26) {
            fun canInstall() = runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
            var allowed by remember { mutableStateOf(canInstall()) }
            val request = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { allowed = canInstall() }
            AccessCard(Icons.Rounded.SystemUpdate, R.string.setup_updates, R.string.setup_install_hint, allowed, 3) {
                runCatching {
                    request.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
                }.onFailure { unavailable() }
            }
        }
        Row(Modifier.fillMaxWidth().reveal(4).glass().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.BugReport, null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                Text(stringResource(R.string.settings_crash_reporting), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.settings_crash_reporting_sub) + ". " +
                        stringResource(R.string.settings_usage_statistics_note),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(reports, {
                SentryReporting.setEnabled(context, it)
                reports = it
            })
        }
    }
}

@Composable
private fun AccessCard(
    icon: ImageVector,
    title: Int,
    detail: Int,
    allowed: Boolean,
    order: Int,
    request: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(bottom = 12.dp).reveal(order).burst(allowed).glass(selected = allowed).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = colors.primary)
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(detail), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
        if (allowed) {
            val label = stringResource(R.string.setup_allowed)
            Box(Modifier.semantics { contentDescription = label }) {
                CheckBadge(true, Modifier, colors.primary, colors.onPrimary)
            }
        } else FilledTonalButton(request, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.setup_allow)) }
    }
}

/** A shower of little waveform bars, once. */
@Composable
private fun Celebration(modifier: Modifier) {
    val motion = setupMotion()
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    val inks = listOf(colors.primary, colors.tertiary, colors.secondary)
    val flight = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        if (motion) flight.animateTo(1f, tween(1800, delayMillis = 250, easing = LinearOutSlowInEasing))
    }
    Canvas(modifier) {
        val p = flight.value
        if (p == 0f || p == 1f) return@Canvas
        repeat(56) { i ->
            val angle = i * 2.39996f // golden angle: even spread without randomness
            val reach = size.minDimension * (.45f + .08f * (i % 7))
            val ray = Offset(cos(angle), sin(angle))
            val start = center + ray * (reach * p) + Offset(0f, size.height * .35f * p * p)
            drawLine(
                inks[i % inks.size].copy(alpha = 1f - p), start, start + ray * ((6 + i % 4 * 3).dp.toPx()),
                4.dp.toPx(), StrokeCap.Round,
            )
        }
    }
}

@Composable
internal fun ReadyPage(artists: SetupArtistsViewModel, name: String, picked: List<String>, tags: List<String>) {
    ScrollPage {
        Box(Modifier.size(240.dp).align(Alignment.CenterHorizontally), contentAlignment = Alignment.Center) {
            Ripples(Modifier.fillMaxSize())
            Celebration(Modifier.fillMaxSize())
            WaveLogo(Modifier.size(140.dp), energy = 1.6f, intro = true)
        }
        Spacer(Modifier.height(16.dp))
        val clean = name.trim().replace("*", "")
        Headline(
            if (clean.isEmpty()) stringResource(R.string.setup_ready)
            else stringResource(R.string.setup_ready_named, clean),
            Modifier.fillMaxWidth().reveal(5), size = 44.sp, align = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        Centred(stringResource(R.string.setup_ready_hint), Modifier.reveal(7))
        if (picked.isNotEmpty()) Row(
            Modifier.align(Alignment.CenterHorizontally).padding(top = 24.dp),
            horizontalArrangement = Arrangement.spacedBy((-16).dp),
        ) {
            picked.forEachIndexed { i, artist ->
                LaunchedEffect(artist) { artists.load(artist) }
                Box(Modifier.reveal(8 + i).size(48.dp).glass(selected = true).padding(2.dp)) {
                    Portrait(artist, artists.photos[artist], Modifier.fillMaxSize().clip(CircleShape))
                }
            }
        }
        if (tags.isNotEmpty()) Text(
            tags.joinToString(" · "),
            Modifier.fillMaxWidth().padding(top = 16.dp).reveal(10),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}
