package com.lastwave.app.ui.player

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Region
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.lastwave.app.ui.common.ExpressiveMotion
import com.lastwave.app.ui.common.LocalAmbientAnimationsActive
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

@Stable
internal class PlayerLikeMotion {
    var button by mutableStateOf<Offset?>(null)
    var buttonWidth by mutableFloatStateOf(0f)
    var artwork by mutableStateOf<Offset?>(null)
    var pauseTarget by mutableStateOf<Offset?>(null)
    var nextTarget by mutableStateOf<Offset?>(null)
    var unlikeTrigger by mutableIntStateOf(0)

    fun triggerUnlike() {
        unlikeTrigger++
    }
}

internal val LocalPlayerLikeMotion = staticCompositionLocalOf<PlayerLikeMotion?> { null }

@Composable
internal fun rememberPlayerReduceMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

@Composable
internal fun Modifier.playerLikeArtwork(): Modifier {
    val motion = LocalPlayerLikeMotion.current ?: return this
    return onGloballyPositioned { coordinates ->
        motion.artwork = coordinates.positionInRoot() +
            Offset(coordinates.size.width / 2f, coordinates.size.height / 2f)
    }
}

@Composable
internal fun Modifier.playerLikePauseTarget(): Modifier {
    val motion = LocalPlayerLikeMotion.current ?: return this
    return onGloballyPositioned { coordinates ->
        motion.pauseTarget = coordinates.positionInRoot() +
            Offset(coordinates.size.width / 2f, coordinates.size.height / 2f)
    }
}

@Composable
internal fun Modifier.playerLikeNextTarget(): Modifier {
    val motion = LocalPlayerLikeMotion.current ?: return this
    return onGloballyPositioned { coordinates ->
        motion.nextTarget = coordinates.positionInRoot() +
            Offset(coordinates.size.width / 2f, coordinates.size.height / 2f)
    }
}

