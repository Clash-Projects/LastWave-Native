package com.lastwave.app.ui.skin

import android.os.Build
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import com.lastwave.app.R
import com.lastwave.app.data.skin.Skin
import com.lastwave.app.data.skin.SkinCodeConsent
import com.lastwave.app.data.skin.SkinElement
import com.lastwave.app.skincode.SkinCodeClient
import com.lastwave.app.skincode.SkinCodeFrame
import com.lastwave.app.skincode.SkinTapGrant
import com.lastwave.app.ui.player.rememberPlayerWindowActive
import com.lastwave.skin.api.SkinEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** What a skin's code has for the whole player page: whether it may run now, and its `{code.name}` texts. */
@Stable
internal class SkinCodeState {
    var visible by mutableStateOf(false)
    var texts by mutableStateOf(emptyMap<String, String>())

    /** One sandbox at a time: a second surface, as while swiping between pages, waits for the first. */
    val turn = Mutex()

    /** Empty rather than the bare token while the code is off. */
    fun token(name: String): String? =
        if (name.startsWith("code.")) texts[name.removePrefix("code.")].orEmpty() else null
}

@Composable
internal fun rememberSkinCode(skin: Skin, isOpen: Boolean): SkinCodeState? {
    if (skin.code == null) return null
    val state = remember(skin.id, skin.stamp, skin.code) { SkinCodeState() }
    val visible = isOpen && rememberPlayerWindowActive()
    SideEffect { state.visible = visible }
    return state
}

/** Shows what the skin's code draws and sends it touches. Empty, and free, until the user allows the code. */
@Composable
internal fun SkinCodeSurface(element: SkinElement, page: SkinPage) {
    val state = page.code ?: return
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return
    val context = LocalContext.current.applicationContext
    val now by rememberUpdatedState(page)
    val beat by rememberUpdatedState(LocalSkinBeat.current)
    var area by remember { mutableStateOf(IntSize.Zero) }
    var frame by remember { mutableStateOf<ImageBitmap?>(null) }
    var client by remember { mutableStateOf<SkinCodeClient?>(null) }
    val taps = remember(client) { SkinTapGrant() }
    val currentTaps by rememberUpdatedState(taps)
    val picture = SkinCodeFrame.fit(area.width, area.height)

    LaunchedEffect(state, state.visible, picture) {
        if (!state.visible || picture == null) return@LaunchedEffect
        state.turn.withLock {
            val consent = SkinCodeConsent(context)
            val skin = now.skin
            val className = skin.code?.className
            val dex = withContext(Dispatchers.IO) { consent.allowedDex(skin) }
            if (className == null || dex == null) return@withLock
            val session = SkinCodeClient(context, picture)
            val startedAt = SystemClock.uptimeMillis()
            var proven = false
            var textsAt = 0L
            try {
                val failed = session.run(
                    dex, className,
                    active = { now.active },
                    positionMs = { now.progressState.value.positionMs },
                    beat = { beat?.level ?: 0f },
                    onStarted = { client = session },
                ) { bitmap, output ->
                    val time = SystemClock.uptimeMillis()
                    frame = bitmap.asImageBitmap()
                    // Each change recomposes the page's texts, so not at frame rate.
                    if (!now.active || time - textsAt >= TEXTS_MS) {
                        state.texts = output.texts
                        textsAt = time
                    }
                    currentTaps.redeem(output, time)?.let { now.run(it) }
                    if (!proven && time - startedAt > PROVEN_MS) {
                        proven = true
                        consent.clearFailures(skin.id)
                    }
                }
                if (failed) consent.recordFailure(skin.id)
            } finally {
                client = null
                frame = null
                state.texts = emptyMap()
            }
        }
    }

    val track = page.track
    val durationMs = track.durationMs?.takeIf { it > 0 } ?: page.state.durationMs
    LaunchedEffect(client, track.title, track.artist, track.album, durationMs) {
        client?.send { song(track.title.take(200), track.artist.take(200), track.album.orEmpty().take(200), durationMs) }
    }
    val playing = page.state.isPlaying
    LaunchedEffect(client, playing) { client?.send { playing(playing) } }
    val values = page.skin.values
    LaunchedEffect(client, values) {
        values.entries.take(32).forEach { (id, value) -> client?.send { setting(id.take(32), value.take(200)) } }
    }

    val label = element.text.ifBlank { stringResource(R.string.skin_code_surface) }
    Canvas(
        (if (element.height == null) Modifier.fillMaxWidth().aspectRatio(1f) else Modifier.fillMaxSize())
            .onSizeChanged { area = it }
            .semantics {
                contentDescription = label
                val session = client
                if (session != null) {
                    onClick {
                        session.send { touch(SkinEvent.DOWN, 0.5f, 0.5f, 0) }
                        session.send { touch(SkinEvent.UP, 0.5f, 0.5f, taps.tap(SystemClock.uptimeMillis())) }
                        true
                    }
                }
            }
            .pointerInput(client) {
                val session = client ?: return@pointerInput
                fun send(kind: Int, at: Offset, tap: Int = 0) {
                    val x = (at.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    val y = (at.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                    session.send { touch(kind, x, y, tap) }
                }
                // Nothing is consumed: swiping the player closed has to work whatever the code does.
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    send(SkinEvent.DOWN, down.position)
                    var moved = false
                    var sentAt = down.uptimeMillis
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                        if (change == null || change.isConsumed) {
                            send(SkinEvent.CANCEL, change?.position ?: down.position)
                            break
                        }
                        moved = moved || (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                        if (!change.pressed) {
                            val tap = !moved && change.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis
                            send(SkinEvent.UP, change.position, if (tap) taps.tap(SystemClock.uptimeMillis()) else 0)
                            break
                        }
                        if (moved && change.uptimeMillis - sentAt >= MOVE_MS) {
                            sentAt = change.uptimeMillis
                            send(SkinEvent.MOVE, change.position)
                        }
                    }
                }
            },
    ) {
        frame?.let { drawImage(it, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt())) }
    }
}

private const val TEXTS_MS = 250L
private const val MOVE_MS = 33L

/** Running this long clears earlier crashes. */
private const val PROVEN_MS = 60_000L
