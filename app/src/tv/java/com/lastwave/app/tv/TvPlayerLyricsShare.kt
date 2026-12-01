package com.lastwave.app.tv

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lastwave.app.ui.player.lyricsshare.ArtworkResolution
import com.lastwave.app.ui.player.lyricsshare.ArtworkResolver
import com.lastwave.app.ui.player.lyricsshare.CardMode
import com.lastwave.app.ui.player.lyricsshare.ColorContrastHelper
import com.lastwave.app.ui.player.lyricsshare.ColorSwatch
import com.lastwave.app.ui.player.lyricsshare.LyricsSnapshot
import com.lastwave.app.ui.player.lyricsshare.ShareCardRenderer
import com.lastwave.app.ui.player.lyricsshare.ShareCardSpec
import com.lastwave.app.ui.player.lyricsshare.computeDefaultSelection
import com.lastwave.app.ui.player.lyricsshare.updateContiguousSelection
import com.lastwave.app.util.FileExportHelper
import com.lastwave.app.ui.theme.LocalUseBoldFont
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun TvPlayerShareLyricsDialog(snapshot: LyricsSnapshot, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val accent = MaterialTheme.colorScheme.primary.toArgb()
    val boldFont = LocalUseBoldFont.current
    val helper = remember(context) { FileExportHelper(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var selection by remember(snapshot) { mutableStateOf(computeDefaultSelection(snapshot.lines.size, snapshot.initialActiveLineIndex)) }
    var mode by remember { mutableStateOf(CardMode.Song) }
    var color by remember { mutableStateOf(accent) }
    var artwork by remember { mutableStateOf<ArtworkResolution?>(null) }
    var swatches by remember { mutableStateOf<List<ColorSwatch>>(emptyList()) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(snapshot.trackInfo) {
        artwork = ArtworkResolver.resolveArtwork(context, snapshot.trackInfo, accent)
        swatches = withContext(Dispatchers.Default) { ColorContrastHelper.extractSwatches(artwork?.coverBitmap, accent) }
    }
    val selected = remember(snapshot, selection) { snapshot.lines.slice(selection) }
    val coverBackground = mode == CardMode.Lyrics && color == ColorContrastHelper.SWATCH_COVER_ART
    val spec = remember(selected, mode, color, artwork, boldFont) {
        ShareCardSpec(
            mode = mode, lines = selected, title = snapshot.trackInfo.title, artist = snapshot.trackInfo.artist,
            coverBitmap = artwork?.coverBitmap, blurredBackgroundBitmap = artwork?.blurredBitmap,
            swatchColor = color, derivedColors = ColorContrastHelper.deriveTextColors(color, isCoverScrim = coverBackground),
            isCoverBackground = coverBackground, isRtl = selected.any { it.isRtl }, boldFont = boldFont, scaleFactor = 0.5f,
        )
    }
    LaunchedEffect(spec) {
        try {
            preview = ShareCardRenderer.renderCard(context, spec)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            status = "Couldn't prepare the lyrics card. Text sharing remains available."
        }
    }
    fun export(save: Boolean) {
        if (busy) return
        busy = true
        scope.launch {
            withContext(NonCancellable) {
                var image: Bitmap? = null
                try {
                    val rendered = ShareCardRenderer.renderCard(context, spec.copy(scaleFactor = 1f))
                    image = rendered
                    val result = if (save) helper.saveImageToGallery(rendered, snapshot.trackInfo.title).map { Unit }
                    else helper.shareImage(context, rendered, snapshot.trackInfo.title)
                    status = if (result.isSuccess) {
                        if (save) "Saved to Pictures / LastWave" else "Opened the system share menu"
                    } else "This TV could not ${if (save) "save" else "share"} the image. You can share the lyrics as text."
                } catch (_: Exception) {
                    status = "This TV could not export the lyrics card."
                } finally {
                    image?.recycle()
                    busy = false
                }
            }
        }
    }
    TvPlayerDialog("Share lyrics", onDismiss) {
        item { Text("Select one to five adjacent lines with the remote.", style = MaterialTheme.typography.bodyLarge) }
        status?.let { item { Text(it, style = MaterialTheme.typography.bodyLarge) } }
        preview?.let { bitmap -> item { Image(bitmap.asImageBitmap(), "Lyrics card preview", Modifier.fillMaxWidth().heightIn(max = 300.dp), contentScale = ContentScale.Fit) } }
        item { TvButton("Card layout: ${mode.name}", {
            mode = if (mode == CardMode.Song) CardMode.Lyrics else CardMode.Song
            if (mode == CardMode.Song && color == ColorContrastHelper.SWATCH_COVER_ART) color = accent
        }, Modifier.fillMaxWidth()) }
        swatches.forEach { swatch -> item {
            val label = if (swatch.nameRes != 0) stringResource(swatch.nameRes) else swatch.label
            TvButton("Card color: $label", { color = swatch.color }, Modifier.fillMaxWidth())
        } }
        if (mode == CardMode.Lyrics && artwork?.coverBitmap != null) item {
            TvButton("Use artwork background", { color = ColorContrastHelper.SWATCH_COVER_ART }, Modifier.fillMaxWidth())
        }
        if (!busy) {
            item { TvButton("Share lyrics card", { export(false) }, Modifier.fillMaxWidth()) }
            item { TvButton("Save lyrics card", { export(true) }, Modifier.fillMaxWidth()) }
            item { TvButton("Share lyrics as text", {
                try {
                    helper.shareText(selected.joinToString("\n") { it.text } + "\n\n${snapshot.trackInfo.title} — ${snapshot.trackInfo.artist}", snapshot.trackInfo.title)
                } catch (_: Exception) { status = "No compatible sharing app is installed on this TV." }
            }, Modifier.fillMaxWidth()) }
        } else item { Text("Exporting…", style = MaterialTheme.typography.bodyLarge) }
        itemsIndexed(snapshot.lines, key = { index, _ -> index }) { index, line ->
            TvButton("${if (index in selection) "Selected · " else ""}${line.text}", {
                selection = updateContiguousSelection(selection, index, snapshot.lines.size) { status = "Select up to five lines." }
            }, Modifier.fillMaxWidth())
        }
    }
}