@Composable
internal fun PlayerLikeAnimation(
    trigger: Int,
    trackKey: String,
    modifier: Modifier = Modifier,
    isOpen: Boolean = true,
) {
    val motion = LocalPlayerLikeMotion.current ?: return
    val initialTrigger = remember(trackKey) { trigger }
    val progress = remember(trackKey) { Animatable(1f) }
    val scale = remember(trackKey) { Animatable(1f) }
    var origin by remember(trackKey) { mutableStateOf(Offset.Zero) }
    var destination by remember(trackKey) { mutableStateOf(Offset.Zero) }
    var originScale by remember(trackKey) { mutableFloatStateOf(0.25f) }
    var overlayOrigin by remember { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current
    val iconPixels = with(density) { 88.dp.toPx() }
    val accent = MaterialTheme.colorScheme.primary
    val foreground = LocalPlayerForeground.current

    LaunchedEffect(trackKey, trigger) {
        if (trigger == initialTrigger) return@LaunchedEffect
        destination = motion.artwork ?: motion.button ?: return@LaunchedEffect
        origin = motion.button ?: destination
        originScale = (motion.buttonWidth * 0.52f / iconPixels).coerceIn(0.2f, 1f)
        progress.snapTo(0f)
        scale.snapTo(0.8f)
        coroutineScope {
            launch { scale.animateTo(1f, ExpressiveMotion.spatialSlow()) }
            progress.animateTo(1f, tween(1300, easing = LinearEasing))
        }
    }

    val ambientActive = LocalAmbientAnimationsActive.current
    val reduceMotion = rememberPlayerReduceMotion()
    val unlikeActive = isOpen && ambientActive && !reduceMotion
    val initialUnlikeTrigger = remember(trackKey) { motion.unlikeTrigger }
    val unlikeProgress = remember(trackKey) { Animatable(1f) }
    var unlikeEffect by remember(trackKey) { mutableStateOf<HeartbreakEffectData?>(null) }

    // Reusable native objects for zero-allocation frame drawing.
    val layerPaint = remember { Paint() }
    val heartBasePath = remember { Path() }
    val leftClipPath = remember { Path() }
    val rightClipPath = remember { Path() }
    val leftHalfPath = remember { Path() }
    val rightHalfPath = remember { Path() }
    val crackPath = remember { Path() }

    LaunchedEffect(trackKey, motion.unlikeTrigger, unlikeActive) {
        if (!unlikeActive) {
            unlikeProgress.snapTo(1f)
            unlikeEffect = null
            return@LaunchedEffect
        }
        if (motion.unlikeTrigger == initialUnlikeTrigger) return@LaunchedEffect
        val buttonOrigin = motion.button ?: return@LaunchedEffect
        val buttonWidth = motion.buttonWidth.takeIf { it > 0f } ?: with(density) { 48.dp.toPx() }
        val iconSizePx = buttonWidth * 0.52f
        val fallFallbackY = maxOf(buttonWidth * 3.1f, with(density) { 145.dp.toPx() })
        val measuredPause = motion.pauseTarget
        val measuredNext = motion.nextTarget
        val targetLiftY = buttonWidth * 0.14f
        val leftDest = Offset(
            x = minOf(measuredPause?.x ?: (buttonOrigin.x - maxOf(buttonWidth * 1.9f, with(density) { 90.dp.toPx() })), buttonOrigin.x - buttonWidth * 0.6f),
            y = (measuredPause?.y ?: (buttonOrigin.y + fallFallbackY)) - targetLiftY,
        )
        val rightDest = Offset(
            x = maxOf(measuredNext?.x ?: (buttonOrigin.x + maxOf(buttonWidth * 0.9f, with(density) { 44.dp.toPx() })), buttonOrigin.x + buttonWidth * 0.4f),
            y = (measuredNext?.y ?: (buttonOrigin.y + fallFallbackY)) - targetLiftY,
        )

        val rng = Random(System.nanoTime())
        buildHeartHalves(
            iconSizePx = iconSizePx,
            rng = rng,
            heartPath = heartBasePath,
            leftClipPath = leftClipPath,
            rightClipPath = rightClipPath,
            leftHalfPath = leftHalfPath,
            rightHalfPath = rightHalfPath,
            crackPath = crackPath,
        )
        val dpPx = with(density) { 1.dp.toPx() }
        unlikeEffect = HeartbreakEffectData(
            origin = buttonOrigin,
            leftDest = leftDest,
            rightDest = rightDest,
            iconSizePx = iconSizePx,
            initialGapPx = dpPx * 3.2f,
            arcPx = dpPx * 10f,
            crackStrokePx = dpPx * 1.3f,
            leftParticles = sampleDustParticles(leftHalfPath, iconSizePx, isRight = false, dpPx = dpPx, rng = rng),
            rightParticles = sampleDustParticles(rightHalfPath, iconSizePx, isRight = true, dpPx = dpPx, rng = rng),
        )
        unlikeProgress.snapTo(0f)
        unlikeProgress.animateTo(1f, tween(UNLIKE_TOTAL_MS, easing = LinearEasing))
        unlikeEffect = null
    }

    val likeActive = progress.value < 1f
    val heartbreakActive = unlikeProgress.value < 1f && unlikeEffect != null
    if (!likeActive && !heartbreakActive) return

    // Draw above the complete player so paths cannot be clipped by any button or artwork pane.
    Box(
        modifier.onGloballyPositioned { overlayOrigin = it.positionInRoot() },
        contentAlignment = AbsoluteAlignment.TopLeft,
    ) {
        if (heartbreakActive) {
            val data = unlikeEffect!!
            Canvas(Modifier.fillMaxSize()) {
                drawHeartbreakDisintegration(
                    elapsedMs = unlikeProgress.value * UNLIKE_TOTAL_MS,
                    data = data,
                    overlayOrigin = overlayOrigin,
                    heartColor = PlayerLikedColor,
                    leftHalfPath = leftHalfPath,
                    rightHalfPath = rightHalfPath,
                    crackPath = crackPath,
                    layerPaint = layerPaint,
                )
            }
        }
        if (likeActive) {
            Canvas(Modifier.fillMaxSize()) {
                val p = progress.value
                val burst = ((p - 0.22f) / 0.5f).coerceIn(0f, 1f)
                val visibility = ((p - 0.20f) / 0.10f).coerceIn(0f, 1f)
                val center = destination - overlayOrigin
                repeat(2) { wave ->
                    val travel = ((burst - wave * 0.12f) / (1f - wave * 0.12f)).coerceIn(0f, 1f)
                    drawCircle(
                        color = accent,
                        center = center,
                        radius = 90.dp.toPx() * (0.36f + 0.6f * travel),
                        alpha = (1f - travel) * 0.55f * visibility,
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }
                repeat(8) { index ->
                    val angle = index * PI / 4.0
                    val direction = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                    val radius = 90.dp.toPx() * (0.44f + 0.5f * burst)
                    drawLine(
                        color = foreground,
                        start = center + direction * radius,
                        end = center + direction * (radius + 10.dp.toPx() * (1f - burst)),
                        strokeWidth = 3.dp.toPx(),
                        cap = StrokeCap.Round,
                        alpha = (1f - burst) * 0.8f * visibility,
                    )
                }
            }
            Icon(
                imageVector = Icons.Rounded.Favorite,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(88.dp).graphicsLayer {
                    val p = progress.value
                    val flight = when {
                        p < 0.30f -> FastOutSlowInEasing.transform(p / 0.30f)
                        p < 0.60f -> 1f
                        else -> 1f - FastOutSlowInEasing.transform((p - 0.60f) / 0.40f)
                    }
                    val arc = sin(PI * flight).toFloat()
                    val center = origin + (destination - origin) * flight - overlayOrigin
                    translationX = center.x - size.width / 2f + 20.dp.toPx() * arc
                    translationY = center.y - size.height / 2f
                    scaleX = (originScale + (1f - originScale) * flight) * scale.value
                    scaleY = scaleX
                    rotationZ = -12f * arc
                    alpha = ((1f - p) / 0.04f).coerceIn(0f, 1f)
                },
            )
        }
    }
}

private const val UNLIKE_TOTAL_MS = 1350
private const val COMP_END_MS = 100f
private const val CRACK_FLASH_END_MS = 180f
private const val FALL_START_MS = 100f
private const val FALL_SPAN_MS = 860f
private const val DISINTEGRATE_START_MS = 620f
private const val DISINTEGRATE_SPAN_MS = 580f
private const val TARGET_PARTICLES_PER_HALF = 84

private class HeartbreakEffectData(
    val origin: Offset,
    val leftDest: Offset,
    val rightDest: Offset,
    val iconSizePx: Float,
    val initialGapPx: Float,
    val arcPx: Float,
    val crackStrokePx: Float,
    val leftParticles: List<DustParticle>,
    val rightParticles: List<DustParticle>,
)

private class DustParticle(
    val localX: Float,
    val localY: Float,
    val triggerT: Float,
    val lifeMs: Float,
    val erodeRadius: Float,
    val biteJitterX: Float,
    val biteJitterY: Float,
    val radius: Float,
    val driftOutX: Float,
    val driftUpY: Float,
    val curlAmp: Float,
    val curlFreq: Float,
    val phase: Float,
    val shadeShift: Float,
)

private fun buildHeartHalves(
    iconSizePx: Float,
    rng: Random,
    heartPath: Path,
    leftClipPath: Path,
    rightClipPath: Path,
    leftHalfPath: Path,
    rightHalfPath: Path,
    crackPath: Path,
) {
    heartPath.reset()
    val parser = PathParser()
    fun collect(group: VectorGroup) {
        for (i in 0 until group.size) {
            when (val node = group[i]) {
                is VectorPath -> parser.addPathNodes(node.pathData)
                is VectorGroup -> collect(node)
            }
        }
    }
    collect(Icons.Rounded.Favorite.root)
    parser.toPath(heartPath)
    val scale = iconSizePx / 24f
    val matrix = Matrix().apply {
        setScale(scale, scale)
        postTranslate(-12f * scale, -12f * scale)
    }
    heartPath.asAndroidPath().transform(matrix)

    val half = iconSizePx * 0.56f
    val zigzagY = floatArrayOf(-0.68f, -0.34f, -0.05f, 0.24f, 0.52f, 0.80f)
    val zigzagBaseX = floatArrayOf(0f, 0.12f, -0.13f, 0.15f, -0.11f, 0.06f)
    val seamX = FloatArray(zigzagY.size)
    val seamY = FloatArray(zigzagY.size)
    crackPath.reset()
    for (i in zigzagY.indices) {
        val jitter = if (i == 0) 0f else (rng.nextFloat() - 0.5f) * 0.06f
        seamX[i] = (zigzagBaseX[i] + jitter) * half
        seamY[i] = zigzagY[i] * half
        if (i == 0) crackPath.moveTo(seamX[i], seamY[i]) else crackPath.lineTo(seamX[i], seamY[i])
    }

    // Both halves share the identical seam points so they reconstruct Favorite with zero gap.
    leftClipPath.reset()
    leftClipPath.moveTo(0f, -half * 1.15f)
    for (i in seamX.indices) leftClipPath.lineTo(seamX[i], seamY[i])
    leftClipPath.lineTo(0f, half * 1.15f)
    leftClipPath.lineTo(-half * 1.15f, half * 1.15f)
    leftClipPath.lineTo(-half * 1.15f, -half * 1.15f)
    leftClipPath.close()

    rightClipPath.reset()
    rightClipPath.moveTo(0f, -half * 1.15f)
    for (i in seamX.indices) rightClipPath.lineTo(seamX[i], seamY[i])
    rightClipPath.lineTo(0f, half * 1.15f)
    rightClipPath.lineTo(half * 1.15f, half * 1.15f)
    rightClipPath.lineTo(half * 1.15f, -half * 1.15f)
    rightClipPath.close()

    leftHalfPath.reset()
    leftHalfPath.op(heartPath, leftClipPath, PathOperation.Intersect)
    rightHalfPath.reset()
    rightHalfPath.op(heartPath, rightClipPath, PathOperation.Intersect)
}

private fun sampleDustParticles(
    halfPath: Path,
    iconSizePx: Float,
    isRight: Boolean,
    dpPx: Float,
    rng: Random,
): List<DustParticle> {
    val b = halfPath.getBounds()
    if (b.width <= 1f || b.height <= 1f) return emptyList()
    val clip = Region(
        b.left.toInt() - 2,
        b.top.toInt() - 2,
        b.right.toInt() + 2,
        b.bottom.toInt() + 2,
    )
    val region = Region().apply { setPath(halfPath.asAndroidPath(), clip) }

    val side = if (isRight) 1f else -1f
    val halfSpan = (iconSizePx * 0.5f).coerceAtLeast(1f)
    val cols = 10
    val rows = 13
    val stepX = b.width / cols
    val stepY = b.height / rows
    val cellSize = maxOf(stepX, stepY, dpPx * 1.5f)
    val candidates = ArrayList<DustParticle>(cols * rows)

    for (r in 0 until rows) {
        for (c in 0 until cols) {
            val lx = b.left + (c + 0.2f + rng.nextFloat() * 0.6f) * stepX
            val ly = b.top + (r + 0.2f + rng.nextFloat() * 0.6f) * stepY
            if (!region.contains(lx.roundToInt(), ly.roundToInt())) continue

            // Sweep diagonally from outer/upper edge toward lower-inner core with organic jitter.
            val outerBias = (side * lx / halfSpan).coerceIn(0f, 1f)
            val topBias = ((halfSpan - ly) / (2f * halfSpan)).coerceIn(0f, 1f)
            val rawScore = (1f - (0.58f * outerBias + 0.42f * topBias)) * 0.68f + rng.nextFloat() * 0.32f
            val triggerT = rawScore.coerceIn(0.02f, 0.78f)
            val detachMs = DISINTEGRATE_START_MS + triggerT * DISINTEGRATE_SPAN_MS
            val maxLifeMs = (UNLIKE_TOTAL_MS - 12f - detachMs).coerceAtLeast(180f)
            val lifeMs = minOf(maxLifeMs, (290f + rng.nextFloat() * 210f))

            candidates += DustParticle(
                localX = lx,
                localY = ly,
                triggerT = triggerT,
                lifeMs = lifeMs,
                erodeRadius = cellSize * (1.05f + rng.nextFloat() * 0.45f),
                biteJitterX = (rng.nextFloat() - 0.5f) * cellSize * 0.45f,
                biteJitterY = (rng.nextFloat() - 0.5f) * cellSize * 0.45f,
                radius = dpPx * (1.05f + rng.nextFloat() * 1.15f),
                driftOutX = side * dpPx * (16f + rng.nextFloat() * 34f),
                driftUpY = -dpPx * (18f + rng.nextFloat() * 38f),
                curlAmp = dpPx * (2.5f + rng.nextFloat() * 5.5f),
                curlFreq = 4f + rng.nextFloat() * 5f,
                phase = rng.nextFloat() * (2f * PI.toFloat()),
                shadeShift = (rng.nextFloat() - 0.35f) * 0.28f,
            )
        }
    }

    if (candidates.size <= TARGET_PARTICLES_PER_HALF) return candidates
    candidates.shuffle(rng)
    return candidates.subList(0, TARGET_PARTICLES_PER_HALF)
}

private data class FragmentPose(
    val center: Offset,
    val rotationDeg: Float,
    val scaleX: Float,
    val scaleY: Float,
)

private fun computeFragmentPose(
    elapsedMs: Float,
    isRight: Boolean,
    data: HeartbreakEffectData,
    overlayOrigin: Offset,
): FragmentPose {
    val side = if (isRight) 1f else -1f
    val compU = (elapsedMs / COMP_END_MS).coerceIn(0f, 1f)
    val compBump = if (elapsedMs < COMP_END_MS) sin(PI.toFloat() * compU) else 0f
    val scaleX = 1f + 0.09f * compBump
    val scaleY = 1f - 0.13f * compBump

    val crackU = ((elapsedMs - FALL_START_MS) / 120f).coerceIn(0f, 1f)
    val crackGap = data.initialGapPx * (1f - (1f - crackU) * (1f - crackU)) * side

    val fallU = ((elapsedMs - FALL_START_MS) / FALL_SPAN_MS).coerceIn(0f, 1f)
    val dest = if (isRight) data.rightDest else data.leftDest
    val delta = dest - data.origin
    val xEase = 1f - (1f - fallU).pow(2.1f)
    val bowX = sin(PI.toFloat() * fallU) * data.arcPx * side
    val yGravity = fallU * fallU * (2.8f - 1.8f * fallU)

    val center = (data.origin - overlayOrigin) + Offset(
        x = crackGap + delta.x * xEase + bowX,
        y = delta.y * yGravity,
    )
    val rotMax = if (isRight) 30f else -28f
    val rotDeg = rotMax * (1f - (1f - fallU).pow(1.6f))
    return FragmentPose(center = center, rotationDeg = rotDeg, scaleX = scaleX, scaleY = scaleY)
}

private fun localToWorld(localX: Float, localY: Float, pose: FragmentPose): Offset {
    val rad = pose.rotationDeg * (PI.toFloat() / 180f)
    val c = cos(rad)
    val s = sin(rad)
    val sx = localX * pose.scaleX
    val sy = localY * pose.scaleY
    return Offset(
        x = pose.center.x + sx * c - sy * s,
        y = pose.center.y + sx * s + sy * c,
    )
}

private fun DrawScope.drawHeartbreakDisintegration(
    elapsedMs: Float,
    data: HeartbreakEffectData,
    overlayOrigin: Offset,
    heartColor: Color,
    leftHalfPath: Path,
    rightHalfPath: Path,
    crackPath: Path,
    layerPaint: Paint,
) {
    val leftPose = computeFragmentPose(elapsedMs, isRight = false, data = data, overlayOrigin = overlayOrigin)
    val rightPose = computeFragmentPose(elapsedMs, isRight = true, data = data, overlayOrigin = overlayOrigin)
    val disintegrateT = ((elapsedMs - DISINTEGRATE_START_MS) / DISINTEGRATE_SPAN_MS).coerceIn(0f, 1f)

    // 1. Solid (and progressively eroded) fragment halves
    if (disintegrateT < 1f) {
        drawFragmentHalf(leftHalfPath, leftPose, data.leftParticles, disintegrateT, data.iconSizePx, heartColor, layerPaint)
        drawFragmentHalf(rightHalfPath, rightPose, data.rightParticles, disintegrateT, data.iconSizePx, heartColor, layerPaint)
    }

    // 2. Brief jagged fracture seam line during 85..180ms split
    if (elapsedMs in 85f..CRACK_FLASH_END_MS) {
        val crackVis = sin(PI.toFloat() * ((elapsedMs - 85f) / (CRACK_FLASH_END_MS - 85f)).coerceIn(0f, 1f))
        val midCenter = (leftPose.center + rightPose.center) * 0.5f
        withTransform({
            translate(midCenter.x, midCenter.y)
            scale(leftPose.scaleX, leftPose.scaleY)
        }) {
            drawPath(
                path = crackPath,
                color = Color(0xFF3A0418).copy(alpha = 0.72f * crackVis),
                style = Stroke(width = data.crackStrokePx, cap = StrokeCap.Round),
            )
        }
    }

    // 3. Detached Thanos dust particles drifting gently outward and upward
    if (elapsedMs >= DISINTEGRATE_START_MS) {
        drawDustParticles(elapsedMs, isRight = false, data = data, particles = data.leftParticles, overlayOrigin = overlayOrigin, heartColor = heartColor)
        drawDustParticles(elapsedMs, isRight = true, data = data, particles = data.rightParticles, overlayOrigin = overlayOrigin, heartColor = heartColor)
    }
}

private fun DrawScope.drawFragmentHalf(
    halfPath: Path,
    pose: FragmentPose,
    particles: List<DustParticle>,
    disintegrateT: Float,
    iconSizePx: Float,
    heartColor: Color,
    layerPaint: Paint,
) {
    // Only allocate an offscreen layer once ragged silhouette erosion begins.
    if (disintegrateT <= 0f) {
        withTransform({
            translate(pose.center.x, pose.center.y)
            rotate(pose.rotationDeg, Offset.Zero)
            scale(pose.scaleX, pose.scaleY, Offset.Zero)
        }) {
            drawPath(halfPath, color = heartColor)
        }
        return
    }

    val tailFade = 1f - ((disintegrateT - 0.88f) / 0.12f).coerceIn(0f, 1f)
    if (tailFade <= 0f) return
    val pad = iconSizePx * 0.8f
    withTransform({
        translate(pose.center.x, pose.center.y)
        rotate(pose.rotationDeg, Offset.Zero)
        scale(pose.scaleX, pose.scaleY, Offset.Zero)
    }) {
        val nc = drawContext.canvas.nativeCanvas
        val saveId = nc.saveLayer(-pad, -pad, pad, pad, layerPaint)
        drawPath(halfPath, color = heartColor.copy(alpha = tailFade))
        for (i in particles.indices) {
            val p = particles[i]
            if (disintegrateT < p.triggerT) continue
            val localU = ((disintegrateT - p.triggerT) / 0.18f).coerceIn(0f, 1f)
            val erode = p.erodeRadius * (0.45f + 1.25f * (1f - (1f - localU) * (1f - localU)))
            drawCircle(
                color = Color.Black,
                radius = erode,
                center = Offset(p.localX, p.localY),
                blendMode = BlendMode.DstOut,
            )
            // Secondary off-center bite gives frayed, irregular ash edges.
            drawCircle(
                color = Color.Black,
                radius = erode * 0.68f,
                center = Offset(p.localX + p.biteJitterX, p.localY + p.biteJitterY),
                blendMode = BlendMode.DstOut,
            )
        }
        nc.restoreToCount(saveId)
    }
}

private fun DrawScope.drawDustParticles(
    elapsedMs: Float,
    isRight: Boolean,
    data: HeartbreakEffectData,
    particles: List<DustParticle>,
    overlayOrigin: Offset,
    heartColor: Color,
) {
    for (i in particles.indices) {
        val p = particles[i]
        val detachMs = DISINTEGRATE_START_MS + p.triggerT * DISINTEGRATE_SPAN_MS
        val ageMs = elapsedMs - detachMs
        if (ageMs < 0f || ageMs >= p.lifeMs) continue

        val tau = (ageMs / p.lifeMs).coerceIn(0f, 1f)
        val detachPose = computeFragmentPose(detachMs, isRight = isRight, data = data, overlayOrigin = overlayOrigin)
        val spawnWorld = localToWorld(p.localX, p.localY, detachPose)
        val sec = ageMs / 1000f
        val driftEase = 1f - (1f - tau).pow(1.4f)
        val curl = sin(sec * p.curlFreq + p.phase) * p.curlAmp * tau
        val pos = Offset(
            x = spawnWorld.x + p.driftOutX * driftEase + curl,
            y = spawnWorld.y + p.driftUpY * tau.pow(1.15f),
        )
        val radius = p.radius * (1f - 0.78f * tau)
        val alpha = (1f - tau).pow(1.35f) * 0.92f
        val tint = if (p.shadeShift >= 0f) {
            lerp(heartColor, Color(0xFFFF80AB), p.shadeShift)
        } else {
            lerp(heartColor, Color(0xFFB0124A), -p.shadeShift)
        }
        drawCircle(
            color = tint,
            radius = radius,
            center = pos,
            alpha = alpha,
        )
    }
}

