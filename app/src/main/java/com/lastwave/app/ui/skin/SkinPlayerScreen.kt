package com.lastwave.app.ui.skin

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lastwave.app.R
import com.lastwave.app.data.local.SeekbarStyle
import com.lastwave.app.data.skin.Skin
import com.lastwave.app.data.skin.SkinAlign
import com.lastwave.app.data.skin.SkinArtworkShape
import com.lastwave.app.data.skin.SkinBackgroundType
import com.lastwave.app.data.skin.SkinIcon
import com.lastwave.app.data.skin.SkinPlayer
import com.lastwave.app.data.skin.SkinPlayerElement
import com.lastwave.app.data.skin.SkinSeekbar
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.PlaybackProgressState
import com.lastwave.app.ui.common.ArtworkImage
import com.lastwave.app.ui.player.LocalPlayerForeground
import com.lastwave.app.ui.player.MainControls
import com.lastwave.app.ui.player.SeekBar
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.cos
import kotlin.math.sin
import androidx.media3.common.Player

/**
 * The Now Playing page a skin lays out itself: its elements in its order, over its
 * own background. Lyrics and queue stay LastWave's pages, opened from here.
 */
@Composable
internal fun SkinPlayerScreen(
    skin: Skin,
    spec: SkinPlayer,
    state: MusicPlayerState,
    progressState: StateFlow<PlaybackProgressState>,
    player: MusicPlayer,
    isLiked: Boolean,
    onToggleLiked: () -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenQueue: () -> Unit,
    onCollapse: () -> Unit,
) {
    val track = state.current ?: return
    val foreground = spec.foreground?.toColor() ?: Color.White
    val accent = spec.accent?.toColor() ?: foreground
    val swipePx = with(LocalDensity.current) { 96.dp.toPx() }
    // The host passes fresh lambdas each recomposition; keying the gesture on them would drop a drag mid-swipe.
    val collapse by rememberUpdatedState(onCollapse)
    val openQueue by rememberUpdatedState(onOpenQueue)
    Box(Modifier.fillMaxSize()) {
        SkinShaderBox(skin, spec.backgroundShader, Modifier.fillMaxSize()) {
            SkinPlayerBackground(skin, spec, track)
        }
        CompositionLocalProvider(LocalPlayerForeground provides foreground, LocalContentColor provides foreground) {
            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 8.dp)
                    .pointerInput(Unit) {
                        var dragY = 0f
                        detectVerticalDragGestures(
                            onDragStart = { dragY = 0f },
                            onDragEnd = {
                                when {
                                    dragY > swipePx -> collapse()
                                    dragY < -swipePx -> openQueue()
                                }
                            },
                        ) { _, delta -> dragY += delta }
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                spec.layout.forEach { element ->
                    SkinPlayerElementView(element, skin, spec, state, track, progressState, player, accent, isLiked, onToggleLiked, onOpenLyrics, onOpenQueue, onCollapse)
                }
            }
        }
        remember(skin, spec.overlay) { skin.file(spec.overlay) }?.let { overlay ->
            AsyncImage(model = overlay, contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun ColumnScope.SkinPlayerElementView(
    element: SkinPlayerElement,
    skin: Skin,
    spec: SkinPlayer,
    state: MusicPlayerState,
    track: PlayableTrack,
    progressState: StateFlow<PlaybackProgressState>,
    player: MusicPlayer,
    accent: Color,
    isLiked: Boolean,
    onToggleLiked: () -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenQueue: () -> Unit,
    onCollapse: () -> Unit,
) {
    when (element) {
        SkinPlayerElement.SPACER -> Spacer(Modifier.weight(1f))
        SkinPlayerElement.TOP_BAR -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SkinIconButton(skin, SkinIcon.COLLAPSE, Icons.Rounded.ExpandMore, stringResource(R.string.skin_cd_collapse), onCollapse)
            Spacer(Modifier.weight(1f))
            SkinIconButton(skin, SkinIcon.LYRICS, Icons.Rounded.Lyrics, stringResource(R.string.skin_cd_lyrics), onOpenLyrics)
            SkinIconButton(skin, SkinIcon.QUEUE, Icons.AutoMirrored.Rounded.QueueMusic, stringResource(R.string.skin_cd_queue), onOpenQueue)
        }
        SkinPlayerElement.ARTWORK -> SkinArtworkView(skin, spec, track, state.isPlaying)
        SkinPlayerElement.INFO -> SkinTrackInfo(skin, spec, track)
        SkinPlayerElement.SEEKBAR -> SeekBar(
            progressState = progressState,
            isPlaying = state.isPlaying,
            trackKey = track.videoId ?: "${track.artist}|${track.title}",
            seekbarStyle = when (spec.seekbar) {
                SkinSeekbar.DEFAULT -> SeekbarStyle.DEFAULT
                SkinSeekbar.WAVY -> SeekbarStyle.WAVY
                SkinSeekbar.WAVEFORM -> SeekbarStyle.WAVEFORM
            },
            onSeek = player::seekTo,
            fallbackDurationMs = track.durationMs ?: 0L,
            primaryColor = accent,
            secondaryColor = accent,
            tertiaryColor = accent,
        )
        SkinPlayerElement.CONTROLS -> {
            val custom = listOf(SkinIcon.PLAY, SkinIcon.PAUSE, SkinIcon.NEXT, SkinIcon.PREVIOUS).any { it in spec.controls.icons }
            if (custom) SkinTransport(skin, spec, state, player) else MainControls(state, player)
        }
        SkinPlayerElement.ACTIONS -> Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val off = LocalContentColor.current.copy(alpha = 0.45f)
            SkinIconButton(
                skin, SkinIcon.SHUFFLE, Icons.Rounded.Shuffle, stringResource(R.string.desc_shuffle), player::toggleShuffle,
                tint = if (state.shuffleEnabled) accent else off,
            )
            SkinIconButton(
                skin, if (isLiked) SkinIcon.LIKED else SkinIcon.LIKE,
                if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                stringResource(R.string.skin_cd_like), onToggleLiked,
                tint = if (isLiked) accent else LocalContentColor.current,
            )
            SkinIconButton(
                skin, SkinIcon.REPEAT,
                if (state.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                stringResource(R.string.desc_repeat), player::cycleRepeatMode,
                tint = if (state.repeatMode != Player.REPEAT_MODE_OFF) accent else off,
            )
        }
    }
}

@Composable
private fun SkinPlayerBackground(skin: Skin, spec: SkinPlayer, track: PlayableTrack) {
    val bg = spec.background
    val fallback = MaterialTheme.colorScheme.background
    Box(Modifier.fillMaxSize().background(bg.color?.toColor() ?: fallback)) {
        when (bg.type) {
            SkinBackgroundType.COLOR -> Unit
            SkinBackgroundType.GRADIENT -> {
                val colors = bg.colors.map { it.toColor() }.ifEmpty { listOf(fallback, fallback) }.let { if (it.size == 1) it + it else it }
                Box(
                    Modifier.fillMaxSize().drawBehind {
                        // Angle 0 runs top to bottom, turning clockwise.
                        val rad = Math.toRadians(bg.angle.toDouble())
                        val dx = (sin(rad) * size.width / 2).toFloat()
                        val dy = (cos(rad) * size.height / 2).toFloat()
                        drawRect(Brush.linearGradient(colors, Offset(center.x - dx, center.y - dy), Offset(center.x + dx, center.y + dy)))
                    },
                )
            }
            SkinBackgroundType.IMAGE -> remember(skin, bg.image) { skin.file(bg.image) }?.let { image ->
                AsyncImage(model = image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().blur(bg.blur.dp))
            }
            SkinBackgroundType.ARTWORK, SkinBackgroundType.DEFAULT -> ArtworkImage(
                name = track.title,
                artist = track.artist,
                embeddedUrl = track.artworkUrl,
                fallbackIcon = Icons.Rounded.MusicNote,
                modifier = Modifier.fillMaxSize().blur((if (bg.type == SkinBackgroundType.DEFAULT) 60f else bg.blur).dp),
                decodeSizePx = 256,
            )
        }
        val dim = if (bg.type == SkinBackgroundType.DEFAULT) 0.35f else bg.dim
        if (dim > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = dim)))
    }
}

