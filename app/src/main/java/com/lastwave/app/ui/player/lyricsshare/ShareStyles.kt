package com.lastwave.app.ui.player.lyricsshare

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.core.graphics.withRotation
import androidx.core.graphics.withSave
import com.lastwave.app.R
import java.util.Locale

/** The space around a card, in the pixels of a card 1080 on its short side. */
private const val EDGE = 72f
private const val CREAM = 0xFFF7EEDB.toInt()
private const val DARK = 0xFF1C1713.toInt()

internal fun interface ShareLayout {
    fun draw(canvas: Canvas, t: Long?)
}

/** Fits a style's words once and gives what draws it. The classic two have their own renderer. */
internal fun layoutFor(card: SharePainter): ShareLayout = with(card) {
    when (design.style) {
        ShareStyle.PLAYER -> player()
        ShareStyle.VINYL -> vinyl()
        ShareStyle.POSTER -> poster()
        ShareStyle.POLAROID -> polaroid()
        ShareStyle.CHAT -> chat()
        ShareStyle.NEON -> neon()
        ShareStyle.FILM -> film()
        ShareStyle.QUOTE -> quote()
        ShareStyle.FRONT_PAGE -> frontPage()
        ShareStyle.TICKET -> ticket()
        ShareStyle.RECEIPT -> receipt()
        ShareStyle.TERMINAL -> terminal()
        ShareStyle.STAGE, ShareStyle.SONG, ShareStyle.LYRICS -> stage()
    }
}

private fun clock(ms: Long): String = (ms / 1000).let { String.format(Locale.US, "%d:%02d", it / 60, it % 60) }

/** Colours of words on a style's own paper, where the user's text colour still wins. */
private fun SharePainter.paperInk(paper: Int, text: Int = SharePainter.inkOn(paper)): LyricInk =
    inks(design.textColor ?: text, SharePainter.vivid(design.color, onDark = ColorContrastHelper.relativeLuminance(paper) < 0.4))

/** Big words over the whole card, the song in the corner. */
private fun SharePainter.stage(): ShareLayout {
    val top = if (tall) 200f else EDGE
    val foot = h - (if (tall) 170f else EDGE) - 132f
    val area = RectF(EDGE, top, w - EDGE, if (design.showCover || design.showTitle || design.showLogo) foot - 60f else h - top)
    val words = words(area, if (wide) 100f else 112f)
    return ShareLayout { c, t ->
        words.draw(c, area, t, design.karaoke, inks(), center = if (tall) 0.5f else 0.35f)
        credits(c, EDGE, foot, w - EDGE * 2 - if (design.showLogo) 270f else 0f, 132f)
        brand(c, w - EDGE, foot + 44f, 44f, ink)
    }
}

/** A now-playing screen: cover, words, progress and buttons. */
private fun SharePainter.player(): ShareLayout {
    val pad = if (tall) 110f else EDGE
    val art = when {
        !design.showCover -> RectF(pad, pad, pad, pad)
        wide -> RectF(pad, h / 2 - 330f, pad + 660f, h / 2 + 330f)
        tall -> RectF(w / 2 - 330f, 190f, w / 2 + 330f, 850f)
        else -> RectF(pad, pad, pad + h * 0.28f, pad + h * 0.28f)
    }
    val left = if (wide && design.showCover) art.right + 90f else pad
    val right = w - pad
    val base = h - (if (tall) 200f else if (wide) 150f else 80f)
    val bar = base - 150f
    val name = bar - if (design.showTitle) 150f else 20f
    val area = RectF(left, if (wide || !design.showCover) pad + 40f else art.bottom + 40f, right, name - 40f)
    val words = words(area, 80f, weight = 750)
    return ShareLayout { c, t ->
        if (design.showCover) cover(c, art, 36f)
        words.draw(c, area, t, design.karaoke, inks(), center = 0.4f)
        if (design.showTitle) {
            val used = label(c, title, left, name, 50f, ink, right - left)
            label(c, artist, left, name + used + 4f, 38f, ink.alpha(0.7f), right - left, weight = 500)
        }
        val x = left + (right - left) * progress(t)
        fill(c, RectF(left, bar + 14f, right, bar + 22f), ink.alpha(0.25f), 4f)
        fill(c, RectF(left, bar + 14f, x, bar + 22f), ink, 4f)
        disc(c, x, bar + 18f, 13f, ink)
        val from = lines.firstOrNull()?.takeIf { it.isTimed }?.startMs
        if (from != null) {
            label(c, clock(t ?: from), left, bar + 34f, 26f, ink.alpha(0.6f), 200f, weight = 500)
            label(c, clock(clip?.last ?: lines.last().endMs), right, bar + 34f, 26f, ink.alpha(0.6f), 200f, weight = 500, align = Paint.Align.RIGHT)
        }
        val mid = (left + right) / 2
        val y = base - 18f
        disc(c, mid, y, 50f, ink)
        val hole = SharePainter.inkOn(ink)
        fill(c, RectF(mid - 17f, y - 20f, mid - 6f, y + 20f), hole, 4f)
        fill(c, RectF(mid + 6f, y - 20f, mid + 17f, y + 20f), hole, 4f)
        skip(c, mid - 130f, y, -1f)
        skip(c, mid + 130f, y, 1f)
        brand(c, right, if (tall) h - 110f else pad - 30f, 36f, ink)
    }
}

