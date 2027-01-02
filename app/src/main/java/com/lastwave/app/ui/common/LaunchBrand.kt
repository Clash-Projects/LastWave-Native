package com.lastwave.app.ui.common

import android.content.Intent
import android.os.Build
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toIntSize
import androidx.compose.ui.unit.toSize
import androidx.core.splashscreen.SplashScreenViewProvider
import com.lastwave.app.R
import com.lastwave.app.data.local.AppIcon
import kotlinx.coroutines.delay

@Stable
private class LaunchBrandState(val visible: MutableState<Boolean>) {
    var targetBounds by mutableStateOf<Rect?>(null)
}

private val LocalLaunchBrand = staticCompositionLocalOf<LaunchBrandState?> { null }

@Composable
internal fun launchBrandVisible(): Boolean = LocalLaunchBrand.current?.visible?.value == true

@Composable
private fun LastWaveLogo(
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
) {
    Icon(
        painter = painterResource(R.drawable.ic_header_logo),
        contentDescription = null,
        tint = tint,
        modifier = modifier,
    )
}

@Composable
internal fun LastWaveBrand(
    tint: Color = MaterialTheme.colorScheme.onSurface,
) {
    val launch = LocalLaunchBrand.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.semantics(mergeDescendants = true) { heading() },
    ) {
        LastWaveLogo(
            Modifier.size(36.dp)
                .onGloballyPositioned {
                    launch?.targetBounds = Rect(it.positionInWindow(), it.size.toSize())
                }
                .graphicsLayer { alpha = if (launch?.visible?.value == true) 0f else 1f },
            tint = tint,
        )
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineLarge.copy(
                fontSize = 28.sp,
                lineHeight = 36.sp,
                letterSpacing = (-0.5).sp,
            ),
            fontWeight = FontWeight.Bold,
            color = tint,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

// Evaluated once per onCreate. A new task can start in an existing process.
internal fun shouldAnimateLaunch(intent: Intent?, restored: Boolean) =
    !restored && intent?.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_LAUNCHER) &&
        intent.flags and (Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY or Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT) == 0

internal fun splashGlyphSize(width: Float, height: Float, limit: Float, sdk: Int): Float {
    // Android 12+ fits the vector's inner 2/3 inside the masked icon view.
    val viewport = if (sdk >= 31) 1.5f else 1f
    val side = minOf(width, height)
    return if (side > 0f && side.isFinite()) minOf(side * viewport / 2f, limit) else limit
}

private const val MorphDuration = 300
private const val FlightDuration = 500
private val MorphEnd = MorphDuration.toFloat() / (MorphDuration + FlightDuration)

private fun morphFraction(progress: Float) =
    FastOutSlowInEasing.transform((progress / MorphEnd).coerceIn(0f, 1f))

private fun flightFraction(progress: Float) =
    FastOutSlowInEasing.transform(((progress - MorphEnd) / (1f - MorphEnd)).coerceIn(0f, 1f))

