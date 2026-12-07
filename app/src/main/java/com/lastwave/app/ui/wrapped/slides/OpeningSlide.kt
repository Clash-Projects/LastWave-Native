package com.lastwave.app.ui.wrapped.slides

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.FastOutSlowInEasing
import com.lastwave.app.ui.wrapped.animation.WrappedMotionSpec
import com.lastwave.app.ui.wrapped.animation.WrappedTimeMath
import com.lastwave.app.ui.wrapped.components.wrappedHeaderClearance
import com.lastwave.app.ui.wrapped.data.WrappedColors
import com.lastwave.app.ui.wrapped.data.WrappedMockData
import com.lastwave.app.ui.wrapped.data.WrappedStats
import com.lastwave.app.ui.wrapped.theme.PlayfairDisplayFont
import com.lastwave.app.ui.wrapped.theme.WrappedType
import kotlin.math.max
import kotlin.math.roundToInt

private val RibbonSegmentIndices = intArrayOf(-2, -1, 0, 1, 2)
private const val STRIDE_X = -0.76f
private const val STRIDE_Y = 0.284f

private object FeatheredRibbonCache {
    @Volatile
    private var cachedResId: Int = 0

    @Volatile
    private var cachedBitmap: ImageBitmap? = null

    fun get(context: Context, resId: Int): ImageBitmap {
        if (cachedResId == resId) {
            cachedBitmap?.let { return it }
        }
        synchronized(this) {
            if (cachedResId == resId) {
                cachedBitmap?.let { return it }
            }
            val src = BitmapFactory.decodeResource(context.resources, resId)
            val w = src.width
            val h = src.height
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(out)
            canvas.drawBitmap(src, 0f, 0f, null)

            val dstInPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            }
            dstInPaint.shader = LinearGradient(
                0f, 0f, w.toFloat(), 0f,
                intArrayOf(0x00000000, 0xFF000000.toInt(), 0xFF000000.toInt(), 0x00000000),
                floatArrayOf(0f, 0.24f, 0.76f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), dstInPaint)

            dstInPaint.shader = LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                intArrayOf(0x00000000, 0x00000000, 0xFF000000.toInt(), 0xFF000000.toInt(), 0x00000000, 0x00000000),
                floatArrayOf(0f, 0.04f, 0.16f, 0.84f, 0.96f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), dstInPaint)

            val imageBitmap = out.asImageBitmap()
            cachedResId = resId
            cachedBitmap = imageBitmap
            return imageBitmap
        }
    }
}