private fun SharePainter.skip(c: Canvas, x: Float, y: Float, side: Float) {
    val arrow = Path().apply {
        moveTo(x - 20f * side, y - 22f)
        lineTo(x + 12f * side, y)
        lineTo(x - 20f * side, y + 22f)
        close()
    }
    c.withSave {
        clipPath(arrow)
        fill(this, RectF(x - 30f, y - 30f, x + 30f, y + 30f), ink)
    }
    fill(c, RectF(minOf(x + 13f * side, x + 21f * side), y - 22f, maxOf(x + 13f * side, x + 21f * side), y + 22f), ink, 2f)
}

/** A record with the cover as its label; it turns while the clip plays. */
private fun SharePainter.vinyl(): ShareLayout {
    val radius = if (wide) h * 0.42f else if (tall) w * 0.42f else w * 0.27f
    val cx = if (wide) radius * 0.92f else w / 2
    val cy = if (wide) h / 2 else if (tall) 180f + radius else radius + 40f
    val foot = h - if (tall) 250f else 150f
    val area = if (wide) RectF(cx + radius + 80f, 120f, w - EDGE, foot - 30f) else RectF(EDGE, cy + radius + 50f, w - EDGE, foot - 30f)
    val side = if (wide) ShareAlign.START else ShareAlign.CENTER
    val words = words(area, 84f, align = side)
    val grooves = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        color = Color.WHITE.alpha(0.09f)
    }
    return ShareLayout { c, t ->
        // 33 turns a minute, like the real thing.
        c.withRotation(if (t == null) -18f else (t - (clip?.first ?: 0)) * 0.2f, cx, cy) {
            disc(this, cx, cy, radius, 0xFF0D0D0F.toInt())
            var groove = radius * 0.5f
            while (groove < radius * 0.97f) {
                drawCircle(cx, cy, groove, grooves)
                groove += 13f
            }
            // Two glints show that it turns.
            grooves.strokeWidth = radius * 0.42f
            listOf(20f, 200f).forEach { drawArc(cx - radius * 0.72f, cy - radius * 0.72f, cx + radius * 0.72f, cy + radius * 0.72f, it, 26f, false, grooves) }
            grooves.strokeWidth = 2f
            val label = radius * 0.44f
            if (design.showCover) cover(this, RectF(cx - label, cy - label, cx + label, cy + label), label) else disc(this, cx, cy, label, accent)
            disc(this, cx, cy, radius * 0.035f, 0xFF0D0D0F.toInt())
        }
        words.draw(c, area, t, design.karaoke, inks())
        val x = if (wide) area.left else w / 2
        val align = if (wide) Paint.Align.LEFT else Paint.Align.CENTER
        if (design.showTitle) {
            val used = label(c, title, x, foot, 42f, ink, area.width(), align = align)
            label(c, artist, x, foot + used, 32f, ink.alpha(0.7f), area.width(), weight = 500, align = align)
        }
        brand(c, w - 40f, 40f, 34f, ink)
    }
}