@Composable
private fun SkinArtworkView(skin: Skin, spec: SkinPlayer, track: PlayableTrack, isPlaying: Boolean) {
    val art = spec.artwork
    val shape: Shape = when (art.shape) {
        SkinArtworkShape.CIRCLE -> CircleShape
        SkinArtworkShape.SQUARE -> RoundedCornerShape(0.dp)
        SkinArtworkShape.ROUNDED -> RoundedCornerShape(art.corner.dp)
    }
    val angle = remember { Animatable(0f) }
    LaunchedEffect(art.spin, isPlaying, art.spinSeconds) {
        if (!art.spin || !isPlaying) return@LaunchedEffect
        while (true) {
            // Each turn starts from where the last pause left it, so pausing never snaps the disc back.
            val from = angle.value % 360f
            angle.snapTo(from)
            angle.animateTo(from + 360f, tween((art.spinSeconds * 1000).toInt(), easing = LinearEasing))
        }
    }
    Box(
        Modifier
            .fillMaxWidth(art.size)
            .aspectRatio(1f)
            .graphicsLayer { rotationZ = angle.value },
    ) {
        SkinShaderBox(skin, art.shader, Modifier.matchParentSize()) {
            ArtworkImage(
                name = track.title,
                artist = track.artist,
                embeddedUrl = track.artworkUrl,
                fallbackIcon = Icons.Rounded.MusicNote,
                modifier = Modifier
                    .fillMaxSize()
                    .shadow(art.shadow.dp, shape)
                    .clip(shape)
                    .then(
                        art.borderColor?.takeIf { art.borderWidth > 0f }
                            ?.let { Modifier.border(art.borderWidth.dp, it.toColor(), shape) } ?: Modifier,
                    ),
            )
        }
        remember(skin, art.frame) { skin.file(art.frame) }?.let { frame ->
            AsyncImage(model = frame, contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.matchParentSize())
        }
    }
}

