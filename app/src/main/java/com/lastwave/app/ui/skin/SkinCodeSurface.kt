package com.lastwave.app.ui.skin

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.lastwave.app.R
import com.lastwave.app.data.skin.Skin
import com.lastwave.app.data.skin.SkinCodeConsent
import com.lastwave.app.data.skin.SkinElement
import com.lastwave.app.data.skin.SkinSurface
import com.lastwave.app.data.skin.SkinSurfaceFit
import com.lastwave.app.data.skin.SkinSurfaceTurn
import com.lastwave.app.skincode.SkinCodeClient
import com.lastwave.app.skincode.SkinCodeFrame
import com.lastwave.app.skincode.SkinTapGrant
import com.lastwave.app.ui.player.rememberIsForeground
import com.lastwave.skin.api.SkinEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** What a skin's code has for the whole player page: whether it may run now, and its `{code.name}` texts. */
@Stable
internal class SkinCodeState {
    var visible by mutableStateOf(false)
    var fullscreen by mutableStateOf(false)

    /** A sandbox is running, so there is something to show fullscreen. */
    var live by mutableStateOf(false)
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
    val resumed = rememberIsForeground()
    // The fullscreen window takes the focus but shows the same code.
    val visible = isOpen && resumed && (LocalWindowInfo.current.isWindowFocused || state.fullscreen)
    SideEffect {
        state.visible = visible
        if (!isOpen) state.fullscreen = false
    }
    return state
}