/** Capitals as large as the card holds. */
private fun SharePainter.poster(): ShareLayout {
    val top = if (tall) 170f else 60f
    val foot = h - if (tall) 330f else 190f
    val area = RectF(56f, top + 70f, w - 56f, foot - 40f)
    val words = words(area, 210f, R.font.bricolage_grotesque, weight = 800, spacing = 0.92f, gap = 0.12f, caps = true)
    return ShareLayout { c, t ->
        fill(c, RectF(56f, top, w - 56f, top + 10f), ink)
        if (design.showTitle) label(c, artist.uppercase(Locale.ROOT), 56f, top + 20f, 30f, ink, w * 0.6f, spacing = 0.08f)
        words.draw(c, area, t, design.karaoke, inks(), center = 0f)
        fill(c, RectF(56f, foot, w - 56f, foot + 10f), ink)
        val size = 120f
        if (design.showCover) cover(c, RectF(w - 56f - size, foot + 34f, w - 56f, foot + 34f + size))
        if (design.showTitle) label(c, title, 56f, foot + 34f, 54f, ink, w - 160f - size, weight = 800, font = R.font.bricolage_grotesque)
        brand(c, 56f, foot + 112f, 36f, ink, right = false)
    }
}

/** An instant photo with the words written under it. */
private fun SharePainter.polaroid(): ShareLayout {
    val paper = when {
        wide -> RectF(w / 2 - 800f, h / 2 - 400f, w / 2 + 800f, h / 2 + 400f)
        tall -> RectF(100f, 250f, w - 100f, 1650f)
        else -> RectF(w / 2 - h * 0.36f, 60f, w / 2 + h * 0.36f, h - 60f)
    }
    val border = if (wide || tall) 46f else 34f
    val side = when {
        wide -> paper.height() - border * 2
        tall -> paper.width() - border * 2
        else -> paper.height() * 0.6f
    }
    val photo = if (wide) RectF(paper.left + border, paper.top + border, paper.left + border + side, paper.top + border + side)
    else RectF(paper.centerX() - side / 2, paper.top + border, paper.centerX() + side / 2, paper.top + border + side)
    val area = if (wide) RectF(photo.right + 60f, paper.top + 90f, paper.right - 60f, paper.bottom - 130f)
    else RectF(paper.left + 60f, photo.bottom + 34f, paper.right - 60f, paper.bottom - 84f)
    val words = words(area, 66f, R.font.fraunces_400_italic, weight = 500, align = ShareAlign.CENTER, gap = 0.3f)
    val white = 0xFFFBFAF6.toInt()
    val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = white
        setShadowLayer(50f, 0f, 24f, Color.BLACK.alpha(0.45f))
    }
    return ShareLayout { c, t ->
        c.withRotation(-2.5f, w / 2, h / 2) {
            drawRoundRect(paper, 10f, 10f, shade)
            cover(this, photo, 4f)
            words.draw(this, area, t, design.karaoke, paperInk(white, 0xFF2B2622.toInt()))
            if (design.showTitle) label(this, "$title · $artist", area.centerX(), paper.bottom - 66f, 28f, DARK.alpha(0.55f), area.width(), weight = 500, align = Paint.Align.CENTER)
        }
        brand(c, if (wide) w - 60f else w / 2 + 110f, if (tall) h - 150f else h - 50f, if (tall) 44f else 34f, ink)
    }
}

