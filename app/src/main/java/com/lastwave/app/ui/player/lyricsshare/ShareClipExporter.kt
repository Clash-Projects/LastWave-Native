@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.lastwave.app.ui.player.lyricsshare

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PorterDuff
import android.media.MediaMetadataRetriever
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.audio.DefaultGainProvider
import androidx.media3.common.audio.GainProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.Clock
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.effect.CanvasOverlay
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.GaussianBlur
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.exoplayer.source.ClippingMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.transformer.AssetLoader
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultAssetLoaderFactory
import androidx.media3.transformer.DefaultDecoderFactory
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExoPlayerAssetLoader
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.lastwave.app.data.canvas.CANVAS_UA
import com.lastwave.app.data.canvas.CanvasCache
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.toMediaItem
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

private const val SONG_ID = "share-song"
private const val FRAME_RATE = 30
private const val FADE_IN_US = 150_000L
private const val FADE_OUT_US = 400_000L

/** The blur works on a quarter of the size: a sixteenth of the pixels, and it is blurred anyway. */
private const val BLUR_DOWNSCALE = 4

/** Sound for a clip: where to read it and which part. */
internal class ClipSound(val item: MediaItem, val sources: MediaSource.Factory, val startUs: Long, val endUs: Long)

/** The song as the player would play it, cut to [clip]. */
internal suspend fun MusicPlayer.clipSound(track: PlayableTrack, clip: LongRange, lyricsOffsetMs: Long): ClipSound =
    withContext(Dispatchers.IO) {
        val stream = resolvePreviewStream(track)
        check(stream.segmentedDrm?.drm == null) { "A protected stream cannot go into a clip" }
        val start = (clip.first - lyricsOffsetMs).coerceAtLeast(0)
        ClipSound(track.toMediaItem(stream), auditionSources(stream), start * 1_000, (start + clip.last - clip.first) * 1_000)
    }

/** Turns a [SharePainter] with a clip into a video or GIF file. */
internal class ShareClipExporter(private val context: Context) {

    /** An MP4 with the drawn lyrics over the canvas at [canvasUrl], or over the painter's own backdrop. */
    suspend fun video(painter: SharePainter, canvasUrl: String?, sound: ClipSound?, shortSide: Int, target: File, onProgress: (Float) -> Unit) =
        encode(painter, canvasUrl, sound, shortSide / 1080f, FRAME_RATE, keyFrameSeconds = 1f, target, onProgress)

    /** A GIF of the same, without sound. Longer clips get smaller and slower frames, or no app would take them. */
    suspend fun gif(painter: SharePainter, canvasUrl: String?, target: File, onProgress: (Float) -> Unit) {
        val clip = requireNotNull(painter.clip)
        val length = clip.last - clip.first
        val long = length > 20_000
        val scale = (if (long) 300f else 400f) / 1080
        val delayCs = if (long) 12 else 8
        val width = even(painter.w * scale)
        val height = even(painter.h * scale)
        val video = if (canvasUrl == null) null else File(target.path + ".mp4")
        try {
            if (video != null) encode(painter, canvasUrl, null, scale, 100 / delayCs, keyFrameSeconds = 0.4f, video) { onProgress(it * 0.4f) }
            withContext(Dispatchers.Default) {
                val frame = createBitmap(width, height)
                val pixels = IntArray(width * height)
                val retriever = video?.let { file -> MediaMetadataRetriever().apply { setDataSource(file.path) } }
                try {
                    GifWriter(target.outputStream().buffered(), width, height, delayCs).use { gif ->
                        for (ms in 0 until length step delayCs * 10L) {
                            ensureActive()
                            if (retriever == null) {
                                Canvas(frame).run {
                                    scale(width / painter.w, height / painter.h)
                                    painter.draw(this, clip.first + ms)
                                }
                            } else {
                                val shot = retriever.getScaledFrameAtTime(ms * 1_000, MediaMetadataRetriever.OPTION_CLOSEST, width, height) ?: continue
                                Canvas(frame).drawBitmap(shot, null, android.graphics.Rect(0, 0, width, height), null)
                                shot.recycle()
                            }
                            frame.getPixels(pixels, 0, width, 0, 0, width, height)
                            gif.frame(pixels)
                            onProgress(if (video == null) ms / length.toFloat() else 0.4f + 0.6f * ms / length)
                        }
                    }
                } finally {
                    retriever?.release()
                    frame.recycle()
                }
            }
        } finally {
            video?.delete()
        }
    }

