package com.lastwave.app.ui.skin

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MusicNote
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import com.lastwave.app.ui.theme.ThemedIconButton as IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lastwave.app.R
import com.lastwave.app.data.skin.Skin
import com.lastwave.app.data.skin.SkinElement
import com.lastwave.app.data.skin.SkinIcon
import com.lastwave.app.data.skin.SkinQueueLook
import com.lastwave.app.data.skin.SkinSound
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.ui.common.ArtworkImage
import com.lastwave.app.ui.player.isQueueLockedState

/** The queue page of a skin that styles it itself. */
@Composable
internal fun SkinQueuePage(skin: Skin, look: SkinQueueLook, state: MusicPlayerState, player: MusicPlayer, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val colors = MaterialTheme.colorScheme
    SkinBarIcons(colors.onBackground)
    val family = rememberSkinFont(skin, look.font) ?: MaterialTheme.typography.titleLarge.fontFamily
    CompositionLocalProvider(LocalContentColor provides colors.onBackground) {
        Column(Modifier.fillMaxSize().background(colors.background).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                SkinIconButton(skin, SkinIcon.COLLAPSE, Icons.Rounded.ExpandMore, stringResource(R.string.skin_cd_collapse), onClose)
                Text(
                    look.title ?: stringResource(R.string.skin_cd_queue),
                    style = MaterialTheme.typography.titleLarge.copy(fontFamily = family),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
            }
            SkinQueueList(
                skin, look, state, player, colors.onBackground, colors.primary,
                Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
            )
        }
    }
}

/** The queue placed on a player page. */
@Composable
internal fun SkinQueueElement(element: SkinElement, page: SkinPage) {
    SkinQueueList(
        page.skin, element.queue ?: page.skin.theme.queueLook ?: DefaultLook, page.state, page.player, page.foreground, page.accent,
        Modifier.fillMaxWidth().fillMaxHeight(LIST_HEIGHT),
    )
}

private val DefaultLook = SkinQueueLook()

/** The songs shown: all of them, or [limit] from the playing one on. */
internal fun queueWindow(size: Int, current: Int, limit: Int): IntRange {
    if (limit <= 0) return 0 until size
    val first = current.coerceIn(0, maxOf(0, size - 1))
    return first until minOf(size, first + limit)
}

@Composable
private fun SkinQueueList(
    skin: Skin,
    look: SkinQueueLook,
    state: MusicPlayerState,
    player: MusicPlayer,
    ink: Color,
    accent: Color,
    modifier: Modifier,
) {
    val window = queueWindow(state.queue.size, state.currentIndex, look.limit)
    val keys = remember(state.queue) { queueKeys(state.queue) }
    val place = (state.currentIndex - window.first).coerceAtLeast(0)
    val list = rememberLazyListState(place)
    val reorder = rememberQueueReorder(list, player, keys, remember(window) { listOf(window) })
    LaunchedEffect(state.currentIndex) {
        if (reorder.held == null && !list.isScrollInProgress) list.animateScrollToItem(place)
    }
    // Numbers keep the order from before a shuffle, as on LastWave's own queue.
    val numbers = if (look.numbers) remember(state.queue, state.shuffleEnabled) { player.queueDisplayNumbers() } else null
    // The lock is only followed while LastWave's queue page, the one place to undo it, is in use.
    val theme = skin.theme
    val locked = isQueueLockedState && theme.queue == null && theme.queueLook == null

    val family = rememberSkinFont(skin, look.font) ?: MaterialTheme.typography.bodyLarge.fontFamily
    val title = TextStyle(
        color = look.color?.toColor() ?: ink,
        fontSize = look.textSize.sp,
        lineHeight = (look.textSize * 1.25f).sp,
        fontWeight = FontWeight(look.weight),
        fontFamily = family,
    )
    val small = title.copy(
        color = look.muted?.toColor() ?: title.color.copy(alpha = title.color.alpha * 0.65f),
        fontSize = title.fontSize * 0.85f,
        lineHeight = title.lineHeight * 0.85f,
        fontWeight = FontWeight.Normal,
    )
    val playing = title.copy(color = look.current?.toColor() ?: accent)
    val shape = RoundedCornerShape(look.corner.dp)
    val sounds = LocalSkinSounds.current
    val removeLabel = stringResource(R.string.menu_remove_from_queue)
    fun String.cased() = if (look.uppercase) uppercase() else this

    LazyColumn(modifier, list, verticalArrangement = Arrangement.spacedBy(look.gap.dp)) {
        items(window.count(), key = { keys[window.first + it] }) { row ->
            val index = window.first + row
            val track = state.queue[index]
            val key = keys[index]
            val isCurrent = index == state.currentIndex
            val fill = if (isCurrent) look.currentBackground else null
            Row(
                Modifier
                    .fillMaxWidth()
                    .queueRow(this, reorder, key)
                    .clip(shape)
                    .then(if (fill != null) Modifier.background(fill.toColor()) else Modifier)
                    .then(
                        if (look.tap) {
                            Modifier.clickable(role = Role.Button) {
                                sounds?.play(SkinSound.TAP)
                                player.seekToQueueItem(index)
                            }
                        } else Modifier,
                    )
                    .semantics { selected = isCurrent }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (numbers != null) Text("${numbers.getOrElse(index) { index + 1 }}", style = small, maxLines = 1)
                if (look.covers) {
                    ArtworkImage(
                        name = track.title,
                        artist = track.artist,
                        embeddedUrl = track.artworkUrl,
                        fallbackIcon = Icons.Rounded.MusicNote,
                        modifier = Modifier.size(look.coverSize.dp).clip(RoundedCornerShape(look.coverCorner.dp)),
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(track.title.cased(), style = if (isCurrent) playing else title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(track.artist.cased(), style = small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                val length = track.durationMs?.takeIf { look.times && it > 0 }
                if (length != null) Text(minutes(length / 1000), style = small, maxLines = 1)
                if (look.remove && !locked) {
                    IconButton(onClick = { sounds?.play(SkinSound.TAP); player.removeQueueItem(index) }) {
                        Icon(Icons.Rounded.Close, "$removeLabel: ${track.title}", Modifier.size(20.dp), tint = small.color)
                    }
                }
                if (look.reorder && !locked && window.first != window.last) {
                    Icon(
                        Icons.Rounded.DragHandle,
                        contentDescription = null,
                        tint = small.color,
                        modifier = Modifier.queueHandle(reorder, key, track.title).size(48.dp).padding(12.dp),
                    )
                }
            }
        }
    }
}
