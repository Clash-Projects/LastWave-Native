package com.lastwave.app.widget.wave

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.util.LruCache
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal object WaveWidgetGraphics {
    private const val RING_BACKGROUND = 0xFF101023.toInt()
    private const val CACHE_BYTES = 16 * 1024 * 1024

    // Bounded by bytes: a large widget's surface weighs as much as dozens of thumbnails.
    private val cache = object : LruCache<String, Bitmap>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private fun cached(key: String, create: () -> Bitmap): Bitmap = synchronized(cache) {
        cache.get(key)?.takeIf { !it.isRecycled } ?: create().also { cache.put(key, it) }
    }
    private fun key(art: Bitmap?) = art?.let { "${System.identityHashCode(it)}:${it.generationId}" } ?: "empty"
    private fun paint(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.color = color }
    private fun roundRect(bounds: RectF, radius: Float) =
        Path().apply { addRoundRect(bounds, radius, radius, Path.Direction.CW) }

    /** Paints through a shader because Canvas.clipPath leaves jagged edges on a software bitmap. */
    private fun Canvas.drawArt(art: Bitmap, target: RectF, shape: Path) = drawPath(shape, paint(Color.WHITE).apply {
        shader = BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply {
                setRectToRect(RectF(0f, 0f, art.width.toFloat(), art.height.toFloat()), target, Matrix.ScaleToFit.FILL)
            })
        }
    })

    private fun surface(
        key: String, widthDp: Float, heightDp: Float, mostWidth: Float = 900f,
        draw: Canvas.(bounds: RectF, scale: Float) -> Unit,
    ): Bitmap {
        val scale = minOf(3f, mostWidth / widthDp.coerceAtLeast(1f), 600f / heightDp.coerceAtLeast(1f))
        val width = (widthDp * scale).toInt().coerceAtLeast(1)
        val height = (heightDp * scale).toInt().coerceAtLeast(1)
        return cached("$key:$width:$height") {
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                Canvas(it).draw(RectF(0f, 0f, width.toFloat(), height.toFloat()), scale)
            }
        }
    }

    /**
     * Background painted from the cover itself: the art is shrunk to a few pixels and
     * stretched across the widget (a soft blur of its colours), then veiled with the cover's
     * own dark tone. The veil is made only as strong as needed so that white text and icons
     * keep at least 4.5:1 contrast over the brightest blurred pixel. Solid tone without a cover.
     */
    fun coverSurface(art: Bitmap?, tone: Int, widthDp: Float, heightDp: Float, radiusDp: Float): Bitmap =
        surface("cover:${key(art)}:$tone:$radiusDp", widthDp, heightDp) { bounds, scale ->
            drawCoverTone(art, tone, bounds, roundRect(bounds, radiusDp * scale))
        }

    private fun Canvas.drawCoverTone(art: Bitmap?, tone: Int, bounds: RectF, shape: Path) {
        drawPath(shape, paint(tone))
        if (art != null && !art.isRecycled) {
            // Two-step downscale gives a smooth blur once bilinear-stretched back up.
            val mid = Bitmap.createScaledBitmap(art, 48, 48, true)
            val tiny = Bitmap.createScaledBitmap(mid, 8, 4, true)
            val veil = veilStrength(tiny, tone)
            drawArt(tiny, bounds, shape)
            // Lighter cover tone on the left, a touch deeper on the right: a gentle gradient
            // that only ever darkens, so contrast is never lower than the computed minimum.
            val deep = WaveColorMath.mix(tone, Color.BLACK, 0.28f)
            drawPath(shape, paint(Color.WHITE).apply {
                shader = LinearGradient(0f, 0f, bounds.right, bounds.bottom,
                    withAlpha(tone, veil), withAlpha(deep, (veil + 0.08f).coerceAtMost(1f)),
                    Shader.TileMode.CLAMP)
            })
            tiny.recycle()
            if (mid !== art) mid.recycle()
        }
    }

    /**
     * The whole square cover on the left, melting into its own colours before the lyrics begin.
     * Kept small, because the karaoke widget is sent again every second.
     */
    fun lyricSurface(
        art: Bitmap?, tone: Int, widthDp: Float, heightDp: Float, radiusDp: Float, coverDp: Float,
    ): Bitmap =
        surface("lyric:${key(art)}:$tone:$radiusDp:$coverDp", widthDp, heightDp, mostWidth = 640f) { bounds, scale ->
            val shape = roundRect(bounds, radiusDp * scale)
            drawCoverTone(art, tone, bounds, shape)
            if (art != null && !art.isRecycled) {
                val cover = RectF(0f, 0f, coverDp * scale, coverDp * scale)
                val visible = Path().apply { addRect(cover, Path.Direction.CW); op(shape, Path.Op.INTERSECT) }
                val layer = saveLayer(cover, null)
                drawArt(art, cover, visible)
                // Over the whole layer: a rectangle would leave a hairline of cover at its own soft edge.
                fun fade(toX: Float, toY: Float) = drawPaint(paint(Color.BLACK).apply {
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
                    shader = LinearGradient(0f, 0f, toX, toY,
                        intArrayOf(Color.BLACK, Color.BLACK, 0x70000000, 0x10000000, 0),
                        floatArrayOf(0f, 0.38f, 0.7f, 0.9f, 1f), Shader.TileMode.CLAMP)
                })
                fade(cover.right, 0f)
                if (coverDp < heightDp - 1f) fade(0f, cover.bottom)
                restoreToCount(layer)
            }
        }

    /** Frosted cover drawn at the widget's own shape, so its corners stay round on any grid. */
    fun glassSurface(
        frosted: Bitmap, accent: Int, widthDp: Float, heightDp: Float, radiusDp: Float, textTop: Float,
    ): Bitmap =
        surface("glass:${key(frosted)}:$accent:$radiusDp:$textTop", widthDp, heightDp) { bounds, scale ->
            val shape = roundRect(bounds, radiusDp * scale)
            // An opaque base keeps transparent covers from exposing the launcher wallpaper.
            drawPath(shape, paint(0xFF252636.toInt()))
            val side = maxOf(bounds.width(), bounds.height())
            val left = (bounds.width() - side) / 2f
            val top = (bounds.height() - side) / 2f
            drawArt(frosted, RectF(left, top, left + side, top + side), shape)
            // A faint bright glaze leaves the cover's upper colors visible.
            drawPath(shape, paint(Color.WHITE).apply {
                shader = LinearGradient(0f, 0f, bounds.right, bounds.bottom,
                    intArrayOf(0x28FFFFFF, 0x0CFFFFFF, withAlpha(accent, 0.05f)), floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP)
            })
            drawPath(shape, readingScrim(bounds.bottom, textTop))
            val rim = RectF(bounds).apply { inset(scale / 2f, scale / 2f) }
            drawPath(roundRect(rim, radiusDp * scale), paint(Color.WHITE).apply {
                style = Paint.Style.STROKE
                strokeWidth = scale
                shader = LinearGradient(0f, 0f, 0f, bounds.bottom, 0x55FFFFFF, 0x14FFFFFF, Shader.TileMode.CLAMP)
            })
        }

    /** Leaves the top of the cover clear and keeps white text readable over a white cover from [textTop] down. */
    private fun readingScrim(height: Float, textTop: Float): Paint {
        val top = textTop.coerceIn(0f, 1f)
        return paint(Color.WHITE).apply {
            shader = LinearGradient(0f, 0f, 0f, height,
                intArrayOf(0x00070D14, 0x00070D14, 0x9E070D14.toInt(), 0xCC070D14.toInt()),
                floatArrayOf(0f, (top - 0.25f).coerceAtLeast(0f), top, 1f), Shader.TileMode.CLAMP)
        }
    }

    /** Square cover for the strip: rounded on the left, a clean hard cut on the right edge. */
    fun stripArtwork(art: Bitmap?, tone: Int, radiusFraction: Float): Bitmap =
        cached("stripArt:${key(art)}:$tone:$radiusFraction") {
            val size = 384f
            Bitmap.createBitmap(size.toInt(), size.toInt(), Bitmap.Config.ARGB_8888).also { bitmap ->
                val canvas = Canvas(bitmap)
                val bounds = RectF(0f, 0f, size, size)
                val radius = size * radiusFraction
                val shape = Path().apply {
                    addRoundRect(bounds, floatArrayOf(radius, radius, 0f, 0f, 0f, 0f, radius, radius),
                        Path.Direction.CW)
                }
                if (art != null && !art.isRecycled) {
                    canvas.drawArt(art, bounds, shape)
                } else {
                    canvas.drawPath(shape, paint(WaveColorMath.mix(tone, Color.WHITE, 0.12f)))
                    val line = paint(Color.WHITE).apply { strokeWidth = size / 12; strokeCap = Paint.Cap.ROUND }
                    for (index in 0..3) {
                        val x = size * (0.27f + index * 0.15f)
                        val extent = size * floatArrayOf(0.16f, 0.29f, 0.23f, 0.17f)[index]
                        canvas.drawLine(x, size / 2f - extent, x, size / 2f + extent, line)
                    }
                }
            }
        }

    private fun veilStrength(blurred: Bitmap, tone: Int): Float {
        val white = Color.WHITE
        var alpha = 0.55f
        while (alpha < 1f) {
            var ok = true
            for (y in 0 until blurred.height) for (x in 0 until blurred.width) {
                val under = WaveColorMath.mix(blurred.getPixel(x, y), tone, alpha)
                if (WaveColorMath.contrastRatio(white, under) < 4.5) { ok = false; break }
            }
            if (ok) return alpha
            alpha += 0.05f
        }
        return 1f
    }

    private fun withAlpha(color: Int, alpha: Float): Int =
        ((alpha.coerceIn(0f, 1f) * 255).toInt() shl 24) or (color and 0x00FFFFFF)

    fun rounded(art: Bitmap): Bitmap = masked(art, circular = false)
    fun circle(art: Bitmap): Bitmap = masked(art, circular = true)

    private fun masked(art: Bitmap, circular: Boolean): Bitmap = cached("mask:${key(art)}:$circular") {
        Bitmap.createBitmap(art.width, art.height, Bitmap.Config.ARGB_8888).also { output ->
            val bounds = RectF(0f, 0f, art.width.toFloat(), art.height.toFloat())
            val shape = if (circular) Path().apply { addOval(bounds, Path.Direction.CW) }
                else roundRect(bounds, art.width * 0.1f)
            Canvas(output).drawArt(art, bounds, shape)
        }
    }

    fun circular(art: Bitmap?, accent: Int, progress: Float, sizePx: Int, textTop: Float): Bitmap {
        // The ring is a static decorative wave, with only the played arc changing at ticker cadence.
        val bucket = (progress.coerceIn(0f, 1f) * 240).toInt()
        return cached("circular:${key(art)}:$accent:$bucket:$sizePx:$textTop") {
            Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).also { output ->
                val canvas = Canvas(output)
                // Everything below is laid out on a 384 grid.
                canvas.scale(sizePx / 384f, sizePx / 384f)
                val center = 192f
                canvas.drawCircle(center, center, 191f, paint(RING_BACKGROUND))
                val cover = RectF(29f, 29f, 355f, 355f)
                val disc = Path().apply { addOval(cover, Path.Direction.CW) }
                if (art != null && !art.isRecycled) canvas.drawArt(art, cover, disc)
                else canvas.drawPath(disc, paint(WaveColorMath.mix(accent, 0xFF121125.toInt(), 0.7f)))
                canvas.drawPath(disc, readingScrim(384f, textTop))
                val wave = Path()
                val playedWave = Path()
                val playedSteps = bucket * 2
                for (index in 0..480) {
                    val angle = index / 480.0 * PI * 2 - PI / 2
                    val radius = 171f + (sin(angle * 8) * 4.5).toFloat()
                    val x = center + cos(angle).toFloat() * radius
                    val y = center + sin(angle).toFloat() * radius
                    if (index == 0) wave.moveTo(x, y) else wave.lineTo(x, y)
                    if (index == 0) playedWave.moveTo(x, y)
                    else if (index <= playedSteps) playedWave.lineTo(x, y)
                }
                wave.close()
                val played = WaveColorMath.readableOn(accent, RING_BACKGROUND)
                canvas.drawPath(wave, paint(WaveColorMath.mix(played, RING_BACKGROUND, 0.68f)).apply {
                    style = Paint.Style.STROKE; strokeWidth = 4f
                })
                if (playedSteps > 0) canvas.drawPath(playedWave, paint(played).apply {
                    style = Paint.Style.STROKE; strokeWidth = 6f
                    strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
                })
            }
        }
    }

    /** A pale tint of the cover, light enough for the dark play glyph on top. */
    fun playButton(accent: Int): Bitmap = cached("play:$accent") {
        Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888).also {
            Canvas(it).drawCircle(72f, 72f, 71f, paint(Color.WHITE).apply {
                shader = LinearGradient(0f, 0f, 144f, 144f,
                    WaveColorMath.mix(accent, Color.WHITE, 0.92f), WaveColorMath.mix(accent, Color.WHITE, 0.74f),
                    Shader.TileMode.CLAMP)
            })
        }
    }
}
