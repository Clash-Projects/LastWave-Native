package com.lastwave.app.ui.skin

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import com.lastwave.app.ui.theme.ThemedIconButton as IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.platform.LocalConfiguration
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
import com.lastwave.app.data.skin.SkinAction
import com.lastwave.app.data.skin.SkinAlign
import com.lastwave.app.data.skin.SkinArtworkShape
import com.lastwave.app.data.skin.SkinBackground
import com.lastwave.app.data.skin.SkinBackgroundType
import com.lastwave.app.data.skin.SkinElement
import com.lastwave.app.data.skin.SkinIcon
import com.lastwave.app.data.skin.SkinPlayer
import com.lastwave.app.data.skin.SkinPlayerElement
import com.lastwave.app.data.skin.SkinSeekbar
import com.lastwave.app.data.skin.SkinSound
import com.lastwave.app.data.skin.SkinSubLine
import com.lastwave.app.data.skin.allElements
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.PlaybackProgressState
import com.lastwave.app.ui.common.ArtworkImage
import com.lastwave.app.ui.player.LocalPlayerForeground
import com.lastwave.app.ui.player.LyricsUiState
import com.lastwave.app.ui.player.MainControls
import com.lastwave.app.ui.player.SeekBar
import com.lastwave.app.ui.player.rememberPlayerWindowActive
import com.lastwave.app.ui.theme.rememberLayerBackdrop
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.cos
import kotlin.math.sin
import androidx.media3.common.Player

