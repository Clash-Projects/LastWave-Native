package com.lastwave.app.ui.theme

import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.border
import com.lastwave.app.ui.skin.SkinCornerShape
import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastFirstOrNull
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import io.github.fletchmckee.liquid.LiquidState
import io.github.fletchmckee.liquid.liquid
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.sign
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.kyant.backdrop.backdrops.layerBackdrop as nativeBackdrop

/** Which physical screen edge has its horizontal glass rim masked. */
enum class GlassEdge { Top, Bottom }

private val SideRimColor = Color.White.copy(alpha = 0.20f)
private val PressGlowColors = listOf(Color.White.copy(alpha = 0.18f), Color.Transparent)
private val HeaderSheenDark = Brush.verticalGradient(
    0f to Color.White.copy(alpha = 0.07f),
    0.55f to Color.Transparent,
)
private val HeaderSheenLight = Brush.verticalGradient(
    0f to Color.White.copy(alpha = 0.16f),
    0.55f to Color.Transparent,
)

@Volatile
private var cachedLowRamDevice: Boolean? = null

internal fun isLowRamDeviceCached(context: Context): Boolean {
    cachedLowRamDevice?.let { return it }
    val appCtx = context.applicationContext ?: context
    val am = runCatching { appCtx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager }.getOrNull()
    val lowRam = am?.isLowRamDevice == true
    cachedLowRamDevice = lowRam
    return lowRam
}

/**
 * Masks only the horizontal highlight at the phone's outer edge while retaining
 * the side rails and the inner edge of the glass surface.
 */
fun Modifier.hideGlassEdgeRim(edge: GlassEdge, backgroundColor: Color): Modifier =
    drawWithContent {
        drawContent()
        val edgeMask = 2.dp.toPx()
        // Mask the horizontal rim at the physical edge only.
        drawRect(
            color = backgroundColor,
            topLeft = Offset(0f, if (edge == GlassEdge.Top) 0f else size.height - edgeMask),
            size = Size(size.width, edgeMask),
        )
        // Keep both vertical rails and let them extend into screen content.
        val extension = 112.dp.toPx()
        val yStart = if (edge == GlassEdge.Top) 0f else -extension
        val yEnd = if (edge == GlassEdge.Top) size.height + extension else size.height
        val strokeWidth = 1.dp.toPx()
        drawLine(
            color = SideRimColor,
            start = Offset(0f, yStart),
            end = Offset(0f, yEnd),
            strokeWidth = strokeWidth,
        )
        drawLine(
            color = SideRimColor,
            start = Offset(size.width, yStart),
            end = Offset(size.width, yEnd),
            strokeWidth = strokeWidth,
        )
    }

/** Shared opt-in flag for Settings > Experimental > Liquid Glass. */
val LocalLiquidGlass = staticCompositionLocalOf { false }

/** Floating player controls keep the live media visible through the lens. */
val LocalLiquidGlassClearControls = staticCompositionLocalOf { false }

/** Moving media stays visible beneath glass without capturing every video frame. */
val LocalLiquidGlassMediaBackdrop = compositionLocalOf { false }

/** Shared toggle for classic Material 3 full-width bottom navigation bar. */
val LocalMd3NavBar = staticCompositionLocalOf { false }

/** Shared toggle for Kyant0 refractive liquid glass floating bottom tabs bar. */
val LocalLiquidTabsNavBar = staticCompositionLocalOf { false }

/** Background-only source for surfaces inside the captured scrolling content. */
// Dynamic: switched per route and per player state; static recomposed the whole subtree.
val LocalLiquidGlassBackdrop = compositionLocalOf<Backdrop?> { null }

/** Separate source for overlays; kept for call-site compat, same type as backdrop. */
val LocalLiquidGlassOverlayBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }

/** Content-brightness hint, kept for compat (native recipe does not need it). */
val LocalLiquidGlassContentBrightness = compositionLocalOf { 0f }

/** Typealiases for clean, unified Backdrop types (mirrors PlatformBackdrop). */
typealias LayerBackdrop = LayerBackdrop
typealias Backdrop = Backdrop

/** Factory matching Kyant0 Backdrop's official API.
 *
 *  NOTE: the Compose compiler forbids try/catch (and runCatching) around
 *  @Composable invocations, so this stays a direct passthrough. First-frame
 *  safety comes from the [isDeviceGlassCapable] gate at every call site,
 *  and any failure still lands in the crash-guard log + startup trail. */
@Composable
fun rememberLayerBackdrop(
    onDraw: androidx.compose.ui.graphics.drawscope.ContentDrawScope.() -> Unit = { drawContent() },
): LayerBackdrop? = com.kyant.backdrop.backdrops.rememberLayerBackdrop(onDraw = onDraw)

