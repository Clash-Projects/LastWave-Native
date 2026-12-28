package com.lastwave.app.ui.player.lyricsshare

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import com.lastwave.app.ui.theme.ThemedButton as Button
import androidx.compose.material3.ButtonDefaults
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import com.lastwave.app.ui.theme.ThemedIconButton as IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lastwave.app.R
import com.lastwave.app.data.canvas.CanvasArtwork
import com.lastwave.app.data.canvas.CanvasRepository
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.ui.common.ExpressiveInlineLoadingIndicator
import com.lastwave.app.ui.player.CanvasVideoPlayer
import com.lastwave.app.ui.skin.SkinCornerShape
import com.lastwave.app.ui.theme.LocalUseBoldFont
import com.lastwave.app.util.FileExportHelper
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface ShareStudioDependencies {
    fun musicPlayer(): MusicPlayer
    fun canvasRepository(): CanvasRepository
}

private fun studioDeps(context: Context) =
    EntryPointAccessors.fromApplication(context.applicationContext, ShareStudioDependencies::class.java)

private enum class StudioTab(@param:StringRes val label: Int) {
    STYLE(R.string.lyshare_tab_style),
    BACKDROP(R.string.lyshare_tab_backdrop),
    TEXT(R.string.lyshare_tab_text),
    KARAOKE(R.string.lyshare_tab_karaoke),
    MORE(R.string.lyshare_tab_more),
}

private enum class ClipFormat(val mimeType: String, val extension: String) { VIDEO("video/mp4", "mp4"), GIF("image/gif", "gif") }

private const val THUMB_SCALE = 0.17f

/** The canvas version that fits a card's shape best. */
internal fun CanvasArtwork.urlFor(shape: ShareShape): String =
    (if (shape == ShareShape.WIDE) wideUrl else tallUrl)?.takeIf(String::isNotBlank) ?: url