/** Every line a message, from one side and then the other. */
private fun SharePainter.chat(): ShareLayout {
    val head = if (tall) 170f else 50f
    val pad = 34f
    val shown = design.showCover || design.showTitle
    val area = RectF(EDGE + pad, head + if (shown) 170f else 20f, w - EDGE - pad, h - if (tall) 190f else 90f)
    val room = RectF(area.left, area.top + pad, area.left + area.width() * 0.76f, area.bottom - pad)
    val words = words(room, 62f, weight = 600, gap = 1.35f, spacing = 1.08f)
    val mine = accent
    val theirs = if (ColorContrastHelper.relativeLuminance(ink) > 0.4) 0xFF2A2B31.toInt() else Color.WHITE
    return ShareLayout { c, t ->
        if (shown) {
            if (design.showCover) cover(c, RectF(EDGE, head, EDGE + 110f, head + 110f), 55f)
            val x = if (design.showCover) EDGE + 140f else EDGE
            if (design.showTitle) {
                label(c, artist, x, head + 8f, 42f, ink, w - x - 340f)
                label(c, title, x, head + 60f, 32f, ink.alpha(0.7f), w - x - 340f, weight = 500)
            }
        }
        val shift = { i: Int -> if (i % 2 == 0) -words.span(i).start else area.right - room.left - words.span(i).endInclusive }
        words.draw(c, room, t, design.karaoke, inks(design.textColor ?: Color.WHITE, SharePainter.vivid(design.color, true)), center = 0f, shift = shift) { canvas, i, there ->
            val high = words.layouts[i].height
            val bubble = words.span(i).let { RectF(it.start - pad, -pad * 0.7f, it.endInclusive + pad, high + pad * 0.7f) }
            fill(canvas, bubble, (if (i % 2 == 0) theirs.dark() else mine.dark()).alpha(0.55f + 0.45f * there), minOf(48f, bubble.height() / 2))
        }
        brand(c, w - EDGE, if (shown) head + 36f else h - 80f, 36f, ink)
    }
}

/** A bubble white words read on. */
private fun Int.dark(): Int = if (ColorContrastHelper.relativeLuminance(this) > 0.25) SharePainter.vivid(this, onDark = false) else this

/** A glowing sign. */
private fun SharePainter.neon(): ShareLayout {
    val frame = if (tall) RectF(70f, 230f, w - 70f, h - 230f) else RectF(56f, 56f, w - 56f, h - 56f)
    val area = RectF(frame.left + 64f, frame.top + 70f, frame.right - 64f, frame.bottom - if (design.showTitle) 150f else 70f)
    val words = words(area, 104f, R.font.nunito, weight = 800, align = ShareAlign.CENTER)
    // A tube's core is almost white; its colour is in the glow.
    val core = androidx.core.graphics.ColorUtils.blendARGB(accent, Color.WHITE, 0.75f)
    return ShareLayout { c, t ->
        val flicker = if (t == null || (t / 90) % 23 != 0L) 1f else 0.55f
        outline(c, frame, core.alpha(flicker), 60f, 7f, glow = accent)
        words.draw(c, area, t, if (design.karaoke == ShareKaraoke.FILL) ShareKaraoke.GLOW else design.karaoke, inks(design.textColor ?: core))
        if (design.showTitle) label(c, "$title  ·  $artist", frame.centerX(), frame.bottom - 96f, 34f, accent, frame.width() - 120f, align = Paint.Align.CENTER, spacing = 0.04f)
        brand(c, w / 2 + 110f, if (tall) h - 170f else frame.bottom - 50f, if (tall) 44f else 30f, ink)
    }
}

/** A widescreen film still with subtitles. */
private fun SharePainter.film(): ShareLayout {
    val band = if (wide) 132f else (h - w * if (tall) 1.1f else 0.8f) / 2
    val picture = RectF(0f, band, w, h - band)
    val area = RectF(EDGE, picture.top + 60f, w - EDGE, picture.bottom - 50f)
    val words = words(area, 70f, weight = 700, align = ShareAlign.CENTER, gap = 0.3f)
    val yellow = design.textColor ?: 0xFFFFE27A.toInt()
    return ShareLayout { c, t ->
        fill(c, RectF(0f, 0f, w, band), Color.BLACK)
        fill(c, RectF(0f, h - band, w, h), Color.BLACK)
        if (t == null) words.draw(c, area, null, design.karaoke, inks(yellow), center = 1f)
        else words.drawSingle(c, area, t, design.karaoke, inks(yellow))
        if (design.showTitle) {
            val y = if (tall) band - 150f else band / 2 - 42f
            label(c, title.uppercase(Locale.ROOT), w / 2, y, 44f, Color.WHITE, w - EDGE * 2, align = Paint.Align.CENTER, spacing = 0.22f)
            label(c, artist, w / 2, y + 58f, 30f, Color.WHITE.alpha(0.65f), w - EDGE * 2, weight = 500, align = Paint.Align.CENTER)
        }
        brand(c, w / 2 + 100f, h - band / 2 - 20f, 40f, Color.WHITE)
        if (design.showCover) (if (tall) 130f else band * 0.7f).let { cover(c, RectF(EDGE, h - band / 2 - it / 2, EDGE + it, h - band / 2 + it / 2), 8f) }
    }
}