/** Marks a composable as the source layer that sibling glass surfaces refract. */
fun Modifier.layerBackdropCompat(backdrop: LayerBackdrop): Modifier = this.nativeBackdrop(backdrop)

/** Remember a backdrop that draws a flat color + content. */
@Composable
fun rememberBackdrop(color: Color): LayerBackdrop? =
    rememberLayerBackdrop {
        drawRect(color)
        drawContent()
    }

/**
 * Continuous-curvature squircle (G2 superellipse) implementing [CornerBasedShape].
 * Kept from LastWave so DockShape stays a CornerBasedShape (lens-compatible).
 */
class SquircleShape(
    topStart: CornerSize,
    topEnd: CornerSize,
    bottomEnd: CornerSize,
    bottomStart: CornerSize,
) : CornerBasedShape(topStart, topEnd, bottomEnd, bottomStart) {

    constructor(radius: Dp) : this(
        CornerSize(radius),
        CornerSize(radius),
        CornerSize(radius),
        CornerSize(radius),
    )

    constructor(percent: Int = 50) : this(
        CornerSize(percent),
        CornerSize(percent),
        CornerSize(percent),
        CornerSize(percent),
    )

    override fun copy(
        topStart: CornerSize,
        topEnd: CornerSize,
        bottomEnd: CornerSize,
        bottomStart: CornerSize,
    ): CornerBasedShape = SquircleShape(topStart, topEnd, bottomEnd, bottomStart)

    override fun createOutline(
        size: Size,
        topStart: Float,
        topEnd: Float,
        bottomEnd: Float,
        bottomStart: Float,
        layoutDirection: LayoutDirection,
    ): Outline {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return Outline.Rectangle(androidx.compose.ui.geometry.Rect.Zero)

        val isLtr = layoutDirection == LayoutDirection.Ltr
        val tl = if (isLtr) topStart else topEnd
        val tr = if (isLtr) topEnd else topStart
        val br = if (isLtr) bottomEnd else bottomStart
        val bl = if (isLtr) bottomStart else bottomEnd

        if (tl <= 0f && tr <= 0f && br <= 0f && bl <= 0f) {
            return Outline.Rectangle(androidx.compose.ui.geometry.Rect(0f, 0f, w, h))
        }

        val path = createSquirclePath(w, h, tl, tr, br, bl)
        return Outline.Generic(path)
    }
}

