@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.lastwave.app.ui.support

import com.lastwave.app.ui.skin.SkinCornerShape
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
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.heightIn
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
import com.lastwave.app.ui.theme.ThemedButton as Button
import com.lastwave.app.ui.theme.ThemedFilledTonalButton as FilledTonalButton
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import com.lastwave.app.ui.theme.ThemedIconButton as IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.lastwave.app.ui.theme.ThemedTextButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.onSizeChanged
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
import com.lastwave.app.ui.common.expressivePressScale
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
    Surface(modifier, shape = SkinCornerShape(32.dp), color = scheme.surfaceContainerHigh) {
        BoxWithConstraints(Modifier.background(Brush.linearGradient(listOf(lerp(scheme.surfaceContainerHigh, accent, 0.18f), scheme.surfaceContainerHigh, lerp(scheme.surfaceContainerHigh, scheme.tertiary, 0.08f))))) {
            val compact = maxHeight < 360.dp || LocalDensity.current.fontScale > 1.2f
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
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
                        if (showDonationOptions) {
                            Text(stringResource(R.string.support_donate_title), style = MaterialTheme.typography.headlineMedium)
                            Text(stringResource(R.string.support_donate_body), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                            DonationOptions(openLink)
                        } else {
                            if (!compact) StaggeredSupportItem(0, motion) { SupportHero(motion, accent = accent) }
                            StaggeredSupportItem(1, motion) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    if (compact) SupportHero(motion, Modifier.size(64.dp), accent)
                                    Text(
                                        stringResource(R.string.support_headline),
                                        modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.displaySmall.copy(
                                            fontSize = if (compact) 28.sp else 32.sp,
                                            lineHeight = if (compact) 30.sp else 35.sp,
                                            letterSpacing = (-0.8).sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            brush = Brush.linearGradient(listOf(scheme.onSurface, scheme.primary)),
                                        ),
                                    )
                                }
                            }
                            StaggeredSupportItem(2, motion) {
                                Text(stringResource(R.string.support_body), style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp), color = scheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                if (!donating) StaggeredSupportItem(3, motion) {
                    FlowRow(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = if (stackButtons) 1 else 2) {
                        val donateInteraction = remember { MutableInteractionSource() }
                        val starInteraction = remember { MutableInteractionSource() }
                        Button(onClick = { onAction(SupportPromptAction.DONATE); donating = true }, modifier = Modifier.weight(1f).heightIn(min = 48.dp).expressivePressScale(donateInteraction), interactionSource = donateInteraction, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)) {
                            Icon(Icons.Rounded.FavoriteBorder, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.support_donate))
                        }
                        FilledTonalButton(onClick = { onAction(SupportPromptAction.STAR); openLink(SupportLinks.GITHUB_REPO_URL) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp).expressivePressScale(starInteraction), interactionSource = starInteraction, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)) {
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
    val scheme = MaterialTheme.colorScheme
    val motion = rememberSupportMotionEnabled()
    Surface(onClick = onExpand, modifier = modifier, shape = SkinCornerShape(28.dp), color = scheme.surfaceContainerHigh, tonalElevation = 6.dp) {
        Column(Modifier.background(Brush.linearGradient(listOf(scheme.primaryContainer.copy(alpha = 0.5f), scheme.surfaceContainerHigh))).padding(start = 16.dp, end = 8.dp, top = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SupportHero(motion, Modifier.size(48.dp))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.support_title), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    Text(stringResource(R.string.support_eyebrow), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
                SupportCloseButton(shownAtElapsedMs, onDismiss)
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onExpand, contentPadding = PaddingValues(horizontal = 0.dp)) {
                    Text(stringResource(R.string.support_expand_short), style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(16.dp))
                }
                TextButton(onClick = onOptOut, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text(stringResource(R.string.support_opt_out), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant.copy(alpha = 0.7f))
                }
            }
        }
    }
}

@Composable
private fun SupportHero(
    motion: Boolean,
    modifier: Modifier = Modifier.size(88.dp),
    accent: Color = MaterialTheme.colorScheme.primary,
) {
    val breath = if (motion) {
        val transition = rememberInfiniteTransition(label = "supportLogo")
        transition.animateFloat(-1f, 1f, infiniteRepeatable(tween(3_600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "supportBreath")
    } else rememberUpdatedState(0f)
    val orbit = if (motion) {
        val transition = rememberInfiniteTransition(label = "supportOrbit")
        transition.animateFloat(0f, 360f, infiniteRepeatable(tween(24_000, easing = LinearEasing)), label = "supportOrbitAngle")
    } else rememberUpdatedState(0f)
    val primary = MaterialTheme.colorScheme.primary
    val companion = MaterialTheme.colorScheme.tertiary
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().clearAndSetSemantics {}) {
            val radius = size.minDimension / 2f
            drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.28f), accent.copy(alpha = 0f)), radius = radius), radius * (0.94f + breath.value * 0.06f))
            rotate(orbit.value) {
                val inset = radius * 0.12f
                drawArc(primary.copy(alpha = 0.35f), 15f, 235f, false, Offset(inset, inset), Size(size.width - inset * 2, size.height - inset * 2), style = Stroke(1.dp.toPx(), cap = StrokeCap.Round))
                drawCircle(companion, 2.5.dp.toPx(), Offset(center.x, inset))
            }
        }
        Icon(
            painterResource(R.drawable.ic_lastwave_logo_mono), null,
            Modifier.fillMaxSize(0.60f).graphicsLayer {
                rotationZ = breath.value * 5f
                scaleX = 1f + breath.value * 0.045f
                scaleY = scaleX
            },
            tint = primary,
        )
    }
}

