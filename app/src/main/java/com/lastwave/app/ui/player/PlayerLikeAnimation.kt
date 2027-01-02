package com.lastwave.app.ui.player

import android.content.Context
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Region
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.provider.Settings
import android.view.Display
import android.view.Surface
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
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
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
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.lastwave.app.ui.common.ExpressiveMotion
import com.lastwave.app.ui.common.LocalAmbientAnimationsActive
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

internal enum class LikeToggleAnimation {
    IGNORE,
    NONE,
    LIKE,
    UNLIKE,
}

/**
 * Picks the feedback animation from the persisted toggle result rather than
 * the pre-tap UI boolean, so a stale heart state can never play the like
 * animation while unliking (or vice versa).
 */
internal fun resolveLikeToggleAnimation(
    liked: Boolean,
    sameTrack: Boolean,
    unlikeOverlayActive: Boolean,
): LikeToggleAnimation = when {
    !sameTrack -> LikeToggleAnimation.IGNORE
    liked -> LikeToggleAnimation.LIKE
    unlikeOverlayActive -> LikeToggleAnimation.UNLIKE
    else -> LikeToggleAnimation.NONE
}

@Stable
internal class PlayerLikeMotion {
    var button by mutableStateOf<Offset?>(null)
    var buttonWidth by mutableFloatStateOf(0f)
    var artwork by mutableStateOf<Offset?>(null)
    var pauseTarget by mutableStateOf<Offset?>(null)
    var nextTarget by mutableStateOf<Offset?>(null)
    var unlikeTrigger by mutableIntStateOf(0)
    var cancelUnlikeTrigger by mutableIntStateOf(0)

    fun triggerUnlike() {
        unlikeTrigger++
    }

    fun cancelUnlike() {
        cancelUnlikeTrigger++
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
    var overlaySize by remember { mutableStateOf(IntSize.Zero) }
    val context = LocalContext.current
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

    val ambientActive = LocalAmbientAnimationsActive.current && com.lastwave.app.ui.theme.LocalRenderingPolicy.current.decorativeMotion
    val reduceMotion = rememberPlayerReduceMotion()
    val unlikeActive = isOpen && ambientActive && !reduceMotion
    val initialUnlikeTrigger = remember(trackKey) { motion.unlikeTrigger }
    var activeSimulation by remember(trackKey) { mutableStateOf<HeartbreakSimulation?>(null) }

    // Signal active unlike animation to wrap up cleanly when the user re-likes mid-flight.
    LaunchedEffect(trackKey, trigger, motion.cancelUnlikeTrigger) {
        activeSimulation?.requestCancel()
    }

    // Reusable native objects to keep draw phase allocation-free.
    val layerPaint = remember { Paint() }
    val heartBasePath = remember { Path() }
    val leftClipPath = remember { Path() }
    val rightClipPath = remember { Path() }
    val leftHalfPath = remember { Path() }
    val rightHalfPath = remember { Path() }
    val crackPath = remember { Path() }

    LaunchedEffect(trackKey, motion.unlikeTrigger, unlikeActive) {
        if (!unlikeActive) {
            activeSimulation = null
            return@LaunchedEffect
        }
        if (motion.unlikeTrigger == initialUnlikeTrigger) return@LaunchedEffect
        val buttonRoot = motion.button ?: return@LaunchedEffect
        val overlayW = overlaySize.width.toFloat().takeIf { it > 0f }
            ?: context.resources.displayMetrics.widthPixels.toFloat()
        val overlayH = overlaySize.height.toFloat().takeIf { it > 0f }
            ?: context.resources.displayMetrics.heightPixels.toFloat()
        val dpPx = with(density) { 1.dp.toPx() }
        val buttonWidth = motion.buttonWidth.takeIf { it > 0f } ?: (48f * dpPx)
        val iconSizePx = buttonWidth * 0.52f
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

        val sim = createHeartbreakSimulation(
            buttonLocal = buttonRoot - overlayOrigin,
            pauseTargetLocal = motion.pauseTarget?.let { it - overlayOrigin },
            nextTargetLocal = motion.nextTarget?.let { it - overlayOrigin },
            overlayW = overlayW,
            overlayH = overlayH,
            buttonWidth = buttonWidth,
            iconSizePx = iconSizePx,
            dpPx = dpPx,
            leftHalfPath = leftHalfPath,
            rightHalfPath = rightHalfPath,
            rng = rng,
        )
        activeSimulation = sim

        val sensorTracker = TiltSensorTracker(context)
        sensorTracker.register()
        try {
            var lastNanos = -1L
            while (true) {
                var finished = false
                withFrameNanos { now ->
                    if (lastNanos < 0L) {
                        lastNanos = now
                        sim.frameTick = now
                        return@withFrameNanos
                    }
                    val rawDt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.08f)
                    lastNanos = now
                    val tiltInput = sensorTracker.sampleScreenTiltX()
                    // Sub-step large frame gaps so velocity integration stays stable across stalls.
                    val subSteps = if (rawDt > MAX_PHYSICS_STEP_SEC) 2 else 1
                    val stepDt = rawDt / subSteps
                    repeat(subSteps) {
                        sim.step(stepDt, tiltInput)
                    }
                    sim.frameTick = now
                    finished = sim.isFinished()
                }
                if (finished) break
            }
        } finally {
            sensorTracker.unregister()
            if (activeSimulation === sim) {
                activeSimulation = null
            }
        }
    }