    private suspend fun encode(
        painter: SharePainter,
        canvasUrl: String?,
        sound: ClipSound?,
        scale: Float,
        frameRate: Int,
        keyFrameSeconds: Float,
        target: File,
        onProgress: (Float) -> Unit,
    ) {
        val clip = requireNotNull(painter.clip)
        val lengthUs = (clip.last - clip.first) * 1_000
        val width = even(painter.w * scale)
        val height = even(painter.h * scale)
        // The picture under the drawing when no canvas plays: any pixel will do, the painter covers it.
        val blank = File(context.cacheDir, "shared/clip_blank.png")
        if (canvasUrl == null) withContext(Dispatchers.IO) {
            blank.parentFile?.mkdirs()
            blank.outputStream().use { createBitmap(16, 16).apply { eraseColor(Color.BLACK) }.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        val composition = composition(painter, canvasUrl, sound, blank, width, height, lengthUs, frameRate)
        withContext(Dispatchers.Main.immediate) {
            coroutineScope {
                val done = CompletableDeferred<Unit>()
                val transformer = Transformer.Builder(context)
                    .setVideoMimeType(MimeTypes.VIDEO_H264)
                    .setAudioMimeType(MimeTypes.AUDIO_AAC)
                    // Some apps ignore a video's "turn me" flag, so it is really upright.
                    .setPortraitEncodingEnabled(true)
                    .setAssetLoaderFactory(assetLoaders(sound))
                    .setEncoderFactory(
                        DefaultEncoderFactory.Builder(context)
                            .setRequestedVideoEncoderSettings(
                                VideoEncoderSettings.Builder().setBitrate(width * height * 3).setiFrameIntervalSeconds(keyFrameSeconds).build(),
                            )
                            .setEnableFallback(true)
                            .build(),
                    )
                    .addListener(
                        object : Transformer.Listener {
                            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                                done.complete(Unit)
                            }

                            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                                done.completeExceptionally(exportException)
                            }
                        },
                    )
                    .build()
                transformer.start(composition, target.path)
                val meter = launch {
                    val holder = ProgressHolder()
                    while (isActive) {
                        if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(holder.progress / 100f)
                        delay(200)
                    }
                }
                try {
                    done.await()
                } finally {
                    meter.cancel()
                    transformer.cancel()
                }
            }
        }
    }

