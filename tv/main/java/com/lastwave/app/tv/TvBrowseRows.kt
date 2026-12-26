@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import com.lastwave.app.ui.common.ExplicitTitle
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.relocation.BringIntoViewModifierNode
import androidx.compose.ui.relocation.bringIntoView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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

/** [edge] is the free space after the last card, for pages whose shelves run to the side of the screen. */
internal fun LazyListScope.tvBrowseRow(
    title: String,
    cards: List<TvBrowseCard>,
    key: String,
    style: TvRowStyle = TvRowStyle.COVERS,
    onFocused: ((TvBrowseCard) -> Unit)? = null,
    edge: Dp = 8.dp,
) {
    if (cards.isEmpty()) return
    item(key = key, contentType = style) { TvBrowseRow(title, cards, style, onFocused, edge) }
}

@Composable
private fun TvBrowseRow(title: String, cards: List<TvBrowseCard>, style: TvRowStyle, onFocused: ((TvBrowseCard) -> Unit)?, edge: Dp) {
    var options by remember { mutableStateOf<PlayableTrack?>(null) }
    fun focus(card: TvBrowseCard) = Modifier.onFocusChanged { if (it.hasFocus) onFocused?.invoke(card) }
    fun hold(card: TvBrowseCard): (() -> Unit)? = card.playable?.let { track -> { options = track } }
    // Covers have 4 dp of their own, so every kind of card starts right under the title.
    val space = PaddingValues(start = if (style == TvRowStyle.TILES) 8.dp else 4.dp, end = edge, top = 6.dp, bottom = 6.dp)
    Column(Modifier.tvWholeInView(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (title.isNotBlank()) TvHeading(title)
        // Cards are known by their place: when a shelf reloads, the focus stays where it is.
        CompositionLocalProvider(LocalBringIntoViewSpec provides TvSideways) {
            if (style == TvRowStyle.SONGS) {
                val rows = minOf(3, cards.size)
                LazyHorizontalGrid(
                    GridCells.Fixed(rows), Modifier.tvOutset().height(66.dp * rows + 12.dp).focusRestorer(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp), contentPadding = space,
                ) {
                    items(cards, contentType = { style }) { card ->
                        TvTrackRow(card.title, card.subtitle, card.artwork, card.action, focus(card).width(344.dp), track = card.playable)
                    }
                }
            } else LazyRow(
                Modifier.tvOutset().focusRestorer(),
                horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = space,
            ) {
                items(cards, contentType = { style }) { card ->
                    if (style == TvRowStyle.TILES) TvWideTile(card, focus(card), hold(card))
                    else TvCard(card.title, card.subtitle, card.artwork, card.action, focus(card), style == TvRowStyle.CIRCLES, hold(card), card.playable?.isExplicit == true)
                }
            }
        }
    }
    options?.let { track -> TvTrackActions(track, { options = null }) }
}

/** A row of buttons, tabs or choices. The first one lines up with the page and its highlight is not cut off. */
@Composable
internal fun TvButtonRow(
    modifier: Modifier = Modifier,
    edge: Dp = 8.dp,
    first: FocusRequester = FocusRequester.Default,
    content: LazyListScope.() -> Unit,
) = CompositionLocalProvider(LocalBringIntoViewSpec provides TvSideways) {
    LazyRow(
        modifier.tvOutset().focusRestorer(first), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
        contentPadding = PaddingValues(start = 8.dp, end = edge, top = 4.dp, bottom = 4.dp), content = content,
    )
}

/** Nothing to show, or it could not be loaded: says so in the middle and offers a way on. */
@Composable
internal fun TvEmptyPage(
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    action: String? = null,
    onAction: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.fillMaxWidth().padding(vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(56.dp), tint = colors.onSurfaceVariant)
        Text(text, Modifier.widthIn(max = 600.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        if (detail != null) Text(detail, Modifier.widthIn(max = 600.dp), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
        if (action != null) TvButton(action, onAction, Modifier.padding(top = 8.dp))
    }
}

/** A whole page that could not be loaded. */
@Composable
internal fun TvErrorPage(text: String, onRetry: () -> Unit) = Box(Modifier.fillMaxSize().tvPage(), contentAlignment = Alignment.Center) {
    TvEmptyPage(Icons.Rounded.CloudOff, text, action = "Try again", onAction = onRetry)
}

/** Reaches 8 dp past both sides of its place, so a highlight is not clipped and what is in it stays lined up. */
internal fun Modifier.tvOutset(): Modifier = layout { measurable, limits ->
    val out = 8.dp.roundToPx()
    val placed = measurable.measure(limits.copy(minWidth = limits.maxWidth + out * 2, maxWidth = limits.maxWidth + out * 2))
    layout(limits.maxWidth, placed.height) { placed.placeRelative(-out, 0) }
}

/** Scrolls the focused item to a fixed place: [fraction] of the list's length plus [inset] pixels from its start. */
internal class TvScrollTo(private val fraction: Float, private val inset: Float = 0f) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        offset - (fraction * containerSize + inset).coerceAtMost((containerSize - size).coerceAtLeast(0f))
}

private val TvSideways = TvScrollTo(0.3f)

/** When something inside gets the focus, all of this scrolls into view: a shelf with its title, not just the card. */
internal fun Modifier.tvWholeInView(): Modifier = this then TvWholeInViewElement

private object TvWholeInViewElement : ModifierNodeElement<TvWholeInViewNode>() {
    override fun create() = TvWholeInViewNode()
    override fun update(node: TvWholeInViewNode) = Unit
    override fun InspectorInfo.inspectableProperties() { name = "tvWholeInView" }
    override fun hashCode() = "tvWholeInView".hashCode()
    override fun equals(other: Any?) = other === this
}

private class TvWholeInViewNode : Modifier.Node(), BringIntoViewModifierNode {
    override suspend fun bringIntoView(childCoordinates: LayoutCoordinates, boundsProvider: () -> Rect?) { bringIntoView() }
}

/** A lazy list crashes when two entries share a key, and two shelves can have the same name. */
internal fun tvUniqueKeys(ids: List<String>): List<String> {
    val seen = HashMap<String, Int>()
    return ids.map { id ->
        val count = (seen[id] ?: 0) + 1
        seen[id] = count
        if (count == 1) id else "$id\u0000$count"
    }
}

/** A shortcut: small cover beside its name, or a colour stripe for moods and genres, which have no cover. */
@Composable
private fun TvWideTile(card: TvBrowseCard, modifier: Modifier, onHold: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    TvAction(
        "${card.title}:${card.subtitle}", card.action, modifier.width(248.dp).height(68.dp), onHold,
        shape = RoundedCornerShape(12.dp), focusScale = 1.05f,
        focusedColor = colors.surfaceContainerHighest, focusedContentColor = colors.onSurface, focusedBorder = colors.onSurface,
    ) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (card.artwork != null) TvArtwork(card.artwork, Modifier.size(68.dp), RoundedCornerShape(0.dp), sizePx = 160)
            else Box(Modifier.width(6.dp).fillMaxHeight().background(colors.outline))
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                ExplicitTitle(card.playable?.isExplicit == true, tagSize = TvTagSize) {
                    Text(card.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = if (card.subtitle == null) 2 else 1, overflow = TextOverflow.Ellipsis)
                }
                if (!card.subtitle.isNullOrBlank()) Text(card.subtitle, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