/** Where a card gets its look: a live preview over tabs of options, for still cards and karaoke clips alike. */
@Composable
fun ShareStudioScreen(
    snapshot: LyricsSnapshot,
    selectedRange: IntRange,
    moving: Boolean,
    artwork: ArtworkResolution,
    swatches: List<ColorSwatch>,
    onBack: () -> Unit,
    onClose: () -> Unit,
    exportHelper: FileExportHelper,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val boldFont = LocalUseBoldFont.current
    val track = snapshot.trackInfo.track
    val lines = remember(snapshot, selectedRange) { snapshot.lines.slice(selectedRange) }
    val clip = remember(lines, moving) { if (moving) clipRange(lines) else null }

    var design by rememberSaveable { mutableStateOf(ShareDesign(color = swatches.firstOrNull()?.color ?: ColorContrastHelper.BRAND_LIME)) }
    // The colours of the cover arrive after the screen; until one is picked the first of them is meant.
    var colorPicked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(swatches) {
        if (!colorPicked) swatches.firstOrNull()?.let { design = design.copy(color = it.color) }
    }
    var tab by rememberSaveable { mutableStateOf(StudioTab.STYLE) }
    var format by rememberSaveable { mutableStateOf(ClipFormat.VIDEO) }
    var fullHd by rememberSaveable { mutableStateOf(true) }

    var canvas by remember { mutableStateOf<CanvasArtwork?>(null) }
    var canvasLooked by remember { mutableStateOf(false) }
    LaunchedEffect(moving, track) {
        if (!moving || track == null || canvasLooked) return@LaunchedEffect
        canvas = runCatching { studioDeps(context).canvasRepository().canvasFor(track) }.onFailure { if (it is CancellationException) throw it }.getOrNull()
        canvasLooked = true
        // A song's own canvas is the best backdrop there is, unless the user already chose.
        if (canvas != null && design.backdrop == ShareBackdrop.COVER) design = design.copy(backdrop = ShareBackdrop.CANVAS)
    }
    // The user's own picture. What of it is shown lives in the design; the pixels are read again after a restart.
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    var cropping by rememberSaveable { mutableStateOf(false) }
    val photoFailed = stringResource(R.string.lyshare_photo_failed)
    suspend fun openPhoto(uri: String): Bitmap? = try {
        withContext(Dispatchers.IO) { loadSharePhoto(context, uri) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("ShareStudio", "Could not read the photo", e)
        Toast.makeText(context, photoFailed, Toast.LENGTH_LONG).show()
        null
    }
    LaunchedEffect(Unit) {
        val saved = design.photo ?: return@LaunchedEffect
        val read = openPhoto(saved.uri)
        // Another one may have been picked meanwhile.
        if (design.photo?.uri != saved.uri) return@LaunchedEffect
        if (read != null) photo = read else {
            cropping = false
            design = design.copy(photo = null, backdrop = if (design.backdrop == ShareBackdrop.PHOTO) ShareBackdrop.COVER else design.backdrop)
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            openPhoto(uri.toString())?.let {
                photo = it
                design = design.copy(photo = SharePhoto(uri.toString()), backdrop = ShareBackdrop.PHOTO)
                cropping = true
            }
        }
    }
    fun pickPhoto() {
        runCatching { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            .onFailure { Toast.makeText(context, photoFailed, Toast.LENGTH_LONG).show() }
    }
    LaunchedEffect(moving) {
        if (moving && design.style.classic != null) design = design.copy(style = ShareStyle.STAGE)
    }
    val missing = when (design.backdrop) {
        ShareBackdrop.CANVAS -> !moving || canvasLooked && canvas == null
        ShareBackdrop.PHOTO -> photo == null
        else -> false
    }
    val shown = if (missing) design.copy(backdrop = ShareBackdrop.COVER) else design
    val canvasUrl = canvas?.takeIf { moving && shown.backdrop == ShareBackdrop.CANVAS }?.urlFor(shown.shape)

    fun painter(design: ShareDesign) =
        SharePainter(context.applicationContext, design, lines, snapshot.trackInfo.title, snapshot.trackInfo.artist, artwork.coverBitmap, clip, photo)

    suspend fun still(design: ShareDesign, scale: Float): Bitmap = withContext(Dispatchers.Default) {
        val classic = design.style.classic ?: return@withContext painter(design).toBitmap(scale, clip?.let { it.first + (it.last - it.first) * 2 / 5 })
        val own = design.photo?.takeIf { classic == CardMode.Lyrics && design.backdrop == ShareBackdrop.PHOTO }
            ?.let { part -> photo?.let { part.crop(it, design.shape.width.toFloat() / design.shape.height, 1080f) } }
        val onCover = classic == CardMode.Lyrics && design.backdrop != ShareBackdrop.COLOR && (own ?: artwork.coverBitmap) != null
        ShareCardRenderer.renderCard(
            context,
            ShareCardSpec(
                mode = classic,
                lines = lines,
                title = snapshot.trackInfo.title,
                artist = snapshot.trackInfo.artist,
                coverBitmap = artwork.coverBitmap,
                backgroundBitmap = own,
                swatchColor = design.color,
                derivedColors = ColorContrastHelper.deriveTextColors(design.color, isCoverScrim = onCover),
                isCoverBackground = onCover,
                isRtl = lines.any { it.isRtl },
                boldFont = boldFont,
                scaleFactor = scale,
            ),
        )
    }

    // Making the file. One at a time; leaving the screen or tapping again stops it.
    var export by remember { mutableStateOf<Job?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    val busy = export != null
    val view = LocalView.current
    DisposableEffect(busy) {
        view.keepScreenOn = busy
        onDispose { view.keepScreenOn = false }
    }
    BackHandler(enabled = busy) { export?.cancel() }

    val savedImage = stringResource(R.string.lyshare_saved_to_gallery)
    val savedVideo = stringResource(R.string.lyshare_saved_to_movies)
    val failedImage = stringResource(R.string.lyshare_save_failed)
    val failedClip = stringResource(R.string.lyshare_clip_failed)

    suspend fun makeClip(): File {
        val file = exportHelper.newClipFile(snapshot.trackInfo.title, format.extension)
        val exporter = ShareClipExporter(context.applicationContext)
        try {
            val painter = withContext(Dispatchers.Default) { painter(shown) }
            if (format == ClipFormat.GIF) {
                exporter.gif(painter, canvasUrl, file) { progress = it }
            } else {
                val sound = studioDeps(context).musicPlayer().clipSound(track!!, clip!!, snapshot.trackInfo.lyricsOffsetMs)
                exporter.video(painter, canvasUrl, sound, if (fullHd) 1080 else 720, file) { progress = it }
            }
        } catch (e: Throwable) {
            file.delete()
            throw e
        }
        return file
    }

    fun send(save: Boolean) {
        if (busy) return
        progress = 0f
        export = scope.launch {
            try {
                if (clip != null) {
                    val file = makeClip()
                    if (save) {
                        exportHelper.saveClipToGallery(file, format.mimeType).getOrThrow()
                        Toast.makeText(context, if (format == ClipFormat.GIF) savedImage else savedVideo, Toast.LENGTH_SHORT).show()
                    } else {
                        exportHelper.shareCard(context, file, format.mimeType)
                    }
                } else {
                    val card = still(shown, 1f)
                    if (save) {
                        exportHelper.saveImageToGallery(card, snapshot.trackInfo.title).getOrThrow()
                        Toast.makeText(context, savedImage, Toast.LENGTH_SHORT).show()
                    } else {
                        exportHelper.shareImage(context, card, snapshot.trackInfo.title).getOrThrow()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("ShareStudio", "Could not make the card", e)
                Toast.makeText(context, if (clip != null) failedClip else failedImage, Toast.LENGTH_LONG).show()
            } finally {
                export = null
            }
        }
    }

    val screenColor = remember(design.color) { Color(ColorContrastHelper.getSelectScreenGradientColors(design.color).first) }
    val on = if (screenColor.luminance() > 0.4f) Color.Black else Color.White

    val toCrop = photo
    val part = design.photo
    if (cropping && toCrop != null && part != null) {
        PhotoCropScreen(
            toCrop, part, design.shape,
            onDone = { chosen, shape ->
                design = design.copy(photo = chosen, shape = shape)
                cropping = false
            },
            onCancel = { cropping = false },
            modifier = modifier,
        )
        return
    }

    Column(modifier.fillMaxSize().background(screenColor).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.lyshare_back_cd), tint = on)
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    stringResource(if (moving) R.string.lyshare_clip_title else R.string.lyshare_title),
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = on,
                )
                if (clip != null) {
                    val length = secondsLabel(clip.last - clip.first)
                    Text(
                        if (format == ClipFormat.GIF) stringResource(R.string.lyshare_clip_silent, length) else stringResource(R.string.lyshare_clip_sound, length),
                        style = MaterialTheme.typography.bodySmall, color = on.copy(alpha = 0.7f),
                    )
                }
            }
            IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.Close, stringResource(R.string.lyshare_close_cd), tint = on)
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
            if (clip != null) ClipPreview(shown, clip, canvasUrl, playing = !busy, on) { painter(shown) }
            else StillPreview(shown, lines, artwork, on) { still(shown, 0.5f) }
        }

        LazyRow(
            Modifier.fillMaxWidth().padding(top = 6.dp),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(StudioTab.entries.filter { moving || it != StudioTab.KARAOKE }) { item ->
                Chip(stringResource(item.label), item == tab, on, filled = false) { tab = item }
            }
        }

        // The classic two take their shape, font and size from the words themselves.
        val classic = shown.style.classic != null
        Column(Modifier.fillMaxWidth().height(158.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (tab) {
                StudioTab.STYLE -> {
                    StyleRow(shown, moving, lines, artwork, on, { still(it, THUMB_SCALE) }) { design = design.copy(style = it) }
                }
                StudioTab.BACKDROP -> {
                    ChipRow {
                        ShareBackdrop.entries.filter { it != ShareBackdrop.CANVAS || moving }.forEach { backdrop ->
                            val absent = backdrop == ShareBackdrop.CANVAS && canvas == null
                            val label = when {
                                !absent -> stringResource(backdrop.label)
                                canvasLooked -> stringResource(R.string.lyshare_canvas_none)
                                else -> stringResource(R.string.lyshare_canvas_looking)
                            }
                            Chip(label, shown.backdrop == backdrop, on, enabled = !absent) {
                                if (backdrop == ShareBackdrop.PHOTO && photo == null) pickPhoto() else design = design.copy(backdrop = backdrop)
                            }
                        }
                    }
                    if (shown.backdrop == ShareBackdrop.PHOTO) ChipRow {
                        Chip(stringResource(R.string.lyshare_photo_part), false, on, enabled = !busy) { cropping = true }
                        Chip(stringResource(R.string.lyshare_photo_change), false, on, enabled = !busy) { pickPhoto() }
                    }
                    ColorRow(swatches.filter { !it.isCoverArt }, design.color, on) {
                        colorPicked = true
                        design = design.copy(color = it ?: design.color)
                    }
                    if (shown.backdrop != ShareBackdrop.COLOR && !classic) {
                        Dial(R.string.lyshare_blur, design.blur, 0f..1f, on) { design = design.copy(blur = it) }
                        Dial(R.string.lyshare_dim, design.dim, 0f..0.85f, on) { design = design.copy(dim = it) }
                    }
                }
                StudioTab.TEXT -> if (classic) Note(R.string.lyshare_classic_note, on) else {
                    ChipRow {
                        ShareFont.entries.forEach { font ->
                            Chip(
                                font.label ?: stringResource(R.string.lyshare_auto), design.font == font, on,
                                family = remember(font) { font.res?.let { FontFamily(Font(it)) } },
                            ) { design = design.copy(font = font) }
                        }
                    }
                    Dial(R.string.lyshare_size, design.textScale, 0.5f..1.6f, on) { design = design.copy(textScale = it) }
                    ChipRow { ShareAlign.entries.forEach { Chip(stringResource(it.label), design.align == it, on) { design = design.copy(align = it) } } }
                    val auto = ColorSwatch("auto", R.string.lyshare_auto, SharePainter.inkOn(design.color))
                    ColorRow(listOf(auto) + swatches.filter { !it.isCoverArt }, design.textColor, on, auto = true) { design = design.copy(textColor = it) }
                }
                StudioTab.KARAOKE -> {
                    ChipRow { ShareKaraoke.entries.forEach { Chip(stringResource(it.label), design.karaoke == it, on) { design = design.copy(karaoke = it) } } }
                    if (lines.none { it.words.isNotEmpty() }) Note(R.string.lyshare_line_timed_note, on)
                }
                StudioTab.MORE -> {
                    if (!classic) {
                        ChipRow { ShareShape.entries.forEach { Chip(stringResource(it.label), design.shape == it, on) { design = design.copy(shape = it) } } }
                        ChipRow {
                            Chip(stringResource(R.string.lyshare_show_cover), design.showCover, on) { design = design.copy(showCover = !design.showCover) }
                            Chip(stringResource(R.string.lyshare_show_title), design.showTitle, on) { design = design.copy(showTitle = !design.showTitle) }
                            Chip(stringResource(R.string.lyshare_show_logo), design.showLogo, on) { design = design.copy(showLogo = !design.showLogo) }
                        }
                    } else Note(R.string.lyshare_classic_note, on)
                    if (moving && format == ClipFormat.VIDEO) ChipRow {
                        Chip("1080p", fullHd, on) { fullHd = true }
                        Chip("720p", !fullHd, on) { fullHd = false }
                    }
                }
            }
        }

        if (moving) {
            Row(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip(stringResource(R.string.lyshare_format_video), format == ClipFormat.VIDEO, on, enabled = !busy) { format = ClipFormat.VIDEO }
                Chip(stringResource(R.string.lyshare_format_gif), format == ClipFormat.GIF, on, enabled = !busy) { format = ClipFormat.GIF }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IconButton(
                onClick = { send(save = true) }, enabled = !busy,
                modifier = Modifier.size(52.dp).clip(CircleShape).background(on.copy(alpha = 0.14f)),
            ) { Icon(Icons.Rounded.Download, stringResource(R.string.lyshare_action_save), tint = on.copy(alpha = if (busy) 0.4f else 1f)) }
            val off = if (on == Color.White) Color.Black else Color.White
            Button(
                onClick = { if (busy) export?.cancel() else send(save = false) },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = on, contentColor = off),
                modifier = Modifier.weight(1f).height(52.dp),
            ) {
                if (busy) {
                    ExpressiveInlineLoadingIndicator(size = 20.dp, color = off)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        if (moving) stringResource(R.string.lyshare_making, (progress * 100).toInt()) else stringResource(R.string.lyshare_action_share),
                        fontWeight = FontWeight.Bold,
                    )
                } else {
                    Icon(Icons.Rounded.Share, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.lyshare_action_share), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

internal fun secondsLabel(ms: Long): String = "%d:%02d".format((ms + 500) / 60_000, (ms + 500) / 1_000 % 60)

@Composable
private fun StillPreview(design: ShareDesign, lines: List<ShareLine>, artwork: ArtworkResolution, on: Color, render: suspend () -> Bitmap) {
    var card by remember { mutableStateOf<Bitmap?>(null) }
    val draw by rememberUpdatedState(render)
    LaunchedEffect(design, lines, artwork) {
        delay(60)
        card = draw()
    }
    val picture = card
    if (picture == null) ExpressiveInlineLoadingIndicator(size = 36.dp, color = on)
    else Image(picture.asImageBitmap(), stringResource(R.string.lyshare_title), Modifier.clip(SkinCornerShape(18.dp)), contentScale = ContentScale.Fit)
}

/** The clip as it will look, over and over: the same painter that draws the file, on the screen's clock. */
@Composable
private fun ClipPreview(design: ShareDesign, clip: LongRange, canvasUrl: String?, playing: Boolean, on: Color, build: () -> SharePainter) {
    var painter by remember { mutableStateOf<SharePainter?>(null) }
    var now by remember(clip) { mutableLongStateOf(clip.first) }
    val make by rememberUpdatedState(build)
    LaunchedEffect(design, clip) {
        delay(60)
        painter = withContext(Dispatchers.Default) { make() }
    }
    LaunchedEffect(clip, playing) {
        if (!playing) return@LaunchedEffect
        var before = withFrameMillis { it }
        while (true) withFrameMillis { frame ->
            now += frame - before
            before = frame
            if (now > clip.last) now = clip.first
        }
    }
    val ready = painter
    if (ready == null) {
        ExpressiveInlineLoadingIndicator(size = 36.dp, color = on)
        return
    }
    BoxWithConstraints(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
        val aspect = ready.w / ready.h
        val byHeight = maxWidth / maxHeight > aspect
        val width = if (byHeight) maxHeight * aspect else maxWidth
        Box(Modifier.width(width).aspectRatio(aspect).clip(SkinCornerShape(18.dp)).background(Color.Black)) {
            if (canvasUrl != null) {
                // Before Android 12 a view cannot blur what it plays; the file is blurred on every version.
                val blur = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) width * (design.blur * MAX_BLUR_PX / ready.w) else 0.dp
                CanvasVideoPlayer(canvasUrl, isPlaying = playing, modifier = Modifier.fillMaxSize().then(if (blur > 0.dp) Modifier.blur(blur) else Modifier), enableScrim = false)
            }
            val label = stringResource(R.string.lyshare_clip_title)
            Canvas(Modifier.fillMaxSize().semantics { contentDescription = label }) {
                val t = now
                drawIntoCanvas {
                    val native = it.nativeCanvas
                    native.save()
                    native.scale(size.width / ready.w, size.height / ready.h)
                    ready.draw(native, t)
                    native.restore()
                }
            }
        }
    }
}

/** Every style as a small picture of this very song. */
@Composable
private fun StyleRow(
    design: ShareDesign,
    moving: Boolean,
    lines: List<ShareLine>,
    artwork: ArtworkResolution,
    on: Color,
    render: suspend (ShareDesign) -> Bitmap,
    onPick: (ShareStyle) -> Unit,
) {
    val thumbs = remember { mutableStateMapOf<ShareStyle, Bitmap>() }
    val styles = ShareStyle.entries.filter { !moving || it.classic == null }
    val draw by rememberUpdatedState(render)
    LaunchedEffect(design.copy(style = ShareStyle.STAGE), lines, artwork) {
        delay(250)
        styles.forEach { style ->
            runCatching { draw(design.copy(style = style)) }.onSuccess { thumbs[style] = it }.onFailure { if (it is CancellationException) throw it }
        }
    }
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(styles) { style ->
            val picked = style == design.style
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.width(78.dp).clip(SkinCornerShape(12.dp)).clickable { onPick(style) }.semantics {
                    role = Role.RadioButton
                    selected = picked
                },
            ) {
                Box(
                    Modifier.size(78.dp, 112.dp).clip(SkinCornerShape(12.dp)).background(on.copy(alpha = 0.12f))
                        .border(if (picked) 3.dp else 1.dp, on.copy(alpha = if (picked) 1f else 0.2f), SkinCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    thumbs[style]?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize().padding(3.dp).clip(SkinCornerShape(9.dp)), contentScale = ContentScale.Fit) }
                }
                Text(
                    stringResource(style.label), color = on.copy(alpha = if (picked) 1f else 0.7f), fontSize = 12.sp,
                    fontWeight = if (picked) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
internal fun ChipRow(content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
internal fun Chip(
    label: String,
    picked: Boolean,
    on: Color,
    enabled: Boolean = true,
    filled: Boolean = true,
    family: FontFamily? = null,
    onClick: () -> Unit,
) {
    val off = if (on == Color.White) Color.Black else Color.White
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.heightIn(min = 40.dp).clip(CircleShape)
            .background(if (picked) on else if (filled) on.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics {
                role = Role.Button
                selected = picked
            }
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(label, color = (if (picked) off else on).copy(alpha = if (enabled) 1f else 0.45f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = family, maxLines = 1)
    }
}

/** With [auto] the first swatch means "let the card choose" and picks null. */
@Composable
private fun ColorRow(swatches: List<ColorSwatch>, picked: Int?, on: Color, auto: Boolean = false, onPick: (Int?) -> Unit) {
    val list = stringResource(R.string.lyshare_color_picker_cd)
    LazyRow(
        Modifier.fillMaxWidth().semantics { contentDescription = list },
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(swatches, key = { it.id }) { swatch ->
            val isAuto = auto && swatch.id == swatches.first().id
            val chosen = if (isAuto) picked == null else picked == swatch.color
            val name = if (swatch.nameRes != 0) stringResource(swatch.nameRes) else swatch.label
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(40.dp).clip(CircleShape).background(Color(swatch.color))
                    .border(if (chosen) 3.dp else 1.dp, on.copy(alpha = if (chosen) 1f else 0.3f), CircleShape)
                    .clickable { onPick(if (isAuto) null else swatch.color) }
                    .semantics {
                        role = Role.RadioButton
                        selected = chosen
                        contentDescription = name
                    },
            ) {
                val mark = if (Color(swatch.color).luminance() > 0.5f) Color.Black else Color.White
                if (isAuto) Text("A", color = mark, fontWeight = FontWeight.Bold)
                else if (chosen) Box(Modifier.size(9.dp).background(mark, CircleShape))
            }
        }
    }
}

@Composable
internal fun Dial(@StringRes label: Int, value: Float, range: ClosedFloatingPointRange<Float>, on: Color, onChange: (Float) -> Unit) {
    val name = stringResource(label)
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, color = on, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(72.dp))
        Slider(
            value = value, onValueChange = onChange, valueRange = range,
            colors = SliderDefaults.colors(thumbColor = on, activeTrackColor = on, inactiveTrackColor = on.copy(alpha = 0.2f)),
            modifier = Modifier.weight(1f).height(36.dp).semantics { contentDescription = name },
        )
    }
}

@Composable
private fun Note(@StringRes text: Int, on: Color) =
    Text(stringResource(text), color = on.copy(alpha = 0.7f), fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp))
