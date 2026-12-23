@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lastwave.app.playback.PlayableTrack

internal data class TvBrowseCard(
    val title: String,
    val subtitle: String? = null,
    val artwork: String? = null,
    val playable: PlayableTrack? = null,
    val action: () -> Unit,
)

/** How a shelf is drawn: square covers, round artists, wide shortcuts, or songs stacked three high. */
internal enum class TvRowStyle { COVERS, CIRCLES, TILES, SONGS }

internal fun LazyListScope.tvBrowseRow(
    title: String,
    cards: List<TvBrowseCard>,
    key: String,
    style: TvRowStyle = TvRowStyle.COVERS,
    onFocused: ((TvBrowseCard) -> Unit)? = null,
) {
    if (cards.isEmpty()) return
    item(key = key, contentType = style) { TvBrowseRow(title, cards, style, onFocused) }
}

@Composable
private fun TvBrowseRow(title: String, cards: List<TvBrowseCard>, style: TvRowStyle, onFocused: ((TvBrowseCard) -> Unit)?) {
    var options by remember { mutableStateOf<PlayableTrack?>(null) }
    fun focus(card: TvBrowseCard) = Modifier.onFocusChanged { if (it.hasFocus) onFocused?.invoke(card) }
    fun hold(card: TvBrowseCard): (() -> Unit)? = card.playable?.let { track -> { options = track } }
    val edge = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        TvHeading(title)
        if (style == TvRowStyle.SONGS) {
            val rows = minOf(3, cards.size)
            LazyHorizontalGrid(
                GridCells.Fixed(rows), Modifier.fillMaxWidth().height(66.dp * rows + 12.dp).focusRestorer(),
                horizontalArrangement = Arrangement.spacedBy(16.dp), contentPadding = edge,
            ) {
                itemsIndexed(cards, key = { index, card -> "$index:${card.title}" }) { _, card ->
                    TvTrackRow(card.title, card.subtitle, card.artwork, card.action, focus(card).width(344.dp), onHold = hold(card))
                }
            }
        } else LazyRow(
            Modifier.fillMaxWidth().focusRestorer(),
            horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = edge,
        ) {
            itemsIndexed(cards, key = { index, card -> "$index:${card.title}" }) { _, card ->
                if (style == TvRowStyle.TILES) TvWideTile(card, focus(card), hold(card))
                else TvCard(card.title, card.subtitle, card.artwork, card.action, focus(card), style == TvRowStyle.CIRCLES, hold(card))
            }
        }
    }
    options?.let { track -> TvTrackActions(track, { options = null }) }
}

/** A shortcut: small cover beside its name, or a colour stripe for moods and genres, which have no cover. */
@Composable
private fun TvWideTile(card: TvBrowseCard, modifier: Modifier, onHold: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    val stripes = listOf(colors.primary, colors.tertiary, colors.secondary, colors.error)
    TvAction(
        "${card.title}:${card.subtitle}", card.action, modifier.width(248.dp).height(68.dp), onHold,
        shape = RoundedCornerShape(12.dp), focusScale = 1.05f,
        focusedColor = colors.surfaceContainerHighest, focusedContentColor = colors.onSurface, focusedBorder = colors.primary,
    ) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (card.artwork != null) TvArtwork(card.artwork, Modifier.size(68.dp), RoundedCornerShape(0.dp), sizePx = 160)
            else Box(Modifier.width(6.dp).fillMaxHeight().background(stripes[card.title.hashCode().mod(stripes.size)]))
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(card.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = if (card.subtitle == null) 2 else 1, overflow = TextOverflow.Ellipsis)
                if (!card.subtitle.isNullOrBlank()) Text(card.subtitle, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
