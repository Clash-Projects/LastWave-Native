package com.lastwave.app.ui.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.lastwave.app.data.artwork.ArtworkNormalizer
import com.lastwave.app.playback.PlayableTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Swipe-to-skip on the Now Playing cover: the neighbouring covers are loaded ahead, the next one is dragged in
 * behind a blurred seam where your finger is, and when you let go a ripple from that spot washes the new cover over
 * the old one. Android 13+ uses an AGSL shader; older phones get a plain crossfade. If a neighbour isn't loaded
 * yet the old slide-and-tilt still runs.
 */
@Stable
internal class SwipeFx {
    val bitmaps = androidx.collection.LruCache<String, Bitmap>(10)
    var nextBmp by mutableStateOf<Bitmap?>(null)
    var prevBmp by mutableStateOf<Bitmap?>(null)
    var nextPal by mutableStateOf<Triple<Color, Color, Color>?>(null)
    var prevPal by mutableStateOf<Triple<Color, Color, Color>?>(null)

    var artSizePx by mutableFloatStateOf(1f)
    var artTopRoot by mutableFloatStateOf(0f)
    var touch by mutableStateOf(Offset(0.5f, 0.5f))
    private var commitTouch: Offset? = null

    var held by mutableStateOf(false)
    private var heldProg by mutableFloatStateOf(0f)
    private var heldDir by mutableFloatStateOf(1f)

    var rippling by mutableStateOf(false)
    var rippleOld by mutableStateOf<Bitmap?>(null)
    val ripple = Animatable(0f)
    var lastTrackKey: String? = null
    var lastCover: String? = null

    private val supported get() = Build.VERSION.SDK_INT >= 33

    fun dirOf(x: Float): Float = if (x < 0f) 1f else -1f
    private fun bmpFor(dir: Float) = if (dir > 0f) nextBmp else prevBmp
    private fun palFor(dir: Float) = if (dir > 0f) nextPal else prevPal

    fun dragDir(x: Float) = if (held) heldDir else dirOf(x)
    fun progress(x: Float): Float = if (held) heldProg else (abs(x) / artSizePx.coerceAtLeast(1f)).coerceIn(0f, 1f)
    fun neighbour(x: Float): Bitmap? = bmpFor(dragDir(x))

    /** True while the shader owns the cover, so the old slide-and-tilt must stay still. */
    fun takesOver(x: Float): Boolean = supported && (rippling || held || (abs(x) > 1f && neighbour(x) != null))

    fun slide(x: Float): Float = if (takesOver(x)) 0f else x

    /** Called when a swipe is let go past the threshold, just before skipping. */
    fun commit(x: Float) {
        if (!supported || neighbour(x) == null) return
        heldDir = dirOf(x); heldProg = progress(x).coerceAtLeast(0.2f); commitTouch = touch; held = true
    }

    fun onTouch(pos: Offset, heroTopPx: Float, heroWidthPx: Float) {
        val s = artSizePx.coerceAtLeast(1f)
        touch = Offset(
            ((pos.x - (heroWidthPx - s) / 2f) / s).coerceIn(0f, 1f),
            ((pos.y + heroTopPx - artTopRoot) / s).coerceIn(0f, 1f),
        )
    }

    /** The ambient background colours blend toward the cover being dragged in. */
    fun mix(base: Color, index: Int, x: Float, dragging: Boolean): Color {
        if (rippling || !(dragging || held)) return base
        val pal = palFor(dragDir(x)) ?: return base
        val target = when (index) { 0 -> pal.first; 1 -> pal.second; else -> pal.third }
        if (target == Color.Transparent) return base
        return androidx.compose.ui.graphics.lerp(base, target, progress(x))
    }

    internal suspend fun startRipple(prevCover: String?) {
        val old = prevCover?.let { bitmaps.get(it) }
        held = false
        if (old == null) return
        rippleOld = old
        val at = commitTouch
        commitTouch = null
        if (at != null) touch = at else touch = Offset(0.5f, 0.5f)
        rippling = true
        ripple.snapTo(0f)
        ripple.animateTo(1f, tween(720, easing = FastOutSlowInEasing))
        rippling = false
    }
}

private fun urlOf(t: PlayableTrack?): String? =
    ArtworkNormalizer.upscaleYoutubeArtwork(t?.artworkUrl)?.takeIf { it.isNotBlank() }

