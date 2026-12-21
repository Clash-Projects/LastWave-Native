package com.lastwave.app.playback.automix.engine

import android.os.SystemClock
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.automix.analysis.AcousticSignatureExtractor
import com.lastwave.app.playback.automix.analysis.AcousticSignature
import com.lastwave.app.playback.automix.analysis.AnalysisInput
import com.lastwave.app.playback.automix.analysis.WindowAnalysis
import com.lastwave.app.playback.automix.api.AutoMixPreferences
import com.lastwave.app.playback.automix.api.AutoMixSettings
import com.lastwave.app.playback.automix.api.ThermalProfile
import com.lastwave.app.playback.automix.api.MixShape
import com.lastwave.app.playback.automix.api.BlendPhase
import com.lastwave.app.playback.automix.api.DeckBlendTelemetry
import com.lastwave.app.playback.automix.api.MixDeckView
import com.lastwave.app.playback.automix.api.MixView
import com.lastwave.app.playback.automix.api.TrackChromeSummary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Sole owner of an AutoMix transition: analysis requests, the plan, the
 * standby's cue, the blend, the hand-over and every way it can end. Main
 * thread only.
 *
 * A running blend holds immutable references to its two decks, so nothing
 * MusicPlayer does to `player` mid-blend can make it fade the wrong deck,
 * and every interruption goes through [endTransition], which commits a blend
 * that has already handed over and reverts one that has not.
 */