/** A line worth quoting. */
private fun SharePainter.quote(): ShareLayout {
    val top = if (tall) 260f else 60f
    val foot = h - if (tall) 420f else 190f
    val area = RectF(110f, top + 190f, w - 110f, foot - 40f)
    val words = words(area, 98f, R.font.playfair_display_600_italic, weight = 600, align = ShareAlign.CENTER, spacing = 1.08f)
    return ShareLayout { c, t ->
        label(c, "“", w / 2, top - 70f, 330f, accent, 400f, font = R.font.playfair_display_700_normal, align = Paint.Align.CENTER)
        words.draw(c, area, t, design.karaoke, inks())
        fill(c, RectF(w / 2 - 60f, foot, w / 2 + 60f, foot + 4f), accent)
        if (design.showTitle) {
            label(c, artist, w / 2, foot + 28f, 42f, ink, w - 200f, font = R.font.playfair_display_700_normal, align = Paint.Align.CENTER)
            label(c, title, w / 2, foot + 86f, 32f, ink.alpha(0.7f), w - 200f, font = R.font.playfair_display_400_italic, align = Paint.Align.CENTER)
        }
        if (design.showCover && tall) cover(c, RectF(w / 2 - 65f, foot + 150f, w / 2 + 65f, foot + 280f), 65f)
        brand(c, w - 50f, h - if (tall) 90f else 60f, 34f, ink)
    }
}

/** The front page of a paper that has only one story. */
private fun SharePainter.frontPage(): ShareLayout {
    val page = if (tall) RectF(60f, 150f, w - 60f, h - 150f) else RectF(48f, 40f, w - 48f, h - 40f)
    val x = page.left + 48f
    val right = page.right - 48f
    val rule = page.top + if (tall) 150f else 122f
    val head = rule + 40f
    val size = if (!design.showCover) 0f else if (wide) page.bottom - head - 90f else if (tall) 400f else 260f
    val beside = x + size + if (size > 0f) 44f else 0f
    val area = RectF(if (wide) beside else x, if (wide || size == 0f) head + 190f else head + size + 36f, right, page.bottom - 86f)
    val words = words(area, 78f, R.font.playfair_display_700_normal, weight = 700, gap = 0.34f)
    return ShareLayout { c, t ->
        fill(c, page, CREAM, 6f)
        label(c, "The LastWave Times", page.centerX(), page.top + 26f, if (tall) 84f else 70f, DARK, right - x, font = R.font.playfair_display_700_normal, align = Paint.Align.CENTER)
        fill(c, RectF(x, rule, right, rule + 5f), DARK)
        fill(c, RectF(x, rule + 10f, right, rule + 12f), DARK)
        if (size > 0f) cover(c, RectF(x, head, x + size, head + size), grey = true)
        if (design.showTitle) {
            val rows = if (wide || size == 0f) 1 else if (tall) 3 else 2
            val used = paragraph(c, title, beside, head, if (tall) 82f else 62f, DARK, right - beside, rows, R.font.playfair_display_700_normal)
            paragraph(c, "Words by $artist", beside, head + used + 16f, 32f, DARK.alpha(0.65f), right - beside, 2, R.font.playfair_display_400_italic)
        }
        words.draw(c, area, t, design.karaoke, paperInk(CREAM, DARK), center = 0f)
        fill(c, RectF(x, page.bottom - 62f, right, page.bottom - 60f), DARK)
        brand(c, right, page.bottom - 48f, 28f, DARK)
        lines.firstOrNull()?.takeIf { it.isTimed }?.let { label(c, "Continued from ${clock(it.startMs)}", x, page.bottom - 50f, 24f, DARK.alpha(0.65f), 500f, font = R.font.playfair_display_400_italic) }
    }
}