fun createSquirclePath(
    w: Float,
    h: Float,
    tlRadius: Float,
    trRadius: Float,
    brRadius: Float,
    blRadius: Float,
): Path {
    val path = Path()
    val maxRadius = minOf(w, h) / 2f
    val tl = tlRadius.coerceIn(0f, maxRadius)
    val tr = trRadius.coerceIn(0f, maxRadius)
    val br = brRadius.coerceIn(0f, maxRadius)
    val bl = blRadius.coerceIn(0f, maxRadius)

    val k = 1.528665f
    var lTl = tl * k
    var lTr = tr * k
    var lBr = br * k
    var lBl = bl * k

    val maxWTop = lTl + lTr
    if (maxWTop > w && maxWTop > 0f) {
        val scale = w / maxWTop
        lTl *= scale
        lTr *= scale
    }
    val maxWBottom = lBl + lBr
    if (maxWBottom > w && maxWBottom > 0f) {
        val scale = w / maxWBottom
        lBl *= scale
        lBr *= scale
    }
    val maxHLeft = lTl + lBl
    if (maxHLeft > h && maxHLeft > 0f) {
        val scale = h / maxHLeft
        lTl *= scale
        lBl *= scale
    }
    val maxHRight = lTr + lBr
    if (maxHRight > h && maxHRight > 0f) {
        val scale = h / maxHRight
        lTr *= scale
        lBr *= scale
    }

    path.moveTo(lTl, 0f)
    path.lineTo(w - lTr, 0f)
    if (lTr > 0.001f) {
        path.cubicTo(
            w - lTr * (1f - 0.712053f), 0f,
            w - lTr * (1f - 0.566789f), lTr * 0.030183f,
            w - lTr * (1f - 0.455953f), lTr * 0.087377f,
        )
        path.cubicTo(
            w - lTr * (1f - 0.345118f), lTr * 0.144571f,
            w - lTr * (1f - 0.242846f), lTr * 0.242846f,
            w - lTr * (1f - 0.144571f), lTr * 0.345118f,
        )
        path.cubicTo(
            w - lTr * (1f - 0.087377f), lTr * 0.455953f,
            w - lTr * 0.030183f, lTr * (1f - 0.566789f),
            w, lTr * (1f - 0.712053f),
        )
        path.lineTo(w, lTr)
    } else {
        path.lineTo(w, 0f)
        path.lineTo(w, lTr)
    }
    path.lineTo(w, h - lBr)
    if (lBr > 0.001f) {
        path.cubicTo(
            w, h - lBr * (1f - 0.712053f),
            w - lBr * 0.030183f, h - lBr * (1f - 0.566789f),
            w - lBr * 0.087377f, h - lBr * (1f - 0.455953f),
        )
        path.cubicTo(
            w - lBr * 0.144571f, h - lBr * (1f - 0.345118f),
            w - lBr * 0.242846f, h - lBr * (1f - 0.242846f),
            w - lBr * 0.345118f, h - lBr * (1f - 0.144571f),
        )
        path.cubicTo(
            w - lBr * 0.455953f, h - lBr * (1f - 0.087377f),
            w - lBr * (1f - 0.566789f), h - lBr * 0.030183f,
            w - lBr * (1f - 0.712053f), h,
        )
        path.lineTo(w - lBr, h)
    } else {
        path.lineTo(w, h)
        path.lineTo(w - lBr, h)
    }
    path.lineTo(lBl, h)
    if (lBl > 0.001f) {
        path.cubicTo(
            lBl * (1f - 0.712053f), h,
            lBl * (1f - 0.566789f), h - lBl * 0.030183f,
            lBl * (1f - 0.455953f), h - lBl * 0.087377f,
        )
        path.cubicTo(
            lBl * (1f - 0.345118f), h - lBl * 0.144571f,
            lBl * (1f - 0.242846f), h - lBl * 0.242846f,
            lBl * (1f - 0.144571f), h - lBl * 0.345118f,
        )
        path.cubicTo(
            lBl * (1f - 0.087377f), h - lBl * 0.455953f,
            lBl * 0.030183f, h - lBl * (1f - 0.566789f),
            0f, h - lBl * (1f - 0.712053f),
        )
        path.lineTo(0f, h - lBl)
    } else {
        path.lineTo(0f, h)
        path.lineTo(0f, h - lBl)
    }
    path.lineTo(0f, lTl)
    if (lTl > 0.001f) {
        path.cubicTo(
            0f, lTl * (1f - 0.712053f),
            lTl * 0.030183f, lTl * (1f - 0.566789f),
            lTl * 0.087377f, lTl * (1f - 0.455953f),
        )
        path.cubicTo(
            lTl * 0.144571f, lTl * (1f - 0.345118f),
            lTl * 0.242846f, lTl * (1f - 0.242846f),
            lTl * 0.345118f, lTl * (1f - 0.144571f),
        )
        path.cubicTo(
            lTl * 0.455953f, lTl * (1f - 0.087377f),
            lTl * (1f - 0.566789f), lTl * 0.030183f,
            lTl * (1f - 0.712053f), 0f,
        )
        path.lineTo(lTl, 0f)
    } else {
        path.lineTo(0f, 0f)
        path.lineTo(lTl, 0f)
    }
    path.close()
    return path
}

