package com.lastwave.app.data.companion

import android.os.Build
import androidx.media3.common.Player
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.PlayableTrack
import kotlinx.serialization.Serializable

internal const val HANDOFF_PROTOCOL_VERSION = 1
internal const val HANDOFF_PLATFORM_ANDROID = "android"
internal const val MAX_HANDOFF_QUEUE_LEN = 5000

@Serializable
internal data class HandoffTrack(
    val title: String,
    val artist: String = "",
    val album: String = "",
    val artworkUrl: String = "",
    val videoId: String = "",
    val playbackUrl: String = "",
    val durationMs: Long = 0L,
)

@Serializable
internal data class HandoffPayload(
    val protocolVersion: Int = HANDOFF_PROTOCOL_VERSION,
    val deviceName: String = "",
    val platform: String = HANDOFF_PLATFORM_ANDROID,
    val currentTrack: HandoffTrack? = null,
    val queue: List<HandoffTrack> = emptyList(),
    val currentIndex: Int = -1,
    val positionMs: Long = 0L,
    val isPlaying: Boolean = false,
    val shuffle: Boolean = false,
    val repeatMode: String = "off",
)

@Serializable
internal data class HandoffImportResponse(
    val ok: Boolean,
    val appliedPositionMs: Long = 0L,
)

internal data class ResolvedHandoff(
    val queue: List<PlayableTrack>,
    val currentIndex: Int,
    val positionMs: Long,
    val isPlaying: Boolean,
    val shuffle: Boolean,
    val repeatMode: Int,
    val sourceLabel: String,
)

internal interface HandoffPlaybackAdapter {
    fun currentState(): MusicPlayerState
    fun pauseLocal()
    fun applyHandoff(handoff: ResolvedHandoff)
}

internal interface HandoffTransport {
    suspend fun pushHandoff(payload: HandoffPayload): HandoffImportResponse
    suspend fun pullHandoff(pauseSource: Boolean = true): HandoffPayload
}

internal fun localAndroidDeviceName(): String {
    val model = Build.MODEL?.trim().orEmpty()
    val manufacturer = Build.MANUFACTURER?.trim().orEmpty()
    return when {
        model.isBlank() -> "LastWave Android"
        manufacturer.isNotBlank() && !model.startsWith(manufacturer, ignoreCase = true) -> "$manufacturer $model"
        else -> model
    }
}

internal fun repeatModeToWire(repeatMode: Int): String = when (repeatMode) {
    Player.REPEAT_MODE_ONE -> "one"
    Player.REPEAT_MODE_ALL -> "all"
    else -> "off"
}

internal fun wireToRepeatMode(wire: String): Int = when (wire.trim().lowercase()) {
    "one" -> Player.REPEAT_MODE_ONE
    "all" -> Player.REPEAT_MODE_ALL
    else -> Player.REPEAT_MODE_OFF
}

internal fun isDeviceLocalPlaybackUrl(url: String): Boolean {
    val trimmed = url.trim()
    if (trimmed.isEmpty()) return false
    val lower = trimmed.lowercase()
    return trimmed.startsWith("/") ||
        lower.startsWith("file://") ||
        lower.startsWith("content://")
}

internal fun PlayableTrack.toHandoffTrack(): HandoffTrack {
    val sanitizedPlaybackUrl = playbackUrl.orEmpty().trim().takeUnless(::isDeviceLocalPlaybackUrl).orEmpty()
    return HandoffTrack(
        title = title,
        artist = artist,
        album = album.orEmpty(),
        artworkUrl = artworkUrl.orEmpty(),
        videoId = videoId.orEmpty(),
        playbackUrl = sanitizedPlaybackUrl,
        durationMs = (durationMs ?: 0L).coerceAtLeast(0L),
    )
}

internal fun HandoffTrack.toPlayableTrack(): PlayableTrack = PlayableTrack(
    title = title,
    artist = artist,
    album = album.takeIf { it.isNotBlank() },
    artworkUrl = artworkUrl.takeIf { it.isNotBlank() },
    videoId = videoId.takeIf { it.isNotBlank() },
    playbackUrl = playbackUrl.takeIf { it.isNotBlank() },
    durationMs = durationMs.takeIf { it > 0L },
)

internal fun HandoffTrack.isValidForHandoff(): Boolean {
    val hasRemotePlaybackUrl = playbackUrl.isNotBlank() && !isDeviceLocalPlaybackUrl(playbackUrl)
    return title.isNotBlank() && (videoId.isNotBlank() || hasRemotePlaybackUrl)
}

