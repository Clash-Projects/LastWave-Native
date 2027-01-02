package com.lastwave.app.ui.player.lyricsshare

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.annotation.FontRes
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.core.graphics.withSave
import androidx.core.graphics.withTranslation
import com.lastwave.app.R
import com.lastwave.app.ui.player.FastBlur
import kotlin.math.max
import kotlin.math.roundToInt

private const val BLUR_SOURCE_PX = 270

/**
 * Draws one card design at its full size, still or at a moment of a clip. Built off the main thread: it blurs
 * the cover and fits the words once, after which a frame is cheap. Not shared between threads.
 */
internal class SharePainter(
    private val context: Context,
    val design: ShareDesign,
    val lines: List<ShareLine>,
    val title: String,
    val artist: String,
    private val cover: Bitmap?,
    /** The part of the song a clip plays; null for a still card. */
    val clip: LongRange? = null,
    /** The picture [ShareDesign.photo] stands for. */
    private val photo: Bitmap? = null,
) {
    val w = design.shape.width.toFloat()
    val h = design.shape.height.toFloat()
    val wide = w > h
    val tall = h > w * 1.4f
    val moving = clip != null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val logo = ContextCompat.getDrawable(context, R.drawable.ic_lastwave_logo_mono)?.mutate()
    private val faces = HashMap<Int, Typeface?>()

    /** What the words stand on when a style lays no paper of its own. */
    private val ground = if (design.backdrop == ShareBackdrop.COLOR) design.color else Color.BLACK
    val ink: Int = design.textColor ?: inkOn(ground)
    /** The chosen colour, bright or dark enough to stand out behind or beside the words. */
    val accent: Int = vivid(design.color, onDark = ColorContrastHelper.relativeLuminance(ground) < 0.4)

    private val backdrop: Bitmap? = when (design.backdrop) {
        ShareBackdrop.COVER -> cover?.let(::blurredCover)
        ShareBackdrop.PHOTO -> photo?.let(::blurredPhoto)
        else -> null
    }
    private val layout: ShareLayout = layoutFor(this)

    /** The whole card. */
    fun draw(canvas: Canvas, t: Long? = null) {
        drawBackdrop(canvas, t)
        drawFront(canvas, t)
    }

    /** What stands behind the card's own parts; over a canvas only its shade, for the video shows through. */
    fun drawBackdrop(canvas: Canvas, t: Long?) {
        paint.shader = null
        if (design.backdrop == ShareBackdrop.COLOR) {
            paint.shader = LinearGradient(0f, 0f, w * 0.3f, h, design.color, ColorContrastHelper.darken(design.color, 0.72f), Shader.TileMode.CLAMP)
            paint.alpha = 255
            canvas.drawRect(0f, 0f, w, h, paint)
            paint.shader = null
            return
        }
        if (design.backdrop != ShareBackdrop.CANVAS) {
            val picture = backdrop
            if (picture == null) {
                canvas.drawColor(ColorContrastHelper.darken(design.color, 0.4f))
            } else {
                // A slow push in keeps a still picture alive.
                val passed = if (clip == null || t == null) 0f else (t - clip.first).toFloat() / (clip.last - clip.first)
                val scale = max(w / picture.width, h / picture.height) * (1f + 0.12f * passed.coerceIn(0f, 1f))
                canvas.withSave {
                    translate(w / 2, h / 2)
                    scale(scale, scale)
                    paint.alpha = 255
                    drawBitmap(picture, -picture.width / 2f, -picture.height / 2f, paint)
                }
            }
        }
        canvas.drawColor(Color.BLACK.alpha(design.dim))
    }

    fun drawFront(canvas: Canvas, t: Long?) = layout.draw(canvas, t)

    private fun blurredCover(cover: Bitmap): Bitmap {
        if (design.blur <= 0.01f) return cover
        val small = cover.scale(BLUR_SOURCE_PX, BLUR_SOURCE_PX)
        // The square cover fills the card's long side.
        val radius = design.blur * MAX_BLUR_PX * BLUR_SOURCE_PX / max(w, h)
        return FastBlur.stackBlur(small, radius.roundToInt().coerceAtLeast(1))
    }

    private fun blurredPhoto(photo: Bitmap): Bitmap {
        val part = design.photo ?: return photo
        if (design.blur <= 0.01f) return part.crop(photo, w / h, w)
        val scale = BLUR_SOURCE_PX / max(w, h)
        val radius = design.blur * MAX_BLUR_PX * scale
        return FastBlur.stackBlur(part.crop(photo, w / h, w * scale), radius.roundToInt().coerceAtLeast(1))
    }

    // Parts the styles are made of.

    fun face(@FontRes res: Int): Typeface? = faces.getOrPut(res) { runCatching { ResourcesCompat.getFont(context, res) }.getOrNull() }

    fun TextPaint.useFont(@FontRes res: Int, weight: Int) {
        typeface = face(res) ?: Typeface.DEFAULT
        setFontVariationSettings(null)
        runCatching { setFontVariationSettings("'wght' $weight") }
    }

    /** The words of the card in [area]; the style's own font and place unless the user chose others. */
    fun words(
        area: RectF,
        max: Float,
        @FontRes font: Int = R.font.google_sans_flex,
        weight: Int = 800,
        align: ShareAlign = ShareAlign.START,
        spacing: Float = 1.12f,
        gap: Float = 0.42f,
        caps: Boolean = false,
    ): ShareLyricText {
        val size = max * design.textScale
        return ShareLyricText.fitted(size, minOf(size, 26f), area.height(), moving) { px ->
            val paint = TextPaint(textPaint).apply {
                useFont(design.font.res ?: font, weight)
                textSize = px
            }
            ShareLyricText(lines, paint, area.width(), if (design.align == ShareAlign.AUTO) align else design.align, px * gap, spacing, caps)
        }
    }

    /** The words' colours on a ground of [ground]; the user's own colour only where the card has no paper. */
    fun inks(text: Int = ink, accent: Int = this.accent) = LyricInk(text, accent, inkOn(accent))

    fun fill(canvas: Canvas, rect: RectF, color: Int, radius: Float = 0f) {
        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = color
        canvas.drawRoundRect(rect, radius, radius, paint)
    }

    fun outline(canvas: Canvas, rect: RectF, color: Int, radius: Float, stroke: Float, glow: Int = 0) {
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = stroke
        paint.color = color
        if (glow != 0) paint.setShadowLayer(stroke * 5, 0f, 0f, glow)
        canvas.drawRoundRect(rect, radius, radius, paint)
        paint.clearShadowLayer()
        paint.style = Paint.Style.FILL
    }

    fun disc(canvas: Canvas, x: Float, y: Float, radius: Float, color: Int) {
        paint.shader = null
        paint.color = color
        canvas.drawCircle(x, y, radius, paint)
    }

    /** The cover, whole: squeezed into [rect], never cropped. */
    fun cover(canvas: Canvas, rect: RectF, radius: Float = 0f, grey: Boolean = false) {
        paint.style = Paint.Style.FILL
        paint.alpha = 255
        val art = cover
        if (art == null) {
            paint.shader = LinearGradient(rect.left, rect.top, rect.right, rect.bottom, accent, ColorContrastHelper.darken(accent, 0.4f), Shader.TileMode.CLAMP)
        } else {
            paint.shader = BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(Matrix().apply { setRectToRect(RectF(0f, 0f, art.width.toFloat(), art.height.toFloat()), rect, Matrix.ScaleToFit.FILL) })
            }
        }
        if (grey) paint.colorFilter = GREY
        canvas.drawRoundRect(rect, radius, radius, paint)
        paint.colorFilter = null
        paint.shader = null
    }

    /** One line of text with its top at [y], cut with an ellipsis at [room]; gives its height. */
    fun label(
        canvas: Canvas,
        text: String,
        x: Float,
        y: Float,
        size: Float,
        color: Int,
        room: Float,
        weight: Int = 700,
        @FontRes font: Int = R.font.google_sans_flex,
        align: Paint.Align = Paint.Align.LEFT,
        spacing: Float = 0f,
    ): Float {
        textPaint.useFont(font, weight)
        textPaint.textSize = size
        textPaint.color = color
        textPaint.letterSpacing = spacing
        val shown = TextUtils.ellipsize(text, textPaint, room, TextUtils.TruncateAt.END).toString()
        val left = when (align) {
            Paint.Align.LEFT -> x
            Paint.Align.CENTER -> x - textPaint.measureText(shown) / 2
            Paint.Align.RIGHT -> x - textPaint.measureText(shown)
        }
        val metrics = textPaint.fontMetrics
        canvas.drawText(shown, left, y - metrics.ascent, textPaint)
        textPaint.letterSpacing = 0f
        return metrics.descent - metrics.ascent
    }

    /** Text over up to [rows] rows of [room]; gives its height. */
    fun paragraph(canvas: Canvas, text: String, x: Float, y: Float, size: Float, color: Int, room: Float, rows: Int, @FontRes font: Int, weight: Int = 700): Float {
        textPaint.useFont(font, weight)
        textPaint.textSize = size
        textPaint.color = color
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, textPaint, room.toInt().coerceAtLeast(1))
            .setMaxLines(rows).setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false).setLineSpacing(0f, 0.98f).build()
        canvas.withTranslation(x, y) { layout.draw(this) }
        return layout.height.toFloat()
    }

    /** Title over artist beside the small cover, as the user left them on; gives nothing when all are off. */
    fun credits(canvas: Canvas, x: Float, y: Float, room: Float, size: Float, color: Int = ink) {
        var left = x
        if (design.showCover) {
            cover(canvas, RectF(x, y, x + size, y + size), size * 0.16f)
            left += size * 1.24f
        }
        if (design.showTitle) {
            val used = label(canvas, title, left, y + size * 0.1f, size * 0.33f, color, room - (left - x))
            label(canvas, artist, left, y + size * 0.12f + used, size * 0.27f, color.alpha(0.72f), room - (left - x), weight = 500)
        }
    }

    /** The LastWave mark with its right or left edge at [x]. */
    fun brand(canvas: Canvas, x: Float, y: Float, size: Float, color: Int, right: Boolean = true) {
        if (!design.showLogo) return
        textPaint.useFont(R.font.google_sans_flex, 700)
        textPaint.textSize = size * 0.78f
        textPaint.color = color.alpha(0.85f)
        val name = "LastWave"
        val left = if (right) x - textPaint.measureText(name) - size * 1.25f else x
        logo?.apply {
            setBounds(left.roundToInt(), y.roundToInt(), (left + size).roundToInt(), (y + size).roundToInt())
            setTint(color.alpha(0.85f))
            draw(canvas)
        }
        canvas.drawText(name, left + size * 1.25f, y + size * 0.78f, textPaint)
    }

    /** Bars that look like a barcode, the same for the same song. */
    fun barcode(canvas: Canvas, rect: RectF, color: Int) {
        paint.shader = null
        paint.color = color
        var seed = (title + artist).hashCode()
        var x = rect.left
        while (x < rect.right) {
            seed = seed * 1103515245 + 12345
            val bar = 3f + (seed ushr 16 and 3) * 3f
            if (x + bar <= rect.right) canvas.drawRect(x, rect.top, x + bar, rect.bottom, paint)
            x += bar + 4f + (seed ushr 20 and 3) * 3f
        }
    }

    /** How far through the clip [t] is; a still card shows a song well under way. */
    fun progress(t: Long?): Float = if (clip == null || t == null) 0.38f else ((t - clip.first).toFloat() / (clip.last - clip.first)).coerceIn(0f, 1f)

    companion object {
        private val GREY = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(0f) })

        fun inkOn(ground: Int): Int =
            if (ColorContrastHelper.relativeLuminance(ground) > 0.4) ColorUtils.blendARGB(ground, Color.BLACK, 0.86f).alpha(1f) else Color.WHITE

        /** [color] made light on a dark ground, or deep on a light one, keeping its hue. */
        fun vivid(color: Int, onDark: Boolean): Int {
            val hsv = FloatArray(3).also { Color.colorToHSV(color, it) }
            hsv[1] = if (hsv[1] < 0.08f) hsv[1] else hsv[1].coerceIn(0.45f, 0.9f)
            hsv[2] = if (onDark) hsv[2].coerceAtLeast(0.92f) else hsv[2].coerceAtMost(0.55f)
            return Color.HSVToColor(hsv)
        }
    }
}

/** The still card, or one frame of a clip, as a picture [scale] times the design's size. */
internal fun SharePainter.toBitmap(scale: Float = 1f, t: Long? = null): Bitmap =
    createBitmap((w * scale).roundToInt(), (h * scale).roundToInt()).also { bitmap ->
        val canvas = Canvas(bitmap)
        canvas.scale(scale, scale)
        draw(canvas, t)
    }