/** Keeps glass inside Material's visual bounds while retaining its outer touch target. */
@Composable
fun LiquidGlassSurface(
    onClick: () -> Unit,
    glassModifier: Modifier,
    modifier: Modifier = Modifier,
    shape: Shape = RectangleShape,
    color: Color = MaterialTheme.colorScheme.surface,
    contentColor: Color = contentColorFor(color),
    tonalElevation: Dp = 0.dp,
    shadowElevation: Dp = 0.dp,
    border: BorderStroke? = null,
    interactionSource: MutableInteractionSource? = null,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = shape,
        color = color,
        contentColor = contentColor,
        tonalElevation = tonalElevation,
        shadowElevation = shadowElevation,
        border = border,
        interactionSource = interactionSource,
        enabled = enabled,
    ) {
        Box(
            modifier = Modifier.fillMaxSize().then(glassModifier),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}

// ── Interactive liquid glass core ──────────────────────────────────────────────
// No custom RuntimeShader, no ambient infiniteTransition, no haptics,
// no progressive blur or chromatic dispersion over moving media.
// Effect stack is drawInteractiveGlass.

@Composable
fun isDeviceGlassCapable(): Boolean {
    val view = LocalView.current
    if (view.isInEditMode) return false
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
    if (!view.isHardwareAccelerated) return false
    val context = LocalContext.current
    if (isLowRamDeviceCached(context)) return false
    return true
}

@Composable
fun isLiquidGlassBackdropSupported(): Boolean =
    LocalLiquidGlass.current && isDeviceGlassCapable()

@Composable
fun Modifier.liquidGlassSource(
    backdrop: LayerBackdrop?,
): Modifier {
    if (backdrop == null) return this
    if (!isLiquidGlassBackdropSupported()) return this
    return this.layerBackdrop(backdrop)
}

@Composable
fun liquidGlassContainerColor(
    color: Color,
    enabled: Boolean = LocalLiquidGlass.current,
    backdrop: Backdrop? = LocalLiquidGlassBackdrop.current,
): Color = if (enabled && isLiquidGlassBackdropSupported() && backdrop != null) {
    if (!LocalLiquidGlassClearControls.current && color.isSpecified && color.alpha < 0.95f) color else Color.Transparent
} else color

@Composable
fun isLiquidGlassEnabled(): Boolean = LocalLiquidGlass.current

/**
 * Press/hold state holder for a single liquid-glass surface.
 * Responsive GlassInteraction: spring press 0→1,
 * observe-only drag so wrapped clicks keep working.
 */
class GlassInteraction(
    private val animationScope: CoroutineScope,
) {
    private val pressSpec = spring(dampingRatio = 0.5f, stiffness = 300f, visibilityThreshold = 0.001f)
    private val pressAnimation = Animatable(0f, 0.001f)

    /** 0f at rest, animating to 1f while pressed. Read in draw/effect/layer blocks. */
    val pressProgress: Float get() = pressAnimation.value

    /** Local-space touch point used as the centre of the press glow. */
    var touchPosition by mutableStateOf(Offset.Zero)
        private set

    suspend fun detectPress(pointer: PointerInputScope) =
        with(pointer) {
            inspectDragGestures(
                onDragStart = { down ->
                    touchPosition = down.position
                    animationScope.launch { pressAnimation.animateTo(1f, pressSpec) }
                },
                onDragEnd = { animationScope.launch { pressAnimation.animateTo(0f, pressSpec) } },
                onDragCancel = { animationScope.launch { pressAnimation.animateTo(0f, pressSpec) } },
            ) { change, _ ->
                touchPosition = change.position
            }
        }
}

@Composable
fun rememberGlassInteraction(): GlassInteraction {
    val scope = rememberCoroutineScope()
    return remember(scope) { GlassInteraction(scope) }
}

/**
 * Shared frosted-glass recipe. Single source of truth for every liquid-glass
 * surface: nav bar, dock, FAB, mini-player, player controls, pills and icon
 * buttons all funnel through [drawInteractiveGlass], so the frost level is
 * defined here once and cannot drift between the two [liquidGlass] overloads.
 */
private object GlassRecipe {
    const val BLUR_BASE_DP = 12f
    const val BLUR_BRIGHT_DP = 20f
    const val BLUR_DARK_DP = 6f

    const val BRIGHTNESS = 0.05f
    const val CONTRAST = 1f
    const val SATURATION = 1.1f

    const val LENS_DIVISOR = 6f

    const val MIN_SCRIM = 0.18f
    const val MAX_SCRIM = 0.56f

    const val PRESS_BLUR_DP = 2f
}

/**
 * Interactive liquid glass drawing modifier.
 * Element MUST be a sibling of the backdrop source, never inside it.
 */
fun Modifier.drawInteractiveGlass(
    isDark: Boolean,
    backdrop: Backdrop,
    luminanceAnimation: Float,
    shape: Shape,
    interaction: GlassInteraction?,
    pressedScale: Float = 1.12f,
    highlight: Highlight = Highlight.Default,
    blurScale: Float = 1f,
    minScrim: Float = GlassRecipe.MIN_SCRIM,
    maxScrim: Float = GlassRecipe.MAX_SCRIM,
    chromaticAberration: Boolean = false,
    backdropAlpha: Float = 1f,
    shadow: Shadow? = Shadow.Default,
): Modifier {
    val safeShape = lensSafeGlassShape(shape)
    val baseScrim = if (isDark) Color.Black else Color.White
    return this
        .drawBackdrop(
            backdrop = backdrop,
            shape = { safeShape },
            highlight = { highlight },
            shadow = shadow?.let { { it } },
            effects = {
                val press = interaction?.pressProgress ?: 0f
                colorControls(
                    brightness = GlassRecipe.BRIGHTNESS,
                    contrast = GlassRecipe.CONTRAST,
                    saturation = GlassRecipe.SATURATION,
                )
                val baseBlurPx = if (luminanceAnimation == 0.5f) {
                    GlassRecipe.BLUR_BASE_DP.dp.toPx()
                } else {
                    val l = (luminanceAnimation * 2f - 1f).let { sign(it) * it * it }
                    if (l > 0f) {
                        lerp(GlassRecipe.BLUR_BASE_DP.dp.toPx(), GlassRecipe.BLUR_BRIGHT_DP.dp.toPx(), l)
                    } else {
                        lerp(GlassRecipe.BLUR_BASE_DP.dp.toPx(), GlassRecipe.BLUR_DARK_DP.dp.toPx(), -l)
                    }
                }
                val pressBlurPx = if (press > 0f) GlassRecipe.PRESS_BLUR_DP.dp.toPx() * press else 0f
                blur(baseBlurPx * blurScale + pressBlurPx)
                lens(
                    size.minDimension / GlassRecipe.LENS_DIVISOR + pressBlurPx,
                    size.minDimension / 2f,
                    depthEffect = false,
                    chromaticAberration = chromaticAberration,
                )
            },
            onDrawBackdrop = { drawBackdrop ->
                drawBackdrop()
                if (backdropAlpha < 1f) {
                    // This dedicated layer contains only the sampled backdrop, never the icons.
                    drawRect(
                        color = Color.White.copy(alpha = backdropAlpha),
                        topLeft = Offset(-size.width, -size.height),
                        size = Size(size.width * 3f, size.height * 3f),
                        blendMode = BlendMode.DstIn,
                    )
                }
            },
            onDrawSurface = {
                val darken = lerp(minScrim, maxScrim, ((luminanceAnimation - 0.3f) / 0.5f).coerceIn(0f, 1f))
                drawRect(baseScrim.copy(alpha = darken))
                val press = interaction?.pressProgress ?: 0f
                if (press > 0f) {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = PressGlowColors,
                            center = interaction?.touchPosition ?: Offset(size.width / 2f, size.height / 2f),
                            radius = size.minDimension * 1.2f,
                        ),
                        alpha = press,
                        blendMode = BlendMode.Plus,
                    )
                }
            },
            layerBlock =
                if (interaction != null) {
                    {
                        val scale = lerp(1f, pressedScale, interaction.pressProgress)
                        scaleX = scale
                        scaleY = scale
                    }
                } else {
                    null
                },
        ).then(
            if (interaction != null) {
                Modifier.pointerInput(interaction) { interaction.detectPress(this) }
            } else {
                Modifier
            },
        )
}