internal fun buildHandoffPayload(
    state: MusicPlayerState,
    deviceName: String = localAndroidDeviceName(),
): HandoffPayload? {
    val rawQueue = state.queue
    val validEntries = mutableListOf<HandoffTrack>()
    var mappedIndex = -1
    for (i in rawQueue.indices) {
        val candidate = rawQueue[i].toHandoffTrack()
        if (candidate.isValidForHandoff()) {
            if (i == state.currentIndex) {
                mappedIndex = validEntries.size
            }
            validEntries.add(candidate)
        }
    }
    val currentTrack = state.current?.toHandoffTrack()?.takeIf(HandoffTrack::isValidForHandoff)

    val (queue, index) = when {
        validEntries.isNotEmpty() -> {
            val targetIdx = if (mappedIndex >= 0) mappedIndex else 0
            if (validEntries.size <= MAX_HANDOFF_QUEUE_LEN) {
                validEntries to targetIdx
            } else {
                val half = MAX_HANDOFF_QUEUE_LEN / 2
                val maxStart = validEntries.size - MAX_HANDOFF_QUEUE_LEN
                val start = (targetIdx - half).coerceIn(0, maxStart)
                validEntries.subList(start, start + MAX_HANDOFF_QUEUE_LEN) to (targetIdx - start)
            }
        }
        currentTrack != null -> listOf(currentTrack) to 0
        else -> return null
    }

    val trackDuration = queue[index].durationMs.takeIf { it > 0L } ?: state.durationMs.coerceAtLeast(0L)
    val clampedPosition = if (trackDuration > 0L) {
        state.positionMs.coerceIn(0L, trackDuration)
    } else {
        state.positionMs.coerceAtLeast(0L)
    }

    return HandoffPayload(
        protocolVersion = HANDOFF_PROTOCOL_VERSION,
        deviceName = deviceName.ifBlank { "LastWave Android" },
        platform = HANDOFF_PLATFORM_ANDROID,
        currentTrack = queue[index],
        queue = queue,
        currentIndex = index,
        positionMs = clampedPosition,
        isPlaying = state.isPlaying,
        shuffle = state.shuffleEnabled,
        repeatMode = repeatModeToWire(state.repeatMode),
    )
}

internal fun resolveIncomingHandoff(payload: HandoffPayload): ResolvedHandoff? {
    if (payload.protocolVersion != HANDOFF_PROTOCOL_VERSION) return null
    if (payload.queue.size > MAX_HANDOFF_QUEUE_LEN) return null

    val (rawQueue, index) = when {
        payload.queue.isNotEmpty() -> {
            if (payload.currentIndex !in payload.queue.indices) return null
            payload.queue to payload.currentIndex
        }
        payload.currentTrack != null -> {
            if (payload.currentIndex != 0 && payload.currentIndex != -1) return null
            listOf(payload.currentTrack) to 0
        }
        else -> return null
    }

    if (!rawQueue.all(HandoffTrack::isValidForHandoff)) return null

    val durationMs = rawQueue[index].durationMs.coerceAtLeast(0L)
    val clampedPosition = if (durationMs > 0L) {
        payload.positionMs.coerceIn(0L, durationMs)
    } else {
        payload.positionMs.coerceAtLeast(0L)
    }
    val sourceLabel = payload.deviceName.trim()
        .takeIf { it.isNotEmpty() }
        ?.let { "Handoff from $it" }
        ?: "LAN handoff"

    return ResolvedHandoff(
        queue = rawQueue.map(HandoffTrack::toPlayableTrack),
        currentIndex = index,
        positionMs = clampedPosition,
        isPlaying = payload.isPlaying,
        shuffle = payload.shuffle,
        repeatMode = wireToRepeatMode(payload.repeatMode),
        sourceLabel = sourceLabel,
    )
}

internal class CompanionHandoffController(
    private val playback: HandoffPlaybackAdapter,
    private val deviceNameProvider: () -> String = ::localAndroidDeviceName,
) {
    /**
     * Pushes local playback state to Desktop.
     * Local playback is paused ONLY after Desktop responds with 200 OK (`ok == true`).
     */
    suspend fun pushToDesktop(
        transport: HandoffTransport,
        shouldApply: () -> Boolean = { true },
    ): Result<HandoffImportResponse> {
        val payload = buildHandoffPayload(playback.currentState(), deviceNameProvider())
            ?: return Result.failure(IllegalStateException("Nothing is playing locally"))
        return runCatching {
            val response = transport.pushHandoff(payload)
            if (!response.ok) {
                throw IllegalStateException("Desktop rejected handoff")
            }
            if (payload.isPlaying && shouldApply()) {
                playback.pauseLocal()
            }
            response
        }
    }

    /**
     * Pulls Desktop playback state and applies it to local playback.
     */
    suspend fun pullFromDesktop(
        transport: HandoffTransport,
        pauseSource: Boolean = true,
        shouldApply: () -> Boolean = { true },
    ): Result<ResolvedHandoff> = runCatching {
        val payload = transport.pullHandoff(pauseSource = pauseSource)
        val resolved = resolveIncomingHandoff(payload)
            ?: throw IllegalStateException("Desktop has nothing playable to hand off")
        if (shouldApply()) {
            playback.applyHandoff(resolved)
        }
        resolved
    }
}
