package com.lastwave.app.ui.skin

import android.os.Build
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.lastwave.app.data.skin.SkinAnimation
import com.lastwave.app.data.skin.SkinBeatTrigger
import com.lastwave.app.data.skin.SkinClock
import com.lastwave.app.data.skin.SkinElement
import com.lastwave.app.data.skin.SkinElementMotion
import com.lastwave.app.data.skin.SkinEvent
import com.lastwave.app.data.skin.SkinMoment
import com.lastwave.app.data.skin.SkinMotionProperty
import com.lastwave.app.data.skin.SkinPose
import com.lastwave.app.data.skin.SkinPoseTransition
import com.lastwave.app.data.skin.SkinRepeat
import com.lastwave.app.data.skin.lineProgress
import com.lastwave.app.data.skin.spectrumLevel
import com.lastwave.app.playback.rhythm.FluidRhythmEngine
import com.lastwave.app.ui.player.LyricsUiState
import com.lastwave.app.ui.player.activeLineIndex
import com.lastwave.app.ui.player.rememberPlayerReduceMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** What the page's elements share: the clocks they read while drawing, and the events they play on. */
@Stable
internal class SkinClocks {
    var progress by mutableFloatStateOf(0f)
    var line by mutableFloatStateOf(0f)
    val events = MutableSharedFlow<SkinEvent>(extraBufferCapacity = 16)

    /** How often the player opened, so `enter` starts over each time. */
    var openings = 0

    // Elements on screen ask for the clocks they use; a clock nobody uses does not run.
    private val users = mutableStateMapOf<SkinClock, Int>()

    fun add(clock: SkinClock) {
        users[clock] = (users[clock] ?: 0) + 1
    }

    fun remove(clock: SkinClock) {
        users[clock] = (users[clock] ?: 1) - 1
    }

    fun wants(clock: SkinClock) = (users[clock] ?: 0) > 0

    val wantsSpectrum get() = wants(SkinClock.BASS) || wants(SkinClock.MID) || wants(SkinClock.TREBLE)
    val wantsMusic get() = wants(SkinClock.BEAT) || wantsSpectrum
}

internal data class SkinMotionHost(val clocks: SkinClocks, val open: Boolean, val opening: Int, val song: String)

internal val LocalSkinMotionHost = compositionLocalOf<SkinMotionHost?> { null }

/** Watches the player for events, and runs the song and lyric clocks while an element uses them. */
@Composable
internal fun rememberSkinMotionHost(page: SkinPage, open: Boolean, lyrics: LyricsUiState, lyricsOffsetMs: Long): SkinMotionHost {
    val clocks = remember { SkinClocks() }
    val opening = remember(open) { if (open) ++clocks.openings else clocks.openings }
    val state = page.state
    // Not the video id, which can arrive after the song has started.
    val song = "${page.track.artist}|${page.track.title}"
    val seen = remember { arrayOfNulls<SkinMoment>(1) }
    val moment = SkinMoment(
        song = song,
        // A song that is loading was neither paused nor started.
        playing = state.isPlaying || (state.isBuffering && seen[0]?.playing == true),
        liked = page.isLiked,
        queueSize = state.queue.size,
    )
    LaunchedEffect(moment) {
        seen[0]?.let { before -> moment.eventsSince(before).forEach { clocks.events.tryEmit(it) } }
        seen[0] = moment
    }
    val wantsLine = clocks.wants(SkinClock.LINE)
    if (wantsLine || clocks.wants(SkinClock.PROGRESS)) {
        val lines = (lyrics as? LyricsUiState.Success)?.takeIf { it.isSynced && wantsLine }?.lines.orEmpty()
        LaunchedEffect(page.active, page.progressState, state.speed, lines, lyricsOffsetMs) {
            var current: Int? = null
            page.progressState.collectLatest { playhead ->
                // The playhead ticks only a few times a second; in between it is carried on from the last tick.
                var past = 0L
                while (true) {
                    val position = playhead.positionMs + (past * state.speed).toLong()
                    clocks.progress = if (playhead.durationMs > 0) (position.toFloat() / playhead.durationMs).coerceIn(0f, 1f) else 0f
                    val sung = position + lyricsOffsetMs
                    val index = activeLineIndex(lines, sung)
                    clocks.line = lines.getOrNull(index)
                        ?.let { lineProgress(sung, it.timeMs, it.durationMs, lines.getOrNull(index + 1)?.timeMs) } ?: 0f
                    if (current != null && index != current && index >= 0) clocks.events.tryEmit(SkinEvent.LINE)
                    current = index
                    if (!page.active) break
                    delay(CLOCK_INTERVAL_MS)
                    past += CLOCK_INTERVAL_MS
                }
            }
        }
    }
    return SkinMotionHost(clocks, open, opening, song)
}