/** A concert ticket with a stub to tear off. */
private fun SharePainter.ticket(): ShareLayout {
    val paper = if (tall) RectF(90f, 230f, w - 90f, h - 230f) else RectF(56f, 56f, w - 56f, h - 56f)
    val stub = if (wide) 380f else if (tall) 330f else 210f
    val tear = if (wide) paper.right - stub else paper.bottom - stub
    val notch = 34f
    val shape = Path().apply {
        addRoundRect(paper, 36f, 36f, Path.Direction.CW)
        val holes = Path()
        if (wide) {
            holes.addCircle(tear, paper.top, notch, Path.Direction.CW)
            holes.addCircle(tear, paper.bottom, notch, Path.Direction.CW)
        } else {
            holes.addCircle(paper.left, tear, notch, Path.Direction.CW)
            holes.addCircle(paper.right, tear, notch, Path.Direction.CW)
        }
        op(holes, Path.Op.DIFFERENCE)
    }
    val right = if (wide) tear - 60f else paper.right - 60f
    val x = paper.left + 60f
    val head = paper.top + 50f
    val art = if (design.showCover) 170f else 0f
    val area = RectF(x, head + 215f, right, (if (wide) paper.bottom else tear) - 50f)
    val words = words(area, 82f, weight = 800)
    val red = SharePainter.vivid(design.color, onDark = false)
    val dashes = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
        color = DARK.alpha(0.4f)
        pathEffect = DashPathEffect(floatArrayOf(14f, 12f), 0f)
    }
    return ShareLayout { c, t ->
        c.withSave {
            clipPath(shape)
            fill(this, paper, CREAM)
        }
        label(c, "ADMIT ONE", x, head, 32f, red, 400f, weight = 800, spacing = 0.2f)
        if (design.showTitle) {
            label(c, title, x, head + 46f, 62f, DARK, right - x - art - 30f, weight = 800)
            label(c, "live: $artist", x, head + 126f, 36f, DARK.alpha(0.65f), right - x - art - 30f, weight = 500)
        }
        if (art > 0f) cover(c, RectF(right - art, head, right, head + art), 14f)
        words.draw(c, area, t, design.karaoke, paperInk(CREAM, DARK), center = 0.3f)
        val rail = Path().apply {
            if (wide) { moveTo(tear, paper.top + notch + 10f); lineTo(tear, paper.bottom - notch - 10f) } else { moveTo(paper.left + notch + 10f, tear); lineTo(paper.right - notch - 10f, tear) }
        }
        c.drawPath(rail, dashes)
        val codes = if (wide) RectF(tear + 60f, paper.top + 300f, paper.right - 60f, paper.bottom - 150f) else RectF(x, tear + 50f, paper.centerX() + 60f, paper.bottom - 50f)
        barcode(c, codes, DARK)
        val sx = if (wide) codes.left else codes.right + 50f
        val sy = if (wide) paper.top + 60f else tear + 44f
        lines.firstOrNull()?.takeIf { it.isTimed }?.let {
            label(c, "DOORS", sx, sy, 26f, DARK.alpha(0.6f), 260f, spacing = 0.12f)
            label(c, clock(t ?: it.startMs), sx, sy + 30f, 64f, DARK, 260f, weight = 800)
        }
        brand(c, if (wide) sx else paper.right - 60f, paper.bottom - 84f, 34f, DARK, right = !wide)
    }
}

