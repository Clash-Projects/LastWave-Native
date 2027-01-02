package com.lastwave.app.ui.skin

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.kyant.backdrop.Backdrop
import com.lastwave.app.R
import com.lastwave.app.data.skin.Skin
import com.lastwave.app.data.skin.SkinIcon
import com.lastwave.app.data.skin.SkinMini
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.PlaybackChromeState
import com.lastwave.app.playback.PlaybackProgressState
import com.lastwave.app.ui.common.ExpressiveInlineLoadingIndicator
import com.lastwave.app.ui.player.LocalChromeCollapse
import com.lastwave.app.ui.player.MiniPlayerProgress
import com.lastwave.app.ui.player.PlayerArtwork
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt

/** The mini player's face as a skin draws it; the host keeps its swipes, docking and open animation. */
@Composable
internal fun SkinMiniPlayer(
    skin: Skin,
    spec: SkinMini,
    track: PlayableTrack,
    state: PlaybackChromeState,
    progressState: StateFlow<PlaybackProgressState>,
    onToggle: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier,
    onExpand: () -> Unit = {},
    backdrop: Backdrop? = null,
    compactProgress: () -> Float = { 0f },
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(spec.corner.dp)
    val ink = spec.foreground?.toColor() ?: colors.onSurface
    fun String.cased() = if (spec.uppercase) uppercase() else this
    val fill = spec.background?.toColor() ?: colors.surfaceContainerHigh
    val glass = skin.chrome.miniGlass
    Box(
        modifier
            .then(
                if (glass != null) {
                    Modifier.skinGlass(skin, glass, shape, backdrop, fill).then(spec.background?.let { Modifier.background(it.toColor()) } ?: Modifier)
                } else {
                    Modifier.clip(shape).background(fill)
                },
            )
            .then(
                if (spec.borderWidth > 0f) Modifier.border(spec.borderWidth.dp, spec.borderColor?.toColor() ?: colors.outline, shape) else Modifier,
            ),
    ) {
        remember(skin, spec.image) { skin.file(spec.image) }?.let { image ->
            AsyncImage(model = image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        }
        if (spec.blocks.isNotEmpty()) SkinMiniBlocks(skin, spec, ink, onExpand) else CompositionLocalProvider(LocalContentColor provides ink) {
            Row(Modifier.fillMaxSize().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (skin.chrome.navBar?.mergeMini == true) MergedTabsButton(compactProgress)
                PlayerArtwork(
                    track = track,
                    modifier = Modifier.fillMaxHeight().padding(vertical = 8.dp).aspectRatio(1f).clip(spec.artworkShape.toShape(8f)),
                    corner = 0.dp,
                )
                Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 2.dp)) {
                    Text(
                        track.title.cased(),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        track.artist.cased(),
                        style = MaterialTheme.typography.bodySmall,
                        color = ink.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (spec.previous) {
                    SkinIconButton(skin, SkinIcon.PREVIOUS, Icons.Rounded.SkipPrevious, stringResource(R.string.desc_previous), onPrevious)
                }
                when {
                    state.isBuffering -> Box(Modifier.padding(12.dp)) { ExpressiveInlineLoadingIndicator(size = 24.dp, color = ink) }
                    state.isPlaying -> SkinIconButton(skin, SkinIcon.PAUSE, Icons.Rounded.Pause, stringResource(R.string.skin_cd_pause), onToggle)
                    else -> SkinIconButton(skin, SkinIcon.PLAY, Icons.Rounded.PlayArrow, stringResource(R.string.skin_cd_play), onToggle)
                }
                if (state.queueSize > 1) {
                    SkinIconButton(skin, SkinIcon.NEXT, Icons.Rounded.SkipNext, stringResource(R.string.desc_next), onNext)
                }
            }
        }
        if (spec.progress) Box(Modifier.align(Alignment.BottomCenter)) { MiniPlayerProgress(progressState) }
    }
}

/** In a bar merged with the tabs: grows in as the tabs fold away and brings them back. */
@Composable
private fun MergedTabsButton(progress: () -> Float) {
    val collapse = LocalChromeCollapse.current ?: return
    Box(
        Modifier
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val width = (placeable.width * progress().coerceIn(0f, 1f)).roundToInt()
                layout(width, placeable.height) { if (width > 0) placeable.placeRelativeWithLayer(0, 0) { alpha = progress() } }
            }
            .size(48.dp)
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.skin_chrome_show_tabs)) { collapse.expand() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.Menu, contentDescription = stringResource(R.string.skin_chrome_show_tabs))
    }
}