@Singleton
class DualDeckTransportCoordinator @Inject constructor(
    preferences: AutoMixPreferences,
    private val analyzer: AcousticSignatureExtractor,
) {
    class Tick(
        val primary: ExoPlayer,
        val standby: ExoPlayer?,
        val current: PlayableTrack?,
        val currentItem: MediaItem?,
        val next: PlayableTrack?,
        val nextItem: MediaItem?,
        val positionMs: Long,
        val durationMs: Long,
    )

    private class Session(
        val outgoing: ExoPlayer,
        val incoming: ExoPlayer,
        val plan: MixPlan,
        val userParameters: PlaybackParameters,
        val outgoingTaps: DeckTaps?,
        val incomingTaps: DeckTaps?,
        val startedAtMs: Long,
    ) {
        var handedOver = false
        var job: Job? = null
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _telemetry = MutableStateFlow(DeckBlendTelemetry.IDLE)
    val telemetry: StateFlow<DeckBlendTelemetry> = _telemetry.asStateFlow()

    private var settings = AutoMixSettings()
    val isEnabled: Boolean get() = settings.autoMixEnabled
    private var hardwareBypass = false
    private var jamActive = false
    private var transportPaused = false
    var baseVolume = 1f
        private set

    /** Both decks are audible and owned by AutoMix: neither may be re-armed or reused. */
    val isBlending: Boolean get() = session != null

    /** MusicPlayer hooks, installed once at start-up. */
    var onPerformDeckSwap: ((outgoing: ExoPlayer, incoming: ExoPlayer) -> Unit)? = null
    var onTransitionComplete: (() -> Unit)? = null
    var analysisInput: ((MediaItem) -> AnalysisInput?)? = null
    /** The deck's AutoMix taps; null when its sink is not on the processed float path. */
    var deckSink: ((ExoPlayer) -> DeckTaps?)? = null

    private var pairKey: String? = null
    private var decision: MixDecision? = null
    private var decisionInputs: String? = null
    private var cuedStandbyFor: String? = null
    private var session: Session? = null
    private var tempoRestore: Job? = null
    private var tempoOwned: Pair<ExoPlayer, PlaybackParameters>? = null
    private var preRampOwned: Triple<ExoPlayer, PlaybackParameters, Float>? = null
    private var swapping = false
    private var armedKicks: KickTap? = null
    /** The songs and analysis the current decision was made from, for the mix view. */
    private var planContext: PlanContext? = null

    private class PlanContext(
        val outgoing: PlayableTrack,
        val incoming: PlayableTrack,
        val outgoingDurationMs: Long,
        val outgoingSignature: AcousticSignature?,
        val incomingSignature: AcousticSignature?,
    )

    init {
        scope.launch {
            preferences.settings.collect { latest ->
                val changed = latest != settings
                settings = latest
                if (!latest.autoMixEnabled) endTransition() else if (changed && session == null) resetPlan()
            }
        }
    }

    fun setBaseVolume(volume: Float) {
        baseVolume = volume.coerceIn(0f, 1f)
    }

    /** Pause/resume from the transport: a blend holds still instead of finishing unheard. */
    fun setTransportPaused(paused: Boolean) {
        if (transportPaused == paused) return
        transportPaused = paused
        val active = session ?: return
        runCatching {
            if (paused) {
                active.outgoing.pause()
                active.incoming.pause()
            } else {
                active.outgoing.play()
                active.incoming.play()
            }
        }
    }

    fun updateHardwareBypassState(active: Boolean) {
        hardwareBypass = active
        if (active) endTransition()
    }

    /** Listen Together keeps every listener on the same song edge: no mixing. */
    fun setJamActive(active: Boolean) {
        jamActive = active
        if (active) endTransition()
    }

    /**
     * The speed and pitch the user chose for [player], while AutoMix is
     * stretching it for a beat match; null when AutoMix does not own its tempo.
     */
    fun userParametersFor(player: Player): PlaybackParameters? =
        session?.takeIf {
            it.plan.beatLocked && (it.incoming === player || (it.outgoing === player && abs(it.plan.outgoingTempoRatio - 1f) > 0.001f))
        }?.userParameters
            ?: tempoOwned?.takeIf { it.first === player }?.second
            ?: preRampOwned?.takeIf { it.first === player }?.second

    /**
     * The host ticker only needs its fine cadence from just before the planned
     * blend start until the blend ends; the rest of the song a coarse tick
     * decides and cues just as well.
     */
    fun needsFineTicks(positionMs: Long): Boolean =
        session != null || (decision as? MixPlan)?.let { positionMs >= it.startOutAtMs() - FINE_TICK_LEAD_MS } == true

    /** Where the incoming deck starts: a beat-locked plan leads in silently to lock phase. */
    private fun MixPlan.startInMs(): Long =
        (cueInMs - (if (beatLocked) LOCK_LEAD_MS * incomingTempoRatio else 0f).toLong()).coerceAtLeast(0L)

    /** Outgoing position at which [startInMs] must begin playing. */
    private fun MixPlan.startOutAtMs(): Long = cueOutMs - ((cueInMs - startInMs()) / tempoRatio).toLong()

    fun onTick(tick: Tick) {
        if (session != null) return
        if (!isEnabled || hardwareBypass || jamActive) {
            resetPlan()
            return
        }
        val current = tick.current
        val currentItem = tick.currentItem
        val next = tick.next
        val nextItem = tick.nextItem
        if (current == null || currentItem == null || next == null || nextItem == null || tick.durationMs <= 0L ||
            tick.primary.repeatMode == Player.REPEAT_MODE_ONE || nextItem.mediaId == currentItem.mediaId
        ) {
            resetPlan()
            return
        }
        val outKey = analysisKey(currentItem)
        val inKey = analysisKey(nextItem)
        val pair = "$outKey>$inKey"
        if (pair != pairKey) {
            resetPlan()
            pairKey = pair
        }
        val remaining = tick.durationMs - tick.positionMs
        if (tick.positionMs < tick.durationMs / 4 && remaining > LOOK_AHEAD_MS) return

        requestAnalysis(outKey, current, currentItem)
        requestAnalysis(inKey, next, nextItem)
        val outSignature = analyzer.signature(outKey)
        val inSignature = analyzer.signature(inKey)
        // Mid-glide after a beatmix the deck runs at the matched tempo, not the user's.
        val userParameters = userParametersFor(tick.primary) ?: tick.primary.playbackParameters
        val inputs = "${outSignature != null}|${inSignature != null}|${tick.durationMs / 1_000}|" +
            "${userParameters.speed}|${userParameters.pitch}"
        val settled = analyzer.isSettled(outKey) && analyzer.isSettled(inKey)
        if (inputs != decisionInputs && (settled || remaining <= DECIDE_BY_REMAINING_MS)) {
            decisionInputs = inputs
            decision = TransitionPlanner.plan(
                PlanInput(
                    outgoing = current,
                    incoming = next,
                    outgoingDurationMs = tick.durationMs,
                    incomingDurationMs = inSignature?.durationMs ?: next.durationMs ?: 0L,
                    outgoingSignature = outSignature,
                    incomingSignature = inSignature,
                    settings = settings,
                    userSpeed = userParameters.speed,
                    userPitch = userParameters.pitch,
                ),
            ).also { logDecision(current, next, it) }
            planContext = PlanContext(current, next, tick.durationMs, outSignature, inSignature)
            cuedStandbyFor = null
        }
        publishPlan(next)

        val plan = decision as? MixPlan ?: return
        val standby = tick.standby ?: return
        if (standby.currentMediaItem?.mediaId != nextItem.mediaId) return
        val startIn = plan.startInMs()
        // Cue the standby while it is still idle so it is buffered at the cue point, not at 0:00.
        if (cuedStandbyFor != pair && !standby.isPlaying) {
            if (abs(standby.currentPosition - startIn) > CUE_TOLERANCE_MS) standby.seekTo(startIn)
            cuedStandbyFor = pair
            // The outgoing deck's kicks are measured ahead of the mix; the
            // incoming one's during the silent lock-in.
            if (plan.beatLocked) armedKicks = deckSink?.invoke(tick.primary)?.kicks?.also { it.enabled = true }
        }
        if (transportPaused || !tick.primary.playWhenReady) return
        if (plan.beatLocked && abs(plan.outgoingTempoRatio - 1f) > 0.001f) {
            maybePreRampOutgoing(tick.primary, plan, tick.positionMs, userParameters)
        }
        if (standby.playbackState != Player.STATE_READY) return
        if (tick.positionMs < plan.startOutAtMs()) return
        val runPlan = if (tick.positionMs > plan.cueOutMs + LATE_START_TOLERANCE_MS) {
            latePlan(plan, tick.positionMs) ?: return
        } else {
            plan
        }
        // A beat-locked deck starts where the outgoing song actually is, not where the tick expected it.
        val from = if (runPlan.beatLocked) runPlan.incomingTimeFor(tick.positionMs).coerceAtLeast(0L) else runPlan.cueInMs
        start(tick.primary, standby, runPlan, from)
    }

    /** The user landed inside or past the window (seek, late resolve): a short clean fade from here. */
    private fun latePlan(plan: MixPlan, positionMs: Long): MixPlan? {
        val left = plan.endOutMs - positionMs
        if (left < MIN_LATE_FADE_MS) return null
        val late = MixPlan(
            cueOutMs = positionMs,
            cueInMs = plan.cueInMs,
            overlapMs = minOf(left, LATE_FADE_MS),
            shape = MixShape.EQUAL_POWER,
            style = com.lastwave.app.playback.automix.api.TransitionStyle.PERCEPTUAL_FADE,
        )
        decision = late
        return late
    }

    private fun start(outgoing: ExoPlayer, incoming: ExoPlayer, plan: MixPlan, startIn: Long) {
        val userParameters = userParametersFor(outgoing) ?: outgoing.playbackParameters
        cancelTempoRamps()
        val outSink = deckSink?.invoke(outgoing)
        val inSink = deckSink?.invoke(incoming)
        incoming.volume = 0f
        if (abs(incoming.currentPosition - startIn) > CUE_TOLERANCE_MS) incoming.seekTo(startIn)
        val targetOutSpeed = if (plan.beatLocked) plan.outgoingTempoRatio else userParameters.speed
        if (abs(outgoing.playbackParameters.speed - targetOutSpeed) > 0.001f) {
            runCatching { outgoing.playbackParameters = PlaybackParameters(targetOutSpeed, userParameters.pitch) }
        }
        incoming.playbackParameters = if (plan.beatLocked) PlaybackParameters(plan.incomingTempoRatio, 1f) else userParameters
        plan.bassSwapAtMs?.let { swapAt ->
            val rampUs = plan.bassSwapRampMs * 1000
            val swapInUs = plan.incomingTimeFor(swapAt) * 1000
            val outMid = if (plan.midScoopActive) {
                EqAutomation(swapAt * 1000, 1f, 0.25f, (plan.endOutMs - swapAt).coerceAtLeast(500L) * 1000)
            } else null
            val outEcho = if (plan.echoOutAtMs != null && settings.thermalProfile != ThermalProfile.ECO) {
                EchoAutomation(atUs = plan.echoOutAtMs * 1000, delayUs = plan.echoOutDelayMs * 1000)
            } else null
            outSink?.eq?.schedule(
                bass = EqAutomation(swapAt * 1000, 1f, 0f, rampUs),
                treble = null,
                mid = outMid,
                echo = outEcho,
            )
            // The incoming song enters on its mids: highs open over the first
            // half, the bass arrives on the swap downbeat.
            val trebleOpens = plan.shape == MixShape.BASS_SWAP
            val inMid = if (plan.midScoopActive) {
                EqAutomation(plan.cueInMs * 1000, 0.25f, 1f, (swapInUs - plan.cueInMs * 1000).coerceAtLeast(1L))
            } else null
            inSink?.eq?.schedule(
                bass = EqAutomation(swapInUs, 0f, 1f, (rampUs * plan.tempoRatio).toLong()),
                treble = if (trebleOpens) {
                    EqAutomation(plan.cueInMs * 1000, 0f, 1f, (swapInUs - plan.cueInMs * 1000).coerceAtLeast(1L))
                } else {
                    null
                },
                mid = inMid,
            )
        }
        if (plan.beatLocked) {
            outSink?.kicks?.enabled = true
            inSink?.kicks?.enabled = true
        }
        outSink?.level?.enabled = true
        inSink?.level?.enabled = true
        incoming.play()
        val started = Session(
            outgoing, incoming, plan, userParameters,
            outSink, inSink,
            SystemClock.elapsedRealtime(),
        )
        session = started
        _telemetry.update {
            it.copy(
                phase = BlendPhase.BLENDING,
                blendProgress = 0f,
                activeTransitionStyle = plan.style,
                spliceStartPositionMs = plan.cueOutMs,
                spliceDurationMs = plan.overlapMs,
                syncedBpm = plan.bpm,
                harmonicKeyPair = plan.keyPair,
                isVocalProtected = plan.vocalSafe,
                view = mixView(plan),
            )
        }
        Log.i(TAG, "Blend start: ${describe(plan)} incomingAt=${startIn}ms")
        started.job = scope.launch { run(started) }
    }

    private suspend fun run(active: Session) {
        val lock = if (active.plan.beatLocked) {
            PhaseLock(
                plan = active.plan,
                outgoingKicks = active.outgoingTaps?.kicks,
                incomingKicks = active.incomingTaps?.kicks,
                outKicksSinceUs = (active.plan.cueOutMs - KICK_LOOKBACK_MS).coerceAtLeast(0L) * 1000L,
                inKicksSinceUs = active.plan.startInMs() * 1000L,
            )
        } else null
        val level = LevelGuide(active.outgoingTaps?.level, active.incomingTaps?.level)
        while (scope.isActive) {
            delay(tickIntervalMs())
            if (transportPaused) {
                lock?.reset()
                continue
            }
            val outgoing = active.outgoing
            val incoming = active.incoming
            val elapsed = SystemClock.elapsedRealtime() - active.startedAtMs
            val outgoingDone = outgoing.playbackState == Player.STATE_ENDED || outgoing.playerError != null
            if (incoming.playerError != null) {
                Log.w(TAG, "Incoming deck failed mid-blend", incoming.playerError)
                endTransition()
                return
            }
            val inPos = incoming.currentPosition
            // Progress follows the incoming deck's own clock: if it stalls
            // buffering, the blend waits instead of fading into silence.
            val progress = ((inPos - active.plan.cueInMs).toFloat() /
                (active.plan.overlapMs * active.plan.tempoRatio)).coerceIn(0f, 1f)
            lock?.update(outgoing, incoming, progress)
            val (outGain, inGain) = MixCurve.gains(progress, active.plan.shape)
            val trim = level.correction(progress, if (outgoingDone) 0f else outGain, inGain)
            outgoing.volume = if (outgoingDone) 0f else (outGain * trim * baseVolume).coerceAtMost(1f)
            incoming.volume = (inGain * trim * baseVolume).coerceAtMost(1f)
            _telemetry.update { it.copy(blendProgress = progress) }
            if (!active.handedOver && (progress >= MixCurve.handOverPoint(active.plan.shape) || outgoingDone)) {
                handOver(active)
            }
            // A deck that never starts must not hold the queue forever.
            val overdue = elapsed > active.plan.overlapMs / active.plan.outgoingTempoRatio + LOCK_LEAD_MS + WATCHDOG_SLACK_MS
            if (progress >= 1f || overdue) break
        }
        complete(active)
    }

    private fun handOver(active: Session) {
        active.handedOver = true
        swapping = true
        try {
            onPerformDeckSwap?.invoke(active.outgoing, active.incoming)
        } catch (error: Exception) {
            Log.e(TAG, "Deck hand-over failed", error)
        } finally {
            swapping = false
        }
    }

    private fun complete(active: Session) {
        if (session !== active) return
        if (!active.handedOver) handOver(active)
        session = null
        stopKickTaps(active)
        silence(active.outgoing)
        active.incoming.volume = baseVolume
        active.outgoingTaps?.eq?.clear()
        active.incomingTaps?.eq?.restore()
        if (active.plan.beatLocked) glideTempo(active.incoming, active.userParameters)
        runCatching { onTransitionComplete?.invoke() }
        Log.i(TAG, "Blend complete")
        resetPlan(keepTelemetry = true)
        _telemetry.update { it.copy(phase = BlendPhase.MIX_COMPLETED, blendProgress = 1f) }
        scope.launch {
            delay(COMPLETED_BADGE_MS)
            if (session == null && _telemetry.value.phase == BlendPhase.MIX_COMPLETED) {
                _telemetry.value = DeckBlendTelemetry.IDLE
            }
        }
    }

    /**
     * Ends whatever AutoMix is doing, right now. Called for every
     * interruption (seek, skip, queue edit, speed, Cast, errors, release): a
     * blend past its hand-over is committed to the new song, one before it is
     * reverted to the old song at full level.
     */
    fun endTransition() {
        // The hand-over itself replays MusicPlayer's transition callbacks.
        if (swapping) return
        finishTempoGlide()
        val active = session
        if (active == null) {
            restorePreRamp()
            resetPlan()
            return
        }
        preRampOwned = null
        session = null
        active.job?.cancel()
        stopKickTaps(active)
        if (active.handedOver) {
            silence(active.outgoing)
            active.incoming.volume = baseVolume
            if (active.plan.beatLocked) runCatching { active.incoming.playbackParameters = active.userParameters }
            active.outgoingTaps?.eq?.clear()
            active.incomingTaps?.eq?.restore()
            runCatching { onTransitionComplete?.invoke() }
            Log.i(TAG, "Blend interrupted after hand-over: committed")
        } else {
            silence(active.incoming)
            runCatching { active.incoming.playbackParameters = active.userParameters }
            if (active.plan.beatLocked) runCatching { active.outgoing.playbackParameters = active.userParameters }
            active.outgoing.volume = baseVolume
            active.incomingTaps?.eq?.clear()
            active.outgoingTaps?.eq?.restore()
            Log.i(TAG, "Blend interrupted before hand-over: reverted")
        }
        resetPlan()
    }

    private fun stopKickTaps(active: Session) {
        for (taps in listOfNotNull(active.outgoingTaps, active.incomingTaps)) {
            taps.kicks.enabled = false
            taps.level.enabled = false
        }
    }

    private fun silence(deck: ExoPlayer) {
        runCatching {
            deck.volume = 0f
            deck.pause()
        }
    }

    /** Eases the incoming deck from the matched tempo back to the user's speed, too slowly to hear. */
    private fun glideTempo(deck: ExoPlayer, target: PlaybackParameters) {
        val from = deck.playbackParameters.speed
        if (abs(from - target.speed) < 0.001f) {
            runCatching { deck.playbackParameters = target }
            return
        }
        tempoOwned = deck to target
        tempoRestore = scope.launch {
            for (step in 1..GLIDE_STEPS) {
                delay(GLIDE_STEP_MS)
                val speed = from + (target.speed - from) * step / GLIDE_STEPS
                runCatching { deck.playbackParameters = PlaybackParameters(speed, target.pitch) }
            }
            tempoOwned = null
        }
    }

    private fun maybePreRampOutgoing(
        primary: ExoPlayer,
        plan: MixPlan,
        positionMs: Long,
        userParameters: PlaybackParameters,
    ) {
        val rampEnd = plan.startOutAtMs()
        val rampStart = (rampEnd - PRE_TEMPO_RAMP_MS).coerceAtLeast(0L)
        if (positionMs < rampStart) return
        val active = preRampOwned?.takeIf { it.first === primary } ?: run {
            if (tempoOwned?.first === primary) cancelTempoRamps()
            Triple(primary, userParameters, primary.playbackParameters.speed).also { preRampOwned = it }
        }
        val frac = ((positionMs - rampStart).toFloat() / (rampEnd - rampStart).coerceAtLeast(1L)).coerceIn(0f, 1f)
        val targetSpeed = active.third + (plan.outgoingTempoRatio - active.third) * frac
        if (abs(primary.playbackParameters.speed - targetSpeed) >= MIN_PRE_RAMP_STEP) {
            runCatching { primary.playbackParameters = PlaybackParameters(targetSpeed, userParameters.pitch) }
        }
    }

    private fun cancelTempoRamps() {
        tempoRestore?.cancel()
        tempoRestore = null
        tempoOwned = null
        preRampOwned = null
    }

    private fun restorePreRamp() {
        val ramp = preRampOwned ?: return
        preRampOwned = null
        runCatching { ramp.first.playbackParameters = ramp.second }
    }

    private fun finishTempoGlide() {
        val owned = tempoOwned ?: return
        tempoRestore?.cancel()
        tempoRestore = null
        tempoOwned = null
        runCatching { owned.first.playbackParameters = owned.second }
    }

    private fun tickIntervalMs(): Long = when (settings.thermalProfile) {
        ThermalProfile.ECO -> 35L
        ThermalProfile.BALANCED -> TICK_MS
        ThermalProfile.PERFORMANCE -> 15L
    }

    /** Pre-analyses upcoming queue tracks according to [ThermalProfile]. */
    fun preAnalyzeQueue(upcoming: List<Pair<PlayableTrack, MediaItem>>) {
        if (!isEnabled || hardwareBypass || jamActive || session != null) return
        val limit = when (settings.thermalProfile) {
            ThermalProfile.ECO -> 1
            ThermalProfile.BALANCED -> 2
            ThermalProfile.PERFORMANCE -> 3
        }
        for ((track, item) in upcoming.take(limit)) {
            requestAnalysis(analysisKey(item), track, item)
        }
    }

    /** Picks a better next track index when smart DJ queue ordering is enabled, or null to keep order. */
    fun chooseSmartNextIndex(
        currentTrack: PlayableTrack,
        currentItem: MediaItem,
        candidates: List<Triple<Int, PlayableTrack, MediaItem>>,
    ): Int? {
        if (!isEnabled || !settings.smartQueueOrderEnabled || settings.thermalProfile == ThermalProfile.ECO) return null
        if (hardwareBypass || jamActive || session != null) return null
        val outSig = analyzer.signature(analysisKey(currentItem)) ?: return null
        val scored = candidates.map { (idx, track, item) ->
            Triple(idx, track, analyzer.signature(analysisKey(item)))
        }
        return ContinuousDjQueuePlanner.pickBestNextIndex(currentTrack, outSig, scored)
    }

    private fun requestAnalysis(key: String, track: PlayableTrack, item: MediaItem) {
        if (analyzer.isSettled(key)) return
        val input = analysisInput?.invoke(item) ?: return
        analyzer.request(key, track, input, allowMidFallback = settings.thermalProfile != ThermalProfile.ECO)
    }

    private fun publishPlan(next: PlayableTrack) {
        val preview = TrackChromeSummary(
            title = next.title,
            artist = next.artist,
            artworkUrl = next.artworkUrl,
            durationMs = next.durationMs ?: 0L,
        )
        _telemetry.value = when (val current = decision) {
            null -> DeckBlendTelemetry(phase = BlendPhase.PRE_ANALYZING, incomingTrackPreview = preview)
            is MixBypass -> DeckBlendTelemetry.IDLE
            is MixPlan -> DeckBlendTelemetry(
                phase = BlendPhase.ARMED,
                activeTransitionStyle = current.style,
                syncedBpm = current.bpm,
                harmonicKeyPair = current.keyPair,
                spliceStartPositionMs = current.cueOutMs,
                spliceDurationMs = current.overlapMs,
                incomingTrackPreview = preview,
                isVocalProtected = current.vocalSafe,
                view = mixView(current),
            )
        }
    }

    private fun resetPlan(keepTelemetry: Boolean = false) {
        restorePreRamp()
        armedKicks?.enabled = false
        armedKicks = null
        pairKey = null
        decision = null
        decisionInputs = null
        cuedStandbyFor = null
        planContext = null
        if (!keepTelemetry && _telemetry.value.phase != BlendPhase.MIX_COMPLETED) {
            _telemetry.value = DeckBlendTelemetry.IDLE
        }
    }

    /** The planned mix as the UI draws it; decks without analysis simply have no waveform. */
    private fun mixView(plan: MixPlan): MixView? {
        val context = planContext ?: return null
        val outro = context.outgoingSignature?.outro
        val intro = context.incomingSignature?.intro
        fun deck(track: PlayableTrack, durationMs: Long, window: WindowAnalysis?) = MixDeckView(
            title = track.title,
            artist = track.artist,
            artworkUrl = track.artworkUrl,
            durationMs = durationMs,
            bpm = window?.grid?.takeIf { it.confidence >= BPM_DISPLAY_CONFIDENCE }?.bpm,
            camelotKey = window?.camelotKey?.takeIf { window.keyConfidence >= KEY_DISPLAY_CONFIDENCE },
            bandsStartMs = window?.startMs ?: 0L,
            bands = window?.bands.orEmpty(),
        )
        return MixView(
            outgoing = deck(context.outgoing, context.outgoingDurationMs, outro),
            incoming = deck(
                context.incoming,
                context.incomingSignature?.durationMs ?: context.incoming.durationMs ?: 0L,
                intro,
            ),
            cueOutMs = plan.cueOutMs,
            cueInMs = plan.cueInMs,
            overlapMs = plan.overlapMs,
            tempoRatio = plan.tempoRatio,
            shape = plan.shape,
            bassSwapAtMs = plan.bassSwapAtMs,
            bassSwapRampMs = plan.bassSwapRampMs,
            downbeatMs = plan.outGrid?.downbeatMs,
            barMs = plan.outGrid?.barMs,
            bars = plan.bars,
            style = plan.style,
            keyPair = plan.keyPair,
        )
    }

    private fun logDecision(outgoing: PlayableTrack, incoming: PlayableTrack, decision: MixDecision) {
        val detail = when (decision) {
            is MixBypass -> "bypass (${decision.reason})"
            is MixPlan -> describe(decision)
        }
        Log.i(TAG, "Plan '${outgoing.title}' -> '${incoming.title}': $detail")
    }

    private fun describe(plan: MixPlan) =
        "${plan.style} ${plan.shape} out=${plan.cueOutMs}ms in=${plan.cueInMs}ms len=${plan.overlapMs}ms " +
            "tempo=${plan.tempoRatio}(out=${plan.outgoingTempoRatio},in=${plan.incomingTempoRatio}) bpm=${plan.bpm} " +
            "keys=${plan.keyPair} bassSwap=${plan.bassSwapAtMs} vocalSafe=${plan.vocalSafe}"

    /**
     * Keeps the summed level on a straight line from the outgoing song's own
     * level to the incoming one's, so a quiet intro under a loud outro neither
     * dips nor bumps. Each deck's level is measured live after its EQ and
     * before its volume; the gain curve's prediction (uncorrelated decks) is
     * corrected by at most -3/+2.5 dB, smoothed, and faded out at both ends.
     */
    private class LevelGuide(private val outgoing: LevelMeter?, private val incoming: LevelMeter?) {
        private var smoothed = 1f

        fun correction(progress: Float, outGain: Float, inGain: Float): Float {
            val outPower = outgoing?.power ?: 0.0
            val inPower = incoming?.power ?: 0.0
            val wanted = if (outPower < MIN_POWER || inPower < MIN_POWER) {
                1f
            } else {
                val predicted = outGain * outGain * outPower + inGain * inGain * inPower
                val target = (1 - progress) * outPower + progress * inPower
                val raw = sqrt(target / predicted.coerceAtLeast(MIN_POWER)).toFloat().coerceIn(MIN_TRIM, MAX_TRIM)
                val edge = (minOf(progress, 1 - progress) / EDGE_PROGRESS).coerceIn(0f, 1f)
                val taper = sin(edge * PI.toFloat() / 2).let { it * it }
                1f + (raw - 1f) * taper
            }
            smoothed += (wanted - smoothed) * SMOOTHING
            return smoothed
        }

        private companion object {
            const val MIN_POWER = 1e-7
            const val MIN_TRIM = 0.708f
            const val MAX_TRIM = 1.334f
            const val EDGE_PROGRESS = 0.08f
            const val SMOOTHING = 0.15f
        }
    }

    /**
     * Keeps the incoming deck on the outgoing deck's beat. ExoPlayer positions
     * on both decks follow their own audio clocks, so the gap between the
     * expected and actual incoming position is the audible flam. A large gap
     * is fixed by a seek while the incoming deck is still near silent; the
     * rest by nudging its speed at most 1.5 %.
     *
     * The target is corrected by where each deck's kicks really land in its
     * playback ([KickTap]) relative to its analysed grid, so a fixed offset
     * between the analysis decode and playback (codec priming) cannot flam.
     */
    private class PhaseLock(
        private val plan: MixPlan,
        private val outgoingKicks: KickTap?,
        private val incomingKicks: KickTap?,
        private val outKicksSinceUs: Long,
        private val inKicksSinceUs: Long,
    ) {
        private var smoothed = 0.0
        private var integralNudge = 0.0
        private var samples = 0
        private var seeks = 0
        private var lastSpeed = plan.incomingTempoRatio
        private var lastUpdateMs = SystemClock.elapsedRealtime()
        private var givenUp = false
        private var badSinceMs = 0L
        /** How long a seek takes to become audible; learned from the first seek's miss. */
        private var seekLatencyMs = 0.0
        private var measuringSeek = false
        private var correctionMs = 0.0
        private var loggedCorrection = false

        fun reset() {
            samples = 0
            lastUpdateMs = SystemClock.elapsedRealtime()
        }

        fun update(outgoing: ExoPlayer, incoming: ExoPlayer, progress: Float) {
            if (givenUp) {
                setSpeed(incoming, plan.incomingTempoRatio)
                return
            }
            if (progress >= RELEASE_PROGRESS) {
                setSpeed(incoming, (plan.incomingTempoRatio * (1.0 + integralNudge)).toFloat())
                return
            }
            if (!incoming.isPlaying || !outgoing.isPlaying) {
                samples = 0
                lastUpdateMs = SystemClock.elapsedRealtime()
                return
            }
            val now = SystemClock.elapsedRealtime()
            val dtSec = ((now - lastUpdateMs).coerceIn(1L, 200L)) / 1000.0
            lastUpdateMs = now
            updateCorrection()
            val error = incoming.currentPosition - plan.incomingTimeFor(outgoing.currentPosition) - correctionMs
            smoothed = if (samples == 0) error else smoothed * 0.7 + error * 0.3
            if (++samples < SETTLE_SAMPLES) return
            if (measuringSeek) {
                // The outgoing deck kept moving while the seek refilled: that delay shows as a lag.
                measuringSeek = false
                seekLatencyMs = (seekLatencyMs - smoothed / plan.incomingTempoRatio).coerceIn(0.0, MAX_SEEK_LATENCY_MS)
            }
            val inGain = MixCurve.gains(progress, plan.shape).second
            if (abs(smoothed) > SEEK_THRESHOLD_MS && seeks < MAX_SEEKS &&
                progress < SEEK_WINDOW_PROGRESS && inGain < SEEK_MAX_AUDIBLE_GAIN
            ) {
                seeks++
                samples = 0
                measuringSeek = true
                val target = incoming.currentPosition - smoothed + seekLatencyMs * plan.incomingTempoRatio
                incoming.seekTo(target.toLong().coerceAtLeast(0L))
                return
            }
            if (abs(smoothed) > GIVE_UP_MS) {
                if (badSinceMs == 0L) badSinceMs = now
                if (now - badSinceMs > GIVE_UP_AFTER_MS) {
                    Log.w(TAG, "Beat lock lost (${smoothed.toInt()}ms); continuing as a plain fade")
                    givenUp = true
                }
            } else {
                badSinceMs = 0L
                if (abs(smoothed) >= DEADBAND_MS) {
                    integralNudge = (integralNudge - smoothed * dtSec / INTEGRAL_TIME_MS_S)
                        .coerceIn(-MAX_INTEGRAL_NUDGE, MAX_INTEGRAL_NUDGE)
                }
            }
            val pTerm = if (abs(smoothed) < DEADBAND_MS) 0.0 else (-smoothed / CORRECTION_HORIZON_MS)
            val correction = (pTerm + integralNudge).coerceIn(-MAX_NUDGE, MAX_NUDGE)
            setSpeed(incoming, (plan.incomingTempoRatio * (1.0 + correction)).toFloat())
        }

        /**
         * Incoming target shift: real incoming kicks sit [inOffset] after its
         * grid beats, real outgoing kicks [outOffset] after theirs, so aligning
         * real kicks moves the incoming target by inOffset - outOffset * ratio.
         */
        private fun updateCorrection() {
            val outGrid = plan.outGrid ?: return
            val inGrid = plan.inGrid ?: return
            val inOffset = KickTiming.offsetMs(incomingKicks?.onsetsSince(inKicksSinceUs), inGrid) ?: return
            val outOffset = KickTiming.offsetMs(outgoingKicks?.onsetsSince(outKicksSinceUs), outGrid) ?: return
            correctionMs = inOffset - outOffset * plan.tempoRatio
            if (!loggedCorrection) {
                loggedCorrection = true
                Log.i(TAG, "Live kick correction ${"%.1f".format(correctionMs)}ms (in=${"%.1f".format(inOffset)} out=${"%.1f".format(outOffset)})")
            }
        }

        private fun setSpeed(incoming: ExoPlayer, speed: Float) {
            if (abs(speed - lastSpeed) < MIN_SPEED_STEP) return
            lastSpeed = speed
            runCatching { incoming.playbackParameters = PlaybackParameters(speed, 1f) }
        }

        private companion object {
            const val SETTLE_SAMPLES = 8
            const val SEEK_THRESHOLD_MS = 25.0
            const val MAX_SEEKS = 3
            const val MAX_SEEK_LATENCY_MS = 400.0
            const val SEEK_WINDOW_PROGRESS = 0.20f
            const val SEEK_MAX_AUDIBLE_GAIN = 0.25f
            const val RELEASE_PROGRESS = 0.9f
            const val DEADBAND_MS = 3.0
            const val CORRECTION_HORIZON_MS = 1_500.0
            const val INTEGRAL_TIME_MS_S = 10_000.0
            const val MAX_INTEGRAL_NUDGE = 0.012
            const val MAX_NUDGE = 0.020
            const val MIN_SPEED_STEP = 0.001f
            const val GIVE_UP_MS = 120.0
            const val GIVE_UP_AFTER_MS = 4_000L
        }
    }

    companion object {
        private const val TAG = "AutoMix"
        private const val TICK_MS = 20L
        /** Analysis starts at 25 % of the song or this close to its end. */
        private const val LOOK_AHEAD_MS = 90_000L
        /** Pending analysis gives way to a safe plan once the song is this close to its end. */
        private const val DECIDE_BY_REMAINING_MS = 35_000L
        /** Beat-locked mixes start the silent incoming deck early to settle the lock. */
        private const val LOCK_LEAD_MS = 3_000L
        private const val FINE_TICK_LEAD_MS = 3_000L
        private const val CUE_TOLERANCE_MS = 40L
        private const val LATE_START_TOLERANCE_MS = 1_000L
        private const val MIN_LATE_FADE_MS = 2_000L
        private const val LATE_FADE_MS = 6_000L
        private const val WATCHDOG_SLACK_MS = 20_000L
        private const val COMPLETED_BADGE_MS = 1_500L
        private const val PRE_TEMPO_RAMP_MS = 8_000L
        private const val MIN_PRE_RAMP_STEP = 0.002f
        private const val KICK_LOOKBACK_MS = 16_000L
        private const val GLIDE_STEPS = 120
        private const val GLIDE_STEP_MS = 100L
        private const val BPM_DISPLAY_CONFIDENCE = 0.6f
        private const val KEY_DISPLAY_CONFIDENCE = 0.5f

        /** One stream, one analysis: the cache key the player itself uses, else the media id. */
        fun analysisKey(item: MediaItem): String = item.localConfiguration?.customCacheKey ?: item.mediaId
    }
}