private suspend fun loadCover(context: Context, fx: SwipeFx, t: PlayableTrack?): Bitmap? {
    val url = urlOf(t) ?: return null
    fx.bitmaps.get(url)?.let { return it }
    return runCatching {
        val request = ImageRequest.Builder(context).data(url).allowHardware(false).size(512).build()
        val result = context.imageLoader.execute(request)
        val drawable = (result as? SuccessResult)?.drawable
        if (drawable == null) { android.util.Log.w("SwipeFx", "cover not loaded: $url"); return null }
        val bmp = (drawable as? BitmapDrawable)?.bitmap
            ?: drawable.toBitmap(512, 512, Bitmap.Config.ARGB_8888)
        fx.bitmaps.put(url, bmp)
        if (ambientPaletteCache.get(url) == null) {
            withContext(Dispatchers.Default) {
                runCatching {
                    val small = Bitmap.createScaledBitmap(bmp, 128, 128, true)
                    val palette = Palette.from(small).clearFilters().generate()
                    val p = palette.vibrantSwatch ?: palette.dominantSwatch ?: palette.mutedSwatch
                    val s = palette.lightVibrantSwatch ?: palette.darkVibrantSwatch ?: palette.mutedSwatch ?: palette.dominantSwatch
                    val d = palette.darkVibrantSwatch ?: palette.darkMutedSwatch ?: palette.dominantSwatch
                    if (p != null) ambientPaletteCache.put(
                        url,
                        Color(p.rgb),
                    )
                }
            }
        }
        bmp
    }.onFailure { android.util.Log.w("SwipeFx", "cover load failed", it) }.getOrNull()
}

/**
 * Preloads the covers of what will really play next (the shuffle order, not just the next queue slot) and of the
 * song a swipe back would return to, and starts the ripple when the song changes. Call once from FullPlayer.
 */
@Composable
internal fun SwipeFxEffects(fx: SwipeFx, player: com.lastwave.app.playback.MusicPlayer, state: com.lastwave.app.playback.MusicPlayerState, track: PlayableTrack) {
    val context = LocalContext.current
    // Keyed on the song itself, not its cover: songs from one album share a cover but must still ripple.
    val key = "${track.videoId}|${track.title}|${track.artist}"
    LaunchedEffect(key) {
        val prev = fx.lastTrackKey
        val prevCover = fx.lastCover
        fx.lastTrackKey = key
        fx.lastCover = urlOf(track)
        if (prev != null && prev != key) fx.startRipple(prevCover) else fx.held = false
    }
    LaunchedEffect(fx.held) { if (fx.held) { delay(900); fx.held = false } }
    val dataSaving = com.lastwave.app.data.network.DataMeter.savingNow()
    // Re-run when the queue changes, shuffle is toggled, or a song changes: each changes what "next" is.
    LaunchedEffect(state.queue.size, state.currentIndex, state.shuffleEnabled, key) {
        val queue = state.queue
        val ahead = runCatching { player.peekUpcomingIndices(if (dataSaving) 1 else 3) }.getOrDefault(emptyList()).mapNotNull { queue.getOrNull(it) }
        val back = runCatching { player.peekPreviousIndex() }.getOrNull()?.let { queue.getOrNull(it) }
        // Show whatever is already cached straight away so a stale neighbour never lingers.
        fx.nextBmp = urlOf(ahead.getOrNull(0))?.let { fx.bitmaps.get(it) }
        fx.prevBmp = urlOf(back)?.let { fx.bitmaps.get(it) }
        fx.nextPal = urlOf(ahead.getOrNull(0))?.let { ambientPaletteCache.get(it)?.let { c -> Triple(c, c, c) } }
        fx.prevPal = urlOf(back)?.let { ambientPaletteCache.get(it)?.let { c -> Triple(c, c, c) } }
        loadCover(context, fx, track)
        loadCover(context, fx, ahead.getOrNull(0))?.let { fx.nextBmp = it }
        fx.nextPal = urlOf(ahead.getOrNull(0))?.let { ambientPaletteCache.get(it)?.let { c -> Triple(c, c, c) } }
        loadCover(context, fx, back)?.let { fx.prevBmp = it }
        fx.prevPal = urlOf(back)?.let { ambientPaletteCache.get(it)?.let { c -> Triple(c, c, c) } }
        // A few more ahead, so a quick run of skips stays smooth.
        for (t in ahead.drop(1)) loadCover(context, fx, t)
    }
}