    val likeActive = progress.value < 1f
    val heartbreakActive = activeSimulation != null

    // Render above the complete player without intercepting pointer input or clipping at button bounds.
    // Keep Box mounted so overlayOrigin/overlaySize are always measured before the first tap.
    Box(
        modifier.onGloballyPositioned {
            overlayOrigin = it.positionInRoot()
            overlaySize = it.size
        },
        contentAlignment = AbsoluteAlignment.TopLeft,
    ) {
        if (!likeActive && !heartbreakActive) return@Box
        activeSimulation?.let { sim ->
            Canvas(Modifier.fillMaxSize()) {
                // Only this Canvas reads frameTick so FullPlayer never recomposes per frame.
                sim.frameTick
                drawHeartbreakSimulation(
                    sim = sim,
                    heartColor = PlayerLikedColor,
                    heartBasePath = heartBasePath,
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

private const val ANTICIPATION_SEC = 0.18f
private const val FRACTURE_OPEN_SEC = 0.055f
private const val MAX_PHYSICS_STEP_SEC = 0.025f
private const val MAX_LIFETIME_SEC = 1.65f
private const val TARGET_PARTICLES_PER_HALF = 84

private class DustSpec(
    val localX: Float,
    val localY: Float,
    val triggerT: Float,
    val baseLifeSec: Float,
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

private class ActiveParticle(
    var active: Boolean = false,
    var x: Float = 0f,
    var y: Float = 0f,
    var vx: Float = 0f,
    var vy: Float = 0f,
    var age: Float = 0f,
    var life: Float = 0.35f,
    var radius: Float = 2f,
    var curlAmp: Float = 0f,
    var curlFreq: Float = 5f,
    var phase: Float = 0f,
    var shadeShift: Float = 0f,
)

private class FragmentBody(
    val isRight: Boolean,
    val localBounds: Rect,
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var rotationDeg: Float,
    var angularVel: Float,
    val gravity: Float,
    val damping: Float,
    var scale: Float,
    val endScale: Float,
    val specs: List<DustSpec>,
) {
    var dissolution: Float = 0f
    var nextSpecIndex: Int = 0
    val pool: Array<ActiveParticle> = Array(specs.size) { ActiveParticle() }
}

private class HeartbreakSimulation(
    val buttonCenter: Offset,
    val fractureCenter: Offset,
    val targetY: Float,
    val iconSizePx: Float,
    val dpPx: Float,
    val peakScale: Float,
    val intactMaxTiltDeg: Float,
    val safeLeft: Float,
    val safeRight: Float,
    val safeBottom: Float,
    val controlsLimitY: Float,
    val crackStrokePx: Float,
    val leftBody: FragmentBody,
    val rightBody: FragmentBody,
) {
    var elapsed: Float = 0f
    var fractured: Boolean = false
    var filteredTilt: Float = 0f
    var cancelRequested: Boolean = false
    var cancelFade: Float = 1f
    var frameTick by mutableLongStateOf(0L)

    fun requestCancel() {
        cancelRequested = true
    }

    fun step(dt: Float, rawTiltX: Float) {
        if (dt <= 0f) return
        elapsed += dt
        if (cancelRequested) {
            cancelFade = (cancelFade - dt / 0.11f).coerceAtLeast(0f)
        }

        // Smooth real-time tilt input so sudden wrist movement never jerks fragments.
        val tiltLerp = 1f - exp(-11f * dt)
        filteredTilt += (rawTiltX - filteredTilt) * tiltLerp
        val tiltAccelX = filteredTilt * (560f * dpPx)

        if (elapsed < ANTICIPATION_SEC) {
            val u = (elapsed / ANTICIPATION_SEC).coerceIn(0f, 1f)
            val ease = 1f - (1f - u).pow(3f)
            val cx = buttonCenter.x + (fractureCenter.x - buttonCenter.x) * ease
            val cy = buttonCenter.y + (fractureCenter.y - buttonCenter.y) * ease
            val sc = 1f + (peakScale - 1f) * ease
            val rot = intactMaxTiltDeg * sin(PI.toFloat() * 0.5f * u)
            syncBodyToIntact(leftBody, cx, cy, sc, rot)
            syncBodyToIntact(rightBody, cx, cy, sc, rot)
            return
        }

        if (!fractured) {
            // Handoff at peak keeps position, scale and rotation continuous across fracture.
            fractured = true
            syncBodyToIntact(leftBody, fractureCenter.x, fractureCenter.y, peakScale, intactMaxTiltDeg)
            syncBodyToIntact(rightBody, fractureCenter.x, fractureCenter.y, peakScale, intactMaxTiltDeg)
        }

        val postCrack = elapsed - ANTICIPATION_SEC
        val gravityRamp = (postCrack / FRACTURE_OPEN_SEC).coerceIn(0.35f, 1f)
        stepFragment(leftBody, dt, tiltAccelX, gravityRamp)
        stepFragment(rightBody, dt, tiltAccelX, gravityRamp)

        // Prevent horizontal crossing between halves when tilt and random impulses overlap.
        val minGap = dpPx * 4f
        if (leftBody.x + minGap > rightBody.x) {
            val midX = (leftBody.x + rightBody.x) * 0.5f
            leftBody.x = midX - minGap * 0.5f
            rightBody.x = midX + minGap * 0.5f
            if (leftBody.vx > rightBody.vx) {
                val avgVx = (leftBody.vx + rightBody.vx) * 0.5f
                leftBody.vx = avgVx - dpPx * 6f
                rightBody.vx = avgVx + dpPx * 6f
            }
        }
    }

    private fun syncBodyToIntact(body: FragmentBody, cx: Float, cy: Float, sc: Float, rot: Float) {
        body.x = cx
        body.y = cy
        body.scale = sc
        body.rotationDeg = rot
    }

    private fun stepFragment(body: FragmentBody, dt: Float, tiltAccelX: Float, gravityRamp: Float) {
        // Integrate solid fragment velocity & position until fully dissolved.
        if (body.dissolution < 1f) {
            val horizDamp = exp(-body.damping * dt)
            body.vx = body.vx * horizDamp + tiltAccelX * dt
            body.vx = body.vx.coerceIn(-290f * dpPx, 290f * dpPx)

            val fallSpan = (targetY - fractureCenter.y).coerceAtLeast(1f)
            val maxVy = maxOf(460f * dpPx, fallSpan * 2.8f)
            body.vy += body.gravity * gravityRamp * dt
            body.vy = body.vy.coerceIn(-45f * dpPx, maxVy)

            body.x += body.vx * dt
            body.y += body.vy * dt
            body.rotationDeg += body.angularVel * dt
            body.angularVel *= exp(-0.45f * dt)

            val fallProgress = ((body.y - fractureCenter.y) / fallSpan).coerceIn(0f, 1f)
            body.scale = peakScale + (body.endScale - peakScale) * fallProgress

            // 1. Normal descent dissolution (12% -> 92% of drop)
            val normalDiss = smoothstep(((fallProgress - 0.12f) / 0.80f).coerceIn(0f, 1f))

            // 2. Rotated & scaled bounding-box proximity to overlay safe edges
            val edgeProximity = computeEdgeProximity(body)

            // 3. Failsafe lifetime ramp near MAX_LIFETIME_SEC
            val timeDiss = ((elapsed - (MAX_LIFETIME_SEC - 0.35f)) / 0.25f).coerceIn(0f, 1f)

            val targetDiss = maxOf(normalDiss, edgeProximity, timeDiss)
            if (cancelRequested) {
                body.dissolution = (body.dissolution + dt * 4.5f).coerceAtMost(1f)
            } else {
                // Monotonic increase: eroded solid geometry never reconstructs on tilt reversal.
                body.dissolution = maxOf(body.dissolution, targetDiss).coerceIn(0f, 1f)
            }

            emitReadyParticles(body, edgeProximity, fallProgress)
        }

        stepParticles(body, dt, tiltAccelX)
    }

    private fun computeEdgeProximity(body: FragmentBody): Float {
        val (minX, maxX, minY, maxY) = rotatedBoundsExtents(body.localBounds, body.scale, body.rotationDeg)
        val visLeft = body.x + minX
        val visRight = body.x + maxX
        val visTop = body.y + minY
        val visBottom = body.y + maxY

        val margin = 46f * dpPx
        val distLeft = (visLeft - safeLeft).coerceAtLeast(0f)
        val distRight = (safeRight - visRight).coerceAtLeast(0f)
        val distBottom = (minOf(safeBottom, controlsLimitY + 14f * dpPx) - visBottom).coerceAtLeast(0f)
        val distTop = (visTop - 4f * dpPx).coerceAtLeast(0f)

        val lookaheadSec = 0.28f
        val timeLeft = if (body.vx < -4f) distLeft / -body.vx else Float.POSITIVE_INFINITY
        val timeRight = if (body.vx > 4f) distRight / body.vx else Float.POSITIVE_INFINITY

        val distFactor = maxOf(
            1f - distLeft / margin,
            1f - distRight / margin,
            1f - distBottom / margin,
            1f - distTop / (20f * dpPx),
        ).coerceIn(0f, 1f)
        val timeFactor = maxOf(
            1f - timeLeft / lookaheadSec,
            1f - timeRight / lookaheadSec,
        ).coerceIn(0f, 1f)

        return maxOf(distFactor, timeFactor * 0.94f).pow(1.15f)
    }

    private fun emitReadyParticles(body: FragmentBody, edgeProximity: Float, fallProgress: Float) {
        val rad = body.rotationDeg * (PI.toFloat() / 180f)
        val cosR = cos(rad)
        val sinR = sin(rad)
        val lifeFactor = (1f - 0.58f * edgeProximity) * (1f - 0.35f * ((fallProgress - 0.65f) / 0.35f).coerceIn(0f, 1f))
        val clampedLifeScale = lifeFactor.coerceIn(0.32f, 1f)

        while (body.nextSpecIndex < body.specs.size) {
            val spec = body.specs[body.nextSpecIndex]
            if (body.dissolution < spec.triggerT) break

            val p = body.pool[body.nextSpecIndex]
            val sx = spec.localX * body.scale
            val sy = spec.localY * body.scale
            p.active = true
            p.x = body.x + sx * cosR - sy * sinR
            p.y = body.y + sx * sinR + sy * cosR
            p.vx = body.vx * 0.26f + spec.driftOutX
            p.vy = body.vy * 0.22f + spec.driftUpY
            p.age = 0f
            p.life = (spec.baseLifeSec * clampedLifeScale).coerceAtLeast(0.14f)
            p.radius = spec.radius * (0.85f + 0.15f * (body.scale / peakScale))
            p.curlAmp = spec.curlAmp
            p.curlFreq = spec.curlFreq
            p.phase = spec.phase
            p.shadeShift = spec.shadeShift
            body.nextSpecIndex++
        }
    }

    private fun stepParticles(body: FragmentBody, dt: Float, tiltAccelX: Float) {
        val airDrag = exp(-3.4f * dt)
        val upwardBuoyancy = -52f * dpPx
        val gentleTilt = tiltAccelX * 0.28f
        val edgeLimitY = minOf(safeBottom, controlsLimitY + 14f * dpPx)

        for (i in 0 until body.nextSpecIndex) {
            val p = body.pool[i]
            if (!p.active) continue

            p.vx = p.vx * airDrag + gentleTilt * dt
            p.vy = p.vy * airDrag + upwardBuoyancy * dt
            val curlVx = cos(p.age * p.curlFreq + p.phase) * p.curlAmp
            p.x += (p.vx + curlVx) * dt
            p.y += p.vy * dt

            // Accelerate expiry smoothly when a speck nears the safe overlay boundary or bottom controls limit.
            val distToEdge = minOf(
                p.x - p.radius - safeLeft,
                safeRight - (p.x + p.radius),
                edgeLimitY - (p.y + p.radius),
            )
            val edgeBoost = if (distToEdge < 18f * dpPx) {
                val u = (1f - (distToEdge / (18f * dpPx)).coerceIn(0f, 1f))
                1f + 3.2f * u
            } else {
                1f
            }
            p.age += dt * edgeBoost * (if (cancelRequested) 3.5f else 1f)
            if (p.age >= p.life || distToEdge <= 0f) {
                p.active = false
            }
        }
    }

    fun isFinished(): Boolean {
        if (elapsed >= MAX_LIFETIME_SEC) return true
        if (cancelRequested && cancelFade <= 0f) return true
        if (elapsed < ANTICIPATION_SEC) return false
        if (leftBody.dissolution < 1f || rightBody.dissolution < 1f) return false
        for (i in 0 until leftBody.nextSpecIndex) if (leftBody.pool[i].active) return false
        for (i in 0 until rightBody.nextSpecIndex) if (rightBody.pool[i].active) return false
        return true
    }
}

private fun createHeartbreakSimulation(
    buttonLocal: Offset,
    pauseTargetLocal: Offset?,
    nextTargetLocal: Offset?,
    overlayW: Float,
    overlayH: Float,
    buttonWidth: Float,
    iconSizePx: Float,
    dpPx: Float,
    leftHalfPath: Path,
    rightHalfPath: Path,
    rng: Random,
): HeartbreakSimulation {
    val peakScale = 1.68f + rng.nextFloat() * 0.14f // 1.68x .. 1.82x
    val safePad = 6f * dpPx
    val liftPx = 38f * dpPx + rng.nextFloat() * 6f * dpPx // 38 .. 44.dp
    val maxTopSafeY = iconSizePx * peakScale * 0.65f + safePad
    val safeLeft = safePad
    val safeRight = (overlayW - safePad).coerceAtLeast(safeLeft + iconSizePx)
    val safeBottom = (overlayH - safePad).coerceAtLeast(maxTopSafeY + iconSizePx)

    val fractureCenter = Offset(
        x = buttonLocal.x.coerceIn(safeLeft + iconSizePx * 0.6f, safeRight - iconSizePx * 0.6f),
        y = (buttonLocal.y - liftPx).coerceAtLeast(maxTopSafeY),
    )

    val measuredControlsY = listOfNotNull(pauseTargetLocal?.y, nextTargetLocal?.y)
        .takeIf { it.isNotEmpty() }
        ?.average()
        ?.toFloat()
    val fallbackControlsY = buttonLocal.y + maxOf(buttonWidth * 3.1f, 145f * dpPx)
    val targetY = ((measuredControlsY ?: fallbackControlsY) - buttonWidth * 0.12f)
        .coerceIn(fractureCenter.y + maxOf(buttonWidth * 1.4f, 68f * dpPx), safeBottom - iconSizePx * 0.45f)

    // Calibrate gravity to actual screen vertical distance so descent feels natural on any device.
    val fallDistance = (targetY - fractureCenter.y).coerceAtLeast(60f * dpPx)
    val nominalFallSec = 0.72f
    val baseGravity = (2f * fallDistance) / (nominalFallSec * nominalFallSec)

    val leftSpecs = sampleDustSpecs(leftHalfPath, iconSizePx, isRight = false, dpPx = dpPx, rng = rng)
    val rightSpecs = sampleDustSpecs(rightHalfPath, iconSizePx, isRight = true, dpPx = dpPx, rng = rng)

    val sharedDamping = 1.55f + rng.nextFloat() * 0.35f
    val leftBody = FragmentBody(
        isRight = false,
        localBounds = leftHalfPath.getBounds(),
        x = buttonLocal.x,
        y = buttonLocal.y,
        vx = -(62f + rng.nextFloat() * 34f) * dpPx,
        vy = -(12f + rng.nextFloat() * 20f) * dpPx,
        rotationDeg = 0f,
        angularVel = -(36f + rng.nextFloat() * 28f),
        gravity = baseGravity * (0.93f + rng.nextFloat() * 0.14f),
        damping = sharedDamping + (rng.nextFloat() - 0.5f) * 0.15f,
        scale = 1f,
        endScale = peakScale * (0.86f + rng.nextFloat() * 0.08f),
        specs = leftSpecs,
    )
    val rightBody = FragmentBody(
        isRight = true,
        localBounds = rightHalfPath.getBounds(),
        x = buttonLocal.x,
        y = buttonLocal.y,
        vx = (60f + rng.nextFloat() * 34f) * dpPx,
        vy = -(10f + rng.nextFloat() * 22f) * dpPx,
        rotationDeg = 0f,
        angularVel = 36f + rng.nextFloat() * 28f,
        gravity = baseGravity * (0.93f + rng.nextFloat() * 0.14f),
        damping = sharedDamping + (rng.nextFloat() - 0.5f) * 0.15f,
        scale = 1f,
        endScale = peakScale * (0.86f + rng.nextFloat() * 0.08f),
        specs = rightSpecs,
    )

    return HeartbreakSimulation(
        buttonCenter = buttonLocal,
        fractureCenter = fractureCenter,
        targetY = targetY,
        iconSizePx = iconSizePx,
        dpPx = dpPx,
        peakScale = peakScale,
        intactMaxTiltDeg = (rng.nextFloat() - 0.5f) * 5f,
        safeLeft = safeLeft,
        safeRight = safeRight,
        safeBottom = safeBottom,
        controlsLimitY = targetY + buttonWidth * 0.45f,
        crackStrokePx = 1.4f * dpPx,
        leftBody = leftBody,
        rightBody = rightBody,
    )
}

private fun rotatedBoundsExtents(bounds: Rect, scale: Float, rotDeg: Float): FloatArray {
    val rad = rotDeg * (PI.toFloat() / 180f)
    val c = cos(rad)
    val s = sin(rad)
    val lx0 = bounds.left * scale
    val lx1 = bounds.right * scale
    val ly0 = bounds.top * scale
    val ly1 = bounds.bottom * scale

    val x0 = lx0 * c - ly0 * s
    val y0 = lx0 * s + ly0 * c
    val x1 = lx1 * c - ly0 * s
    val y1 = lx1 * s + ly0 * c
    val x2 = lx0 * c - ly1 * s
    val y2 = lx0 * s + ly1 * c
    val x3 = lx1 * c - ly1 * s
    val y3 = lx1 * s + ly1 * c

    return floatArrayOf(
        minOf(x0, x1, x2, x3),
        maxOf(x0, x1, x2, x3),
        minOf(y0, y1, y2, y3),
        maxOf(y0, y1, y2, y3),
    )
}

private fun smoothstep(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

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
        val jitter = if (i == 0) 0f else (rng.nextFloat() - 0.5f) * 0.07f
        seamX[i] = (zigzagBaseX[i] + jitter) * half
        seamY[i] = zigzagY[i] * half
        if (i == 0) crackPath.moveTo(seamX[i], seamY[i]) else crackPath.lineTo(seamX[i], seamY[i])
    }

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

private fun sampleDustSpecs(
    halfPath: Path,
    iconSizePx: Float,
    isRight: Boolean,
    dpPx: Float,
    rng: Random,
): List<DustSpec> {
    val b = halfPath.getBounds()
    if (b.width <= 1f || b.height <= 1f) return emptyList()
    val clip = Region(b.left.toInt() - 2, b.top.toInt() - 2, b.right.toInt() + 2, b.bottom.toInt() + 2)
    val region = Region().apply { setPath(halfPath.asAndroidPath(), clip) }

    val side = if (isRight) 1f else -1f
    val halfSpan = (iconSizePx * 0.5f).coerceAtLeast(1f)
    val cols = 10
    val rows = 13
    val stepX = b.width / cols
    val stepY = b.height / rows
    val cellSize = maxOf(stepX, stepY, dpPx * 1.5f)
    val list = ArrayList<DustSpec>(cols * rows)

    for (r in 0 until rows) {
        for (c in 0 until cols) {
            val lx = b.left + (c + 0.2f + rng.nextFloat() * 0.6f) * stepX
            val ly = b.top + (r + 0.2f + rng.nextFloat() * 0.6f) * stepY
            if (!region.contains(lx.roundToInt(), ly.roundToInt())) continue

            val outerBias = (side * lx / halfSpan).coerceIn(0f, 1f)
            val topBias = ((halfSpan - ly) / (2f * halfSpan)).coerceIn(0f, 1f)
            val rawScore = (1f - (0.56f * outerBias + 0.44f * topBias)) * 0.64f + rng.nextFloat() * 0.36f
            val triggerT = rawScore.coerceIn(0.02f, 0.80f)

            list += DustSpec(
                localX = lx,
                localY = ly,
                triggerT = triggerT,
                baseLifeSec = 0.28f + rng.nextFloat() * 0.20f,
                erodeRadius = cellSize * (1.05f + rng.nextFloat() * 0.45f),
                biteJitterX = (rng.nextFloat() - 0.5f) * cellSize * 0.48f,
                biteJitterY = (rng.nextFloat() - 0.5f) * cellSize * 0.48f,
                radius = dpPx * (1.15f + rng.nextFloat() * 1.35f),
                driftOutX = side * dpPx * (12f + rng.nextFloat() * 34f),
                driftUpY = -dpPx * (8f + rng.nextFloat() * 28f),
                curlAmp = dpPx * (5f + rng.nextFloat() * 12f),
                curlFreq = 5f + rng.nextFloat() * 6f,
                phase = rng.nextFloat() * (2f * PI.toFloat()),
                shadeShift = (rng.nextFloat() - 0.35f) * 0.30f,
            )
        }
    }

    if (list.size > TARGET_PARTICLES_PER_HALF) {
        list.shuffle(rng)
        return list.subList(0, TARGET_PARTICLES_PER_HALF).sortedBy { it.triggerT }
    }
    list.sortBy { it.triggerT }
    return list
}

private fun DrawScope.drawHeartbreakSimulation(
    sim: HeartbreakSimulation,
    heartColor: Color,
    heartBasePath: Path,
    leftHalfPath: Path,
    rightHalfPath: Path,
    crackPath: Path,
    layerPaint: Paint,
) {
    val globalFade = sim.cancelFade.coerceIn(0f, 1f)
    if (globalFade <= 0f) return

    if (sim.elapsed < ANTICIPATION_SEC) {
        val body = sim.leftBody
        withTransform({
            translate(body.x, body.y)
            rotate(body.rotationDeg, Offset.Zero)
            scale(body.scale, body.scale, Offset.Zero)
        }) {
            drawPath(heartBasePath, color = heartColor.copy(alpha = globalFade))
        }
        return
    }

    drawFragmentBody(sim, sim.leftBody, leftHalfPath, heartColor, layerPaint, globalFade)
    drawFragmentBody(sim, sim.rightBody, rightHalfPath, heartColor, layerPaint, globalFade)

    // Brief central zigzag crack flash as halves separate cleanly at elevated height.
    val postCrack = sim.elapsed - ANTICIPATION_SEC
    if (postCrack in 0f..FRACTURE_OPEN_SEC * 1.25f) {
        val u = (postCrack / (FRACTURE_OPEN_SEC * 1.25f)).coerceIn(0f, 1f)
        val crackVis = sin(PI.toFloat() * u) * globalFade
        val midX = (sim.leftBody.x + sim.rightBody.x) * 0.5f
        val midY = (sim.leftBody.y + sim.rightBody.y) * 0.5f
        val sc = (sim.leftBody.scale + sim.rightBody.scale) * 0.5f
        val rot = (sim.leftBody.rotationDeg + sim.rightBody.rotationDeg) * 0.5f
        withTransform({
            translate(midX, midY)
            rotate(rot, Offset.Zero)
            scale(sc, sc, Offset.Zero)
        }) {
            drawPath(
                path = crackPath,
                color = Color(0xFF3A0418).copy(alpha = 0.72f * crackVis),
                style = Stroke(width = sim.crackStrokePx / sc, cap = StrokeCap.Round),
            )
        }
    }

    drawActiveParticles(sim, sim.leftBody, heartColor, globalFade)
    drawActiveParticles(sim, sim.rightBody, heartColor, globalFade)
}

private fun DrawScope.drawFragmentBody(
    sim: HeartbreakSimulation,
    body: FragmentBody,
    halfPath: Path,
    heartColor: Color,
    layerPaint: Paint,
    globalFade: Float,
) {
    val d = body.dissolution
    if (d >= 1f) return

    val tailFade = (1f - ((d - 0.88f) / 0.12f).coerceIn(0f, 1f)) * globalFade
    if (tailFade <= 0f) return

    if (d <= 0.005f) {
        withTransform({
            translate(body.x, body.y)
            rotate(body.rotationDeg, Offset.Zero)
            scale(body.scale, body.scale, Offset.Zero)
        }) {
            drawPath(halfPath, color = heartColor.copy(alpha = globalFade))
        }
        return
    }

    val pad = sim.iconSizePx * 0.8f
    withTransform({
        translate(body.x, body.y)
        rotate(body.rotationDeg, Offset.Zero)
        scale(body.scale, body.scale, Offset.Zero)
    }) {
        val nc = drawContext.canvas.nativeCanvas
        val saveId = nc.saveLayer(-pad, -pad, pad, pad, layerPaint)
        drawPath(halfPath, color = heartColor.copy(alpha = tailFade))
        for (i in 0 until body.nextSpecIndex) {
            val s = body.specs[i]
            val localU = ((d - s.triggerT) / 0.18f).coerceIn(0f, 1f)
            val erode = s.erodeRadius * (0.45f + 1.25f * (1f - (1f - localU) * (1f - localU)))
            drawCircle(
                color = Color.Black,
                radius = erode,
                center = Offset(s.localX, s.localY),
                blendMode = BlendMode.DstOut,
            )
            drawCircle(
                color = Color.Black,
                radius = erode * 0.68f,
                center = Offset(s.localX + s.biteJitterX, s.localY + s.biteJitterY),
                blendMode = BlendMode.DstOut,
            )
        }
        nc.restoreToCount(saveId)
    }
}

private fun DrawScope.drawActiveParticles(
    sim: HeartbreakSimulation,
    body: FragmentBody,
    heartColor: Color,
    globalFade: Float,
) {
    val edgeLimitY = minOf(sim.safeBottom, sim.controlsLimitY + 14f * sim.dpPx)
    val fadeBand = 16f * sim.dpPx

    for (i in 0 until body.nextSpecIndex) {
        val p = body.pool[i]
        if (!p.active) continue

        val tau = (p.age / p.life).coerceIn(0f, 1f)
        val distEdge = minOf(
            p.x - p.radius - sim.safeLeft,
            sim.safeRight - (p.x + p.radius),
            edgeLimitY - (p.y + p.radius),
        )
        val edgeAlpha = (distEdge / fadeBand).coerceIn(0f, 1f)
        val alpha = (1f - tau).pow(1.3f) * 0.90f * edgeAlpha * globalFade
        if (alpha <= 0.01f) continue

        val r = p.radius * (1f - 0.72f * tau)
        val tint = if (p.shadeShift >= 0f) {
            lerp(heartColor, Color(0xFFFF80AB), p.shadeShift)
        } else {
            lerp(heartColor, Color(0xFFB0124A), -p.shadeShift)
        }
        drawCircle(
            color = tint,
            radius = r,
            center = Offset(p.x, p.y),
            alpha = alpha,
        )
    }
}

private class TiltSensorTracker(private val context: Context) : SensorEventListener {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager

    private var activeSensor: Sensor? = null
    private var sensorType: Int = 0
    private val rotMatrix = FloatArray(9)
    private val accelLp = FloatArray(3)
    private var hasAccelSample = false

    @Volatile
    private var upX: Float = 0f

    @Volatile
    private var upY: Float = 1f

    @Volatile
    private var hasSample: Boolean = false

    fun register() {
        val sm = sensorManager ?: return
        val chosen = sm.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            ?: return
        activeSensor = chosen
        sensorType = chosen.type
        sm.registerListener(this, chosen, SensorManager.SENSOR_DELAY_GAME)
    }

    fun unregister() {
        val sm = sensorManager ?: return
        if (activeSensor != null) {
            sm.unregisterListener(this)
            activeSensor = null
        }
    }

    fun sampleScreenTiltX(): Float {
        if (!hasSample) return 0f
        val rotation = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        val gx = upX
        val gy = upY
        // Convert sensor "upward" gravity reaction vector to horizontal screen pull (+ right, - left).
        val raw = when (rotation) {
            Surface.ROTATION_90 -> gy
            Surface.ROTATION_180 -> gx
            Surface.ROTATION_270 -> -gy
            else -> -gx
        }.coerceIn(-1f, 1f)

        val mag = abs(raw)
        val deadZone = 0.08f
        if (mag <= deadZone) return 0f
        val rescaled = ((mag - deadZone) / (1f - deadZone)).coerceIn(0f, 1f)
        return if (raw >= 0f) rescaled else -rescaled
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (sensorType) {
            Sensor.TYPE_GRAVITY -> {
                val norm = 9.81f
                upX = (event.values[0] / norm).coerceIn(-1.2f, 1.2f)
                upY = (event.values[1] / norm).coerceIn(-1.2f, 1.2f)
                hasSample = true
            }
            Sensor.TYPE_ROTATION_VECTOR -> {
                SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
                upX = rotMatrix[6].coerceIn(-1f, 1f)
                upY = rotMatrix[7].coerceIn(-1f, 1f)
                hasSample = true
            }
            Sensor.TYPE_ACCELEROMETER -> {
                if (!hasAccelSample) {
                    accelLp[0] = event.values[0]
                    accelLp[1] = event.values[1]
                    accelLp[2] = event.values[2]
                    hasAccelSample = true
                } else {
                    val alpha = 0.82f
                    accelLp[0] = alpha * accelLp[0] + (1f - alpha) * event.values[0]
                    accelLp[1] = alpha * accelLp[1] + (1f - alpha) * event.values[1]
                    accelLp[2] = alpha * accelLp[2] + (1f - alpha) * event.values[2]
                }
                val norm = 9.81f
                upX = (accelLp[0] / norm).coerceIn(-1.2f, 1.2f)
                upY = (accelLp[1] / norm).coerceIn(-1.2f, 1.2f)
                hasSample = true
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}


