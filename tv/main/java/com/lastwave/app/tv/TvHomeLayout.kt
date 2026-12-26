@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.compose.ui.unit.sp
import com.lastwave.app.ui.common.ExplicitTitle
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lastwave.app.data.music.HomeChip
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first

internal data class TvHomeRow(
    val title: String,
    val cards: List<TvBrowseCard>,
    val id: String,
    val style: TvRowStyle = TvRowStyle.COVERS,
)

/** What the banner shows. Without the card's action, a reloaded but unchanged card does not fade to itself. */
private data class TvBanner(val title: String, val subtitle: String?, val artwork: String?, val isExplicit: Boolean = false)

private fun TvBrowseCard.toBanner() = TvBanner(title, subtitle, artwork, playable?.isExplicit == true)

/** The space under the banner in which passing shelves fade out. */
private val TvShelfFade = 16.dp

/** The banner and the page's colours follow the focused card; the shelves scroll underneath, one shelf at a time. */
@Composable
internal fun TvHomeLayout(
    rows: List<TvHomeRow>,
    chips: List<HomeChip>,
    selectedChip: HomeChip?,
    status: String?,
    error: String?,
    onChip: (HomeChip?) -> Unit,
    onRadio: () -> Unit,
    onRefresh: () -> Unit,
    onMore: (() -> Unit)?,
    loading: Boolean = false,
) {
    // Neither is read here, so moving along a shelf does not rebuild the page.
    val pointed = remember(selectedChip?.title) { mutableStateOf<TvBanner?>(null) }
    val shown = remember(selectedChip?.title) { mutableStateOf<TvBanner?>(null) }
    LaunchedEffect(pointed) {
        // Holding an arrow key flies past many cards; only the one it stops on changes the banner.
        snapshotFlow { pointed.value }.collectLatest { delay(200); shown.value = it }
    }
    val opening = remember(rows) { rows.firstOrNull { it.style != TvRowStyle.TILES }?.cards?.firstOrNull()?.toBanner() }
    val keys = remember(rows) { tvUniqueKeys(rows.map { it.id }) }
    val chipKeys = remember(chips) { tvUniqueKeys(chips.map { "chip:${it.title}" }) }
    val list = rememberLazyListState()
    val more by rememberUpdatedState(onMore)
    LaunchedEffect(list, rows.size, onMore != null) {
        // The next shelves load while the last ones are being looked at. The frame lets the new ones be laid out first.
        withFrameNanos { }
        snapshotFlow { list.layoutInfo.let { info -> (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 3 } }.first { it }
        more?.invoke()
    }
    val fade = with(LocalDensity.current) { TvShelfFade.toPx() }
    val shelfScroll = remember(fade) { TvScrollTo(0f, fade) }
    TvHomeBackdrop(shown, opening)
    Column(Modifier.fillMaxSize().padding(start = 92.dp, top = 27.dp)) {
        TvHomeBanner(shown, opening)
        CompositionLocalProvider(LocalBringIntoViewSpec provides shelfScroll) {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth()
                    .graphicsLayer { compositingStrategy = if (list.canScrollBackward) CompositingStrategy.Offscreen else CompositingStrategy.Auto }
                    .drawWithCache {
                        val mask = Brush.verticalGradient(listOf(Color.Transparent, Color.Black), endY = fade)
                        onDrawWithContent {
                            drawContent()
                            if (list.canScrollBackward) drawRect(mask, size = Size(size.width, fade), blendMode = BlendMode.DstIn)
                        }
                    }
                    .focusRestorer(),
                state = list,
                verticalArrangement = Arrangement.spacedBy(14.dp),
                // Room below, so that the last shelf can also move up to the banner.
                contentPadding = PaddingValues(start = 12.dp, top = TvShelfFade, bottom = 160.dp),
            ) {
                item(key = "chips", contentType = "chips") {
                    TvButtonRow(Modifier.tvWholeInView(), edge = 48.dp) {
                        item(key = "all") { TvButton("For you", { onChip(null) }, selected = selectedChip == null) }
                        itemsIndexed(chips, key = { index, _ -> chipKeys[index] }) { _, chip ->
                            TvButton(chip.title, { onChip(chip) }, selected = chip.title == selectedChip?.title)
                        }
                        item(key = "radio") { TvButton("Infinite radio", onRadio, icon = Icons.Rounded.Radio) }
                        item(key = "refresh") { TvIconButton(Icons.Rounded.Refresh, "Refresh", onRefresh, size = 48.dp, filled = true) }
                    }
                }
                if (error != null) item(key = "error") { Box(Modifier.tvWholeInView().padding(end = 40.dp)) { TvMessage(error, onRefresh) } }
                rows.forEachIndexed { index, row ->
                    tvBrowseRow(row.title, row.cards, keys[index], row.style, { pointed.value = it.toBanner() }, edge = 48.dp)
                }
                if (status != null && error == null) item(key = "status") {
                    TvEmptyPage(Icons.Rounded.LibraryMusic, status, Modifier.tvWholeInView().padding(end = 40.dp), action = "Try again", onAction = onRefresh)
                }
                if (onMore != null) item(key = "more") { TvButton("Load more", onMore) }
                if (loading) item(key = "loading") { TvLoading("Loading music", if (rows.isEmpty()) TvLoadingShape.SHELVES else TvLoadingShape.LINE) }
            }
        }
    }
}

@Composable
private fun TvHomeBackdrop(shown: State<TvBanner?>, opening: TvBanner?) = TvBackdrop((shown.value ?: opening)?.artwork, strength = 0.55f)

/** One line each and a fixed height, so nothing below it moves when the song changes. */
@Composable
private fun TvHomeBanner(shown: State<TvBanner?>, opening: TvBanner?) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Crossfade(shown.value ?: opening, Modifier.fillMaxWidth().height(96.dp).padding(start = 12.dp, end = 40.dp), tween(220), label = "tvBanner") { banner ->
        val subtitle = banner?.subtitle
        val artwork = banner?.artwork
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(32.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ExplicitTitle(banner?.isExplicit == true, tagSize = 14.sp) {
                    Text(banner?.title ?: "Good to see you", style = type.headlineLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!subtitle.isNullOrBlank()) Text(subtitle, style = type.titleMedium, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (artwork != null) TvArtwork(artwork, Modifier.size(96.dp), RoundedCornerShape(12.dp), sizePx = 256)
        }
    }
}