/**
 * Top app bar glass. The pill recipe above is tuned for small floating
 * controls (heavy 18-56% scrim, press scaling); stretched across a
 * full-width bar it read as a flat tinted slab. Bars want what iOS/visionOS
 * bars do: a deep frost so text stays legible over busy covers, boosted
 * saturation so the colours behind glow through (vibrancy), a light tint
 * instead of a scrim, a soft sheen on top and a thin bright rim along the
 * curved bottom edge, plus a gentle lens so that edge bends the content
 * passing under it. Static: no pointer input, no animation, no per-frame
 * state, so it costs one blur pass like the nav bar.
 *
 * Element MUST be a sibling of the backdrop source, never inside it.
 */
@Composable
fun Modifier.headerLiquidGlass(
    backdrop: Backdrop,
    shape: Shape,
): Modifier {
    if (!LocalLiquidGlass.current || !isLiquidGlassBackdropSupported()) return this
    val isDark = LocalIsDarkTheme.current
    val safeShape = remember(shape) { lensSafeGlassShape(shape) }
    val tintColor = remember(isDark) {
        (if (isDark) Color.Black else Color.White).copy(
            alpha = if (isDark) HeaderGlassRecipe.TINT_DARK else HeaderGlassRecipe.TINT_LIGHT,
        )
    }
    val sheenBrush = if (isDark) HeaderSheenDark else HeaderSheenLight
    return this.drawBackdrop(
        backdrop = backdrop,
        shape = { safeShape },
        highlight = { HeaderGlassRecipe.RIM },
        effects = {
            colorControls(
                brightness = if (isDark) HeaderGlassRecipe.BRIGHTNESS_DARK else HeaderGlassRecipe.BRIGHTNESS_LIGHT,
                contrast = 1f,
                saturation = HeaderGlassRecipe.SATURATION,
            )
            blur(HeaderGlassRecipe.BLUR_DP.dp.toPx())
            lens(
                HeaderGlassRecipe.LENS_HEIGHT_DP.dp.toPx().coerceAtMost(size.minDimension / 3f),
                HeaderGlassRecipe.LENS_AMOUNT_DP.dp.toPx().coerceAtMost(size.minDimension / 2f),
                false,
            )
        },
        onDrawBackdrop = { drawBackdrop -> drawBackdrop() },
        onDrawSurface = {
            drawRect(tintColor)
            // Sheen: light catching the top of the pane.
            drawRect(brush = sheenBrush)
        },
    )
}

