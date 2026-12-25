package com.lastwave.app.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.os.SystemClock
import androidx.annotation.MainThread
import androidx.core.content.edit
import androidx.media3.common.Player
import com.lastwave.app.R
import com.lastwave.app.data.companion.CompanionClient
import com.lastwave.app.data.companion.CompanionCredentialsStore
import com.lastwave.app.data.companion.CompanionRequestException
import com.lastwave.app.data.companion.CompanionSnapshot
import com.lastwave.app.data.companion.CompanionTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlinx.serialization.json.addJsonObject
import java.util.IdentityHashMap

/**
 * "Sync playback": the phone's player, queue and notification drive LastWave Desktop, which owns
 * the queue and makes all the sound. Everything here runs on the main thread, and one coroutine
 * talks to the desktop so taps arrive in order.
 */
@MainThread
internal class DesktopPlayback(
    private val owner: MusicPlayer,
    private val scope: CoroutineScope,
) : RemotePlayback {
    private val _syncing = MutableStateFlow(false)
    val syncing = _syncing.asStateFlow()
    val active: Boolean get() = _syncing.value

    private val _enabled by lazy { MutableStateFlow(owner.playbackPreferences.getBoolean(ENABLED_KEY, false)) }
    /** The user's switch, kept across restarts. Sync itself also ends when the desktop goes away. */
    val enabled get() = _enabled.asStateFlow()

    /** What the phone goes back to when sync is switched off. */
    private class PhoneSession(
        val state: MusicPlayerState,
        val originalQueue: List<PlayableTrack>?,
        val oneTimeShuffle: Boolean,
        val continuation: MusicPlayer.QueueContinuation,
    )

    private var client: CompanionClient? = null
    private var phone: PhoneSession? = null
    private var job: Job? = null
    private var actions = Channel<suspend (CompanionClient) -> Unit>(Channel.UNLIMITED)
    private var queued = 0

    private lateinit var seen: CompanionSnapshot
    /** The desktop's queue as this phone last saw it; a different list in the player is an edit to send. */
    private var applied: List<PlayableTrack> = emptyList()
    /** A request failed, so the desktop's state replaces whatever the phone shows. */
    private var stale = false
    /** Refreshes in a row that did not reach the desktop. */
    private var failures = 0
    private val power by lazy { owner.appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager }
    private val screenOn = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = act {}
    }
    private var volumeTarget: Float? = null
    private var positionMs = 0L
    private var positionAtMs = 0L

    fun setEnabled(value: Boolean) {
        _enabled.value = value
        owner.playbackPreferences.edit { putBoolean(ENABLED_KEY, value) }
        if (!value) stop()
    }

    /** Runs while the app is on screen: brings sync back once the desktop can be reached. */
    suspend fun keepSynced() = _enabled.collectLatest { enabled ->
        while (enabled) {
            resume { withContext(Dispatchers.IO) { CompanionCredentialsStore(owner.appContext).load() }
                ?.let { CompanionClient(it.endpoint, it.token) } }
            delay(RESUME_MS)
        }
    }

    internal suspend fun resume(connect: suspend () -> CompanionClient?) {
        // Syncing before the phone's own queue is restored would lose it.
        owner.sessionRestoreJob?.join()
        if (!canResume()) return
        val client = connect() ?: return
        val snapshot = try {
            withContext(Dispatchers.Default) { client.snapshot(null) }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            if ((error as? CompanionRequestException)?.status == 401) setEnabled(false)
            return
        }
        if (snapshot.repeatMode != null && _enabled.value && canResume()) start(client, snapshot)
    }

    /** Music playing on the phone itself is never interrupted. */
    private fun canResume() = !active && owner.state.value.run { !isPlaying && !isBuffering }

    fun start(client: CompanionClient, snapshot: CompanionSnapshot): Boolean {
        if (active || owner.isCasting || owner.state.value.isJamActive) return false
        val originalQueue = owner.originalUnshuffledQueue
        val oneTimeShuffle = owner.oneTimeShuffleActive
        val continuation = owner.queueContinuation()
        phone = PhoneSession(owner.prepareForCast(), originalQueue, oneTimeShuffle, continuation)
        this.client = client
        queued = 0
        failures = 0
        volumeTarget = null
        actions = Channel(Channel.UNLIMITED)
        stale = true
        apply(snapshot)
        _syncing.value = true
        owner.appContext.registerReceiver(screenOn, IntentFilter(Intent.ACTION_SCREEN_ON))
        job = scope.launch(Dispatchers.Main) {
            launch {
                owner.state.collect { if (it.queue !== applied && !stale) act {} }
            }
            run(client)
        }
        return true
    }

    fun stop() {
        if (!active) return
        _syncing.value = false
        job?.cancel()
        owner.appContext.unregisterReceiver(screenOn)
        client = null
        val session = phone ?: return
        phone = null
        owner.originalUnshuffledQueue = session.originalQueue
        owner.oneTimeShuffleActive = session.oneTimeShuffle
        owner.restoreQueueContinuation(session.continuation)
        owner._state.update {
            session.state.withSubsystemStateFrom(it).copy(
                isDesktopSync = false,
                speed = session.state.speed,
                pitch = session.state.pitch,
            )
        }
        owner.finishCasting()
        // Nothing to go back to: take the player and its notification away.
        if (session.state.current == null) owner.stopAndClear(clearSession = false)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun run(client: CompanionClient) {
        while (true) {
            var action = select {
                actions.onReceive { it }
                onTimeout(
                    desktopPollDelayMs(power?.isInteractive != false, owner.state.value.isPlaying, failures),
                ) { null }
            }
            try {
                while (action != null) {
                    queued--
                    action(client)
                    action = actions.tryReceive().getOrNull()
                }
                refresh(client)
                failures = 0
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                stale = true
                when ((error as? CompanionRequestException)?.status) {
                    401 -> return setEnabled(false)
                    // The queue changed on the desktop first: show its version right away.
                    409 -> act {}
                    else -> {
                        if (++failures >= MAX_FAILURES) return stop()
                        owner.castError(owner.appContext.getString(R.string.companion_desktop_unreachable))
                    }
                }
            }
        }
    }

    private fun act(action: suspend (CompanionClient) -> Unit) {
        queued++
        actions.trySend(action)
    }

    private fun command(action: String, fields: JsonObjectBuilder.() -> Unit = {}) =
        act { it.command(buildJsonObject { put("action", action); fields() }) }

    /** A command whose result depends on the queue: edits made before the tap reach the desktop first. */
    private fun queueCommand(action: String, fields: JsonObjectBuilder.() -> Unit = {}) {
        val tapped = owner.state.value
        act { if (!stale) sendQueue(it, tapped) }
        command(action, fields)
    }

    private suspend fun refresh(client: CompanionClient) {
        if (!stale) sendQueue(client, owner.state.value)
        val previous = seen.takeUnless { stale }
        val next = withContext(Dispatchers.Default) { client.snapshot(previous) }
        // The phone moved on while this was on its way, so it would undo a tap.
        if (queued > 0 || (!stale && owner.state.value.queue !== applied)) return
        apply(next)
    }

    /** With [position], the desktop also starts playing the current song of [state] there. */
    private suspend fun sendQueue(client: CompanionClient, state: MusicPlayerState, position: Long? = null) {
        if (position == null && state.queue === applied) return
        val known = applied
        val base = seen
        val endless = owner.radioQueueActive || owner.discoverQueueActive
        val version = withContext(Dispatchers.Default) {
            client.replaceQueue(buildJsonObject {
                put("session", base.session)
                put("queueVersion", base.queueVersion)
                put("items", desktopQueueItems(known, state.queue))
                put("endless", endless)
                if (position != null) putJsonObject("play") {
                    put("index", state.currentIndex)
                    put("positionMs", position)
                }
            })
        }
        applied = state.queue
        seen = seen.copy(queueVersion = version)
    }

    private fun apply(next: CompanionSnapshot) {
        val queue = if (stale || next.session != seen.session || next.queueVersion != seen.queueVersion) {
            next.queue.orEmpty().map(CompanionTrack::toPlayableTrack)
        } else applied
        val current = next.current?.let { queue.getOrNull(next.currentIndex) ?: it.toPlayableTrack() }
        val appeared = current != null && owner.state.value.current == null
        // The desktop shuffles its own queue; these describe the phone's.
        owner.logicalShuffleEnabled = false
        owner.oneTimeShuffleActive = false
        owner.originalUnshuffledQueue = null
        owner._state.update {
            it.copy(
                current = current,
                queue = queue,
                currentIndex = next.currentIndex,
                isPlaying = next.isPlaying,
                isBuffering = next.isBuffering,
                positionMs = next.positionMs,
                durationMs = next.durationMs.takeIf { ms -> ms > 0 } ?: current?.durationMs ?: 0L,
                shuffleEnabled = next.shuffleEnabled,
                repeatMode = when (next.repeatMode) {
                    "all" -> Player.REPEAT_MODE_ALL
                    "one" -> Player.REPEAT_MODE_ONE
                    else -> Player.REPEAT_MODE_OFF
                },
                speed = 1f,
                pitch = 1f,
                error = null,
                isDesktopSync = true,
            )
        }
        // An equal state keeps the old list object, so read back the one the player holds.
        applied = owner.state.value.queue
        seen = next.copy(queue = null)
        stale = false
        positionMs = next.positionMs
        positionAtMs = SystemClock.elapsedRealtime()
        owner.onCastVolumeChanged(next.volume.toFloat())
        if (appeared) owner.ensureForegroundService()
    }

    /** The desktop's position, carried forward between the once-a-second updates. */
    fun livePositionMs(): Long {
        val state = owner.state.value
        if (!state.isPlaying || state.isBuffering || stale) return state.positionMs
        val position = positionMs + SystemClock.elapsedRealtime() - positionAtMs
        return if (state.durationMs > 0) position.coerceAtMost(state.durationMs) else position
    }

    override fun load(snapshot: MusicPlayerState, autoplay: Boolean) {
        val excess = snapshot.queue.size - MAX_QUEUE
        if (excess > 0) {
            val start = (snapshot.currentIndex - KEEP_PLAYED).coerceIn(0, excess)
            owner._state.update {
                it.copy(
                    queue = snapshot.queue.subList(start, start + MAX_QUEUE).toList(),
                    currentIndex = snapshot.currentIndex - start,
                )
            }
        }
        owner.castBuffering(true)
        val tapped = owner.state.value
        act { sendQueue(it, tapped, snapshot.positionMs.coerceAtLeast(0)) }
        if (owner.persistentShufflePref && snapshot.shuffleEnabled) setShuffle(true)
    }

    override fun play(reloadPositionMs: Long) = queueCommand("play")
    override fun pause() = command("pause")
    fun next() = queueCommand("next")
    fun previous() = queueCommand("previous")
    fun setShuffle(enabled: Boolean) = queueCommand("shuffle") { put("enabled", enabled) }
    fun setRepeat(mode: Int) = command("repeat") {
        put("mode", when (mode) {
            Player.REPEAT_MODE_ALL -> "all"
            Player.REPEAT_MODE_ONE -> "one"
            else -> "off"
        })
    }

    override fun seek(positionMs: Long) {
        this.positionMs = positionMs
        positionAtMs = SystemClock.elapsedRealtime()
        owner._state.update { it.copy(positionMs = positionMs) }
        queueCommand("seek") { put("positionMs", positionMs) }
    }

    override fun setVolume(volume: Float) {
        // A slider drag sends dozens of values; only the latest one has to arrive.
        volumeTarget = volume
        act { client ->
            volumeTarget?.let {
                volumeTarget = null
                client.command(buildJsonObject { put("action", "volume"); put("volume", it) })
            }
        }
    }

    // shortcut: speed stays at 1x while synced, add a companion command if someone needs it.
    override fun setSpeed(speed: Float) = Unit
    override fun disconnect() = stop()

    private companion object {
        const val ENABLED_KEY = "desktop_sync_enabled"
        const val RESUME_MS = 5_000L
        /** About 20 seconds with the screen on, so restarting LastWave on the PC does not end sync. */
        const val MAX_FAILURES = 4
        /** Matches the desktop's limit. */
        const val MAX_QUEUE = 5_000
        const val KEEP_PLAYED = 100
    }
}