/** An event's animation on one element; [time] is negative while it rests. */
private class SkinShot(val animation: SkinAnimation) {
    val time = mutableLongStateOf(-1L)
    var job: Job? = null
}

/** An element's motion with its animations looked up. With [still] the system asks for no animations. */
private class SkinMover(motion: SkinElementMotion, animations: Map<String, SkinAnimation>, still: Boolean) {
    /** The song and lyric clocks tell something instead of moving for show, so they go on when [still]. */
    val loops = motion.animate.mapNotNull { animations[it] }.filter {
        !still || it.clock == SkinClock.PROGRESS || it.clock == SkinClock.LINE ||
            (it.clock == SkinClock.TIME && it.repeat == SkinRepeat.ONCE)
    }
    val timedEndMs = loops.filter { it.clock == SkinClock.TIME }
        .maxOfOrNull { if (it.repeat == SkinRepeat.ONCE) it.roundMs else Long.MAX_VALUE } ?: 0L
    /** [still] starts where everything has already landed. */
    val startMs = if (still) Long.MAX_VALUE else 0L
    val time = mutableLongStateOf(startMs)
    val enter = motion.enter?.let { animations[it.animation] }
    val shots: Map<SkinEvent, SkinShot> = if (still) emptyMap() else {
        motion.on.mapNotNull { (event, name) -> animations[name]?.let { event to SkinShot(it) } }.toMap()
    }
    val clocks: Set<SkinClock> = buildSet {
        loops.forEach { if (it.clock != SkinClock.TIME) add(it.clock) }
        if (SkinEvent.BEAT in shots) add(SkinClock.BEAT)
        if (SkinEvent.LINE in shots) add(SkinClock.LINE)
    }
    val pose = SkinPose()

    private var blurPx = 0
    private var blur: RenderEffect? = null

    /** Kept while the radius stays, so a resting blur is not built again every frame. */
    fun blurOf(px: Int): RenderEffect? {
        if (px != blurPx) {
            blurPx = px
            blur = if (px > 0) BlurEffect(px.toFloat(), px.toFloat(), TileMode.Decal) else null
        }
        return blur
    }

    fun fire(scope: CoroutineScope, event: SkinEvent) {
        val shot = shots[event] ?: return
        shot.job?.cancel()
        shot.job = scope.launch {
            val self = currentCoroutineContext()[Job]
            shot.time.longValue = 0L
            try {
                shot.time.advanceTo(shot.animation.roundMs)
            } finally {
                // Unless the same event has already started it again.
                if (shot.job === self) shot.time.longValue = -1L
            }
        }
    }
}

/**
 * Where [element]'s animations, events and states put it, as a step inside the element's own
 * graphicsLayer, or null when it has none. [lookup] gives the value of a name in a state's `when`.
 */
