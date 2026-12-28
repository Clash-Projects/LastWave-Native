package com.lastwave.app.ui.player

import com.lastwave.app.ui.skin.SkinCornerShape
import android.os.SystemClock
import androidx.compose.foundation.BorderStroke
import android.view.TextureView
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.AdaptiveTrackSelection
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import com.lastwave.app.R
import kotlinx.coroutines.delay

/**
 * Fraction of the frame height taken by black bars baked into the video (cinematic films in a
 * 16:9 file), per side, from ARGB pixels of a small snapshot. 0 when there are none or the
 * frame is too dark to tell (a black scene is not a letterbox).
 */
internal fun letterboxBarFraction(pixels: IntArray, width: Int, height: Int): Float {
    if (width <= 0 || height < 8 || pixels.size < width * height) return 0f
    fun rowIsBlack(y: Int): Boolean {
        var sum = 0
        for (x in 0 until width) {
            val c = pixels[y * width + x]
            val luma = (((c shr 16) and 0xFF) * 3 + ((c shr 8) and 0xFF) * 6 + (c and 0xFF)) / 10
            if (luma > 40) return false
            sum += luma
        }
        return sum / width <= 16
    }
    var top = 0
    while (top < height / 2 && rowIsBlack(top)) top++
    var bottom = 0
    while (bottom < height / 2 && rowIsBlack(height - 1 - bottom)) bottom++
    if (top >= height / 2 || bottom >= height / 2) return 0f
    // Bars sit on both sides: the smaller one is what can be cropped evenly.
    val bar = minOf(top, bottom).toFloat() / height
    return if (bar < 0.03f) 0f else bar.coerceAtMost(0.25f)
}

/**
 * Letterbox bar fraction of the video in [textureView], measured a few times early in each video
 * and kept at the smallest value seen, so one dark scene can't over-crop. Animated so the zoom eases in.
 */
@Composable
internal fun rememberLetterboxBar(textureView: TextureView?, key: Any?): Float {
    var bar by remember(key) { mutableFloatStateOf(0f) }
    LaunchedEffect(textureView, key) {
        val tv = textureView ?: return@LaunchedEffect
        var seen = Float.MAX_VALUE
        for ((i, wait) in listOf(1_500L, 2_500L, 4_000L).withIndex()) {
            delay(wait)
            if (!tv.isAvailable) continue
            val bmp = tv.getBitmap(32, 90) ?: continue
            val px = IntArray(bmp.width * bmp.height)
            bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
            val sample = letterboxBarFraction(px, bmp.width, bmp.height)
            bmp.recycle()
            seen = minOf(seen, sample)
            if (i >= 1) bar = seen
        }
    }
    return animateFloatAsState(bar, label = "letterboxBar").value
}

internal fun videoAspectRatio(videoSize: VideoSize): Float? {
    if (videoSize.width <= 0 || videoSize.height <= 0) return null
    val w = videoSize.width * videoSize.pixelWidthHeightRatio
    val h = videoSize.height.toFloat()
    val rotated = videoSize.unappliedRotationDegrees % 180 != 0
    val aspect = if (rotated) h / w else w / h
    return if (aspect.isFinite() && aspect > 0f) aspect else null
}

/** Detects taps on the video without consuming gestures already handled by overlay controls. */
internal fun Modifier.videoTapGestures(
    onTap: () -> Unit,
    onDoubleTap: (Offset, Float) -> Unit,
): Modifier = pointerInput(onTap, onDoubleTap) {
    var lastTapAtMs = 0L
    var lastTapPosition = Offset.Zero
    awaitPointerEventScope {
        while (true) {
            val up = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull {
                it.previousPressed && !it.pressed && !it.isConsumed
            } ?: continue
            val now = SystemClock.uptimeMillis()
            val dx = up.position.x - lastTapPosition.x
            val dy = up.position.y - lastTapPosition.y
            val isDoubleTap = now - lastTapAtMs in 1L..300L && dx * dx + dy * dy <= 80f * 80f
            if (isDoubleTap) {
                onDoubleTap(up.position, size.width.toFloat())
                lastTapAtMs = 0L
            } else {
                onTap()
                lastTapAtMs = now
                lastTapPosition = up.position
            }
        }
    }
}