/** A till receipt: every line an item with the time it is sung. */
private fun SharePainter.receipt(): ShareLayout {
    val wideness = if (wide) 1000f else if (tall) 840f else 780f
    val paper = RectF(w / 2 - wideness / 2, if (tall) 170f else 0f, w / 2 + wideness / 2, h - if (tall) 170f else 0f)
    val tooth = 24f
    val shape = Path().apply {
        moveTo(paper.left, paper.top + tooth)
        var x = paper.left
        val step = paper.width() / 24
        repeat(24) { lineTo(x + step / 2, paper.top); x += step; lineTo(x, paper.top + tooth) }
        lineTo(paper.right, paper.bottom - tooth)
        repeat(24) { lineTo(x - step / 2, paper.bottom); x -= step; lineTo(x, paper.bottom - tooth) }
        close()
    }
    val x = paper.left + 56f
    val right = paper.right - 56f
    val head = paper.top + 56f
    val timed = lines.all { it.isTimed }
    val foot = paper.bottom - if (tall) 330f else 200f
    val area = RectF(x, head + if (tall) 250f else 190f, right - if (timed) 130f else 0f, foot - 30f)
    val mono = R.font.space_mono_700_normal
    val words = words(area, 46f, mono, weight = 700, spacing = 1.05f, gap = 0.55f)
    val white = 0xFFFDFCF8.toInt()
    return ShareLayout { c, t ->
        c.withSave {
            clipPath(shape)
            fill(this, paper, white)
        }
        label(c, "LASTWAVE", w / 2, head, 60f, DARK, right - x, font = mono, align = Paint.Align.CENTER, spacing = 0.1f)
        if (design.showTitle) {
            label(c, title, w / 2, head + 92f, 34f, DARK, right - x, font = mono, align = Paint.Align.CENTER)
            label(c, artist, w / 2, head + 136f, 28f, DARK.alpha(0.65f), right - x, font = R.font.space_mono_400_normal, align = Paint.Align.CENTER)
        }
        dots(c, x, right, area.top - 26f)
        words.draw(c, area, t, design.karaoke, paperInk(white, DARK), center = 0f) { canvas, i, there ->
            if (timed) label(canvas, clock(lines[i].startMs), right - x, 0f, words.paint.textSize * 0.85f, DARK.alpha(0.35f + 0.65f * there), 160f, font = mono, align = Paint.Align.RIGHT)
        }
        dots(c, x, right, foot - 6f)
        label(c, "TOTAL", x, foot + 10f, 40f, DARK, 300f, font = mono)
        label(c, if (timed) clock(clipLengthMs(lines) + 500) else "${lines.size}", right, foot + 10f, 40f, DARK, 300f, font = mono, align = Paint.Align.RIGHT)
        if (tall) barcode(c, RectF(x, foot + 86f, right, foot + 200f), DARK)
        brand(c, w / 2 + 100f, paper.bottom - if (tall) 96f else 84f, 34f, DARK)
    }
}

private fun SharePainter.dots(c: Canvas, from: Float, to: Float, y: Float) {
    var x = from
    while (x < to) {
        fill(c, RectF(x, y, x + 12f, y + 4f), DARK.alpha(0.55f))
        x += 22f
    }
}

/** The words as a program prints them. */
private fun SharePainter.terminal(): ShareLayout {
    val window = if (tall) RectF(56f, 260f, w - 56f, h - 260f) else RectF(48f, 48f, w - 48f, h - 48f)
    val bar = window.top + 84f
    val mono = R.font.space_mono_700_normal
    val indent = 56f
    val area = RectF(window.left + 44f + indent, bar + 170f, window.right - 44f, window.bottom - 90f)
    val words = words(area, 60f, mono, weight = 700, gap = 0.5f)
    val green = design.textColor ?: if (Color.alpha(accent) == 0) Color.GREEN else accent
    return ShareLayout { c, t ->
        fill(c, window, 0xF20B0F14.toInt(), 34f)
        listOf(0xFFFF5F57.toInt(), 0xFFFEBC2E.toInt(), 0xFF28C840.toInt()).forEachIndexed { i, dot -> disc(c, window.left + 50f + i * 42f, window.top + 44f, 13f, dot) }
        if (design.showTitle) label(c, "$artist: $title", window.centerX(), window.top + 24f, 28f, Color.WHITE.alpha(0.6f), window.width() - 400f, font = mono, align = Paint.Align.CENTER)
        val x = window.left + 44f
        label(c, "$ lastwave play --lyrics", x, bar + 30f, 36f, Color.WHITE.alpha(0.85f), window.width() - 88f, font = mono)
        lines.firstOrNull()?.takeIf { it.isTimed }?.let { label(c, "# from ${clock(it.startMs)}", x, bar + 88f, 30f, Color.WHITE.alpha(0.45f), 600f, font = mono) }
        words.draw(c, area, t, if (design.karaoke == ShareKaraoke.FILL) ShareKaraoke.TYPE else design.karaoke, inks(green), center = 0f) { canvas, _, there ->
            label(canvas, ">", -indent, 0f, words.paint.textSize, Color.WHITE.alpha(0.6f * there), 60f, font = mono)
        }
        // The cursor blinks once a second.
        if (t == null || t / 500 % 2 == 0L) fill(c, RectF(x, window.bottom - 66f, x + 22f, window.bottom - 28f), green)
        brand(c, window.right - 44f, window.bottom - 64f, 32f, Color.WHITE)
    }
}
