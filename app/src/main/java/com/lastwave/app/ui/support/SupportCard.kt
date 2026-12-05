@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.lastwave.app.ui.support

import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lastwave.app.R
import com.lastwave.app.data.support.SupportPromptAction
import com.lastwave.app.data.support.SupportPromptLimits
import com.lastwave.app.ui.common.ExpressiveMotion
import com.lastwave.app.ui.settings.startActivitySafely
import kotlinx.coroutines.delay
import kotlin.math.ceil

@Composable
internal fun SupportCard(
    shownAtElapsedMs: Long,
    onDismiss: () -> Unit,
    onOptOut: () -> Unit,
    onAction: (SupportPromptAction) -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.primary,
) {
    val context = LocalContext.current
    val motion = rememberSupportMotionEnabled()
    var donating by rememberSaveable(shownAtElapsedMs) { mutableStateOf(false) }
    BackHandler { if (donating) donating = false else onDismiss() }
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    val scheme = MaterialTheme.colorScheme
    val openLink: (String) -> Unit = { url ->
        if (!startActivitySafely(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)))) {
            Toast.makeText(context, R.string.toast_no_browser_plain, Toast.LENGTH_SHORT).show()
        }
    }
    Surface(modifier, shape = RoundedCornerShape(32.dp), color = scheme.surfaceContainerHigh) {
        BoxWithConstraints(Modifier.background(Brush.verticalGradient(listOf(lerp(scheme.surfaceContainerHigh, accent, 0.12f), scheme.surfaceContainerHigh)))) {
            val compact = maxHeight < 380.dp
            val stackButtons = maxWidth < 320.dp || LocalDensity.current.fontScale > 1.2f
            SupportBackdrop(accent, motion)
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (donating) {
                        IconButton(onClick = { donating = false }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.support_back), modifier = Modifier.size(20.dp))
                        }
                    }
                    Text(stringResource(if (donating) R.string.support_title else R.string.support_eyebrow), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
                    SupportCloseButton(shownAtElapsedMs, onDismiss)
                }
                AnimatedContent(
                    targetState = donating,
                    modifier = Modifier.weight(1f),
                    transitionSpec = {
                        (slideInHorizontally(ExpressiveMotion.spatialDefault()) { it * direction / 5 } + fadeIn(ExpressiveMotion.effectsDefault())) togetherWith
                            (slideOutHorizontally(ExpressiveMotion.spatialDefault()) { -it * direction / 5 } + fadeOut(ExpressiveMotion.effectsDefault()))
                    },
                    label = "supportOptions",
                ) { showDonationOptions ->
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp)) {
                        if (showDonationOptions) {
                            Text(stringResource(R.string.support_donate_title), style = MaterialTheme.typography.headlineMedium)
                            Text(stringResource(R.string.support_donate_body), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                            DonationOptions(openLink)
                        } else {
                            if (!compact) StaggeredSupportItem(0, motion) { SupportHero(motion) }
                            StaggeredSupportItem(1, motion) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                    if (compact) SupportHero(motion)
                                    Text(stringResource(R.string.support_headline), style = (if (compact) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium).copy(fontWeight = FontWeight.Bold))
                                }
                            }
                            StaggeredSupportItem(2, motion) {
                                Text(stringResource(R.string.support_body), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                if (!donating) StaggeredSupportItem(3, motion) {
                    FlowRow(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = if (stackButtons) 1 else 2) {
                        Button(onClick = { onAction(SupportPromptAction.DONATE); donating = true }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)) {
                            Icon(Icons.Rounded.FavoriteBorder, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.support_donate))
                        }
                        FilledTonalButton(onClick = { onAction(SupportPromptAction.STAR); openLink(SupportLinks.GITHUB_REPO_URL) }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)) {
                            Icon(Icons.Rounded.StarOutline, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.support_star))
                        }
                    }
                }
                TextButton(onClick = onOptOut, modifier = Modifier.align(Alignment.End).padding(end = 8.dp), contentPadding = PaddingValues(horizontal = 12.dp)) {
                    Text(stringResource(R.string.support_opt_out), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant.copy(alpha = 0.7f))
                }
            }
        }
    }
}

@Composable
internal fun SupportCompactCard(
    shownAtElapsedMs: Long,
    onExpand: () -> Unit,
    onDismiss: () -> Unit,
    onOptOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(onClick = onExpand, modifier = modifier, shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, tonalElevation = 6.dp) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_lastwave_logo_mono), null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.support_title), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.support_eyebrow), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                SupportCloseButton(shownAtElapsedMs, onDismiss)
            }
            TextButton(onClick = onExpand, contentPadding = PaddingValues(horizontal = 0.dp)) {
                Text(stringResource(R.string.support_expand), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(18.dp))
            }
            TextButton(onClick = onOptOut, modifier = Modifier.align(Alignment.End), contentPadding = PaddingValues(horizontal = 8.dp)) {
                Text(stringResource(R.string.support_opt_out), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
            }
        }
    }
}