/** Shows what the skin's code draws and sends it touches and keys. Empty, and free, until the user allows the code. */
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
    val look = element.surface
    // Kept while fullscreen: turning the phone resizes the element, which would restart the code.
    val held = remember { arrayOfNulls<IntSize>(1) }
    if (!state.fullscreen || held[0] == null) held[0] = look.resolution ?: SkinCodeFrame.fit(area.width, area.height)
    val wanted = held[0]?.takeIf { state.visible }
    var picture by remember { mutableStateOf<IntSize?>(null) }
    LaunchedEffect(wanted) {
        // A running sandbox outlives short gaps: focus passing to and from the fullscreen window, the phone turning back.
        if (picture != null) delay(SETTLE_MS)
        picture = wanted
    }
    val maxFps by rememberUpdatedState(if (rememberBatterySaver(client != null)) SAVER_FPS else SkinCodeFrame.MAX_FPS)

    LaunchedEffect(state, picture) {
        val size = picture ?: return@LaunchedEffect
        state.turn.withLock {
            val consent = SkinCodeConsent(context)
            val skin = now.skin
            val className = skin.code?.className
            val dex = withContext(Dispatchers.IO) { consent.allowedDex(skin) }
            if (className == null || dex == null) return@withLock
            val session = SkinCodeClient(context, size)
            val startedAt = SystemClock.uptimeMillis()
            var proven = false
            var textsAt = 0L
            try {
                val failed = session.run(
                    dex, className,
                    // Fullscreen is looked at even while the music is paused.
                    active = { now.active || state.fullscreen },
                    positionMs = { now.progressState.value.positionMs },
                    beat = { beat?.level ?: 0f },
                    maxFps = { maxFps },
                    onStarted = {
                        client = session
                        state.live = true
                    },
                ) { bitmap, output ->
                    val time = SystemClock.uptimeMillis()
                    frame = bitmap.asImageBitmap()
                    // Each change recomposes the page's texts, so not at frame rate.
                    if (!(now.active || state.fullscreen) || time - textsAt >= TEXTS_MS) {
                        state.texts = output.texts
                        textsAt = time
                    }
                    currentTaps.redeem(output, time)?.let { now.run(it) }
                    if (!proven && time - startedAt > PROVEN_MS) {
                        proven = true
                        consent.clearFailures(skin.id)
                    }
                }
                if (failed) {
                    consent.recordFailure(skin.id)
                    state.fullscreen = false
                }
            } finally {
                client = null
                frame = null
                state.live = false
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
    val onKey: (String, Boolean) -> Unit = { name, pressed ->
        SkinCodeFrame.key(name, pressed)?.let { packed -> client?.send { key(packed) } }
    }
    val aspect = look.resolution?.let { it.width / it.height.toFloat() } ?: 1f
    Box((if (element.height == null) Modifier.fillMaxWidth().aspectRatio(aspect) else Modifier.fillMaxSize()).onSizeChanged { area = it }) {
        SkinCodePicture(frame, picture, look.fit, client, taps, label, Modifier.fillMaxSize())
        if (client != null) look.controls?.let { SkinCodePad(it, page.foreground, fullscreen = false, onKey) { state.fullscreen = true } }
    }
    if (state.fullscreen && client != null) {
        val exit = { state.fullscreen = false }
        SkinCodeFullscreen(look.fullscreen, exit) {
            SkinCodePicture(frame, picture, look.fit, client, taps, label, Modifier.fillMaxSize())
            look.controls?.let { SkinCodePad(it, Color.White, fullscreen = true, onKey, exit) }
        }
    }
}

/** The frames, placed by [fit], passing touches on as shares of the picture. */
@Composable
private fun SkinCodePicture(
    frame: ImageBitmap?,
    picture: IntSize?,
    fit: SkinSurfaceFit,
    client: SkinCodeClient?,
    taps: SkinTapGrant,
    label: String,
    modifier: Modifier,
) {
    Canvas(
        modifier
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
            .pointerInput(client, picture, fit) {
                val session = client ?: return@pointerInput
                fun send(kind: Int, at: Offset, tap: Int = 0) {
                    val box = picture?.let { SkinSurface.place(fit, it, size.toSize()) }?.takeIf { it.width > 0f && it.height > 0f }
                        ?: Rect(Offset.Zero, size.toSize())
                    val x = ((at.x - box.left) / box.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
                    val y = ((at.y - box.top) / box.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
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
        val image = frame ?: return@Canvas
        val at = SkinSurface.place(fit, IntSize(image.width, image.height), size)
        clipRect {
            drawImage(
                image,
                dstOffset = IntOffset(at.left.roundToInt(), at.top.roundToInt()),
                dstSize = IntSize(at.width.roundToInt(), at.height.roundToInt()),
                filterQuality = if (fit == SkinSurfaceFit.PIXEL) FilterQuality.None else FilterQuality.Low,
            )
        }
    }
}

/** The surface edge to edge over everything, held the skin's way up, until back or [onExit]. */
@Composable
private fun SkinCodeFullscreen(turn: SkinSurfaceTurn, onExit: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    val context = LocalContext.current
    val activity = remember(context) {
        generateSequence(context) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()
    }
    val wanted = when (turn) {
        SkinSurfaceTurn.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        SkinSurfaceTurn.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        SkinSurfaceTurn.ANY -> null
    }
    DisposableEffect(activity, wanted) {
        if (activity == null || wanted == null) return@DisposableEffect onDispose {}
        val before = activity.requestedOrientation
        activity.requestedOrientation = wanted
        onDispose { activity.requestedOrientation = before }
    }
    Dialog(onExit, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        DisposableEffect(view) {
            val window = generateSequence(view.parent) { it.parent }.filterIsInstance<DialogWindowProvider>().firstOrNull()?.window
            if (window != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    window.attributes = window.attributes.apply {
                        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                }
                WindowCompat.getInsetsController(window, view).run {
                    systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    hide(WindowInsetsCompat.Type.systemBars())
                }
            }
            onDispose {}
        }
        Box(Modifier.fillMaxSize().background(Color.Black), content = content)
    }
}

/** Follows battery saver while [listening], so the code gets fewer frames with it on. */
@Composable
private fun rememberBatterySaver(listening: Boolean): Boolean {
    val context = LocalContext.current.applicationContext
    var saver by remember { mutableStateOf(false) }
    DisposableEffect(context, listening) {
        val power = context.getSystemService(PowerManager::class.java)
        if (!listening || power == null) return@DisposableEffect onDispose {}
        saver = power.isPowerSaveMode
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                saver = power.isPowerSaveMode
            }
        }
        ContextCompat.registerReceiver(
            context, receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onDispose { context.unregisterReceiver(receiver) }
    }
    return saver
}

private const val SAVER_FPS = 30
private const val SETTLE_MS = 1_000L
private const val TEXTS_MS = 250L
private const val MOVE_MS = 33L

/** Running this long clears earlier crashes. */
private const val PROVEN_MS = 60_000L
