package com.lastwave.app.ui.stats

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import com.lastwave.app.data.taste.Reverb
import java.io.File

/** Draws a Reverb card as a 1080x1920 picture (story size) and hands it to the share sheet. */
object ReverbImage {
    private const val W = 1080
    private const val H = 1920
    private const val PAD = 90f

    fun render(card: Reverb.Card, year: Int): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        cv.drawRect(0f, 0f, W.toFloat(), H.toFloat(), Paint().apply { shader = LinearGradient(0f, 0f, W.toFloat(), H.toFloat(), card.a.toInt(), card.b.toInt(), Shader.TileMode.CLAMP) })
        val soft = Paint(Paint.ANTI_ALIAS_FLAG)
        soft.color = 0x1AFFFFFF; cv.drawCircle(W * 1.0f, H * 0.05f, W * 0.7f, soft)
        soft.color = 0x12FFFFFF; cv.drawCircle(W * 1.0f, H * 0.05f, W * 1.0f, soft)
        soft.color = 0x29000000; cv.drawCircle(0f, H * 1.05f, W * 0.8f, soft)

        val bold = Typeface.create("sans-serif", Typeface.BOLD)
        val black = Typeface.create("sans-serif-black", Typeface.NORMAL)
        val inner = (W - 2 * PAD).toInt()
        fun tp(size: Float, color: Int, tf: Typeface) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; this.color = color; typeface = tf }
        fun layout(t: String, p: TextPaint, maxLines: Int = 4) = StaticLayout.Builder.obtain(t, 0, t.length, p, inner)
            .setMaxLines(maxLines).setEllipsize(TextUtils.TruncateAt.END).setAlignment(Layout.Alignment.ALIGN_NORMAL).build()

        val eyebrow = layout(card.eyebrow, tp(38f, 0xCCFFFFFF.toInt(), bold).apply { letterSpacing = 0.15f }, 1)
        val bigSize = when { card.big.length <= 8 -> 190f; card.big.length <= 14 -> 120f; card.big.length <= 24 -> 90f; else -> 70f }
        val big = layout(card.big, tp(bigSize, 0xFFFFFFFF.toInt(), black), 3)
        val line = card.line.takeIf { it.isNotBlank() }?.let { layout(it, tp(48f, 0xEBFFFFFF.toInt(), Typeface.DEFAULT), 5) }
        val rowPaint = tp(54f, 0xFFFFFFFF.toInt(), bold); val rightPaint = tp(54f, 0xD9FFFFFF.toInt(), black)
        val rowH = 92f
        val barsH = if (card.bars.isNotEmpty()) 360f else 0f

        var total = eyebrow.height + 40f + big.height
        if (line != null) total += 36f + line.height
        if (card.rows.isNotEmpty()) total += 60f + rowH * card.rows.size
        if (barsH > 0) total += 70f + barsH
        var y = ((H - total) / 2f).coerceAtLeast(240f)

        fun draw(l: StaticLayout) { cv.save(); cv.translate(PAD, y); l.draw(cv); cv.restore(); y += l.height }
        draw(eyebrow); y += 40f
        draw(big)
        if (line != null) { y += 36f; draw(line) }
        if (card.rows.isNotEmpty()) {
            y += 60f
            card.rows.forEach { r ->
                val rw = rightPaint.measureText(r.right)
                val left = TextUtils.ellipsize(r.left, rowPaint, inner - rw - 40f, TextUtils.TruncateAt.END).toString()
                cv.drawText(left, PAD, y + 64f, rowPaint)
                cv.drawText(r.right, W - PAD - rw, y + 64f, rightPaint)
                y += rowH
            }
        }
        if (barsH > 0) {
            y += 70f
            val n = card.bars.size; val gap = 8f; val bw = (inner - gap * (n - 1)) / n
            val bp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xE0FFFFFF.toInt() }
            val lp = tp(30f, 0xCCFFFFFF.toInt(), Typeface.DEFAULT)
            card.bars.forEachIndexed { i, v ->
                val h = barsH * v.coerceIn(0.04f, 1f); val x = PAD + i * (bw + gap)
                cv.drawRoundRect(RectF(x, y + barsH - h, x + bw, y + barsH), 10f, 10f, bp)
                card.barLabels.getOrNull(i)?.takeIf { it.isNotBlank() }?.let { cv.drawText(it, x, y + barsH + 40f, lp) }
            }
        }
        val foot = tp(36f, 0xB3FFFFFF.toInt(), bold).apply { letterSpacing = 0.12f }
        cv.drawText("REVERB $year", PAD, H - 120f, foot)
        cv.drawText("JELLYWAVE", W - PAD - foot.measureText("JELLYWAVE"), H - 120f, foot)
        return bmp
    }

    /** Call off the main thread. */
    fun share(context: Context, card: Reverb.Card, year: Int, caption: String) {
        runCatching {
            val dir = File(context.cacheDir, "shared").apply { mkdirs() }
            dir.listFiles { f -> f.name.startsWith("reverb-") }?.forEach { it.delete() }
            val file = File(dir, "reverb-${System.currentTimeMillis()}.png")
            val bmp = render(card, year)
            file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
            val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_TEXT, caption)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
