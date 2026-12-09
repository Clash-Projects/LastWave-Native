package com.lastwave.app.ui.wrapped

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Shares the slide recorded in [layer] (backdrop and slide, no story controls) as a PNG card
 * through the system share sheet. Returns false when the card could not be made.
 */
internal suspend fun shareWrappedCard(context: Context, layer: GraphicsLayer, year: Int): Boolean {
    val captured = runCatching { layer.toImageBitmap().asAndroidBitmap() }.getOrNull() ?: return false
    val uri = withContext(Dispatchers.IO) {
        runCatching {
            // Hardware bitmaps cannot be compressed; copy to a software one first.
            val bitmap = if (captured.config == Bitmap.Config.HARDWARE) captured.copy(Bitmap.Config.ARGB_8888, false) else captured
            val dir = File(context.cacheDir, "shared").apply { mkdirs() }
            // One fixed name: each share replaces the last card instead of piling up files.
            val file = File(dir, "lastwave-wrapped.png")
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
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