@Composable
internal fun rememberElementMotion(
    element: SkinElement,
    page: SkinPage,
    lookup: (String) -> String?,
): (GraphicsLayerScope.() -> Unit)? {
    val motion = element.motion ?: return null
    val host = LocalSkinMotionHost.current ?: return null
    val beat = LocalSkinBeat.current
    val still = rememberPlayerReduceMotion()
    val mover = remember(motion, page.spec.animations, still) { SkinMover(motion, page.spec.animations, still) }

    if (mover.clocks.isNotEmpty()) {
        DisposableEffect(host.clocks, mover) {
            mover.clocks.forEach { host.clocks.add(it) }
            onDispose { mover.clocks.forEach { host.clocks.remove(it) } }
        }
    }
    if (mover.timedEndMs > 0) {
        LaunchedEffect(mover, page.active) { if (page.active) mover.time.advanceTo(mover.timedEndMs) }
    }
    // A fresh state, not a reset one: a reset in an effect would show the finished pose for a frame first.
    val enterTime = remember(mover, host.opening, if (motion.enter?.eachSong == true) host.song else null) {
        mutableLongStateOf(mover.startMs)
    }
    if (mover.enter != null) {
        LaunchedEffect(enterTime, host.open) { if (host.open) enterTime.advanceTo(mover.enter.roundMs) }
    }
    if (mover.shots.isNotEmpty()) {
        LaunchedEffect(mover, host.clocks, host.open) {
            if (!host.open) return@LaunchedEffect
            mover.fire(this, SkinEvent.OPEN)
            host.clocks.events.collect { mover.fire(this, it) }
        }
    }
    if (SkinEvent.BEAT in mover.shots && beat != null && page.active) {
        LaunchedEffect(mover, beat) {
            val trigger = SkinBeatTrigger()
            snapshotFlow { beat.level }.collect { if (trigger.hit(it)) mover.fire(this, SkinEvent.BEAT) }
        }
    }
    val weights = motion.states.map { state ->
        animateFloatAsState(if (state.condition.holds(lookup)) 1f else 0f, state.transition.spec(), label = "skinState")
    }

    return {
        val pose = mover.pose
        pose.reset()
        mover.loops.forEach { animation ->
            val position = when (animation.clock) {
                SkinClock.TIME -> animation.positionAt(mover.time.longValue)
                SkinClock.PROGRESS -> host.clocks.progress
                SkinClock.LINE -> host.clocks.line
                SkinClock.BEAT -> beat?.level ?: 0f
                // The bands are a plain array; reading the frame is what redraws this when they change.
                else -> if (beat != null && beat.frame > 0) spectrumLevel(FluidRhythmEngine.bands, animation.clock) else 0f
            }
            animation.addTo(pose, position)
        }
        mover.enter?.let { it.addTo(pose, it.positionAt(enterTime.longValue, once = true)) }
        mover.shots.values.forEach { shot ->
            val elapsed = shot.time.longValue
            if (elapsed >= 0) shot.animation.addTo(pose, shot.animation.positionAt(elapsed, once = true))
        }
        motion.states.forEachIndexed { i, state -> state.addTo(pose, weights[i].value) }
        add(pose)
        // Blur needs Android 12.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            mover.blurOf(pose[SkinMotionProperty.BLUR].coerceIn(0f, 100f).dp.toPx().roundToInt())?.let { renderEffect = it }
        }
    }
}

/** On top of what the layer already does: the element's own turn, fade and loop. */
private fun GraphicsLayerScope.add(pose: SkinPose) {
    translationX += pose[SkinMotionProperty.X].dp.toPx()
    translationY += pose[SkinMotionProperty.Y].dp.toPx()
    scaleX = (scaleX * pose[SkinMotionProperty.SCALE] * pose[SkinMotionProperty.SCALE_X]).coerceIn(0f, MAX_SCALE)
    scaleY = (scaleY * pose[SkinMotionProperty.SCALE] * pose[SkinMotionProperty.SCALE_Y]).coerceIn(0f, MAX_SCALE)
    rotationZ += pose[SkinMotionProperty.ROTATE]
    rotationX += pose[SkinMotionProperty.ROTATE_X]
    rotationY += pose[SkinMotionProperty.ROTATE_Y]
    alpha = (alpha * pose[SkinMotionProperty.OPACITY]).coerceIn(0f, 1f)
}

private fun SkinPoseTransition.spec(): FiniteAnimationSpec<Float> {
    val spring = this.spring ?: return TweenSpec(durationMs, easing = Easing { easing.transform(it) })
    return SpringSpec(spring.damping, spring.stiffness)
}

/** Runs on from where it stands until [endMs], at the system's animation speed; with animations off it is there at once. */
private suspend fun MutableLongState.advanceTo(endMs: Long) {
    val scale = currentCoroutineContext()[MotionDurationScale]?.scaleFactor ?: 1f
    if (scale <= 0f) {
        if (endMs != Long.MAX_VALUE) longValue = endMs
        return
    }
    val from = longValue
    if (from >= endMs) return
    val start = withFrameNanos { it }
    while (longValue < endMs) {
        longValue = withFrameNanos { from + ((it - start) / (1_000_000.0 * scale)).toLong() }.coerceAtMost(endMs)
    }
}

/** Stands in for the page's full state lookup: the states a pose needs most, and the skin's settings. */
internal fun SkinPage.motionState(name: String): String? = when (name) {
    "playing" -> state.isPlaying.toString()
    "liked" -> isLiked.toString()
    "shuffle" -> state.shuffleEnabled.toString()
    "repeat" -> (state.repeatMode != Player.REPEAT_MODE_OFF).toString()
    else -> if (name.startsWith("$")) skin.values[name.removePrefix("$")] else null
}

private const val CLOCK_INTERVAL_MS = 33L
private const val MAX_SCALE = 10f