/** Wraps the sleeve artwork. Draws the seam and ripple over it; older phones crossfade instead. */
@Composable
internal fun SwipeRevealLayer(fx: SwipeFx, shownX: Float, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val shader = if (Build.VERSION.SDK_INT >= 33) androidx.compose.runtime.remember { SwipeShader() } else null
    Box(
        modifier
            .onGloballyPositioned { fx.artSizePx = it.size.width.toFloat(); fx.artTopRoot = it.positionInRoot().y }
            .graphicsLayer {
                if (shader != null) shader.update(this, fx, shownX) else renderEffect = null
            },
    ) {
        content()
        if (Build.VERSION.SDK_INT < 33) {
            // Android 12 and older: same idea drawn with plain masks (soft-edged slide-in, circular wipe), no shader.
            Box(
                Modifier.fillMaxSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawBehind {
                        val w = size.width; val h = size.height
                        if (w < 1f || h < 1f) return@drawBehind
                        if (fx.rippling) {
                            val old = fx.rippleOld ?: return@drawBehind
                            val t = fx.ripple.value
                            val radius = (t * 1.7f * maxOf(w, h)).coerceAtLeast(1f)
                            drawImage(old.asImageBitmap(), dstSize = IntSize(w.toInt(), h.toInt()))
                            drawRect(
                                Brush.radialGradient(
                                    0f to Color.Black, 0.8f to Color.Black, 1f to Color.Transparent,
                                    center = Offset(fx.touch.x * w, fx.touch.y * h), radius = radius,
                                ),
                                blendMode = BlendMode.DstOut,
                            )
                            return@drawBehind
                        }
                        val b = fx.neighbour(shownX) ?: return@drawBehind
                        val p = fx.progress(shownX)
                        if (p < 0.02f) return@drawBehind
                        val edge = w * p; val f = w * 0.14f
                        drawImage(b.asImageBitmap(), dstSize = IntSize(w.toInt(), h.toInt()))
                        val mask = if (fx.dragDir(shownX) > 0f) {
                            Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = w - edge - f / 2f, endX = w - edge + f / 2f)
                        } else {
                            Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = edge - f / 2f, endX = edge + f / 2f)
                        }
                        drawRect(mask, blendMode = BlendMode.DstIn)
                    },
            )
        }
    }
}

@RequiresApi(33)
private class SwipeShader {
    private val shader = RuntimeShader(SWIPE_AGSL)
    private var bound: Bitmap? = null

    fun update(scope: GraphicsLayerScope, fx: SwipeFx, x: Float) {
        val mode: Float; val bmp: Bitmap?; val prog: Float; val dir: Float; val t: Float
        if (fx.rippling) {
            mode = 2f; bmp = fx.rippleOld; prog = 0f; dir = 1f; t = fx.ripple.value
        } else if (fx.takesOver(x)) {
            mode = 1f; bmp = fx.neighbour(x); prog = fx.progress(x); dir = fx.dragDir(x); t = 0f
        } else { scope.renderEffect = null; return }
        if (bmp == null) { scope.renderEffect = null; return }
        val w = scope.size.width.coerceAtLeast(1f); val h = scope.size.height.coerceAtLeast(1f)
        if (bound !== bmp) {
            shader.setInputShader("other", BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
            bound = bmp
        }
        shader.setFloatUniform("size", w, h)
        shader.setFloatUniform("oscale", bmp.width / w, bmp.height / h)
        shader.setFloatUniform("mode", mode)
        shader.setFloatUniform("prog", prog)
        shader.setFloatUniform("dir", dir)
        shader.setFloatUniform("touch", fx.touch.x, fx.touch.y)
        shader.setFloatUniform("t", t)
        scope.renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
    }
}

@org.intellij.lang.annotations.Language("AGSL")
private const val SWIPE_AGSL = """
uniform shader content;
uniform shader other;
uniform float2 size;
uniform float2 oscale;
uniform float mode;
uniform float prog;
uniform float dir;
uniform float2 touch;
uniform float t;

half4 oc(float2 p) { return other.eval(clamp(p, float2(0.0), size - 1.0) * oscale); }
half4 cc(float2 p) { return content.eval(clamp(p, float2(0.0), size - 1.0)); }

half4 main(float2 fc) {
    float2 uv = fc / size;
    if (mode < 1.5) {
        float xs = dir > 0.0 ? 1.0 - uv.x : uv.x;
        float ty = (uv.y - touch.y) / 0.32;
        float bulge = exp(-ty * ty) * 0.20 * sin(3.14159 * clamp(prog * 1.6, 0.0, 1.0));
        float d = prog + bulge - xs;
        float m = smoothstep(-0.09, 0.09, d);
        float band = 1.0 - abs(m * 2.0 - 1.0);
        float blur = band * size.x * 0.05;
        half4 a = half4(0.0);
        half4 b = half4(0.0);
        for (int i = -3; i <= 3; i++) {
            float2 off = float2(float(i) / 3.0 * blur, 0.0);
            a += cc(fc + off + float2(dir * prog * size.x * 0.15, 0.0));
            b += oc(fc + off - float2(dir * (1.0 - prog) * size.x * 0.35, 0.0));
        }
        a /= 7.0;
        b /= 7.0;
        half4 col = mix(a, b, half(m));
        col.rgb *= half(1.0 - 0.18 * band);
        return col;
    }
    float aspect = size.x / size.y;
    float2 q = uv - touch;
    q.x *= aspect;
    float dist = length(q);
    float ring = dist - t * 1.7;
    float wave = sin(ring * 42.0) * exp(-abs(ring) * 9.0) * (1.0 - t) * 0.045;
    float2 dv = dist > 0.0001 ? q / dist : float2(0.0);
    dv.x /= aspect;
    float2 pw = fc + dv * wave * size.x;
    float m = smoothstep(0.05, -0.05, ring);
    half4 col = mix(oc(pw), cc(pw), half(m));
    float glow = exp(-abs(ring) * 22.0) * (1.0 - t) * 0.10;
    col.rgb += half(glow) * col.a;
    return col;
}
"""