@Composable
fun OpeningSlide(
    stats: WrappedStats,
    totalSlides: Int,
    animated: Boolean,
    ambientAnimated: Boolean = animated,
    elapsedMsProvider: () -> Long = { 0L },
    ambientElapsedMsProvider: () -> Long = elapsedMsProvider,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val ribbonBitmap = remember(stats.opening.ribbonAlphaRes) {
        FeatheredRibbonCache.get(context, stats.opening.ribbonAlphaRes)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds(),
    ) {
        // Layer 1 & 2: Deep Oceanic Midnight atmospheric glow
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x99103B8C), Color(0x52142C40), Color.Transparent),
                    center = Offset(size.width * 0.78f, size.height * 0.24f),
                    radius = size.maxDimension * 0.62f,
                ),
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x6B244C60), Color(0x3D467D91), Color.Transparent),
                    center = Offset(size.width * 0.26f, size.height * 0.68f),
                    radius = size.maxDimension * 0.60f,
                ),
            )
        }

        // Layer 3: Continuous Oceanic Fluid Sculpture driven by shared pausable clock
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val t = elapsedMsProvider()
                    val ambT = ambientElapsedMsProvider()
                    val p = WrappedTimeMath.finiteProgress(t, 1800L, WrappedMotionSpec.EditorialEaseOut, animated = animated)
                    val rip = FastOutSlowInEasing.transform(
                        WrappedTimeMath.pingPongPhase(ambT, 9_500L, ambientAnimated, idlePhase = 0f),
                    )
                    alpha = p
                    val enterScale = 0.95f + 0.05f * p
                    val ripScaleY = 0.985f + (1.028f - 0.985f) * rip
                    scaleX = enterScale
                    scaleY = enterScale * ripScaleY
                    translationX = (1f - p) * (0.44f * size.width) - 0.025f * size.width * rip
                    translationY = (1f - p) * (-0.164f * size.height) + 0.012f * size.height * rip
                    transformOrigin = TransformOrigin.Center
                },
        ) {
            val viewW = size.width
            val viewH = size.height
            if (viewW <= 0f || viewH <= 0f) return@Canvas

            val streamPhase = WrappedTimeMath.linearLoopPhase(ambientElapsedMsProvider(), 17_000L, animated = ambientAnimated)
            val cropScale = max(viewW / ribbonBitmap.width, viewH / ribbonBitmap.height)
            val dstW = (ribbonBitmap.width * cropScale).roundToInt().coerceAtLeast(1)
            val dstH = (ribbonBitmap.height * cropScale).roundToInt().coerceAtLeast(1)
            val baseX = (viewW - dstW) * 0.5f
            val baseY = (viewH - dstH) * 0.5f
            val stepX = STRIDE_X * dstW
            val stepY = STRIDE_Y * dstH

            val shiftX1 = streamPhase * stepX
            val shiftY1 = streamPhase * stepY
            for (k in RibbonSegmentIndices) {
                drawImage(
                    image = ribbonBitmap,
                    dstOffset = IntOffset((baseX + k * stepX + shiftX1).roundToInt(), (baseY + k * stepY + shiftY1).roundToInt()),
                    dstSize = IntSize(dstW, dstH),
                    alpha = 0.92f,
                )
            }

            val causticPhase = (streamPhase + 0.05f) % 1f
            val shiftX2 = causticPhase * stepX
            val shiftY2 = causticPhase * stepY
            for (k in RibbonSegmentIndices) {
                drawImage(
                    image = ribbonBitmap,
                    dstOffset = IntOffset((baseX + k * stepX + shiftX2).roundToInt(), (baseY + k * stepY + shiftY2).roundToInt()),
                    dstSize = IntSize(dstW, dstH),
                    alpha = 0.36f,
                    blendMode = BlendMode.Screen,
                )
            }
        }

        // Layer 4: Stationary Readability Scrims
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x70080F1C), Color.Transparent),
                    center = Offset(size.width * 0.32f, size.height * 0.54f),
                    radius = size.maxDimension * 0.52f,
                ),
            )
            drawRect(
                brush = Brush.verticalGradient(
                    0.0f to Color(0x99080F1C),
                    0.35f to Color.Transparent,
                    0.72f to Color(0x28080F1C),
                    1.0f to Color(0xDE080F1C),
                ),
            )
        }

        // Foreground Copy & Masthead (persistent WrappedHeader renders above this clearance)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .wrappedHeaderClearance(),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Spacer(Modifier.height(1.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(24.dp)
                            .height(1.dp)
                            .background(WrappedColors.ArcticCyan),
                    )
                    Text(
                        text = "EXHIBITION 01 / ${WrappedMockData.slideOrder(totalSlides - 1)}",
                        style = WrappedType.monoSm.copy(letterSpacing = 1.8.sp),
                        color = WrappedColors.ArcticCyan,
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(
                        text = stats.opening.headline,
                        style = WrappedType.displayXlMobile,
                        color = WrappedColors.IridescentPlatinum,
                    )
                    Text(
                        text = stats.opening.subheadline,
                        style = WrappedType.displayMdMobile.copy(
                            fontFamily = PlayfairDisplayFont,
                            fontStyle = FontStyle.Italic,
                        ),
                        color = WrappedColors.ArcticCyan.copy(alpha = 0.95f),
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.navigationBars
                            .union(WindowInsets.displayCutout)
                            .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                    )
                    .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            ) {
                HorizontalDivider(color = WrappedColors.IridescentPlatinum.copy(alpha = 0.2f))
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stats.opening.archiveLabel.uppercase(),
                            style = WrappedType.monoSm.copy(letterSpacing = 1.6.sp),
                            color = WrappedColors.IridescentPlatinum.copy(alpha = 0.7f),
                        )
                        Text(
                            text = "Wrapped ${stats.year}",
                            style = WrappedType.displayXlMobile.copy(
                                fontFamily = PlayfairDisplayFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 36.sp,
                                lineHeight = 40.sp,
                                letterSpacing = (-0.9).sp,
                            ),
                            color = WrappedColors.IridescentPlatinum,
                        )
                    }

                    Row(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(role = Role.Button, onClick = onNext)
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "BEGIN",
                            style = WrappedType.monoSm.copy(letterSpacing = 1.6.sp),
                            color = WrappedColors.ArcticCyan,
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = "Begin story",
                            tint = WrappedColors.ArcticCyan,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            }
        }
    }
}