/** IPv4-first on ordinary networks; VPN transport detection preserves the VPN resolver's address order. */
internal fun videoMediaHttp(context: android.content.Context): okhttp3.OkHttpClient =
    videoHttpClient ?: synchronized(videoHttpLock) {
        videoHttpClient ?: okhttp3.OkHttpClient.Builder()
            .dns(com.lastwave.app.data.network.Ipv4FirstDnsResolver(context = context.applicationContext))
        .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
        .build()
            .also { videoHttpClient = it }
    }

// One client for every video player so each dialog does not spawn its own dispatcher threads.
private val videoHttpLock = Any()
@Volatile private var videoHttpClient: okhttp3.OkHttpClient? = null

/**
 * Starts with enough estimated bandwidth to reach high-resolution renditions,
 * then adapts to measured bandwidth. The quality-up threshold sits below the
 * default 10s because one video player buffers only 8s and could never reach it.
 */
@OptIn(UnstableApi::class)
internal fun adaptiveVideoPlayerBuilder(
    context: android.content.Context,
    dataSourceFactory: DataSource.Factory,
): ExoPlayer.Builder = ExoPlayer.Builder(context)
    .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
    .setBandwidthMeter(
        DefaultBandwidthMeter.Builder(context)
            .setInitialBitrateEstimate(20_000_000L)
            .build(),
    )
    .setTrackSelector(
        DefaultTrackSelector(
            context,
            AdaptiveTrackSelection.Factory(
                /* minDurationForQualityIncreaseMs = */ 4_000,
                /* maxDurationForQualityDecreaseMs = */ 6_000,
                /* minDurationToRetainAfterDiscardMs = */ 6_000,
                /* bandwidthFraction = */ 0.85f,
            ),
        ),
    )

@Composable
fun SongVideoPillSwitcher(
    isVideoActive: Boolean,
    onModeChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val textContext = LocalContext.current

    Surface(
        shape = SkinCornerShape(50),
        color = Color.White.copy(alpha = 0.10f),
        border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.18f)),
        modifier = modifier.height(34.dp),
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // "Song" Pill Option
            Surface(
                onClick = { onModeChange(false) },
                shape = SkinCornerShape(50),
                color = if (!isVideoActive) Color.White.copy(alpha = 0.28f) else Color.Transparent,
                border = if (!isVideoActive) BorderStroke(0.6.dp, Color.White.copy(alpha = 0.35f)) else null,
                modifier = Modifier.height(28.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = if (!isVideoActive) Color.White else Color.White.copy(alpha = 0.65f),
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = textContext.getString(R.string.lyshare_mode_song),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (!isVideoActive) FontWeight.Bold else FontWeight.Medium,
                        color = if (!isVideoActive) Color.White else Color.White.copy(alpha = 0.65f),
                    )
                }
            }

            Spacer(Modifier.width(2.dp))

            // "Video" Pill Option
            Surface(
                onClick = { onModeChange(true) },
                shape = SkinCornerShape(50),
                color = if (isVideoActive) Color.White.copy(alpha = 0.28f) else Color.Transparent,
                border = if (isVideoActive) BorderStroke(0.6.dp, Color.White.copy(alpha = 0.35f)) else null,
                modifier = Modifier.height(28.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.SmartDisplay,
                        contentDescription = null,
                        tint = if (isVideoActive) Color.White else Color.White.copy(alpha = 0.65f),
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = textContext.getString(R.string.player_video),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isVideoActive) FontWeight.Bold else FontWeight.Medium,
                        color = if (isVideoActive) Color.White else Color.White.copy(alpha = 0.65f),
                    )
                }
            }
        }
    }
}