private object HeaderGlassRecipe {
    const val BLUR_DP = 24f
    const val SATURATION = 1.6f
    const val BRIGHTNESS_DARK = 0f
    const val BRIGHTNESS_LIGHT = 0.04f
    const val TINT_DARK = 0.30f
    const val TINT_LIGHT = 0.46f
    const val LENS_HEIGHT_DP = 14f
    const val LENS_AMOUNT_DP = 28f
    val RIM = Highlight(width = 1.dp)
}

/**
 * Translucent rail tint used by the floating navigation bar's frosted glass section.
 */
internal fun navigationRailTint(
    isDark: Boolean,
    alpha: Float = if (isDark) 0.32f else 0.30f,
): Color = if (isDark) Color(0xFF111319).copy(alpha = alpha) else Color.White.copy(alpha = alpha)

/**
 * Frosted liquid-glass recipe shared between the floating navigation bar's frosted rail
 * (behind Stats and Playlists) and Card 09 Glass Archive, powered by fletchmckee.liquid.
 */
internal fun Modifier.frostedNavigationGlass(
    state: LiquidState,
    shape: Shape = CircleShape,
    tint: Color,
    blurRadius: Dp = 12.dp,
    refraction: Float = 0.07f,
    curve: Float = 0.12f,
    edge: Float = 0.012f,
    saturation: Float = 1.1f,
    dispersion: Float = 0.01f,
    contrast: Float = 1f,
): Modifier = liquid(state) {
    this.shape = shape
    frost = blurRadius
    this.refraction = refraction
    this.curve = curve
    this.edge = edge
    this.saturation = saturation
    this.dispersion = dispersion
    this.contrast = contrast
    this.tint = tint
}

/**
 * lens-safe shape guard: kyant's lens effect (used by every interactive
 * glass surface) only accepts corner-based shapes — its SDF shader throws
 * "Only RoundedRectangularShape or CornerBasedShape is supported" for a
 * plain [RectangleShape], which took the render pass down with it (the
 * MD3 navigation bar's glass chrome). Square shapes map to a zero-radius
 * [RoundedCornerShape]: identical rectangle visuals, valid lens input.
 */
internal fun lensSafeGlassShape(shape: Shape): Shape =
    if (shape == RectangleShape) RoundedCornerShape(0.dp) else shape

/** Interactive liquidGlass: static surfaces use fixed mid-luminance. */
@Composable
fun Modifier.liquidGlass(
    backdrop: Backdrop,
    shape: Shape = CircleShape,
    interactive: Boolean = true,
    highlight: Highlight = Highlight.Default,
    forceDark: Boolean = false,
    clear: Boolean = false,
    mediaBackdrop: Boolean = false,
): Modifier {
    if (!LocalLiquidGlass.current) {
        return this
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.8f))
    }
    if (!isLiquidGlassBackdropSupported()) {
        return this
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.8f))
    }
    val isDark = forceDark || LocalIsDarkTheme.current
    val interaction = if (interactive) rememberGlassInteraction() else null
    return this.drawInteractiveGlass(
        isDark = isDark,
        backdrop = backdrop,
        luminanceAnimation = 0.5f,
        shape = shape,
        interaction = interaction,
        highlight = highlight,
        blurScale = if (clear) 0.45f else 1f,
        minScrim = if (clear) 0f else if (mediaBackdrop) 0.06f else GlassRecipe.MIN_SCRIM,
        maxScrim = if (clear) 0f else if (mediaBackdrop) 0.12f else GlassRecipe.MAX_SCRIM,
        chromaticAberration = false,
        // A translucent static lens lets video show through without re-blurring it every frame.
        backdropAlpha = if (mediaBackdrop) 0.18f else 1f,
        // The backdrop library adds its own black shadow even when Material elevation is zero.
        shadow = if (clear) null else Shadow.Default,
    )
}

/** Interactive liquidGlass overload for luminance-sampling surfaces (MiniPlayer, nav capsule). */
@Composable
fun Modifier.liquidGlass(
    backdrop: Backdrop,
    luminanceAnimation: Float,
    shape: Shape = CircleShape,
    interactive: Boolean = true,
    blurScale: Float = 1f,
    minScrim: Float = GlassRecipe.MIN_SCRIM,
    maxScrim: Float = GlassRecipe.MAX_SCRIM,
    forceDark: Boolean = false,
): Modifier {
    if (!LocalLiquidGlass.current || !isLiquidGlassBackdropSupported()) {
        return this
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.8f))
    }
    val isDark = forceDark || LocalIsDarkTheme.current
    val interaction = if (interactive) rememberGlassInteraction() else null
    return this.drawInteractiveGlass(
        isDark = isDark,
        backdrop = backdrop,
        luminanceAnimation = luminanceAnimation,
        shape = shape,
        interaction = interaction,
        pressedScale = 1.04f,
        blurScale = blurScale,
        minScrim = minScrim,
        maxScrim = maxScrim,
    )
}