@Composable
private fun SupportHero(motion: Boolean) {
    val breath = if (motion) {
        val transition = rememberInfiniteTransition(label = "supportLogo")
        val value by transition.animateFloat(-1f, 1f, infiniteRepeatable(tween(4_800, easing = LinearEasing), RepeatMode.Reverse), label = "supportBreath")
        value
    } else 0f
    Box(
        Modifier.size(64.dp).graphicsLayer { rotationZ = breath * 4f; scaleX = 1f + breath * 0.035f; scaleY = scaleX }
            .clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(R.drawable.ic_lastwave_logo_mono), null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
private fun SupportBackdrop(accent: Color, motion: Boolean) {
    val drift = if (motion) {
        val transition = rememberInfiniteTransition(label = "supportBackdrop")
        val value by transition.animateFloat(-1f, 1f, infiniteRepeatable(tween(24_000, easing = LinearEasing), RepeatMode.Reverse), label = "supportDrift")
        value
    } else 0f
    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(32.dp)).clearAndSetSemantics {}) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
            repeat(3) { row ->
                Text(
                    stringResource(R.string.support_background_word),
                    Modifier.wrapContentWidth(unbounded = true).graphicsLayer { translationX = (drift * 64.dp.toPx() - 48.dp.toPx()) * if (row % 2 == 0) 1 else -1; rotationZ = -8f },
                    color = accent.copy(alpha = 0.045f),
                    style = MaterialTheme.typography.displayLarge.copy(fontSize = 88.sp, fontWeight = FontWeight.Black),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun StaggeredSupportItem(index: Int, motion: Boolean, content: @Composable () -> Unit) {
    var visible by remember { mutableStateOf(!motion) }
    LaunchedEffect(motion) {
        if (motion) delay(index * 60L)
        visible = true
    }
    val entrance by animateFloatAsState(if (visible) 1f else 0f, ExpressiveMotion.spatialDefault(), label = "supportEntrance")
    Box(Modifier.graphicsLayer { alpha = entrance.coerceIn(0f, 1f); translationY = (1f - entrance) * 12.dp.toPx() }) { content() }
}

@Composable
private fun DonationOptions(openLink: (String) -> Unit) {
    var cryptoExpanded by rememberSaveable { mutableStateOf(false) }
    DonationRow(Icons.Rounded.Coffee, stringResource(R.string.support_chai)) { openLink(SupportLinks.BUY_ME_A_CHAI_URL) }
    DonationRow(Icons.Rounded.Coffee, stringResource(R.string.support_coffee)) { openLink(SupportLinks.BUY_ME_A_COFFEE_URL) }
    FilledTonalButton(onClick = { cryptoExpanded = !cryptoExpanded }, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
        Icon(Icons.Rounded.Payments, null, Modifier.size(20.dp))
        Text(stringResource(R.string.support_crypto), Modifier.weight(1f).padding(horizontal = 12.dp))
        Icon(if (cryptoExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, Modifier.size(20.dp))
    }
    AnimatedVisibility(cryptoExpanded, enter = fadeIn(ExpressiveMotion.effectsDefault()) + slideInVertically(ExpressiveMotion.spatialDefault()) { -it / 8 }, exit = fadeOut(ExpressiveMotion.effectsDefault())) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.support_crypto_network_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SupportLinks.usdtNetworks.forEach { CryptoAddress(it) }
        }
    }
}

@Composable
private fun DonationRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
        Icon(icon, null, Modifier.size(20.dp))
        Text(title, Modifier.weight(1f).padding(horizontal = 12.dp))
        Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(20.dp))
    }
}

@Composable
private fun CryptoAddress(network: SupportLinks.CryptoNetwork) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val name = stringResource(network.network)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.support_usdt_network, name), style = MaterialTheme.typography.titleSmall)
            SelectionContainer {
                Text(network.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        IconButton(onClick = {
            clipboard.setText(AnnotatedString(network.address))
            Toast.makeText(context, R.string.support_copied, Toast.LENGTH_SHORT).show()
        }, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Rounded.ContentCopy, stringResource(R.string.support_copy_address, name), Modifier.size(20.dp))
        }
    }
}

@Composable
private fun SupportCloseButton(shownAtElapsedMs: Long, onDismiss: () -> Unit) {
    var progress by remember(shownAtElapsedMs) { mutableFloatStateOf(((SystemClock.elapsedRealtime() - shownAtElapsedMs).toFloat() / SupportPromptLimits.CLOSE_DELAY_MS).coerceIn(0f, 1f)) }
    LaunchedEffect(shownAtElapsedMs) {
        while (progress < 1f) {
            progress = ((SystemClock.elapsedRealtime() - shownAtElapsedMs).toFloat() / SupportPromptLimits.CLOSE_DELAY_MS).coerceIn(0f, 1f)
            withFrameNanos { }
        }
    }
    val remaining = ceil((1f - progress) * SupportPromptLimits.CLOSE_DELAY_MS / 1_000f).toInt()
    val countdown = pluralStringResource(R.plurals.support_close_countdown, remaining, remaining)
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(32.dp).clearAndSetSemantics {}) {
            val stroke = 1.5.dp.toPx()
            drawCircle(scheme.onSurfaceVariant.copy(alpha = 0.14f), style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
            drawArc(scheme.primary, -90f, progress * 360f, useCenter = false, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = StrokeCap.Round))
        }
        IconButton(onClick = onDismiss, enabled = progress >= 1f, modifier = Modifier.size(48.dp).semantics { if (remaining > 0) stateDescription = countdown }) {
            Icon(Icons.Rounded.Close, stringResource(R.string.support_close), Modifier.size(16.dp))
        }
    }
}

@Composable
internal fun rememberSupportMotionEnabled(): Boolean {
    val resolver = LocalContext.current.contentResolver
    fun enabled() = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    var motion by remember(resolver) { mutableStateOf(enabled()) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { motion = enabled() }
        }
        resolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return motion
}