/**
 * The Now Playing page a skin lays out itself, over its own background: a column of
 * parts in its order, or a free-form page. Lyrics and queue are separate pages, opened from here.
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
    isOpen: Boolean,
    lyrics: SkinLyricsSource? = null,
    media: SkinMediaInputs? = null,
) {
    val track = state.current ?: return
    val foreground = spec.foreground?.toColor() ?: Color.White
    val accent = spec.accent?.toColor() ?: foreground
    SkinBarIcons(foreground)
    // The closed player can stay composed, so loops also stop when it is not on screen.
    val toggled = remember(skin.id) { mutableStateMapOf<String, Boolean>() }
    val lyricsElements = remember(spec) { spec.allElements.filter { it.type == SkinPlayerElement.LYRICS }.toList() }
    val lyricsTools = lyrics?.let { source ->
        val designed = lyricsElements.map { (it.lyrics ?: skin.theme.lyricsLook)?.subLine ?: SkinSubLine.NONE }.firstOrNull { it != SkinSubLine.NONE }
        rememberSkinLyricsTools(skin, designed ?: SkinSubLine.NONE, source, track, progressState, auto = lyricsElements.isNotEmpty())
    }
    val page = SkinPage(
        skin, spec, state, track, progressState, player, foreground, accent, isLiked,
        active = state.isPlaying && isOpen && rememberPlayerWindowActive(),
        onToggleLiked, onOpenLyrics, onOpenQueue, onCollapse, toggled,
        lyrics = lyrics,
        landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE,
        actions = remember(skin.id) { SkinActions() },
        code = rememberSkinCode(skin, isOpen),
        facts = rememberSkinFacts(spec, track, lyrics, progressState),
        lyricsTools = lyricsTools,
    )
    val glass = if (remember(spec) { spec.allElements.any { it.block.glass || it.type == SkinPlayerElement.BLUR } }) rememberLayerBackdrop() else null
    val motion = rememberSkinMotionHost(page, isOpen, lyrics?.state ?: LyricsUiState.Idle, lyrics?.offsetMs ?: 0L)
    val beat = rememberSkinBeat(
        page.active,
        enabled = spec.followsMusic || motion.clocks.wantsMusic || skin.theme.coverShader?.beat == true || skin.chrome.coverShaders.any { it.shader.beat },
        spectrum = spec.hasVisualizer || motion.clocks.wantsSpectrum,
    )
    val swipePx = with(LocalDensity.current) { 96.dp.toPx() }
    // The host passes fresh lambdas each recomposition; keying the gesture on them would drop a drag mid-swipe.
    val collapse by rememberUpdatedState(onCollapse)
    val openQueue by rememberUpdatedState(onOpenQueue)
    val touch = remember { SkinTouch() }
    CompositionLocalProvider(
        LocalSkinBeat provides beat, LocalSkinMotionHost provides motion, *rememberSkinPageLocals(page, media, touch), LocalSkinGlass provides glass,
    ) {
    Box(Modifier.fillMaxSize().trackSkinTouch(touch)) {
        SkinShaderBox(skin, spec.backgroundShader, Modifier.fillMaxSize().skinBackdropSource(glass, spec)) {
            SkinMovingBackground(page)
        }
        CompositionLocalProvider(LocalPlayerForeground provides foreground, LocalContentColor provides foreground) {
            val swipes = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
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
                }
            if (spec.pages.size == 1) {
                SkinFreePage(page, spec.pages[0], swipes)
            } else if (spec.pages.isNotEmpty()) {
                HorizontalPager(rememberPagerState { spec.pages.size }, swipes) { index ->
                    SkinFreePage(page, spec.pages[index], Modifier.fillMaxSize())
                }
            } else {
                Column(swipes.padding(horizontal = 24.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    spec.layout.forEach { part ->
                        if (part == SkinPlayerElement.SPACER) Spacer(Modifier.weight(1f)) else SkinPlayerPart(part, page)
                    }
                }
            }
        }
        remember(skin, spec.overlay) { skin.file(spec.overlay) }?.let { overlay ->
            AsyncImage(model = overlay, contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
        }
    }
    SkinGoHost(page)
    }
    SkinActionHost(page)
}

/** Everything the parts of a skinned player draw from and do. */
internal class SkinPage(
    val skin: Skin,
    val spec: SkinPlayer,
    val state: MusicPlayerState,
    val track: PlayableTrack,
    val progressState: StateFlow<PlaybackProgressState>,
    val player: MusicPlayer,
    val foreground: Color,
    val accent: Color,
    val isLiked: Boolean,
    /** Playing and on screen: the only time anything on the page may animate. */
    val active: Boolean,
    val onToggleLiked: () -> Unit,
    val onOpenLyrics: () -> Unit,
    val onOpenQueue: () -> Unit,
    val onCollapse: () -> Unit,
    private val toggled: MutableMap<String, Boolean>,
    val lyrics: SkinLyricsSource? = null,
    val landscape: Boolean = false,
    val actions: SkinActions = SkinActions(),
    val code: SkinCodeState? = null,
    val facts: SkinFacts? = null,
    val lyricsTools: SkinLyricsTools? = null,
) {
    fun isVisible(element: SkinElement) = element.hidden == (toggled[element.group] == true)

    fun toggle(group: String) {
        toggled[group] = toggled[group] != true
    }

    fun run(action: SkinAction) = perform(action)

    fun isOn(action: SkinAction?): Boolean = when (action) {
        SkinAction.PLAY -> state.isPlaying
        SkinAction.SHUFFLE -> state.shuffleEnabled
        SkinAction.REPEAT -> state.repeatMode != Player.REPEAT_MODE_OFF
        SkinAction.LIKE -> isLiked
        SkinAction.MUTE -> state.appVolume <= MUTED
        SkinAction.SLEEP_TIMER -> state.sleepTimerRemainingMs != null
        SkinAction.TRANSLATE -> lyricsTools?.ui?.displayMode?.showsTranslation == true
        SkinAction.ROMANIZE -> lyricsTools?.ui?.displayMode?.showsRomanization == true
        else -> false
    }
}