@Composable
fun LiquidGlassContainer(
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    interactive: Boolean = true,
    highlight: Highlight = Highlight.Default,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit,
) {
    if (backdrop == null || !isLiquidGlassBackdropSupported()) {
        Box(
            modifier = modifier
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.8f)),
            contentAlignment = contentAlignment,
            content = content,
        )
        return
    }
    Box(
        modifier = modifier.liquidGlass(backdrop, shape, interactive, highlight),
        contentAlignment = contentAlignment,
        content = content,
    )
}

/** Floating action pill hosting icon buttons in a liquid glass shell. */
@Composable
fun LiquidGlassActionPill(
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
    shape: Shape = SkinCornerShape(24.dp),
    content: @Composable RowScope.() -> Unit,
) {
    if (backdrop == null || !isLiquidGlassBackdropSupported()) {
        Row(
            modifier = modifier
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.8f)),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
        return
    }
    Row(
        modifier = modifier.liquidGlass(backdrop, shape, true, Highlight.Default),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** LiquidGlassIconButton: ImageVector version, small circles use narrow highlight. */
@Composable
fun LiquidGlassIconButton(
    backdrop: Backdrop?,
    imageVector: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.size(48.dp),
    shape: Shape = CircleShape,
    tint: Color = Color.White,
    interactive: Boolean = true,
    highlight: Highlight = Highlight(width = 1.dp),
) {
    LiquidGlassContainer(
        backdrop = backdrop,
        modifier = modifier,
        shape = shape,
        interactive = interactive,
        highlight = highlight,
    ) {
        Icon(
            imageVector = imageVector,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(24.dp).clickable(onClick = onClick),
        )
    }
}

/** Compat overload: Painter version (existing LastWave call sites). */
@Composable
fun LiquidGlassIconButton(
    backdrop: Backdrop?,
    painter: Painter,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.size(48.dp),
    shape: Shape = CircleShape,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    contentDescription: String? = null,
) {
    LiquidGlassContainer(
        backdrop = backdrop,
        modifier = modifier,
        shape = shape,
        interactive = true,
        highlight = Highlight(width = 1.dp),
    ) {
        Icon(
            painter = painter,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(24.dp).clickable(onClick = onClick),
        )
    }
}

// ── Compat shims: keep old symbols compiling, route to interactive liquid glass ──

/** Kept for call-site compat; values are ignored — recipe is fixed. */
enum class LiquidGlassPreset {
    BottomNavigation,
    MiniPlayer,
    PlayerControls,
    FloatingControls,
    Header,
    ModalSheet,
    ContextMenu,
    Overlay,
    Card,
}

private fun LiquidGlassPreset.isGlassTarget(): Boolean = when (this) {
    LiquidGlassPreset.BottomNavigation,
    LiquidGlassPreset.MiniPlayer,
    LiquidGlassPreset.PlayerControls,
    LiquidGlassPreset.FloatingControls,
    LiquidGlassPreset.Header -> true
    LiquidGlassPreset.ModalSheet,
    LiquidGlassPreset.ContextMenu,
    LiquidGlassPreset.Overlay,
    LiquidGlassPreset.Card -> false
}

/**
 * Compat shim: old liquidGlassChrome now delegates to drawInteractiveGlass
 * for allowed targets only; all other presets return unmodified (opaque fallback).
 */
@Composable
fun Modifier.liquidGlassChrome(
    shape: Shape,
    enabled: Boolean = true,
    preset: LiquidGlassPreset = LiquidGlassPreset.Card,
    backdrop: Backdrop? = LocalLiquidGlassBackdrop.current,
    interactionSource: MutableInteractionSource? = null,
    exportedBackdrop: LayerBackdrop? = null,
    ambientMotion: Boolean = LocalLiquidGlassMediaBackdrop.current,
    contentBrightness: Float = 0f,
    onPointerPosition: ((Offset?) -> Unit)? = null,
    forceDark: Boolean = false,
): Modifier {
    if (!enabled || !preset.isGlassTarget() || backdrop == null || !isLiquidGlassBackdropSupported()) {
        return this
    }
    val playerControls = preset == LiquidGlassPreset.PlayerControls ||
        preset == LiquidGlassPreset.FloatingControls
    val clear = LocalLiquidGlassClearControls.current && playerControls
    val shouldForceDark = forceDark || playerControls
    return this.liquidGlass(
        backdrop = backdrop,
        shape = shape,
        interactive = preset != LiquidGlassPreset.BottomNavigation && preset != LiquidGlassPreset.Header,
        highlight = Highlight.Default,
        forceDark = shouldForceDark,
        clear = clear,
        mediaBackdrop = playerControls && ambientMotion,
    )
}

/**
 * Crash-free stub: old BackdropBlur did a full-screen 36dp sibling blur inside
 * its own capture (self-capture loop). Now draws only a veil, no backdrop.
 */
@Composable
fun BackdropBlur(
    radius: Dp,
    modifier: Modifier = Modifier,
    veil: Color = Color.Unspecified,
    veilAlpha: Float = 0.74f,
    content: @Composable BoxScope.() -> Unit,
) {
    val resolvedVeil = if (veil == Color.Unspecified) MaterialTheme.colorScheme.surface else veil
    Box(modifier) {
        Box(Modifier.matchParentSize(), content = content)
        Box(Modifier.matchParentSize().background(resolvedVeil.copy(alpha = veilAlpha)))
    }
}

/**
 * Observe-only drag/press recogniser (Kyant catalog DragGestureInspector).
 * Never consumes events, so glass reacts while wrapped buttons keep their taps.
 */
internal suspend fun PointerInputScope.inspectDragGestures(
    onDragStart: (down: PointerInputChange) -> Unit = {},
    onDragEnd: (change: PointerInputChange) -> Unit = {},
    onDragCancel: () -> Unit = {},
    onDrag: (change: PointerInputChange, dragAmount: Offset) -> Unit,
) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val down = awaitFirstDown(requireUnconsumed = false)
        onDragStart(down)
        onDrag(down, Offset.Zero)
        val upEvent = drag(
            pointerId = down.id,
            onDrag = { onDrag(it, it.positionChange()) },
        )
        if (upEvent == null) {
            onDragCancel()
        } else {
            onDragEnd(upEvent)
        }
    }
}