/** Taps and turning the screen on refresh at once; this is only how soon changes made on the PC show up. */
internal fun desktopPollDelayMs(screenOn: Boolean, playing: Boolean, failures: Int): Long = when {
    !screenOn -> 30_000L
    failures > 0 -> (3_000L shl (failures - 1).coerceAtMost(4)).coerceAtMost(30_000L)
    playing -> 1_000L
    else -> 5_000L
}

private val YOUTUBE_ID = Regex("[A-Za-z0-9_-]{11}")

/**
 * [edited] for the desktop: rows it already has go as their position in [known], so files that
 * only exist on the desktop survive a reorder. New rows go as metadata, never as a phone path.
 */
internal fun desktopQueueItems(known: List<PlayableTrack>, edited: List<PlayableTrack>): JsonArray {
    val positions = IdentityHashMap<PlayableTrack, Int>(known.size)
    known.forEachIndexed { index, track -> positions[track] = index }
    return buildJsonArray {
        edited.forEach { track ->
            addJsonObject {
                val index = positions[track]
                if (index != null) {
                    put("index", index)
                } else {
                    put("title", track.title.ifBlank { "Unknown" })
                    put("artist", track.artist)
                    put("album", track.album.orEmpty())
                    put("artworkUrl", track.artworkUrl.orEmpty())
                    put("videoId", track.videoId?.takeIf(YOUTUBE_ID::matches).orEmpty())
                    put("durationMs", track.durationMs ?: 0L)
                    put("isPodcast", track.mediaType == MediaType.PODCAST_EPISODE)
                }
            }
        }
    }
}

private fun CompanionTrack.toPlayableTrack() = PlayableTrack(
    title = title,
    artist = artist,
    album = album.ifBlank { null },
    artworkUrl = artworkUrl.ifBlank { null },
    videoId = videoId.ifBlank { null },
    durationMs = durationMs.takeIf { it > 0 },
    mediaType = if (isPodcast) MediaType.PODCAST_EPISODE else MediaType.SONG,
).withYoutubeArtwork()