@Composable
private fun SupportBackdrop(accent: Color, motion: Boolean) {
    val drift = if (motion) {
        val transition = rememberInfiniteTransition(label = "supportBackdrop")
        transition.animateFloat(0f, 1f, infiniteRepeatable(tween(48_000, easing = LinearEasing)), label = "supportDrift")
    } else rememberUpdatedState(0f)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(Modifier.fillMaxSize().clip(SkinCornerShape(32.dp)).clearAndSetSemantics {}) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
            repeat(3) { row ->
                var wordWidth by remember { mutableIntStateOf(0) }
                Box(Modifier.fillMaxWidth().graphicsLayer { rotationZ = -10f }) {
                    Row(Modifier.wrapContentWidth(Alignment.Start, unbounded = true).graphicsLayer {
                        val phase = if (row % 2 == 0) drift.value else 1f - drift.value
                        translationX = wordWidth * phase * if (rtl) 1f else -1f
                    }) {
                        repeat(2) {
                            Text(
                                stringResource(R.string.support_background_word),
                                Modifier.onSizeChanged { wordWidth = it.width }.padding(end = 24.dp),
                                color = accent.copy(alpha = 0.075f),
                                style = MaterialTheme.typography.displayLarge.copy(fontSize = 92.sp, fontWeight = FontWeight.Black, letterSpacing = (-3).sp),
                                maxLines = 1, softWrap = false,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StaggeredSupportItem(index: Int, motion: Boolean, content: @Composable () -> Unit) {
    var visible by remember { mutableStateOf(!motion) }
    LaunchedEffect(motion) {
        if (motion) delay(index * 80L)
        visible = true
    }
    val entrance = animateFloatAsState(if (visible) 1f else 0f, ExpressiveMotion.spatialSlow(), label = "supportEntrance")
    Box(Modifier.graphicsLayer { alpha = entrance.value.coerceIn(0f, 1f); translationY = (1f - entrance.value) * 20.dp.toPx(); scaleX = 0.97f + entrance.value * 0.03f; scaleY = scaleX }) { content() }
}

@Composable
private fun DonationOptions(openLink: (String) -> Unit) {
    var cryptoExpanded by rememberSaveable { mutableStateOf(false) }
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