private suspend inline fun AwaitPointerEventScope.drag(
    pointerId: PointerId,
    onDrag: (PointerInputChange) -> Unit,
): PointerInputChange? {
    val isPointerUp = currentEvent.changes.fastFirstOrNull { it.id == pointerId }?.pressed != true
    if (isPointerUp) {
        return null
    }
    var pointer = pointerId
    while (true) {
        val change = awaitDragOrUp(pointer) ?: return null
        if (change.isConsumed) {
            return null
        }
        if (change.changedToUpIgnoreConsumed()) {
            return change
        }
        onDrag(change)
        pointer = change.id
    }
}

private suspend inline fun AwaitPointerEventScope.awaitDragOrUp(pointerId: PointerId): PointerInputChange? {
    var pointer = pointerId
    while (true) {
        val event = awaitPointerEvent()
        val dragEvent = event.changes.fastFirstOrNull { it.id == pointer } ?: return null
        if (dragEvent.changedToUpIgnoreConsumed()) {
            val otherDown = event.changes.fastFirstOrNull { it.pressed }
            if (otherDown == null) {
                return dragEvent
            } else {
                pointer = otherDown.id
            }
        } else {
            val hasDragged = dragEvent.previousPosition != dragEvent.position
            if (hasDragged) {
                return dragEvent
            }
        }
    }
}


// A sheet or popup lives in a separate window. Only sample the already recorded
// page/player, never the overlay's own layer. No gesture detector or idle animation.
@Composable
internal fun floatingBackdrop(): Backdrop? {
    if (!isLiquidGlassBackdropSupported()) return null
    return LocalLiquidGlassOverlayBackdrop.current ?: LocalLiquidGlassBackdrop.current
}

@Composable
internal fun Modifier.floatingGlass(
    shape: Shape,
    backdrop: Backdrop?,
    surface: Color = MaterialTheme.colorScheme.surfaceContainer,
): Modifier {
    if (backdrop == null) return this
    val dark = surface.luminance() < 0.35f
    val rim = if (dark) Color.White.copy(alpha = 0.15f) else Color.Black.copy(alpha = 0.09f)
    val tint = surface.copy(alpha = if (dark) 0.62f else 0.76f)
    val glassShape = remember(shape) { lensSafeGlassShape(shape) }
    return this.border(0.75.dp, rim, shape).drawBackdrop(
        backdrop = backdrop,
        shape = { glassShape },
        shadow = null,
        highlight = { HeaderGlassRecipe.RIM },
        effects = {
            colorControls(brightness = 0f, contrast = 1f, saturation = 1.12f)
            blur(18.dp.toPx())
            val edge = 5.dp.toPx().coerceAtMost(size.minDimension / 4f)
            if (edge > 0f) lens(edge, edge * 0.6f, depthEffect = false, chromaticAberration = false)
        },
        onDrawSurface = { drawRect(tint) },
    )
}