    private fun composition(
        painter: SharePainter,
        canvasUrl: String?,
        sound: ClipSound?,
        blank: File,
        width: Int,
        height: Int,
        lengthUs: Long,
        frameRate: Int,
    ): Composition {
        val picture = if (canvasUrl != null) {
            val item = MediaItem.Builder().setUri(canvasUrl)
                .apply { if (canvasUrl.contains(".m3u8", ignoreCase = true)) setMimeType(MimeTypes.APPLICATION_M3U8) }
                .build()
            val sigma = painter.design.blur * MAX_BLUR_PX * (width / painter.w) / BLUR_DOWNSCALE
            val effects = buildList<Effect> {
                if (frameRate < FRAME_RATE) add(FrameDropEffect.createDefaultFrameDropEffect(frameRate.toFloat()))
                if (sigma > 0.3f) {
                    add(Presentation.createForWidthAndHeight(width / BLUR_DOWNSCALE, height / BLUR_DOWNSCALE, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP))
                    add(GaussianBlur(sigma))
                }
                add(Presentation.createForWidthAndHeight(width, height, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP))
            }
            EditedMediaItem.Builder(item).setRemoveAudio(true).setEffects(Effects(emptyList(), effects)).build()
        } else {
            val item = MediaItem.Builder().setUri(blank.toUri()).setMimeType(MimeTypes.IMAGE_PNG).setImageDurationMs(lengthUs / 1_000).build()
            EditedMediaItem.Builder(item)
                .setDurationUs(lengthUs)
                .setFrameRate(frameRate)
                .setEffects(Effects(emptyList(), listOf(Presentation.createForWidthAndHeight(width, height, Presentation.LAYOUT_STRETCH_TO_FIT))))
                .build()
        }
        // The short canvas repeats for as long as the sound, or silence, lasts.
        val pictures = EditedMediaItemSequence.Builder(picture).setIsLooping(canvasUrl != null).build()
        val sounds = if (sound != null) {
            EditedMediaItemSequence.Builder(
                EditedMediaItem.Builder(sound.item.buildUpon().setMediaId(SONG_ID).build())
                    .setRemoveVideo(true)
                    .setEffects(Effects(soundEffects(sound.endUs - sound.startUs), emptyList()))
                    .build(),
            ).build()
        } else {
            EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO)).addGap(lengthUs).build()
        }
        return Composition.Builder(pictures, sounds)
            .setEffects(Effects(emptyList(), listOf(OverlayEffect(listOf(PainterOverlay(painter))))))
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            .build()
    }

    /** Stereo at 48 kHz, which every phone's AAC encoder takes, with soft edges where the song is cut. */
    private fun soundEffects(lengthUs: Long): List<AudioProcessor> = listOf(
        ChannelMixingAudioProcessor().apply {
            for (channels in 1..8) runCatching { putChannelMixingMatrix(ChannelMixingMatrix.createForConstantPower(channels, 2)) }
        },
        SonicAudioProcessor().apply { setOutputSampleRateHz(48_000) },
        GainProcessor(
            DefaultGainProvider.Builder(1f)
                .addFadeAt(0, FADE_IN_US, DefaultGainProvider.FADE_IN_LINEAR)
                .addFadeAt((lengthUs - FADE_OUT_US).coerceAtLeast(FADE_IN_US), FADE_OUT_US, DefaultGainProvider.FADE_OUT_LINEAR)
                .build(),
        ),
    )

    /** The song comes through the player's own sources, a canvas through its disk cache. */
    private fun assetLoaders(sound: ClipSound?): AssetLoader.Factory {
        val decoders = DefaultDecoderFactory(context)
        val images = DefaultAssetLoaderFactory(context, decoders, Clock.DEFAULT, null)
        val http = DefaultHttpDataSource.Factory().setUserAgent(CANVAS_UA).setAllowCrossProtocolRedirects(true)
        val canvas = ExoPlayerAssetLoader.Factory(
            context, decoders, Clock.DEFAULT,
            DefaultMediaSourceFactory(CanvasCache.dataSourceFactory(context, DefaultDataSource.Factory(context, http))),
            { DefaultTrackSelector(it).apply { setParameters(buildUponParameters().setForceHighestSupportedBitrate(true).setMaxVideoSize(1920, 1920)) } },
            null, null,
        )
        val song = sound?.let {
            ExoPlayerAssetLoader.Factory(
                context, decoders, Clock.DEFAULT,
                object : MediaSource.Factory by it.sources {
                    override fun createMediaSource(mediaItem: MediaItem): MediaSource =
                        ClippingMediaSource(it.sources.createMediaSource(mediaItem), it.startUs, it.endUs)
                },
            )
        }
        return AssetLoader.Factory { item, looper, listener, settings ->
            val loader = when {
                item.mediaItem.mediaId == SONG_ID -> song!!
                item.mediaItem.localConfiguration?.mimeType == MimeTypes.IMAGE_PNG -> images
                else -> canvas
            }
            loader.createAssetLoader(item, looper, listener, settings)
        }
    }

    private class PainterOverlay(private val painter: SharePainter) : CanvasOverlay(true) {
        override fun onDraw(canvas: Canvas, presentationTimeUs: Long) {
            canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            canvas.save()
            canvas.scale(canvas.width / painter.w, canvas.height / painter.h)
            painter.draw(canvas, painter.clip!!.first + presentationTimeUs / 1_000)
            canvas.restore()
        }
    }
}

private fun even(size: Float): Int = (size / 2).roundToInt() * 2