/** One of the player's ready-made parts. [artworkWidth] overrides the cover's own share of the width. */
@Composable
internal fun SkinPlayerPart(element: SkinPlayerElement, page: SkinPage, artworkWidth: Float = page.spec.artwork.size) = with(page) {
    when (element) {
        SkinPlayerElement.SPACER, SkinPlayerElement.TEXT, SkinPlayerElement.IMAGE, SkinPlayerElement.BOX,
        SkinPlayerElement.LYRICS, SkinPlayerElement.QUEUE, SkinPlayerElement.SHADER, SkinPlayerElement.SURFACE,
        SkinPlayerElement.ROW, SkinPlayerElement.COLUMN, SkinPlayerElement.STACK, SkinPlayerElement.SCROLL,
        SkinPlayerElement.VOLUME, SkinPlayerElement.PROGRESS, SkinPlayerElement.BUTTON, SkinPlayerElement.VECTOR,
        SkinPlayerElement.BLUR, SkinPlayerElement.BOTTOMBAR, SkinPlayerElement.APP_LYRICS, SkinPlayerElement.APP_QUEUE,
        -> Unit
        SkinPlayerElement.TOP_BAR -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SkinIconButton(skin, SkinIcon.COLLAPSE, Icons.Rounded.ExpandMore, stringResource(R.string.skin_cd_collapse), onCollapse)
            Spacer(Modifier.weight(1f))
            SkinIconButton(skin, SkinIcon.LYRICS, Icons.Rounded.Lyrics, stringResource(R.string.skin_cd_lyrics), onOpenLyrics)
            SkinIconButton(skin, SkinIcon.QUEUE, Icons.AutoMirrored.Rounded.QueueMusic, stringResource(R.string.skin_cd_queue), onOpenQueue)
        }
        SkinPlayerElement.ARTWORK -> SkinArtworkView(page, artworkWidth)
        SkinPlayerElement.VISUALIZER -> SkinVisualizerView(spec.visualizer, accent)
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
internal fun SkinPlayerBackground(
    skin: Skin,
    bg: SkinBackground,
    track: PlayableTrack,
    modifier: Modifier = Modifier,
    base: Color = MaterialTheme.colorScheme.background,
) {
    val fallback = MaterialTheme.colorScheme.background
    Box(modifier.fillMaxSize().background(bg.color?.toColor() ?: base)) {
        when (bg.type) {
            SkinBackgroundType.COLOR -> Unit
            SkinBackgroundType.SHADER -> SkinShaderBox(skin, bg.shader, Modifier.fillMaxSize()) {}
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
        SkinMovingCover(skin, bg.media, Modifier.fillMaxSize().blur(bg.blur.dp), background = true)
        val dim = if (bg.type == SkinBackgroundType.DEFAULT) 0.35f else bg.dim
        if (dim > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = dim)))
    }
}

internal fun SkinArtworkShape.toShape(corner: Float): Shape = when (this) {
    SkinArtworkShape.CIRCLE -> CircleShape
    SkinArtworkShape.SQUARE -> RoundedCornerShape(0.dp)
    SkinArtworkShape.ROUNDED -> RoundedCornerShape(corner.dp)
}

@Composable
private fun SkinArtworkView(page: SkinPage, width: Float) {
    val skin = page.skin
    val track = page.track
    val art = page.spec.artwork
    val shape = art.shape.toShape(art.corner)
    val border = art.borderColor?.takeIf { art.borderWidth > 0f }
        ?.let { Modifier.border(art.borderWidth.dp, it.toColor(), shape) } ?: Modifier
    val beat = LocalSkinBeat.current
    val turn = rememberSkinPhase(art.spin && page.active, art.spinSeconds)
    Box(
        Modifier
            .fillMaxWidth(width)
            .aspectRatio(1f)
            .graphicsLayer {
                rotationZ = turn.value * 360f
                if (art.beat > 0f) {
                    scaleX = 1f + (beat?.level ?: 0f) * art.beat * BEAT_SWELL
                    scaleY = scaleX
                }
            },
    ) {
        SkinShaderBox(skin, art.shader ?: skin.coverShader { page.state(it) }, Modifier.matchParentSize()) {
            ArtworkImage(
                name = track.title,
                artist = track.artist,
                embeddedUrl = track.artworkUrl,
                fallbackIcon = Icons.Rounded.MusicNote,
                modifier = Modifier
                    .fillMaxSize()
                    .shadow(art.shadow.dp, shape)
                    .clip(shape)
                    .then(border),
            )
            SkinMovingCover(skin, art.media, Modifier.fillMaxSize().clip(shape).then(border))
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
internal fun SkinIconButton(
    skin: Skin,
    role: SkinIcon,
    fallback: ImageVector,
    description: String,
    onClick: () -> Unit,
    size: androidx.compose.ui.unit.Dp = 48.dp,
    tint: Color = LocalContentColor.current,
) {
    val sounds = LocalSkinSounds.current
    IconButton(onClick = { sounds?.play(SkinSound.TAP); onClick() }, modifier = Modifier.size(maxOf(size, 48.dp))) {
        val image = remember(skin, role) { skin.file(skin.player?.controls?.icons?.get(role)) }
        val glyph = Modifier.size(size * 0.6f)
        if (image != null) {
            AsyncImage(model = image, contentDescription = description, modifier = glyph)
        } else {
            Icon(fallback, contentDescription = description, tint = tint, modifier = glyph)
        }
    }
}