@Composable
internal fun LaunchBrandHost(
    animate: Boolean,
    splash: SplashScreenViewProvider?,
    pending: Boolean,
    onHandoff: () -> Unit,
    appIcon: AppIcon,
    hasHeader: Boolean,
    content: @Composable () -> Unit,
) {
    val visible = remember { mutableStateOf(animate) }
    val launch = remember { LaunchBrandState(visible) }
    val progress = remember { Animatable(0f) }
    val background = MaterialTheme.colorScheme.background
    val splashBackground = colorResource(R.color.splash_background)
    val iconBackground = colorResource(appIcon.backgroundRes)
    val iconForeground = colorResource(appIcon.foregroundRes)
    val headerForeground = MaterialTheme.colorScheme.onSurface
    val glyph = painterResource(appIcon.logoRes)
    val landingGlyph = painterResource(R.drawable.ic_header_logo)
    val glyphLayer = rememberGraphicsLayer()
    val landingLayer = rememberGraphicsLayer()
    val splashIconSize = dimensionResource(androidx.core.splashscreen.R.dimen.splashscreen_icon_size_no_background)
    val initialGlyphSize = with(LocalDensity.current) { splashIconSize.toPx() / 2f }
    val home by rememberUpdatedState(hasHeader)
    var landOnHeader by remember { mutableStateOf(false) }
    var sourceBounds by remember { mutableStateOf<Rect?>(null) }
    var initialBounds by remember { mutableStateOf<Rect?>(null) }

    val removeSplash = remember(splash) {
        val removed = java.util.concurrent.atomic.AtomicBoolean()
        val release: () -> Unit = { if (removed.compareAndSet(false, true)) splash?.remove() }
        release
    }
    DisposableEffect(splash) {
        val provider = splash
        if (provider != null && visible.value && progress.value == 0f) {
            val icon = runCatching { provider.iconView }.getOrNull()
            if (icon != null && icon.width > 0 && icon.height > 0 && icon.scaleX > 0 && icon.scaleY > 0) {
                val location = IntArray(2)
                icon.getLocationInWindow(location)
                val glyphSize = splashGlyphSize(icon.width * icon.scaleX, icon.height * icon.scaleY, initialGlyphSize, Build.VERSION.SDK_INT)
                val center = Offset(
                    location[0] + icon.width * icon.scaleX / 2f,
                    location[1] + icon.height * icon.scaleY / 2f,
                )
                // ic_splash_logo puts the header glyph in the middle half of its viewport.
                initialBounds = Rect(
                    center - Offset(glyphSize / 2f, glyphSize / 2f),
                    Size(glyphSize, glyphSize),
                )
            }
        }
        onDispose { removeSplash() }
    }
    LaunchedEffect(pending, splash != null) {
        if (pending || !visible.value) return@LaunchedEffect
        try {
            // Draw the measured glyph under the platform view before removing that view.
            withFrameNanos { }
            withFrameNanos { }
            removeSplash()
            delay(50)
            // A restored tab or deep link may never place the Home logo. Launch must still finish.
            landOnHeader = home && launch.targetBounds != null
            progress.animateTo(1f, tween(MorphDuration + FlightDuration, easing = LinearEasing))
        } finally {
            visible.value = false
            onHandoff()
        }
    }

    CompositionLocalProvider(LocalLaunchBrand provides launch) {
        Box(Modifier.fillMaxSize()) {
            content()
            if (visible.value) {
                Box(
                    Modifier.fillMaxSize()
                        .drawBehind {
                            drawRect(
                                lerp(splashBackground, background, morphFraction(progress.value)),
                                alpha = 1f - flightFraction(progress.value),
                            )
                        }
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) awaitPointerEvent().changes.forEach { it.consume() }
                            }
                        },
                ) {
                    // Keep the source measurement outside the layers that move the artwork.
                    Box(
                        Modifier.align(Alignment.Center).size(192.dp).onGloballyPositioned {
                            val bounds = Rect(it.positionInWindow(), it.size.toSize())
                            // The platform may report an empty icon or skip the exit callback.
                            // Match its normalized viewport from the first frame in either case.
                            if (initialBounds == null) {
                                initialBounds = Rect(
                                    bounds.center - Offset(initialGlyphSize / 2f, initialGlyphSize / 2f),
                                    Size(initialGlyphSize, initialGlyphSize),
                                )
                            }
                            sourceBounds = Rect(
                                bounds.center - Offset(bounds.width / 4f, bounds.height / 4f),
                                bounds.size / 2f,
                            )
                        },
                    ) {
                        Box(
                            Modifier.matchParentSize().graphicsLayer {
                                val source = sourceBounds
                                val initial = initialBounds ?: source
                                if (source != null && initial != null) {
                                    translationX = initial.center.x - source.center.x
                                    translationY = initial.center.y - source.center.y
                                    scaleX = initial.width / source.width
                                    scaleY = initial.height / source.height
                                }
                                alpha = 1f - morphFraction(progress.value)
                            }.drawBehind {
                                // Match the circle in the system splash during the handoff.
                                drawCircle(
                                    iconBackground,
                                    radius = size.minDimension * 31f / 108f,
                                )
                            },
                        )
                        Box(
                            Modifier.fillMaxSize().graphicsLayer {
                                // The glyph occupies half the square viewport even before first layout.
                                scaleX = 0.5f
                                scaleY = 0.5f
                                val fraction = flightFraction(progress.value)
                                val source = sourceBounds
                                val initial = initialBounds ?: source
                                val target = launch.targetBounds
                                if (source != null && initial != null) {
                                    translationX = initial.center.x - source.center.x
                                    translationY = initial.center.y - source.center.y
                                    scaleX = initial.width / size.width
                                    scaleY = initial.height / size.height
                                    if (landOnHeader && target != null) {
                                        translationX += (target.center.x - initial.center.x) * fraction
                                        translationY += (target.center.y - initial.center.y) * fraction
                                        scaleX += (target.width - initial.width) / size.width * fraction
                                        scaleY += (target.height - initial.height) / size.height * fraction
                                    } else {
                                        alpha = 1f - fraction
                                    }
                                }
                            }.drawWithCache {
                                glyphLayer.record(this, layoutDirection, size.toIntSize()) {
                                    // Only the splash normalizes the custom marks' smaller ink bounds.
                                    // Match ic_splash_logo_* while keeping the launcher vectors intact.
                                    withTransform({
                                        if (appIcon != AppIcon.DEFAULT) {
                                            translate(-size.width * 0.736f / 108f, size.height * 0.984f / 108f)
                                            scale(1.086f, 1.086f)
                                        }
                                    }) { with(glyph) { draw(size) } }
                                }
                                landingLayer.record(this, layoutDirection, size.toIntSize()) {
                                    with(landingGlyph) { draw(size) }
                                }
                                onDrawBehind {
                                    glyphLayer.colorFilter = ColorFilter.tint(
                                        lerp(iconForeground, headerForeground, morphFraction(progress.value)),
                                    )
                                    val landing = if (landOnHeader) {
                                        ((flightFraction(progress.value) - 0.8f) * 5f).coerceIn(0f, 1f)
                                    } else 0f
                                    glyphLayer.alpha = 1f - landing
                                    drawLayer(glyphLayer)
                                    if (landing > 0f) {
                                        landingLayer.alpha = landing
                                        landingLayer.colorFilter = ColorFilter.tint(headerForeground)
                                        drawLayer(landingLayer)
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}
