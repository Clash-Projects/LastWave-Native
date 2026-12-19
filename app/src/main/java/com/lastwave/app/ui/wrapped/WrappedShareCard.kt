package com.lastwave.app.ui.wrapped

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.Window
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.core.content.FileProvider
import com.lastwave.app.diagnostics.AppLog
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * Shares the slide recorded in [layer] (backdrop and slide, no story controls) as a PNG card
 * through the system share sheet. When that export comes back blank (it shared black cards on
 * some devices), the card's on-screen pixels in [window] at [bounds] are shared instead.
 * Returns false when no card could be made.
 */
internal suspend fun shareWrappedCard(
    context: Context,
    layer: GraphicsLayer,
    year: Int,
    window: Window?,
    bounds: Rect?,
): Boolean {
    val card = chooseCard(
        exported = { runCatching { layer.toImageBitmap().asAndroidBitmap() }.getOrNull() },
        fromScreen = { copyFromScreen(window, bounds) },
    ) ?: return false
    val uri = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "shared").apply { mkdirs() }
            // One fixed name: each share replaces the last card instead of piling up files.
            val file = File(dir, "lastwave-wrapped.png")
            file.outputStream().use { card.compress(Bitmap.CompressFormat.PNG, 100, it) }
            FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
        }.getOrNull()
    } ?: return false
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, "My $year Wrapped on LastWave")
        clipData = ClipData.newRawUri(null, uri) // lets the share sheet show a preview
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return runCatching {
        context.startActivity(Intent.createChooser(send, "Share your Wrapped").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess
}

/**
 * The layer export unless it is blank, else the on-screen copy; null when neither worked.
 * The GPU read-back and pixel check run off the main thread so the story keeps animating.
 */
internal suspend fun chooseCard(
    exported: suspend () -> Bitmap?,
    fromScreen: suspend () -> Bitmap?,
): Bitmap? {
    val export = exported()?.let { bitmap ->
        withContext(Dispatchers.Default) { runCatching { bitmap.toSoftware() }.getOrNull()?.takeUnless(::isBlank) }
    }
    if (export != null) return export
    // A blank screen copy is no better: report "couldn't create" rather than share a black card.
    val screen = fromScreen()?.let { bitmap -> withContext(Dispatchers.Default) { bitmap.takeUnless(::isBlank) } }
    AppLog.w("WrappedShare", "layer export blank; screen copy ${if (screen != null) "used" else "failed"}")
    return screen
}

/** Hardware bitmaps can be neither read nor compressed; copy to a software one first. */
private fun Bitmap.toSoftware(): Bitmap =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && config == Bitmap.Config.HARDWARE) copy(Bitmap.Config.ARGB_8888, false) else this

/**
 * A slide always has glows, a shape and text over its base, so a flat single colour means the
 * render failed: all black, all clear, or only the near-black base fill (which still reads as black).
 */
internal fun isBlank(bitmap: Bitmap): Boolean {
    if (bitmap.width <= 0 || bitmap.height <= 0) return true
    val steps = 16
    val min = IntArray(3) { 255 }
    val max = IntArray(3)
    for (i in 0 until steps) for (j in 0 until steps) {
        val pixel = bitmap.getPixel(bitmap.width * (2 * i + 1) / (2 * steps), bitmap.height * (2 * j + 1) / (2 * steps))
        val alpha = pixel ushr 24
        for (c in 0..2) {
            // Clear counts as black: that is how share targets show it.
            val channel = ((pixel ushr (16 - 8 * c)) and 0xFF) * alpha / 255
            min[c] = minOf(min[c], channel)
            max[c] = maxOf(max[c], channel)
        }
    }
    return (0..2).all { max[it] - min[it] < FLAT_SPREAD }
}

/** Channel spread below which a card is one flat colour; a real slide's glows span far more. */
private const val FLAT_SPREAD = 16

private suspend fun copyFromScreen(window: Window?, bounds: Rect?): Bitmap? {
    if (window == null || bounds == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
    val src = android.graphics.Rect(bounds.left.toInt(), bounds.top.toInt(), bounds.right.toInt(), bounds.bottom.toInt())
    if (src.width() <= 0 || src.height() <= 0) return null
    val bitmap = Bitmap.createBitmap(src.width(), src.height(), Bitmap.Config.ARGB_8888)
    return suspendCancellableCoroutine { cont ->
        runCatching {
            PixelCopy.request(window, src, bitmap, { result ->
                cont.resume(bitmap.takeIf { result == PixelCopy.SUCCESS })
            }, Handler(Looper.getMainLooper()))
        }.onFailure { cont.resume(null) }
    }
}