@Composable
private fun SkinTrackInfo(skin: Skin, spec: SkinPlayer, track: PlayableTrack) {
    val info = spec.info
    val family = rememberSkinFont(skin, info.font)
    val align = if (info.align == SkinAlign.START) TextAlign.Start else TextAlign.Center
    fun String.cased() = if (info.uppercase) uppercase() else this
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Text(
            text = track.title.cased(),
            fontSize = info.titleSize.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = family ?: MaterialTheme.typography.titleLarge.fontFamily,
            textAlign = align,
            maxLines = 1,
            modifier = Modifier.fillMaxWidth().basicMarquee(),
        )
        Text(
            text = track.artist.cased(),
            fontSize = info.artistSize.sp,
            fontFamily = family ?: MaterialTheme.typography.bodyLarge.fontFamily,
            color = LocalContentColor.current.copy(alpha = 0.7f),
            textAlign = align,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SkinTransport(skin: Skin, spec: SkinPlayer, state: MusicPlayerState, player: MusicPlayer) {
    val big = spec.controls.size.dp
    Row(
        Modifier.fillMaxWidth().height(big + 16.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SkinIconButton(skin, SkinIcon.PREVIOUS, Icons.Rounded.SkipPrevious, stringResource(R.string.desc_previous), player::previous, size = big * 0.6f)
        if (state.isPlaying) {
            SkinIconButton(skin, SkinIcon.PAUSE, Icons.Rounded.Pause, stringResource(R.string.skin_cd_pause), player::togglePlayPause, size = big)
        } else {
            SkinIconButton(skin, SkinIcon.PLAY, Icons.Rounded.PlayArrow, stringResource(R.string.skin_cd_play), player::togglePlayPause, size = big)
        }
        SkinIconButton(skin, SkinIcon.NEXT, Icons.Rounded.SkipNext, stringResource(R.string.desc_next), player::next, size = big * 0.6f)
    }
}

/** The skin's picture for [role] when it ships one, else LastWave's icon in the player's ink. */
@Composable
private fun SkinIconButton(
    skin: Skin,
    role: SkinIcon,
    fallback: ImageVector,
    description: String,
    onClick: () -> Unit,
    size: androidx.compose.ui.unit.Dp = 48.dp,
    tint: Color = LocalContentColor.current,
) {
    IconButton(onClick = onClick, modifier = Modifier.size(maxOf(size, 48.dp))) {
        val image = remember(skin, role) { skin.file(skin.player?.controls?.icons?.get(role)) }
        val glyph = Modifier.size(size * 0.6f)
        if (image != null) {
            AsyncImage(model = image, contentDescription = description, modifier = glyph)
        } else {
            Icon(fallback, contentDescription = description, tint = tint, modifier = glyph)
        }
    }
}

