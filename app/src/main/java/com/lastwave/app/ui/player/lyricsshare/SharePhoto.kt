package com.lastwave.app.ui.player.lyricsshare

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Matrix
import androidx.core.net.toUri
import java.io.Serializable
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val MAX_PHOTO_PX = 2560
internal const val MAX_PHOTO_ZOOM = 5f

/**
 * The user's own picture and the part of it a card shows: [zoom] 1 is the largest part with the card's shape,
 * [x] and [y] its middle as a share of the picture, so the choice survives a change of shape.
 */
data class SharePhoto(val uri: String, val zoom: Float = 1f, val x: Float = 0.5f, val y: Float = 0.5f) : Serializable {

    /** The part to show, in the picture's pixels; it never reaches past an edge. [aspect] is width over height. */
    internal fun window(photoW: Int, photoH: Int, aspect: Float): PhotoWindow {
        val width = min(photoW.toFloat(), photoH * aspect) / zoom
        val height = width / aspect
        return PhotoWindow(
            (x * photoW - width / 2).coerceIn(0f, max(0f, photoW - width)),
            (y * photoH - height / 2).coerceIn(0f, max(0f, photoH - height)),
            width, height,
        )
    }

    /**
     * After a drag by [panX], [panY] and a pinch by [by] around [atX], [atY], all in screen pixels, the last two
     * from the middle of a frame [frameW] wide. What was under the fingers stays under them.
     */
    internal fun moved(
        photoW: Int, photoH: Int, aspect: Float, frameW: Float,
        panX: Float, panY: Float, by: Float = 1f, atX: Float = 0f, atY: Float = 0f,
    ): SharePhoto {
        val before = window(photoW, photoH, aspect)
        val old = before.width / frameW
        val zoomed = copy(zoom = (zoom * by).coerceIn(1f, MAX_PHOTO_ZOOM))
        val new = zoomed.window(photoW, photoH, aspect).width / frameW
        val after = zoomed.copy(
            x = (before.left + before.width / 2 + (atX - panX) * old - atX * new) / photoW,
            y = (before.top + before.height / 2 + (atY - panY) * old - atY * new) / photoH,
        ).window(photoW, photoH, aspect)
        return zoomed.copy(x = (after.left + after.width / 2) / photoW, y = (after.top + after.height / 2) / photoH)
    }
}

internal class PhotoWindow(val left: Float, val top: Float, val width: Float, val height: Float)

/** The chosen part of [bitmap], [outW] pixels wide or less if the picture has fewer. */
internal fun SharePhoto.crop(bitmap: Bitmap, aspect: Float, outW: Float): Bitmap {
    val part = window(bitmap.width, bitmap.height, aspect)
    val left = part.left.toInt().coerceIn(0, bitmap.width - 1)
    val top = part.top.toInt().coerceIn(0, bitmap.height - 1)
    val scale = min(1f, outW / part.width)
    return Bitmap.createBitmap(
        bitmap, left, top,
        part.width.roundToInt().coerceIn(1, bitmap.width - left), part.height.roundToInt().coerceIn(1, bitmap.height - top),
        Matrix().apply { setScale(scale, scale) }, true,
    )
}

/** Reads a picked picture upright and no larger than a card can use. Throws if it is gone or no picture. */
internal fun loadSharePhoto(context: Context, uri: String): Bitmap =
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri.toUri())) { decoder, info, _ ->
        // The cards are drawn in software, which cannot read a hardware bitmap.
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
        val scale = MAX_PHOTO_PX.toFloat() / max(info.size.width, info.size.height)
        if (scale < 1f) {
            decoder.setTargetSize((info.size.width * scale).roundToInt().coerceAtLeast(1), (info.size.height * scale).roundToInt().coerceAtLeast(1))
        }
    }
